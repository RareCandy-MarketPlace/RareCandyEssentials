package com.rarecandy.essentials.discord;

import com.mojang.logging.LogUtils;
import com.rarecandy.essentials.config.DiscordConfig;
import com.rarecandy.essentials.config.EssentialsConfig;
import com.rarecandy.essentials.config.LocaleConfig;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.service.AfkService;
import com.rarecandy.essentials.service.DiagnosticsAndWorldService;
import com.rarecandy.essentials.service.IgnoreService;
import com.rarecandy.essentials.service.KitService;
import com.rarecandy.essentials.service.NicknameService;
import com.rarecandy.essentials.service.PunishmentService;
import com.rarecandy.essentials.service.VanishService;
import com.rarecandy.essentials.storage.EssentialsDatabase;
import com.rarecandy.essentials.storage.UserRepository;
import com.rarecandy.rarecandyapi.database.DatabaseManager;
import com.rarecandy.rarecandyapi.economy.EconomyHelper;
import com.rarecandy.rarecandyapi.permission.PermissionHelper;
import com.rarecandy.rarecandyapi.placeholder.RareCandyPlaceholders;
import com.rarecandy.rarecandyapi.scheduler.Scheduler;
import com.rarecandy.rarecandyapi.text.MessageUtil;
import com.rarecandy.rarecandyapi.util.ColorUtils;
import com.rarecandy.rarecandyapi.util.DiscordWebhookHelper;
import com.rarecandy.rarecandyapi.util.TimeUtil;
import com.mojang.authlib.GameProfile;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

public final class DiscordBridgeService {

    private static final Logger LOGGER = LogUtils.getLogger();

    public record PendingLink(UUID uuid, String playerName, long expiresAtMs) {
        public boolean isExpired(long nowMs) {
            return nowMs >= expiresAtMs;
        }
    }

    public record StatusSnapshot(
            boolean moduleEnabled,
            boolean configEnabled,
            boolean tokenConfigured,
            String gatewayState,
            int lastCloseCode,
            String lastDiagnostic,
            int linkedCount,
            boolean consoleAttached
    ) {
    }

    private static final ConcurrentHashMap<UUID, EssentialsDatabase.DiscordLinkRow> LINKS_BY_UUID = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, UUID> UUID_BY_DISCORD_ID = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, PendingLink> PENDING_LINKS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<UUID, ScheduledFuture<?>> PENDING_JOIN_EMBEDS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<UUID, ScheduledFuture<?>> ONLINE_ROLE_TASKS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, ScheduledFuture<?>> PENDING_DISCORD_RELAYS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, String> LAST_CHANNEL_TEXT = new ConcurrentHashMap<>();
    private static final List<ScheduledFuture<?>> EXTRA_UPDATER_TASKS = new CopyOnWriteArrayList<>();
    private static final Set<String> WARNED_BAD_REGEX = ConcurrentHashMap.newKeySet();

    private static final DiscordRestClient REST_CLIENT = new DiscordRestClient();
    private static final DiscordConsoleAppender CONSOLE_APPENDER = new DiscordConsoleAppender(REST_CLIENT);
    private static final DiscordGatewayClient GATEWAY_CLIENT = new DiscordGatewayClient(new GatewayHandlerImpl());
    private static final ScheduledExecutorService PRESENCE_SCHEDULER = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "rce-discord-presence");
        t.setDaemon(true);
        return t;
    });

    private static volatile ScheduledFuture<?> presenceTask;
    private static volatile ScheduledFuture<?> topicTask;
    private static volatile ScheduledFuture<?> initialTopicTask;
    private static volatile ScheduledFuture<?> pesterTask;
    private static volatile String lastTopicText = "";
    private static volatile int cachedTotalJoinedUsers = 0;
    private static volatile long lastUserCountRefreshMs = 0L;
    private static volatile boolean active = false;
    private static volatile boolean consoleAttached = false;

    private DiscordBridgeService() {
    }

    public static boolean isBridgeEnabled() {
        return EssentialsConfig.get().isModuleEnabled("discord") && DiscordConfig.get().isConnectable();
    }

    public static int reloadLinksFromDatabase() {
        LINKS_BY_UUID.clear();
        UUID_BY_DISCORD_ID.clear();
        if (!DatabaseManager.isAvailable()) {
            return 0;
        }
        List<EssentialsDatabase.DiscordLinkRow> rows = EssentialsDatabase.loadAllDiscordLinksSync();
        for (EssentialsDatabase.DiscordLinkRow row : rows) {
            LINKS_BY_UUID.put(row.uuid(), row);
            UUID_BY_DISCORD_ID.put(row.discordId(), row.uuid());
        }
        return rows.size();
    }

    public static boolean relayCrateRareWin(
            String channelId,
            String playerName,
            String crateName,
            String rewardName,
            String rarityName,
            int colorRgb
    ) {
        if (!active || !isBridgeEnabled() || channelId == null || channelId.isBlank()) {
            return false;
        }
        String safePlayer = playerName != null ? playerName : "Player";
        String safeCrate = ColorUtils.stripColors(crateName != null ? crateName : "Crate");
        String safeReward = ColorUtils.stripColors(rewardName != null ? rewardName : "Reward");
        String safeRarity = rarityName != null ? rarityName : "RARE";
        String title = safeRarity + " Crate Win!";
        String desc = "**" + safePlayer + "** opened **" + safeCrate + "** and won **" + safeReward + "**!";
        REST_CLIENT.sendChannelEmbed(channelId.trim(), title, desc, colorRgb);
        return true;
    }

    public static boolean relaySecurityAlert(String title, String description) {
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        if (!active || !isBridgeEnabled() || cfg.moderationChannelId() == null || cfg.moderationChannelId().isBlank()) {
            return false;
        }
        REST_CLIENT.sendChannelEmbed(cfg.moderationChannelId().trim(), title, description, 0xFF3333);
        return true;
    }

    public static void debugLog(String category, String message, Object... args) {
        if (DiscordConfig.isDebugCategoryEnabled(category)) {
            LOGGER.info("[RareCandyEssentials] [Discord:{}] " + message, prependArg(category, args));
        }
    }

    private static Object[] prependArg(Object first, Object[] rest) {
        int len = rest != null ? rest.length : 0;
        Object[] out = new Object[len + 1];
        out[0] = first;
        if (len > 0) {
            System.arraycopy(rest, 0, out, 1, len);
        }
        return out;
    }

    public static synchronized void start() {
        stopInternal(false);
        if (!isBridgeEnabled()) {
            return;
        }
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        active = true;
        cancelScheduledTasks();
        refreshTotalJoinedUsersAsync();
        GATEWAY_CLIENT.start(cfg.botToken());
        if (cfg.consoleRelayEnabled() && !cfg.consoleChannelId().isBlank()) {
            CONSOLE_APPENDER.attach(cfg.consoleBatchIntervalMillis());
            consoleAttached = true;
        }
        if (cfg.botPresenceEnabled()) {
            long interval = Math.max(15L, cfg.botPresenceUpdateSeconds());
            presenceTask = PRESENCE_SCHEDULER.scheduleAtFixedRate(
                    DiscordBridgeService::updatePresenceNow, 10L, interval, TimeUnit.SECONDS);
        }
        if (cfg.channelTopicUpdaterEnabled() && !cfg.chatChannelId().isBlank() && cfg.textChannelUpdaters().isEmpty()) {
            long topicInterval = clampTopicIntervalSeconds(cfg.channelTopicIntervalSeconds());
            topicTask = PRESENCE_SCHEDULER.scheduleAtFixedRate(
                    DiscordBridgeService::updateTopicNow, 60L, topicInterval, TimeUnit.SECONDS);
        }
        for (DiscordConfig.TextChannelUpdater entry : cfg.textChannelUpdaters()) {
            long interval = clampTopicIntervalSeconds(entry.intervalSeconds());
            EXTRA_UPDATER_TASKS.add(PRESENCE_SCHEDULER.scheduleAtFixedRate(
                    () -> updateConfiguredTextChannel(entry), 15L, interval, TimeUnit.SECONDS));
        }
        for (DiscordConfig.VoiceChannelUpdater entry : cfg.voiceChannelUpdaters()) {
            long interval = clampTopicIntervalSeconds(entry.intervalSeconds());
            EXTRA_UPDATER_TASKS.add(PRESENCE_SCHEDULER.scheduleAtFixedRate(
                    () -> updateConfiguredVoiceChannel(entry), 15L, interval, TimeUnit.SECONDS));
        }
        if (cfg.linkingPesterEnabled()
                && ("timer".equals(cfg.linkingPesterMode()) || "both".equals(cfg.linkingPesterMode()))) {
            long mins = Math.max(1L, cfg.linkingPesterIntervalMinutes());
            pesterTask = PRESENCE_SCHEDULER.scheduleAtFixedRate(
                    DiscordBridgeService::pesterUnlinkedOnlinePlayers, mins, mins, TimeUnit.MINUTES);
        }
        if (cfg.relayServerStartStop() && !cfg.chatChannelId().isBlank()) {
            REST_CLIENT.sendChannelEmbed(cfg.chatChannelId(), "Server Online", "The server is now online and ready.", 0x55FF55);
        }
        LOGGER.info("[RareCandyEssentials] Pure JDK 21 Discord bridge started (consoleRelay={}).", consoleAttached);
    }

    public static synchronized void reload() {
        stopInternal(false);
        start();
    }

    public static synchronized void stop() {
        stopInternal(true);
    }

    public static synchronized void shutdownExecutors() {
        stopInternal(true);
        GATEWAY_CLIENT.shutdown();
        CONSOLE_APPENDER.shutdown();
        PRESENCE_SCHEDULER.shutdownNow();
    }

    private static void stopInternal(boolean sendStopEmbed) {
        if (sendStopEmbed && active && isBridgeEnabled()) {
            DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
            if (shouldSendOfflineTopic(cfg)) {
                sendOfflineTopicBounded(cfg);
            }
            sendShutdownChannelUpdatersBounded(cfg);
            if (cfg.relayServerStartStop() && !cfg.chatChannelId().isBlank()) {
                REST_CLIENT.sendChannelEmbed(cfg.chatChannelId(), "Server Stopping", "The server is shutting down.", 0xFF5555);
            }
        }
        active = false;
        cancelScheduledTasks();
        lastTopicText = "";
        LAST_CHANNEL_TEXT.clear();
        if (consoleAttached) {
            CONSOLE_APPENDER.detach();
            consoleAttached = false;
        }
        GATEWAY_CLIENT.stop();
    }

    public static synchronized void cancelScheduledTasks() {
        if (initialTopicTask != null) {
            initialTopicTask.cancel(false);
            initialTopicTask = null;
        }
        if (presenceTask != null) {
            presenceTask.cancel(false);
            presenceTask = null;
        }
        if (topicTask != null) {
            topicTask.cancel(false);
            topicTask = null;
        }
        if (pesterTask != null) {
            pesterTask.cancel(false);
            pesterTask = null;
        }
        for (ScheduledFuture<?> task : EXTRA_UPDATER_TASKS) {
            if (task != null) {
                task.cancel(false);
            }
        }
        EXTRA_UPDATER_TASKS.clear();
        for (ScheduledFuture<?> task : PENDING_JOIN_EMBEDS.values()) {
            if (task != null) {
                task.cancel(false);
            }
        }
        PENDING_JOIN_EMBEDS.clear();
        for (ScheduledFuture<?> task : ONLINE_ROLE_TASKS.values()) {
            if (task != null) {
                task.cancel(false);
            }
        }
        ONLINE_ROLE_TASKS.clear();
        for (ScheduledFuture<?> task : PENDING_DISCORD_RELAYS.values()) {
            if (task != null) {
                task.cancel(false);
            }
        }
        PENDING_DISCORD_RELAYS.clear();
    }

    public static void seedScheduledTasksForTest(
            ScheduledFuture<?> presence,
            ScheduledFuture<?> topic,
            ScheduledFuture<?> initialTopic
    ) {
        presenceTask = presence;
        topicTask = topic;
        initialTopicTask = initialTopic;
    }

    public static boolean hasAnyActiveScheduledTask() {
        return (presenceTask != null && !presenceTask.isCancelled())
                || (topicTask != null && !topicTask.isCancelled())
                || (initialTopicTask != null && !initialTopicTask.isCancelled());
    }

    public static StatusSnapshot getStatusSnapshot() {
        EssentialsConfig.ConfigSnapshot mainCfg = EssentialsConfig.get();
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        return new StatusSnapshot(
                mainCfg.isModuleEnabled("discord"),
                cfg.enabled(),
                cfg.isTokenConfigured(),
                GATEWAY_CLIENT.getState(),
                GATEWAY_CLIENT.getLastCloseCode(),
                GATEWAY_CLIENT.getLastDiagnostic(),
                LINKS_BY_UUID.size(),
                consoleAttached
        );
    }

    public static CompletableFuture<DiscordRestClient.ValidationReport> runDiagnosticsAsync() {
        return REST_CLIENT.validateBotTokenAndChannels(DiscordConfig.get());
    }

    public static boolean isLinked(UUID uuid) {
        return uuid != null && LINKS_BY_UUID.containsKey(uuid);
    }

    public static Optional<EssentialsDatabase.DiscordLinkRow> getLink(UUID uuid) {
        if (uuid == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(LINKS_BY_UUID.get(uuid));
    }

    public static String createLinkCode(UUID uuid, String playerName, long nowMs) {
        PENDING_LINKS.entrySet().removeIf(entry -> entry.getValue().isExpired(nowMs) || entry.getValue().uuid().equals(uuid));
        int expireSec = DiscordConfig.get().linkCodeExpireSeconds();
        String code = DiscordSanitizer.generateLinkCode();
        while (PENDING_LINKS.containsKey(code)) {
            code = DiscordSanitizer.generateLinkCode();
        }
        PENDING_LINKS.put(code, new PendingLink(uuid, playerName, nowMs + (expireSec * 1000L)));
        return code;
    }

    public static Optional<PendingLink> consumeLinkCode(String rawCode, long nowMs) {
        String code = DiscordSanitizer.normalizeLinkCode(rawCode);
        if (code.isEmpty()) {
            return Optional.empty();
        }
        PendingLink pending = PENDING_LINKS.remove(code);
        if (pending == null || pending.isExpired(nowMs)) {
            return Optional.empty();
        }
        return Optional.of(pending);
    }

    public static boolean unlink(UUID uuid) {
        if (uuid == null) {
            return false;
        }
        EssentialsDatabase.DiscordLinkRow removed = LINKS_BY_UUID.remove(uuid);
        if (removed == null) {
            return false;
        }
        UUID_BY_DISCORD_ID.remove(removed.discordId(), uuid);
        DatabaseManager.runAsyncDbTask(() -> EssentialsDatabase.deleteDiscordLinkSync(uuid));
        return true;
    }

    public static void relayChatMessage(ServerPlayer player, String message) {
        if (!active || !isBridgeEnabled() || player == null || message == null || message.isBlank()) {
            return;
        }
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        if (!cfg.relayChatMcToDiscord()) {
            return;
        }
        String sanitized = DiscordSanitizer.sanitizeMcToDiscord(message, cfg.sanitizeEveryoneHereMentions());
        if (sanitized.isBlank()) {
            return;
        }
        String username = player.getGameProfile().getName();
        String displayName = NicknameService.getFormattedDisplayName(player.getUUID(), username);
        String prefix = PermissionHelper.getPrefix(player);
        String suffix = PermissionHelper.getSuffix(player);
        String group = PermissionHelper.getPrimaryGroup(player).orElse("");
        if (DiscordWebhookHelper.isValidHttpsUrl(cfg.chatWebhookUrl())) {
            String avatar = DiscordAvatarResolver.resolvePrimaryUrl(
                    player.getUUID(),
                    username,
                    cfg.avatarOnlineUuidTemplate(),
                    cfg.avatarOfflineNameTemplate(),
                    cfg.avatarDefaultUrl()
            );
            String webhookName = DiscordTextFormatter.formatWebhookUsername(
                    resolveDiscordPlaceholders(player.getUUID(), cfg.mcToDiscordWebhookNameFormat()),
                    prefix, suffix, group, username, displayName);
            REST_CLIENT.sendWebhookMessage(cfg.chatWebhookUrl(), webhookName, avatar, sanitized, cfg.sanitizeEveryoneHereMentions());
            return;
        }
        if (!cfg.chatChannelId().isBlank()) {
            String formatted = DiscordTextFormatter.formatOutboundText(
                    resolveDiscordPlaceholders(player.getUUID(), cfg.mcToDiscordBotFormat()),
                    prefix, suffix, group, username, displayName, sanitized);
            REST_CLIENT.sendChannelMessage(cfg.chatChannelId(), formatted, cfg.sanitizeEveryoneHereMentions());
        }
    }

    public static void relayStaffChat(String senderName, String message) {
        relayStaffChat(null, senderName, message);
    }

    public static void relayStaffChat(ServerPlayer sender, String senderName, String message) {
        if (!active || !isBridgeEnabled() || message == null || message.isBlank()) {
            return;
        }
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        if (!cfg.relayStaffChat()) {
            return;
        }
        String realName = sender != null ? sender.getGameProfile().getName() : (senderName != null ? senderName : "Console");
        String displayName = sender != null ? NicknameService.getFormattedDisplayName(sender.getUUID(), realName) : realName;
        String prefix = sender != null ? PermissionHelper.getPrefix(sender) : "";
        String suffix = sender != null ? PermissionHelper.getSuffix(sender) : "";
        String group = sender != null ? PermissionHelper.getPrimaryGroup(sender).orElse("") : "";
        String safeMsg = DiscordSanitizer.sanitizeMcToDiscord(message, cfg.sanitizeEveryoneHereMentions());
        if (DiscordWebhookHelper.isValidHttpsUrl(cfg.staffWebhookUrl())) {
            String avatar = sender != null
                    ? DiscordAvatarResolver.resolvePrimaryUrl(
                    sender.getUUID(), realName, cfg.avatarOnlineUuidTemplate(), cfg.avatarOfflineNameTemplate(), cfg.avatarDefaultUrl())
                    : cfg.avatarDefaultUrl();
            String webhookName = DiscordTextFormatter.formatWebhookUsername(
                    resolveDiscordPlaceholders(sender != null ? sender.getUUID() : null, cfg.mcToDiscordWebhookNameFormat()),
                    prefix, suffix, group, realName, displayName);
            REST_CLIENT.sendWebhookMessage(cfg.staffWebhookUrl(), webhookName, avatar, safeMsg, cfg.sanitizeEveryoneHereMentions());
            return;
        }
        if (cfg.staffChatChannelId().isBlank()) {
            return;
        }
        String formatted = DiscordTextFormatter.formatOutboundText(
                resolveDiscordPlaceholders(sender != null ? sender.getUUID() : null, cfg.mcToDiscordStaffFormat()),
                prefix, suffix, group, realName, displayName, safeMsg);
        REST_CLIENT.sendChannelMessage(cfg.staffChatChannelId(), formatted, cfg.sanitizeEveryoneHereMentions());
    }

    public static void relaySayMessage(String formattedText) {
        if (!active || !isBridgeEnabled() || formattedText == null || formattedText.isBlank()) {
            return;
        }
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        if (cfg.chatChannelId().isBlank()) {
            return;
        }
        String sanitized = DiscordSanitizer.sanitizeMcToDiscord(formattedText, cfg.sanitizeEveryoneHereMentions());
        if (!sanitized.isBlank()) {
            REST_CLIENT.sendChannelMessage(cfg.chatChannelId(), sanitized, cfg.sanitizeEveryoneHereMentions());
        }
    }

    public static void relayHelpOp(String senderName, String message) {
        if (!active || !isBridgeEnabled() || message == null || message.isBlank()) {
            return;
        }
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        if (!cfg.relayHelpOp() || cfg.staffChatChannelId().isBlank()) {
            return;
        }
        String safeSender = DiscordSanitizer.sanitizeMcToDiscord(senderName != null ? senderName : "Console", true);
        String safeMsg = DiscordSanitizer.sanitizeMcToDiscord(message, cfg.sanitizeEveryoneHereMentions());
        REST_CLIENT.sendChannelEmbed(cfg.staffChatChannelId(), "HelpOp from " + safeSender, safeMsg, 0xFF5555);
    }

    public static boolean cancelPendingJoin(UUID uuid) {
        if (uuid == null) {
            return false;
        }
        ScheduledFuture<?> pending = PENDING_JOIN_EMBEDS.remove(uuid);
        if (pending != null) {
            return pending.cancel(false);
        }
        return false;
    }

    public static void seedPendingJoinForTest(UUID uuid, ScheduledFuture<?> future) {
        if (uuid != null && future != null) {
            PENDING_JOIN_EMBEDS.put(uuid, future);
        }
    }

    public static void relayJoin(ServerPlayer player, boolean firstJoin) {
        if (!active || !isBridgeEnabled() || player == null) {
            return;
        }
        UUID uuid = player.getUUID();
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        grantPendingRewardOnJoinAsync(player);
        if (cfg.linkingPesterEnabled()
                && !isLinked(uuid)
                && ("join".equals(cfg.linkingPesterMode()) || "both".equals(cfg.linkingPesterMode()))) {
            MessageUtil.send(player, ColorUtils.format(
                    cfg.linkingPesterMessage().replace("{player}", player.getGameProfile().getName())));
        }
        boolean vanished = VanishService.isVanished(uuid);
        if (vanished && !cfg.sendForVanishedPlayers()) {
            return;
        }
        if (cfg.relayJoinQuit() && !cfg.chatChannelId().isBlank()) {
            String name = player.getGameProfile().getName();
            String rawTitle = firstJoin ? (name + " joined for the first time!") : (name + " joined the server.");
            String title = resolveDiscordPlaceholders(uuid, rawTitle);
            int color = firstJoin
                    ? DiscordColorParser.parseRgb(cfg.firstJoinEmbedColor(), 0xFFAA00)
                    : DiscordColorParser.parseRgb(cfg.joinEmbedColor(), 0x55FF55);
            long delayMs = cfg.ignoreIfLeftWithinMs();
            if (delayMs > 0L) {
                cancelPendingJoin(uuid);
                ScheduledFuture<?> task = PRESENCE_SCHEDULER.schedule(() -> {
                    PENDING_JOIN_EMBEDS.remove(uuid);
                    if (!active || !isBridgeEnabled()) {
                        return;
                    }
                    if (!cfg.sendForVanishedPlayers() && VanishService.isVanished(uuid)) {
                        return;
                    }
                    MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
                    if (server == null || server.getPlayerList().getPlayer(uuid) == null) {
                        return;
                    }
                    REST_CLIENT.sendChannelEmbed(cfg.chatChannelId(), title, "", color);
                }, delayMs, TimeUnit.MILLISECONDS);
                PENDING_JOIN_EMBEDS.put(uuid, task);
            } else {
                REST_CLIENT.sendChannelEmbed(cfg.chatChannelId(), title, "", color);
            }
        }
        scheduleOnlineRoleAdd(uuid, vanished);
        syncRolesForPlayer(player);
        syncNicknameForPlayer(player);
    }

    public static void relayQuit(ServerPlayer player) {
        if (!active || !isBridgeEnabled() || player == null) {
            return;
        }
        UUID uuid = player.getUUID();
        boolean suppressedPendingJoin = cancelPendingJoin(uuid);
        cancelOnlineRoleTask(uuid);
        removeOnlineRole(uuid);
        if (suppressedPendingJoin) {
            return;
        }
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        if (VanishService.isVanished(uuid) && !cfg.sendForVanishedPlayers()) {
            return;
        }
        if (cfg.relayJoinQuit() && !cfg.chatChannelId().isBlank()) {
            int color = DiscordColorParser.parseRgb(cfg.leaveEmbedColor(), 0xFF5555);
            String title = resolveDiscordPlaceholders(uuid, player.getGameProfile().getName() + " left the server.");
            REST_CLIENT.sendChannelEmbed(cfg.chatChannelId(), title, "", color);
        }
    }

    public static void relayVanishToggle(ServerPlayer player, boolean vanished) {
        if (!active || !isBridgeEnabled() || player == null) {
            return;
        }
        UUID uuid = player.getUUID();
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        if (vanished) {
            cancelPendingJoin(uuid);
            cancelOnlineRoleTask(uuid);
            if (!cfg.onlineRoleGiveToVanished()) {
                removeOnlineRole(uuid);
            }
            if (cfg.sendFakeJoinLeaveOnVanish() && cfg.relayJoinQuit() && !cfg.chatChannelId().isBlank()) {
                int color = DiscordColorParser.parseRgb(cfg.leaveEmbedColor(), 0xFF5555);
                REST_CLIENT.sendChannelEmbed(cfg.chatChannelId(), player.getGameProfile().getName() + " left the server.", "", color);
            }
        } else {
            scheduleOnlineRoleAdd(uuid, false);
            if (cfg.sendFakeJoinLeaveOnVanish() && cfg.relayJoinQuit() && !cfg.chatChannelId().isBlank()) {
                int color = DiscordColorParser.parseRgb(cfg.joinEmbedColor(), 0x55FF55);
                REST_CLIENT.sendChannelEmbed(cfg.chatChannelId(), player.getGameProfile().getName() + " joined the server.", "", color);
            }
        }
    }

    public static void relayDeath(ServerPlayer player, String deathMessage) {
        if (!active || !isBridgeEnabled() || player == null) {
            return;
        }
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        if (VanishService.isVanished(player.getUUID()) && !cfg.sendForVanishedPlayers()) {
            return;
        }
        if (!cfg.relayDeaths() || cfg.chatChannelId().isBlank()) {
            return;
        }
        String text = (deathMessage == null || deathMessage.isBlank())
                ? player.getGameProfile().getName() + " died."
                : deathMessage;
        REST_CLIENT.sendChannelEmbed(cfg.chatChannelId(), DiscordSanitizer.sanitizeMcToDiscord(text, true), "", 0xAA0000);
    }

    public static void relayAdvancement(ServerPlayer player, String advancementTitle) {
        if (!active || !isBridgeEnabled() || player == null || advancementTitle == null || advancementTitle.isBlank()) {
            return;
        }
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        if (VanishService.isVanished(player.getUUID()) && !cfg.sendForVanishedPlayers()) {
            return;
        }
        if (!cfg.relayAdvancements() || cfg.chatChannelId().isBlank()) {
            return;
        }
        String title = player.getGameProfile().getName() + " made the advancement [" + advancementTitle + "]";
        REST_CLIENT.sendChannelEmbed(cfg.chatChannelId(), DiscordSanitizer.sanitizeMcToDiscord(title, true), "", 0x55FFFF);
    }

    public static boolean relayModeration(String action, String target, String actor, String reason, String duration, int colorRgb) {
        return relayModeration(action, target, actor, reason, duration, colorRgb, false);
    }

    public static boolean relayModeration(
            String action,
            String target,
            String actor,
            String reason,
            String duration,
            int colorRgb,
            boolean extraSilent
    ) {
        if (extraSilent) {
            return true;
        }
        if (!active || !isBridgeEnabled()) {
            return false;
        }
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        if (DiscordWebhookHelper.isValidHttpsUrl(cfg.moderationWebhookUrl())) {
            return false;
        }
        if (cfg.moderationChannelId().isBlank()) {
            return false;
        }
        String desc = "Target: " + (target != null ? target : "unknown")
                + "\nActor: " + (actor != null ? actor : "Console")
                + "\nDuration: " + (duration != null ? duration : "Permanent/Instant")
                + "\nReason: " + (reason != null ? reason : "");
        REST_CLIENT.sendChannelEmbed(cfg.moderationChannelId(), action, desc, colorRgb);
        return true;
    }

    public static int clampTopicIntervalSeconds(int seconds) {
        return Math.max(600, Math.min(86400, seconds));
    }

    public static boolean shouldUpdateTopic(String newTopic, String previousTopic) {
        return newTopic != null && !newTopic.isBlank() && !newTopic.equals(previousTopic);
    }

    public static String formatDiscordNickname(String template, String playerName, String displayName, String group) {
        return DiscordTextFormatter.formatDiscordNickname(template, "", "", group, playerName, displayName);
    }

    public static String formatDiscordNickname(
            String template,
            String prefix,
            String suffix,
            String group,
            String playerName,
            String displayName
    ) {
        return DiscordTextFormatter.formatDiscordNickname(template, prefix, suffix, group, playerName, displayName);
    }

    public static String extractDiscordCommand(String content, String prefix) {
        if (content == null || content.isBlank() || prefix == null || prefix.isBlank()) {
            return "";
        }
        String trimmed = content.trim();
        if (!trimmed.startsWith(prefix)) {
            return "";
        }
        String rest = trimmed.substring(prefix.length()).trim();
        return rest;
    }

    public static String parseConsoleCommand(String content, String prefix) {
        if (content == null || content.isBlank() || prefix == null || prefix.isBlank()) {
            return "";
        }
        String trimmed = content.trim();
        String normPrefix = prefix.trim();
        if (!trimmed.startsWith(normPrefix)) {
            return "";
        }
        if (trimmed.length() == normPrefix.length()) {
            return "";
        }
        char boundary = trimmed.charAt(normPrefix.length());
        if (!Character.isWhitespace(boundary)) {
            return "";
        }
        String command = trimmed.substring(normPrefix.length()).trim();
        while (command.startsWith("/")) {
            command = command.substring(1).trim();
        }
        return command;
    }

    public static String extractRootCommandLabel(String mcCommand) {
        return DiscordConsolePermissionPolicy.extractRootCommand(mcCommand);
    }

    public static boolean isConsoleCommandChannelAllowed(String channelId, DiscordConfig.DiscordSnapshot cfg) {
        if (cfg == null || channelId == null || channelId.isBlank()) {
            return false;
        }
        String id = channelId.trim();
        List<String> explicit = cfg.consoleCommandsAllowedChannelIds();
        if (explicit != null && !explicit.isEmpty()) {
            return explicit.contains(id);
        }
        boolean isStaff = !cfg.staffChatChannelId().isBlank() && cfg.staffChatChannelId().equals(id);
        boolean isConsole = !cfg.consoleChannelId().isBlank() && cfg.consoleChannelId().equals(id);
        return isStaff || isConsole;
    }

    public static boolean isConsoleCommandBlocked(String mcCommand, List<String> blockedCommands) {
        if (blockedCommands == null || blockedCommands.isEmpty()) {
            return false;
        }
        String normalized = DiscordConsolePermissionPolicy.normalizeCommand(mcCommand);
        for (String blocked : blockedCommands) {
            if (DiscordConsolePermissionPolicy.matchesRule(normalized, blocked)) {
                return true;
            }
        }
        return false;
    }

    public static boolean shouldHandleBuiltInChatCommand(String channelId, DiscordConfig.DiscordSnapshot cfg) {
        if (cfg == null || !cfg.discordChatCommandsEnabled() || channelId == null || channelId.isBlank()) {
            return false;
        }
        String id = channelId.trim();
        if (!cfg.chatChannelId().isBlank() && cfg.chatChannelId().equals(id)) {
            return true;
        }
        return cfg.allowChatCommandsInStaffChannel()
                && !cfg.staffChatChannelId().isBlank()
                && cfg.staffChatChannelId().equals(id);
    }

    public static String formatConsoleReply(List<String> lines, int maxLength, DiscordConfig.DiscordSnapshot cfg) {
        if (cfg == null) {
            return CapturingCommandSource.formatOutput(lines, maxLength);
        }
        return CapturingCommandSource.formatOutput(
                lines,
                maxLength,
                cfg.botToken(),
                cfg.chatWebhookUrl(),
                cfg.moderationWebhookUrl()
        );
    }

    public static boolean hasRequiredRole(List<String> memberRoles, List<String> requiredRoleIds) {
        if (requiredRoleIds == null || requiredRoleIds.isEmpty()) {
            return true;
        }
        if (memberRoles == null || memberRoles.isEmpty()) {
            return false;
        }
        for (String req : requiredRoleIds) {
            if (memberRoles.contains(req)) {
                return true;
            }
        }
        return false;
    }

    public static BigDecimal parseRewardAmount(String rawAmount) {
        if (rawAmount == null || rawAmount.isBlank()) {
            return BigDecimal.ZERO;
        }
        try {
            BigDecimal val = new BigDecimal(rawAmount.trim());
            return val.compareTo(BigDecimal.ZERO) > 0 ? val : BigDecimal.ZERO;
        } catch (NumberFormatException ex) {
            return BigDecimal.ZERO;
        }
    }

    public static Optional<String> checkLinkToJoin(ServerPlayer player) {
        if (!isBridgeEnabled() || player == null) {
            return Optional.empty();
        }
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        if (!cfg.requireLinkToJoin()) {
            return Optional.empty();
        }
        if (EssentialsPermissions.hasBypass(player, EssentialsPermissions.DISCORD_LINK_BYPASS)) {
            return Optional.empty();
        }
        if (isLinked(player.getUUID())) {
            return Optional.empty();
        }
        String code = createLinkCode(player.getUUID(), player.getGameProfile().getName(), System.currentTimeMillis());
        String msg = cfg.linkToJoinKickMessage()
                .replace("{code}", code)
                .replace("{player}", player.getGameProfile().getName())
                .replace("{seconds}", String.valueOf(cfg.linkCodeExpireSeconds()));
        return Optional.of(msg);
    }

    public static void verifyRequiredDiscordRolesAsync(ServerPlayer player) {
        if (!active || !isBridgeEnabled() || player == null) {
            return;
        }
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        if (!cfg.requireLinkToJoin() || cfg.requiredDiscordRoleIds().isEmpty() || cfg.guildId().isBlank()) {
            return;
        }
        if (EssentialsPermissions.hasBypass(player, EssentialsPermissions.DISCORD_LINK_BYPASS)) {
            return;
        }
        EssentialsDatabase.DiscordLinkRow link = LINKS_BY_UUID.get(player.getUUID());
        if (link == null) {
            return;
        }
        Scheduler.async(() -> {
            List<String> roles = REST_CLIENT.getGuildMemberRoles(cfg.guildId(), link.discordId());
            if (roles == null) {
                LOGGER.warn("[RareCandyEssentials] Skipping required Discord role gate for {} due to REST lookup failure.",
                        player.getGameProfile().getName());
                return;
            }
            if (!hasRequiredRole(roles, cfg.requiredDiscordRoleIds())) {
                Scheduler.sync(() -> {
                    if (!player.hasDisconnected()) {
                        player.connection.disconnect(ColorUtils.format("&cYou are missing the required Discord role to play on this server."));
                    }
                });
            }
        });
    }

    public static void syncNicknameForPlayer(ServerPlayer player) {
        if (!active || !isBridgeEnabled() || player == null) {
            return;
        }
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        if (!cfg.syncDiscordNicknames() || cfg.guildId().isBlank()) {
            return;
        }
        EssentialsDatabase.DiscordLinkRow link = LINKS_BY_UUID.get(player.getUUID());
        if (link == null) {
            return;
        }
        String name = player.getGameProfile().getName();
        String display = NicknameService.getFormattedDisplayName(player.getUUID(), name);
        String prefix = PermissionHelper.getPrefix(player);
        String suffix = PermissionHelper.getSuffix(player);
        String group = PermissionHelper.getPrimaryGroup(player).orElse("default");
        String nick = formatDiscordNickname(cfg.discordNicknameFormat(), prefix, suffix, group, name, display);
        REST_CLIENT.updateGuildMemberNickname(cfg.guildId(), link.discordId(), nick);
    }

    public static int resyncPlayer(ServerPlayer player) {
        if (!active || !isBridgeEnabled() || player == null || !isLinked(player.getUUID())) {
            return 0;
        }
        syncRolesForPlayer(player);
        syncNicknameForPlayer(player);
        return 1;
    }

    public static int resyncAllOnline(MinecraftServer server) {
        if (!active || !isBridgeEnabled() || server == null) {
            return 0;
        }
        int count = 0;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            count += resyncPlayer(player);
        }
        return count;
    }

    public static boolean sendBroadcast(String target, String message) {
        if (!active || !isBridgeEnabled() || message == null || message.isBlank()) {
            return false;
        }
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        String channelId;
        if ("chat".equalsIgnoreCase(target)) {
            channelId = cfg.chatChannelId();
        } else if ("staff".equalsIgnoreCase(target)) {
            channelId = cfg.staffChatChannelId();
        } else {
            channelId = target != null ? target.trim() : "";
        }
        if (channelId.isBlank()) {
            return false;
        }
        REST_CLIENT.sendChannelMessage(channelId, message, cfg.sanitizeEveryoneHereMentions());
        return true;
    }

    public static void syncBanToDiscord(UUID uuid, String reason) {
        if (!active || !isBridgeEnabled() || uuid == null) {
            return;
        }
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        if (!cfg.isBanSyncMcToDiscord() || cfg.guildId().isBlank()) {
            return;
        }
        EssentialsDatabase.DiscordLinkRow link = LINKS_BY_UUID.get(uuid);
        if (link == null) {
            return;
        }
        REST_CLIENT.banGuildMember(cfg.guildId(), link.discordId(), reason);
    }

    public static void syncUnbanToDiscord(UUID uuid) {
        if (!active || !isBridgeEnabled() || uuid == null) {
            return;
        }
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        if (!cfg.isBanSyncMcToDiscord() || cfg.guildId().isBlank()) {
            return;
        }
        EssentialsDatabase.DiscordLinkRow link = LINKS_BY_UUID.get(uuid);
        if (link == null) {
            return;
        }
        REST_CLIENT.unbanGuildMember(cfg.guildId(), link.discordId());
    }

    public static void syncMuteToDiscord(UUID uuid, long expiresAtMs, String reason) {
        if (!active || !isBridgeEnabled() || uuid == null) {
            return;
        }
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        if (!cfg.muteSyncEnabled() || cfg.guildId().isBlank()) {
            return;
        }
        EssentialsDatabase.DiscordLinkRow link = LINKS_BY_UUID.get(uuid);
        if (link == null) {
            return;
        }
        DiscordMuteSyncPolicy.MutePlan plan = DiscordMuteSyncPolicy.planMute(
                true, expiresAtMs, System.currentTimeMillis(), cfg.mutedRoleId());
        switch (plan.action()) {
            case TIMEOUT -> REST_CLIENT.timeoutGuildMember(cfg.guildId(), link.discordId(), plan.timeoutUntilIso());
            case ADD_MUTED_ROLE -> REST_CLIENT.addGuildMemberRole(cfg.guildId(), link.discordId(), plan.mutedRoleId());
            case SKIP_LONG_MUTE_NO_ROLE -> LOGGER.warn(
                    "[RareCandyEssentials] Skipping Discord mute sync for {} (duration exceeds 28-day timeout limit and muted_role_id is blank).",
                    uuid);
            case NONE -> {
            }
        }
    }

    public static void syncUnmuteToDiscord(UUID uuid) {
        if (!active || !isBridgeEnabled() || uuid == null) {
            return;
        }
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        if (!cfg.muteSyncEnabled() || !cfg.muteSyncUnmute() || cfg.guildId().isBlank()) {
            return;
        }
        EssentialsDatabase.DiscordLinkRow link = LINKS_BY_UUID.get(uuid);
        if (link == null) {
            return;
        }
        REST_CLIENT.timeoutGuildMember(cfg.guildId(), link.discordId(), null);
        if (!cfg.mutedRoleId().isBlank()) {
            REST_CLIENT.removeGuildMemberRole(cfg.guildId(), link.discordId(), cfg.mutedRoleId());
        }
    }

    private static void scheduleOnlineRoleAdd(UUID uuid, boolean vanished) {
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        if (cfg.onlineRoleId().isBlank() || cfg.guildId().isBlank() || uuid == null) {
            return;
        }
        if (vanished && !cfg.onlineRoleGiveToVanished()) {
            return;
        }
        EssentialsDatabase.DiscordLinkRow link = LINKS_BY_UUID.get(uuid);
        if (link == null) {
            return;
        }
        cancelOnlineRoleTask(uuid);
        long delayMs = cfg.onlineRoleDelayMs();
        ScheduledFuture<?> task = PRESENCE_SCHEDULER.schedule(() -> {
            ONLINE_ROLE_TASKS.remove(uuid);
            if (!active || !isBridgeEnabled()) {
                return;
            }
            if (!cfg.onlineRoleGiveToVanished() && VanishService.isVanished(uuid)) {
                return;
            }
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (server == null || server.getPlayerList().getPlayer(uuid) == null) {
                return;
            }
            REST_CLIENT.addGuildMemberRole(cfg.guildId(), link.discordId(), cfg.onlineRoleId());
        }, delayMs, TimeUnit.MILLISECONDS);
        ONLINE_ROLE_TASKS.put(uuid, task);
    }

    private static void cancelOnlineRoleTask(UUID uuid) {
        if (uuid == null) {
            return;
        }
        ScheduledFuture<?> task = ONLINE_ROLE_TASKS.remove(uuid);
        if (task != null) {
            task.cancel(false);
        }
    }

    private static void removeOnlineRole(UUID uuid) {
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        if (cfg.onlineRoleId().isBlank() || cfg.guildId().isBlank() || uuid == null) {
            return;
        }
        EssentialsDatabase.DiscordLinkRow link = LINKS_BY_UUID.get(uuid);
        if (link == null) {
            return;
        }
        REST_CLIENT.removeGuildMemberRole(cfg.guildId(), link.discordId(), cfg.onlineRoleId());
    }

    private static void pesterUnlinkedOnlinePlayers() {
        if (!active || !isBridgeEnabled()) {
            return;
        }
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        if (!cfg.linkingPesterEnabled()) {
            return;
        }
        Scheduler.sync(() -> {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (server == null) {
                return;
            }
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (!isLinked(player.getUUID())) {
                    MessageUtil.send(player, ColorUtils.format(
                            cfg.linkingPesterMessage().replace("{player}", player.getGameProfile().getName())));
                }
            }
        });
    }

    private static boolean tryGrantLinkReward(UUID uuid, String discordId, String playerName) {
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        if (!cfg.linkRewardsEnabled()) {
            return false;
        }
        DiscordRewardPolicy.GrantType grantType = DiscordRewardPolicy.GrantType.parse(cfg.linkRewardGrantType());
        boolean uuidClaimed = EssentialsDatabase.hasClaimedDiscordRewardByUuidSync(uuid);
        boolean discordClaimed = EssentialsDatabase.hasClaimedDiscordRewardByDiscordIdSync(discordId);
        if (DiscordRewardPolicy.isAlreadyClaimed(grantType, uuidClaimed, discordClaimed)) {
            return false;
        }
        if (grantType != DiscordRewardPolicy.GrantType.ALWAYS) {
            boolean recorded = EssentialsDatabase.recordDiscordLinkRewardSync(uuid, discordId, System.currentTimeMillis());
            if (!recorded && grantType == DiscordRewardPolicy.GrantType.ONCE_PER_BOTH) {
                return false;
            }
        }
        MinecraftServer serverNow = ServerLifecycleHooks.getCurrentServer();
        boolean onlineNow = serverNow != null && serverNow.getPlayerList().getPlayer(uuid) != null;
        if (DiscordRewardPolicy.shouldQueueUntilOnline(cfg.linkRewardNeedsOnline(), onlineNow)) {
            EssentialsDatabase.enqueueDiscordPendingRewardSync(new EssentialsDatabase.DiscordPendingRewardRow(
                    uuid,
                    discordId,
                    cfg.linkRewardCurrency(),
                    cfg.linkRewardAmount(),
                    cfg.linkRewardKit(),
                    System.currentTimeMillis()
            ));
            LOGGER.info("[RareCandyEssentials] Queued Discord link reward for offline player {} ({}).", playerName, uuid);
            return true;
        }
        deliverRewardNow(uuid, cfg.linkRewardCurrency(), cfg.linkRewardAmount(), cfg.linkRewardKit(), playerName);
        return true;
    }

    private static void grantPendingRewardOnJoinAsync(ServerPlayer player) {
        if (player == null || !DatabaseManager.isAvailable()) {
            return;
        }
        UUID uuid = player.getUUID();
        String name = player.getGameProfile().getName();
        DatabaseManager.runAsyncDbTask(() -> {
            Optional<EssentialsDatabase.DiscordPendingRewardRow> rowOpt = EssentialsDatabase.popDiscordPendingRewardSync(uuid);
            rowOpt.ifPresent(row -> deliverRewardNow(uuid, row.currency(), row.amount(), row.kitName(), name));
        });
    }

    private static void deliverRewardNow(UUID uuid, String currency, String rawAmount, String kitName, String playerName) {
        BigDecimal amount = parseRewardAmount(rawAmount);
        if (amount.compareTo(BigDecimal.ZERO) > 0) {
            EconomyHelper.deposit(uuid, currency, amount);
        }
        Scheduler.sync(() -> {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (server == null) {
                return;
            }
            ServerPlayer online = server.getPlayerList().getPlayer(uuid);
            if (online != null) {
                if (kitName != null && !kitName.isBlank()) {
                    KitService.getKit(kitName).ifPresent(kit -> KitService.deliverKit(online, kit, false));
                }
                MessageUtil.send(online, LocaleConfig.withPrefix(LocaleConfig.get(),
                        "&aYou received your Discord link reward!"));
            }
        });
        LOGGER.info("[RareCandyEssentials] Granted Discord link reward to {} ({}).", playerName, uuid);
    }

    public static int getCachedTotalJoinedUsers() {
        return cachedTotalJoinedUsers;
    }

    public static void seedCachedTotalJoinedUsersForTest(int count) {
        cachedTotalJoinedUsers = Math.max(0, count);
    }

    public static String resolveDiscordPlaceholders(UUID playerUuid, String text) {
        if (text == null || text.isEmpty() || text.indexOf('%') < 0) {
            return text != null ? text : "";
        }
        return RareCandyPlaceholders.parse(playerUuid, text);
    }

    public static String formatTopicTemplate(
            String template,
            int visibleOnline,
            int maxPlayers,
            String tpsText,
            String uptime,
            long totalJoinedServer
    ) {
        if (template == null || template.isBlank()) {
            return "";
        }
        String replaced = template
                .replace("{online}", String.valueOf(Math.max(0, visibleOnline)))
                .replace("{max}", String.valueOf(Math.max(0, maxPlayers)))
                .replace("{tps}", tpsText != null ? tpsText : "0.0")
                .replace("{uptime}", uptime != null ? uptime : "0s")
                .replace("{total_joined_server}", String.valueOf(Math.max(0L, totalJoinedServer)));
        return resolveDiscordPlaceholders(null, replaced);
    }

    public static String formatPresenceTemplate(
            String template,
            int visibleOnline,
            int maxPlayers,
            long totalJoinedServer
    ) {
        if (template == null || template.isBlank()) {
            return "";
        }
        String replaced = template
                .replace("{online}", String.valueOf(Math.max(0, visibleOnline)))
                .replace("{max}", String.valueOf(Math.max(0, maxPlayers)))
                .replace("{total_joined_server}", String.valueOf(Math.max(0L, totalJoinedServer)));
        return resolveDiscordPlaceholders(null, replaced);
    }

    public static boolean shouldSendOfflineTopic(DiscordConfig.DiscordSnapshot cfg) {
        return cfg != null
                && cfg.enabled()
                && cfg.channelTopicUpdaterEnabled()
                && !cfg.chatChannelId().isBlank()
                && !cfg.offlineTopicTemplate().isBlank();
    }

    public static void refreshTotalJoinedUsersAsync() {
        if (!DatabaseManager.isAvailable()) {
            return;
        }
        DatabaseManager.supplyAsyncDbTask(EssentialsDatabase::countUniqueUsers, cachedTotalJoinedUsers)
                .thenAccept(count -> {
                    if (count != null && count >= 0) {
                        cachedTotalJoinedUsers = count;
                        lastUserCountRefreshMs = System.currentTimeMillis();
                    }
                });
    }

    private static void sendOfflineTopicBounded(DiscordConfig.DiscordSnapshot cfg) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        int maxPlayers = server != null ? server.getMaxPlayers() : 0;
        String topic = formatTopicTemplate(
                cfg.offlineTopicTemplate(),
                0,
                maxPlayers,
                "0.0",
                "0s",
                cachedTotalJoinedUsers
        );
        if (topic.isBlank()) {
            return;
        }
        try {
            CompletableFuture<Boolean> patchFuture = CompletableFuture.supplyAsync(
                    () -> REST_CLIENT.updateChannelTopicSync(cfg.chatChannelId(), topic, 3000L),
                    PRESENCE_SCHEDULER
            );
            patchFuture.get(3L, TimeUnit.SECONDS);
        } catch (Exception ex) {
            LOGGER.warn("[RareCandyEssentials] Offline Discord topic update did not complete within 3s: {}",
                    ex.getMessage());
        }
    }

    private static void updateTopicNow() {
        if (!active || !isBridgeEnabled()) {
            return;
        }
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        if (!cfg.channelTopicUpdaterEnabled() || cfg.chatChannelId().isBlank()) {
            return;
        }
        if ((System.currentTimeMillis() - lastUserCountRefreshMs) >= 30_000L) {
            refreshTotalJoinedUsersAsync();
        }
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return;
        }
        int visible = 0;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!VanishService.isVanished(p.getUUID())) {
                visible++;
            }
        }
        double tps = DiagnosticsAndWorldService.computeTps(server.getAverageTickTimeNanos());
        String uptime = TimeUtil.formatCompact(DiagnosticsAndWorldService.getUptimeMillis());
        String topic = formatTopicTemplate(
                cfg.channelTopicTemplate(),
                visible,
                server.getMaxPlayers(),
                String.format("%.1f", tps),
                uptime,
                cachedTotalJoinedUsers
        );
        if (!shouldUpdateTopic(topic, lastTopicText)) {
            return;
        }
        if (REST_CLIENT.updateChannelTopic(cfg.chatChannelId(), topic)) {
            lastTopicText = topic;
        }
    }

    private static void updateConfiguredTextChannel(DiscordConfig.TextChannelUpdater entry) {
        if (!active || !isBridgeEnabled() || entry == null || entry.channelId().isBlank()) {
            return;
        }
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return;
        }
        if ((System.currentTimeMillis() - lastUserCountRefreshMs) >= 30_000L) {
            refreshTotalJoinedUsersAsync();
        }
        int visible = countVisibleOnline(server);
        double tps = DiagnosticsAndWorldService.computeTps(server.getAverageTickTimeNanos());
        String uptime = TimeUtil.formatCompact(DiagnosticsAndWorldService.getUptimeMillis());
        String topic = formatTopicTemplate(
                entry.topicFormat(), visible, server.getMaxPlayers(), String.format("%.1f", tps), uptime, cachedTotalJoinedUsers);
        String key = "text:" + entry.channelId();
        if (!shouldUpdateTopic(topic, LAST_CHANNEL_TEXT.getOrDefault(key, ""))) {
            return;
        }
        if (REST_CLIENT.updateChannelTopic(entry.channelId(), topic)) {
            LAST_CHANNEL_TEXT.put(key, topic);
        }
    }

    private static void updateConfiguredVoiceChannel(DiscordConfig.VoiceChannelUpdater entry) {
        if (!active || !isBridgeEnabled() || entry == null || entry.channelId().isBlank()) {
            return;
        }
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return;
        }
        if ((System.currentTimeMillis() - lastUserCountRefreshMs) >= 30_000L) {
            refreshTotalJoinedUsersAsync();
        }
        int visible = countVisibleOnline(server);
        double tps = DiagnosticsAndWorldService.computeTps(server.getAverageTickTimeNanos());
        String uptime = TimeUtil.formatCompact(DiagnosticsAndWorldService.getUptimeMillis());
        String name = formatTopicTemplate(
                entry.nameFormat(), visible, server.getMaxPlayers(), String.format("%.1f", tps), uptime, cachedTotalJoinedUsers);
        String key = "voice:" + entry.channelId();
        if (!shouldUpdateTopic(name, LAST_CHANNEL_TEXT.getOrDefault(key, ""))) {
            return;
        }
        if (REST_CLIENT.editChannelName(entry.channelId(), name)) {
            LAST_CHANNEL_TEXT.put(key, name);
        }
    }

    private static void sendShutdownChannelUpdatersBounded(DiscordConfig.DiscordSnapshot cfg) {
        if (cfg == null) {
            return;
        }
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        int maxPlayers = server != null ? server.getMaxPlayers() : 0;
        for (DiscordConfig.TextChannelUpdater entry : cfg.textChannelUpdaters()) {
            if (!entry.shutdownTopicFormat().isBlank()) {
                String text = formatTopicTemplate(entry.shutdownTopicFormat(), 0, maxPlayers, "0.0", "0s", cachedTotalJoinedUsers);
                if (!text.isBlank()) {
                    try {
                        CompletableFuture.supplyAsync(
                                () -> REST_CLIENT.updateChannelTopicSync(entry.channelId(), text, 3000L),
                                PRESENCE_SCHEDULER
                        ).get(3L, TimeUnit.SECONDS);
                    } catch (Exception ex) {
                        LOGGER.warn("[RareCandyEssentials] Shutdown text channel update failed ({}): {}", entry.channelId(), ex.getMessage());
                    }
                }
            }
        }
        for (DiscordConfig.VoiceChannelUpdater entry : cfg.voiceChannelUpdaters()) {
            if (!entry.shutdownNameFormat().isBlank()) {
                String text = formatTopicTemplate(entry.shutdownNameFormat(), 0, maxPlayers, "0.0", "0s", cachedTotalJoinedUsers);
                if (!text.isBlank()) {
                    try {
                        CompletableFuture.supplyAsync(
                                () -> REST_CLIENT.editChannelNameSync(entry.channelId(), text, 3000L),
                                PRESENCE_SCHEDULER
                        ).get(3L, TimeUnit.SECONDS);
                    } catch (Exception ex) {
                        LOGGER.warn("[RareCandyEssentials] Shutdown voice channel rename failed ({}): {}", entry.channelId(), ex.getMessage());
                    }
                }
            }
        }
    }

    private static int countVisibleOnline(MinecraftServer server) {
        int visible = 0;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!VanishService.isVanished(p.getUUID())) {
                visible++;
            }
        }
        return visible;
    }

    public static Component buildDiscordToMcComponent(
            String format,
            String user,
            String message,
            String replyToAuthor,
            List<DiscordGatewayClient.AttachmentInfo> attachments,
            boolean showReplyTag,
            boolean showAttachments
    ) {
        String safeUser = ColorUtils.stripColors(user != null ? user : "DiscordUser");
        String safeText = ColorUtils.stripColors(message != null ? message : "");
        String rendered = format
                .replace("{user}", safeUser)
                .replace("{message}", safeText);
        MutableComponent root = Component.empty().append(ColorUtils.format(rendered));
        if (showReplyTag && replyToAuthor != null && !replyToAuthor.isBlank()) {
            String safeRef = ColorUtils.stripColors(replyToAuthor);
            root.append(ColorUtils.format(" &7(replying to @" + safeRef + ")"));
        }
        if (showAttachments && attachments != null && !attachments.isEmpty()) {
            for (DiscordGatewayClient.AttachmentInfo att : attachments) {
                if (att == null || att.url() == null || !att.url().startsWith("https://")) {
                    continue;
                }
                String safeName = ColorUtils.stripColors(att.fileName() != null ? att.fileName() : "file");
                String hoverText = safeName + (att.sizeBytes() > 0 ? " (" + att.sizeBytes() + " bytes)" : "")
                        + "\nClick to open URL";
                MutableComponent badge = Component.literal(" [" + safeName + "]")
                        .withStyle(style -> style
                                .withColor(0x55FFFF)
                                .withUnderlined(true)
                                .withClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, att.url()))
                                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(hoverText))));
                root.append(badge);
            }
        }
        return root;
    }

    private static boolean matchesAnyRegex(String content, List<String> regexFilters) {
        if (content == null || regexFilters == null || regexFilters.isEmpty()) {
            return false;
        }
        for (String expr : regexFilters) {
            if (expr == null || expr.isBlank()) {
                continue;
            }
            try {
                if (Pattern.compile(expr).matcher(content).find()) {
                    return true;
                }
            } catch (PatternSyntaxException ex) {
                if (WARNED_BAD_REGEX.add(expr)) {
                    LOGGER.warn("[RareCandyEssentials] Ignoring invalid Discord content_filters regex '{}': {}",
                            expr, ex.getMessage());
                }
            }
        }
        return false;
    }

    public static void syncRolesForPlayer(ServerPlayer player) {
        if (!active || !isBridgeEnabled() || player == null) {
            return;
        }
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        if (cfg.guildId().isBlank() || cfg.luckPermsGroupToDiscordRoleMap().isEmpty()) {
            return;
        }
        EssentialsDatabase.DiscordLinkRow link = LINKS_BY_UUID.get(player.getUUID());
        if (link == null) {
            return;
        }
        String primaryGroup = PermissionHelper.getPrimaryGroup(player).orElse("default").toLowerCase(Locale.ROOT);
        for (Map.Entry<String, String> entry : cfg.luckPermsGroupToDiscordRoleMap().entrySet()) {
            String roleId = entry.getValue();
            if (entry.getKey().equals(primaryGroup)) {
                REST_CLIENT.addGuildMemberRole(cfg.guildId(), link.discordId(), roleId);
            } else {
                REST_CLIENT.removeGuildMemberRole(cfg.guildId(), link.discordId(), roleId);
            }
        }
    }

    private static void updatePresenceNow() {
        if (!active || !isBridgeEnabled()) {
            return;
        }
        DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
        if (!cfg.botPresenceEnabled()) {
            return;
        }
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return;
        }
        int visible = 0;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (!VanishService.isVanished(p.getUUID())) {
                visible++;
            }
        }
        String text = formatPresenceTemplate(
                cfg.botPresenceTemplate(),
                visible,
                server.getMaxPlayers(),
                cachedTotalJoinedUsers
        );
        if (text.isBlank()) {
            return;
        }
        GATEWAY_CLIENT.updatePresence(text);
    }

    public static void clearAll() {
        PENDING_LINKS.clear();
        LINKS_BY_UUID.clear();
        UUID_BY_DISCORD_ID.clear();
    }

    private static final class GatewayHandlerImpl implements DiscordGatewayClient.MessageHandler {

        @Override
        public void onReady(String botUserId, String botTag) {
            LOGGER.info("[RareCandyEssentials] Discord Gateway READY as {}.", botTag);
            refreshTotalJoinedUsersAsync();
            updatePresenceNow();
            DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
            if (cfg.channelTopicUpdaterEnabled() && !cfg.chatChannelId().isBlank() && cfg.textChannelUpdaters().isEmpty()) {
                if (initialTopicTask != null) {
                    initialTopicTask.cancel(false);
                }
                initialTopicTask = PRESENCE_SCHEDULER.schedule(DiscordBridgeService::updateTopicNow, 15L, TimeUnit.SECONDS);
            }
        }

        @Override
        public void onMessageCreate(DiscordGatewayClient.InboundMessage msg) {
            if (msg == null || !active || !isBridgeEnabled()) {
                return;
            }
            DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
            String content = msg.content() != null ? msg.content().trim() : "";
            boolean hasAttachments = msg.attachments() != null && !msg.attachments().isEmpty();
            if (content.isEmpty() && !hasAttachments) {
                return;
            }

            if (!cfg.linkChannelId().isBlank() && cfg.linkChannelId().equals(msg.channelId())) {
                handleLinkAttempt(cfg, msg, content);
                return;
            }

            if (cfg.consoleCommandsEnabled() && isConsoleCommandChannelAllowed(msg.channelId(), cfg)) {
                String mcCommand = parseConsoleCommand(content, cfg.consoleCommandsPrefix());
                if (!mcCommand.isEmpty()) {
                    handlePrefixedConsoleCommand(cfg, msg, mcCommand);
                    return;
                }
            }

            if (shouldHandleBuiltInChatCommand(msg.channelId(), cfg)
                    && handleDiscordChatCommand(cfg, msg.channelId(), msg.messageId(), content)) {
                return;
            }

            if (!cfg.consoleChannelId().isBlank() && cfg.consoleChannelId().equals(msg.channelId())) {
                handleRemoteConsole(cfg, msg, content);
                return;
            }

            if (!cfg.staffChatChannelId().isBlank() && cfg.staffChatChannelId().equals(msg.channelId())) {
                if (!cfg.relayStaffChat()) {
                    return;
                }
                String safeUser = ColorUtils.stripColors(msg.authorName());
                String safeText = ColorUtils.stripColors(content);
                String formatted = cfg.discordStaffToMcFormat()
                        .replace("{user}", safeUser)
                        .replace("{message}", safeText);
                Component comp = ColorUtils.format(formatted);
                Scheduler.sync(() -> {
                    MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
                    if (server != null) {
                        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                            if (com.rarecandy.essentials.permission.EssentialsPermissions.hasBypass(
                                    player, com.rarecandy.essentials.permission.EssentialsPermissions.CMD_STAFFCHAT)) {
                                MessageUtil.send(player, comp);
                            }
                        }
                        server.sendSystemMessage(comp);
                    }
                });
                return;
            }

            if (!cfg.chatChannelId().isBlank() && cfg.chatChannelId().equals(msg.channelId())) {
                if (!cfg.relayChatDiscordToMc()) {
                    return;
                }
                if (matchesAnyRegex(content, cfg.discordToMcContentFilters())) {
                    return;
                }
                Component comp = buildDiscordToMcComponent(
                        cfg.discordToMcFormat(),
                        msg.authorName(),
                        content,
                        msg.replyToAuthor(),
                        msg.attachments(),
                        cfg.showReplyTag(),
                        cfg.showAttachments()
                );
                UUID linkedSender = msg.authorId() != null ? UUID_BY_DISCORD_ID.get(msg.authorId()) : null;
                Runnable deliver = () -> Scheduler.sync(() -> {
                    MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
                    if (server != null) {
                        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                            if (linkedSender != null && IgnoreService.isIgnoring(player.getUUID(), linkedSender)) {
                                continue;
                            }
                            MessageUtil.send(player, comp);
                        }
                        if (cfg.logDiscordChatToConsole()) {
                            server.sendSystemMessage(comp);
                        }
                    }
                });
                long delayMs = cfg.discordToMcDelayMillis();
                if (delayMs > 0L && msg.messageId() != null && !msg.messageId().isBlank()) {
                    String msgId = msg.messageId();
                    ScheduledFuture<?> task = PRESENCE_SCHEDULER.schedule(() -> {
                        PENDING_DISCORD_RELAYS.remove(msgId);
                        if (active && isBridgeEnabled()) {
                            deliver.run();
                        }
                    }, delayMs, TimeUnit.MILLISECONDS);
                    PENDING_DISCORD_RELAYS.put(msgId, task);
                } else {
                    deliver.run();
                }
            }
        }

        @Override
        public void onMessageDelete(String channelId, String messageId) {
            if (messageId == null || messageId.isBlank()) {
                return;
            }
            ScheduledFuture<?> pending = PENDING_DISCORD_RELAYS.remove(messageId);
            if (pending != null) {
                pending.cancel(false);
            }
        }

        @Override
        public void onGuildBanAdd(String guildId, String discordUserId) {
            if (!active || !isBridgeEnabled() || discordUserId == null || discordUserId.isBlank()) {
                return;
            }
            DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
            if (!cfg.isBanSyncDiscordToMc()) {
                return;
            }
            UUID linkedUuid = UUID_BY_DISCORD_ID.get(discordUserId);
            if (linkedUuid == null) {
                return;
            }
            Scheduler.sync(() -> {
                MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
                if (server == null) {
                    return;
                }
                String username = UserRepository.getCached(linkedUuid)
                        .map(u -> u.getUsername())
                        .orElse(linkedUuid.toString());
                PunishmentService.banPlayer(server, new GameProfile(linkedUuid, username),
                        "", null, "DiscordBanSync", "Banned in Discord", 0L);
            });
        }

        @Override
        public void onGuildBanRemove(String guildId, String discordUserId) {
            if (!active || !isBridgeEnabled() || discordUserId == null || discordUserId.isBlank()) {
                return;
            }
            DiscordConfig.DiscordSnapshot cfg = DiscordConfig.get();
            if (!cfg.isBanSyncDiscordToMc()) {
                return;
            }
            UUID linkedUuid = UUID_BY_DISCORD_ID.get(discordUserId);
            if (linkedUuid == null) {
                return;
            }
            Scheduler.sync(() -> {
                MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
                if (server == null) {
                    return;
                }
                String username = UserRepository.getCached(linkedUuid)
                        .map(u -> u.getUsername())
                        .orElse(linkedUuid.toString());
                PunishmentService.unbanPlayer(server, username, linkedUuid, "DiscordBanSync");
            });
        }

        private void handlePrefixedConsoleCommand(
                DiscordConfig.DiscordSnapshot cfg,
                DiscordGatewayClient.InboundMessage msg,
                String mcCommand
        ) {
            DiscordConsolePermissionPolicy.EvaluationResult eval = DiscordConsolePermissionPolicy.evaluate(
                    msg.roleIds(),
                    mcCommand,
                    cfg.consoleCommandsRolePermissions(),
                    cfg.consoleCommandsGlobalBlockedCommands()
            );
            if (!eval.allowed()) {
                String denial = switch (eval.decision()) {
                    case DENIED_BLOCKED -> "Command '/" + eval.rootCommand() + "' is globally blocked from Discord.";
                    case DENIED_NO_ROLE -> "Command denied: your Discord role is not mapped for console commands.";
                    case DENIED_COMMAND_NOT_ALLOWED -> "Command denied: your Discord role is not allowed to run '/" + eval.rootCommand() + "'.";
                    case ALLOWED -> "";
                };
                REST_CLIENT.sendMessageReply(msg.channelId(), msg.messageId(), denial, true);
                return;
            }
            String safeAuthor = DiscordSanitizer.truncate(
                    ColorUtils.stripColors(msg.authorName() != null ? msg.authorName() : "DiscordUser"), 48);
            Scheduler.sync(() -> {
                MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
                if (server == null) {
                    return;
                }
                CapturingCommandSource capturing = new CapturingCommandSource();
                CommandSourceStack base = server.createCommandSourceStack();
                CommandSourceStack capturingStack = new CommandSourceStack(
                        capturing,
                        base.getPosition(),
                        base.getRotation(),
                        base.getLevel(),
                        4,
                        "Discord:" + safeAuthor,
                        Component.literal("Discord:" + safeAuthor),
                        server,
                        null
                );
                try {
                    server.getCommands().performPrefixedCommand(capturingStack, mcCommand);
                    LOGGER.info("[RareCandyEssentials] Discord console command by {} ({}, matchedRole={}): /{}",
                            safeAuthor, msg.authorId(), eval.matchedRoleId(), mcCommand);
                } catch (Exception ex) {
                    LOGGER.warn("[RareCandyEssentials] Discord console command failed (/{}): {}", mcCommand, ex.getMessage());
                    capturing.sendSystemMessage(Component.literal("Command failed: " + ex.getMessage()));
                }
                PRESENCE_SCHEDULER.schedule(() -> {
                    String reply = formatConsoleReply(capturing.snapshotLines(), cfg.consoleCommandsReplyMaxLength(), cfg);
                    REST_CLIENT.sendMessageReply(msg.channelId(), msg.messageId(), reply, true);
                    if (cfg.consoleCommandsDeleteMessage()) {
                        REST_CLIENT.deleteMessage(msg.channelId(), msg.messageId());
                    }
                }, 350L, TimeUnit.MILLISECONDS);
            });
        }

        private boolean handleDiscordChatCommand(
                DiscordConfig.DiscordSnapshot cfg,
                String channelId,
                String messageId,
                String content
        ) {
            String cmdLine = extractDiscordCommand(content, cfg.discordCommandPrefix());
            if (cmdLine.isEmpty()) {
                return false;
            }
            String[] parts = cmdLine.split("\\s+", 2);
            String label = parts[0].toLowerCase(Locale.ROOT);
            String arg = parts.length > 1 ? parts[1].trim() : "";
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (server == null) {
                return false;
            }
            switch (label) {
                case "list", "online" -> {
                    List<String> names = new ArrayList<>();
                    for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                        if (!VanishService.isVanished(p.getUUID())) {
                            names.add(p.getGameProfile().getName());
                        }
                    }
                    String body = names.isEmpty()
                            ? "Online (0/" + server.getMaxPlayers() + "): none"
                            : "Online (" + names.size() + "/" + server.getMaxPlayers() + "): " + String.join(", ", names);
                    REST_CLIENT.sendMessageReply(channelId, messageId, DiscordSanitizer.truncate(body, 1900), true);
                    return true;
                }
                case "tps", "status" -> {
                    long avgNanos = server.getAverageTickTimeNanos();
                    double tps = DiagnosticsAndWorldService.computeTps(avgNanos);
                    double mspt = DiagnosticsAndWorldService.computeMspt(avgNanos);
                    Runtime rt = Runtime.getRuntime();
                    long usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L);
                    long maxMb = rt.maxMemory() / (1024L * 1024L);
                    int visible = 0;
                    for (ServerPlayer p : server.getPlayerList().getPlayers()) {
                        if (!VanishService.isVanished(p.getUUID())) {
                            visible++;
                        }
                    }
                    String body = String.format("TPS: %.2f | MSPT: %.2f | Heap: %d/%d MB | Online: %d/%d | Uptime: %s",
                            tps, mspt, usedMb, maxMb, visible, server.getMaxPlayers(),
                            TimeUtil.formatCompact(DiagnosticsAndWorldService.getUptimeMillis()));
                    REST_CLIENT.sendMessageReply(channelId, messageId, body, true);
                    return true;
                }
                case "whois" -> {
                    if (arg.isBlank()) {
                        REST_CLIENT.sendMessageReply(channelId, messageId, "Usage: " + cfg.discordCommandPrefix() + "whois <player>", true);
                        return true;
                    }
                    ServerPlayer online = server.getPlayerList().getPlayerByName(arg);
                    if (online != null && !VanishService.isVanished(online.getUUID())) {
                        String nick = ColorUtils.stripColors(NicknameService.getFormattedDisplayName(online.getUUID(), online.getGameProfile().getName()));
                        String afk = AfkService.isAfk(online.getUUID()) ? "AFK" : "Active";
                        String linked = isLinked(online.getUUID()) ? "Linked" : "Unlinked";
                        String body = "Player: " + online.getGameProfile().getName()
                                + " | Display: " + nick
                                + " | Status: " + afk
                                + " | World: " + online.serverLevel().dimension().location().getPath()
                                + " | Ping: " + online.connection.latency() + "ms"
                                + " | Discord: " + linked;
                        REST_CLIENT.sendMessageReply(channelId, messageId, body, true);
                    } else {
                        REST_CLIENT.sendMessageReply(channelId, messageId, "Player '" + arg + "' is not online.", true);
                    }
                    return true;
                }
                default -> {
                    return false;
                }
            }
        }

        private void handleLinkAttempt(DiscordConfig.DiscordSnapshot cfg, DiscordGatewayClient.InboundMessage msg, String content) {
            long now = System.currentTimeMillis();
            Optional<PendingLink> pendingOpt = consumeLinkCode(content, now);
            if (pendingOpt.isEmpty()) {
                return;
            }
            PendingLink pending = pendingOpt.get();
            UUID existingOwner = UUID_BY_DISCORD_ID.get(msg.authorId());
            if (existingOwner != null && !existingOwner.equals(pending.uuid())) {
                REST_CLIENT.sendChannelMessage(cfg.linkChannelId(), "That Discord account is already linked to another player.", true);
                return;
            }
            EssentialsDatabase.DiscordLinkRow row = new EssentialsDatabase.DiscordLinkRow(
                    pending.uuid(), msg.authorId(), DiscordSanitizer.truncate(msg.authorName(), 64), now);
            DatabaseManager.runAsyncDbTask(() -> {
                boolean saved = EssentialsDatabase.upsertDiscordLinkSync(row);
                if (!saved) {
                    REST_CLIENT.sendChannelMessage(cfg.linkChannelId(), "Failed to save account link. Check server logs.", true);
                    return;
                }
                LINKS_BY_UUID.put(row.uuid(), row);
                UUID_BY_DISCORD_ID.put(row.discordId(), row.uuid());
                boolean rewarded = tryGrantLinkReward(row.uuid(), row.discordId(), pending.playerName());
                String rewardSuffix = rewarded ? " One-time link reward granted!" : "";
                REST_CLIENT.sendChannelMessage(cfg.linkChannelId(),
                        "Successfully linked Discord account to Minecraft player **" + pending.playerName() + "**." + rewardSuffix, true);
                Scheduler.sync(() -> {
                    MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
                    if (server != null) {
                        ServerPlayer online = server.getPlayerList().getPlayer(row.uuid());
                        if (online != null) {
                            LocaleConfig.LocaleSnapshot locale = LocaleConfig.get();
                            MessageUtil.send(online, LocaleConfig.withPrefix(locale,
                                    LocaleConfig.render(locale.discordLinkSuccess(), Map.of("tag", row.discordTag()))));
                            syncRolesForPlayer(online);
                            syncNicknameForPlayer(online);
                        }
                    }
                });
            });
        }

        private void handleRemoteConsole(DiscordConfig.DiscordSnapshot cfg, DiscordGatewayClient.InboundMessage msg, String content) {
            if (!DiscordSanitizer.hasAnyAuthorizedRole(msg.roleIds(), cfg.consoleAdminRoleIds())) {
                REST_CLIENT.sendChannelMessage(cfg.consoleChannelId(), "Permission denied: missing authorized console role.", true);
                return;
            }
            String cmd = content.startsWith("/") ? content.substring(1).trim() : content.trim();
            if (cmd.isEmpty()) {
                return;
            }
            Scheduler.sync(() -> {
                MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
                if (server == null) {
                    return;
                }
                try {
                    server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), cmd);
                    LOGGER.info("[RareCandyEssentials] Discord console command executed by {}: {}", msg.authorName(), cmd);
                    REST_CLIENT.sendChannelMessage(cfg.consoleChannelId(), "Executed command: `" + cmd + "`", true);
                } catch (Exception ex) {
                    LOGGER.warn("[RareCandyEssentials] Discord console command failed ({}): {}", cmd, ex.getMessage());
                    REST_CLIENT.sendChannelMessage(cfg.consoleChannelId(), "Command failed: " + ex.getMessage(), true);
                }
            });
        }
    }
}
