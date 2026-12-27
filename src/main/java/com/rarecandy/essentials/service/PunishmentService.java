package com.rarecandy.essentials.service;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import com.rarecandy.essentials.config.DiscordConfig;
import com.rarecandy.essentials.config.EssentialsConfig;
import com.rarecandy.essentials.config.ModerationConfig;
import com.rarecandy.essentials.discord.DiscordBridgeService;
import com.rarecandy.essentials.moderation.IpMatcher;
import com.rarecandy.essentials.moderation.ModerationPolicyEngine;
import com.rarecandy.essentials.moderation.PunishmentDurationParser;
import com.rarecandy.essentials.moderation.PunishmentFlagParser;
import com.rarecandy.essentials.moderation.PunishmentType;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.storage.EssentialsDatabase;
import com.rarecandy.rarecandyapi.database.DatabaseManager;
import com.rarecandy.rarecandyapi.text.MessageUtil;
import com.rarecandy.rarecandyapi.util.ColorUtils;
import com.rarecandy.rarecandyapi.util.DiscordWebhookHelper;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.IpBanList;
import net.minecraft.server.players.IpBanListEntry;
import net.minecraft.server.players.UserBanList;
import net.minecraft.server.players.UserBanListEntry;
import org.slf4j.Logger;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

public final class PunishmentService {

    private static final Logger LOGGER = LogUtils.getLogger();

    public record UnbanTarget(UUID uuid, String name) {
    }

    public record ActiveMute(UUID uuid, long expiresAtMs, String reason) {
        public boolean isExpired(long nowMs) {
            return expiresAtMs > 0L && nowMs >= expiresAtMs;
        }
    }

    public record CachedPunishment(
            long id,
            PunishmentType type,
            UUID targetUuid,
            String targetName,
            String targetIp,
            String actorName,
            String reason,
            long createdAtMs,
            long expiresAtMs,
            String templateId
    ) {
        public boolean isExpired(long nowMs) {
            return expiresAtMs > 0L && nowMs >= expiresAtMs;
        }
    }

    public record PunishmentResult(
            boolean ok,
            long id,
            String errorMessage,
            PunishmentType type,
            long expiresAtMs,
            String reason,
            String autoActionSummary
    ) {
        public static PunishmentResult fail(String message) {
            return new PunishmentResult(false, -1L, message, null, 0L, "", null);
        }

        public static PunishmentResult success(
                long id,
                PunishmentType type,
                long expiresAtMs,
                String reason,
                String autoActionSummary
        ) {
            return new PunishmentResult(true, id, "", type, expiresAtMs, reason, autoActionSummary);
        }
    }

    private static final ConcurrentHashMap<UUID, CachedPunishment> ACTIVE_BANS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, CachedPunishment> ACTIVE_IP_BANS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<UUID, ActiveMute> ACTIVE_MUTES = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, CachedPunishment> ACTIVE_IP_MUTES = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<UUID, EssentialsDatabase.AllowlistRow> IP_ALLOWLIST_BY_UUID = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, UUID> IP_ALLOWLIST_BY_NAME = new ConcurrentHashMap<>();
    private static final AtomicBoolean LOCKDOWN_ENABLED = new AtomicBoolean(false);
    private static final AtomicReference<String> LOCKDOWN_REASON = new AtomicReference<>("Server maintenance in progress.");
    private static final AtomicBoolean CHAT_MUTED = new AtomicBoolean(false);
    private static final AtomicReference<String> CHAT_MUTE_REASON = new AtomicReference<>("Chat is temporarily muted.");
    private static final Set<UUID> TOGGLECHAT_HIDDEN = ConcurrentHashMap.newKeySet();

    private PunishmentService() {
    }

    public static String normalizeCommandName(String rawCommand) {
        return ModerationPolicyEngine.normalizeCommandHead(rawCommand);
    }

    public static boolean isCommandBlockedWhileMuted(String rawCommand, List<String> blockedCommands) {
        return ModerationPolicyEngine.isCommandBlockedWhileMuted(rawCommand, blockedCommands);
    }

    public static boolean isExpired(long expiresAtMs, long nowMs) {
        return expiresAtMs > 0L && nowMs >= expiresAtMs;
    }

    public static boolean isValidIp(String input) {
        return IpMatcher.isValidExactIp(input);
    }

    public static boolean isValidIpOrWildcard(String input) {
        return IpMatcher.isValidIpOrWildcard(input);
    }

    public static boolean isLoopbackIp(String rawIp) {
        if (rawIp == null || rawIp.isBlank()) {
            return false;
        }
        String norm = IpMatcher.normalize(rawIp).toLowerCase(Locale.ROOT);
        return "127.0.0.1".equals(norm)
                || "::1".equals(norm)
                || "0:0:0:0:0:0:0:1".equals(norm)
                || norm.startsWith("127.");
    }

    public static boolean isIpAllowlisted(UUID uuid, String username) {
        if (uuid != null && IP_ALLOWLIST_BY_UUID.containsKey(uuid)) {
            return true;
        }
        if (username != null && !username.isBlank()) {
            return IP_ALLOWLIST_BY_NAME.containsKey(username.trim().toLowerCase(Locale.ROOT));
        }
        return false;
    }

    public static boolean allowPlayer(UUID uuid, String username, String actorName) {
        if (uuid == null || username == null || username.isBlank()) {
            return false;
        }
        EssentialsDatabase.AllowlistRow row = new EssentialsDatabase.AllowlistRow(
                uuid, username.trim(), actorName != null ? actorName : "Console", System.currentTimeMillis());
        IP_ALLOWLIST_BY_UUID.put(uuid, row);
        IP_ALLOWLIST_BY_NAME.put(username.trim().toLowerCase(Locale.ROOT), uuid);
        if (DatabaseManager.isAvailable()) {
            return EssentialsDatabase.upsertIpAllowlistSync(row);
        }
        return true;
    }

    public static boolean removeAllowedPlayer(UUID uuid, String username) {
        boolean removed = false;
        if (uuid != null) {
            EssentialsDatabase.AllowlistRow prev = IP_ALLOWLIST_BY_UUID.remove(uuid);
            if (prev != null) {
                IP_ALLOWLIST_BY_NAME.remove(prev.username().toLowerCase(Locale.ROOT));
                removed = true;
            }
            if (DatabaseManager.isAvailable()) {
                removed |= EssentialsDatabase.deleteIpAllowlistSync(uuid);
            }
        }
        if (username != null && !username.isBlank()) {
            UUID mapped = IP_ALLOWLIST_BY_NAME.remove(username.trim().toLowerCase(Locale.ROOT));
            if (mapped != null) {
                IP_ALLOWLIST_BY_UUID.remove(mapped);
                removed = true;
                if (DatabaseManager.isAvailable()) {
                    removed |= EssentialsDatabase.deleteIpAllowlistSync(mapped);
                }
            }
        }
        return removed;
    }

    public static List<EssentialsDatabase.AllowlistRow> listAllowedPlayers() {
        return new ArrayList<>(IP_ALLOWLIST_BY_UUID.values());
    }

    public static int unlinkPlayerIps(UUID uuid) {
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return 0;
        }
        return EssentialsDatabase.deleteIpHistoryByUuidSync(uuid);
    }

    public static Map<String, List<String>> findOnlineSharedIpGroups(MinecraftServer server) {
        Map<String, List<String>> byIp = new LinkedHashMap<>();
        if (server == null) {
            return byIp;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            String ip = player.getIpAddress();
            if (ip == null || ip.isBlank()) {
                continue;
            }
            byIp.computeIfAbsent(IpMatcher.normalize(ip), k -> new ArrayList<>())
                    .add(player.getGameProfile().getName());
        }
        Map<String, List<String>> shared = new LinkedHashMap<>();
        for (Map.Entry<String, List<String>> entry : byIp.entrySet()) {
            if (entry.getValue().size() >= 2) {
                shared.put(entry.getKey(), entry.getValue());
            }
        }
        return shared;
    }

    public static void putActiveBanForTest(CachedPunishment ban) {
        if (ban != null && ban.targetUuid() != null) {
            ACTIVE_BANS.put(ban.targetUuid(), ban);
        }
    }

    public static void putActiveIpBanForTest(CachedPunishment ipBan) {
        if (ipBan != null && ipBan.targetIp() != null && !ipBan.targetIp().isBlank()) {
            ACTIVE_IP_BANS.put(IpMatcher.normalize(ipBan.targetIp()), ipBan);
        }
    }

    public static void clearTestState() {
        ACTIVE_BANS.clear();
        ACTIVE_IP_BANS.clear();
        ACTIVE_MUTES.clear();
        ACTIVE_IP_MUTES.clear();
        IP_ALLOWLIST_BY_UUID.clear();
        IP_ALLOWLIST_BY_NAME.clear();
    }

    public static void warmCachesFromDatabase(long nowMs) {
        ModerationConfig.ModerationSnapshot modCfg = ModerationConfig.get();
        LOCKDOWN_ENABLED.set(modCfg.lockdownEnabled());
        LOCKDOWN_REASON.set(modCfg.lockdownReason());

        ACTIVE_BANS.clear();
        ACTIVE_IP_BANS.clear();
        ACTIVE_MUTES.clear();
        ACTIVE_IP_MUTES.clear();
        IP_ALLOWLIST_BY_UUID.clear();
        IP_ALLOWLIST_BY_NAME.clear();

        if (!DatabaseManager.isAvailable()) {
            return;
        }
        for (EssentialsDatabase.AllowlistRow row : EssentialsDatabase.loadAllIpAllowlistSync()) {
            IP_ALLOWLIST_BY_UUID.put(row.uuid(), row);
            IP_ALLOWLIST_BY_NAME.put(row.username().toLowerCase(Locale.ROOT), row.uuid());
        }
        List<EssentialsDatabase.PunishmentRecord> active = EssentialsDatabase.loadAllActivePunishmentsSync();
        int expiredCount = 0;
        for (EssentialsDatabase.PunishmentRecord rec : active) {
            if (isExpired(rec.expiresAtMs(), nowMs)) {
                EssentialsDatabase.deactivatePunishmentByIdSync(rec.id(), "expired", nowMs);
                expiredCount++;
                continue;
            }
            cacheRecord(rec);
        }
        LOGGER.info("[RareCandyEssentials] Warmed punishment cache (bans={}, ipBans={}, mutes={}, ipMutes={}, expiredCleaned={}).",
                ACTIVE_BANS.size(), ACTIVE_IP_BANS.size(), ACTIVE_MUTES.size(), ACTIVE_IP_MUTES.size(), expiredCount);
    }

    private static void cacheRecord(EssentialsDatabase.PunishmentRecord rec) {
        PunishmentType type = PunishmentType.fromDb(rec.punishmentType());
        CachedPunishment entry = new CachedPunishment(
                rec.id(), type, rec.targetUuid(), rec.targetName(), rec.targetIp(),
                rec.actorName(), rec.reason(), rec.createdAtMs(), rec.expiresAtMs(), rec.templateId()
        );
        if (type == PunishmentType.BAN || type == PunishmentType.TEMPBAN) {
            if (rec.targetUuid() != null) {
                ACTIVE_BANS.put(rec.targetUuid(), entry);
            }
        } else if (type == PunishmentType.BANIP || type == PunishmentType.TEMPBANIP) {
            if (rec.targetIp() != null && !rec.targetIp().isBlank()) {
                ACTIVE_IP_BANS.put(IpMatcher.normalize(rec.targetIp()), entry);
            }
        } else if (type == PunishmentType.MUTE || type == PunishmentType.TEMPMUTE) {
            if (rec.targetUuid() != null) {
                ACTIVE_MUTES.put(rec.targetUuid(), new ActiveMute(rec.targetUuid(), rec.expiresAtMs(), rec.reason()));
            }
        } else if (type == PunishmentType.MUTEIP || type == PunishmentType.TEMPMUTEIP) {
            if (rec.targetIp() != null && !rec.targetIp().isBlank()) {
                ACTIVE_IP_MUTES.put(IpMatcher.normalize(rec.targetIp()), entry);
            }
        }
    }

    public static void loadMuteOnJoin(UUID uuid, long nowMs) {
        if (uuid == null) {
            return;
        }
        ActiveMute cached = ACTIVE_MUTES.get(uuid);
        if (cached != null && cached.isExpired(nowMs)) {
            ACTIVE_MUTES.remove(uuid, cached);
            if (DatabaseManager.isAvailable()) {
                DatabaseManager.runAsyncDbTask(() ->
                        EssentialsDatabase.revokeActivePunishmentsByUuidWithReasonSync(
                                uuid, "expired", "Expired", nowMs, "MUTE", "TEMPMUTE"));
            }
        }
    }

    public static Optional<ActiveMute> getActiveMute(UUID uuid, long nowMs) {
        return getActiveMute(uuid, null, nowMs);
    }

    public static Optional<ActiveMute> getActiveMute(UUID uuid, String ip, long nowMs) {
        if (uuid != null) {
            ActiveMute mute = ACTIVE_MUTES.get(uuid);
            if (mute != null) {
                if (mute.isExpired(nowMs)) {
                    ACTIVE_MUTES.remove(uuid, mute);
                    if (DatabaseManager.isAvailable()) {
                        DatabaseManager.runAsyncDbTask(() ->
                                EssentialsDatabase.revokeActivePunishmentsByUuidWithReasonSync(
                                        uuid, "expired", "Expired", nowMs, "MUTE", "TEMPMUTE"));
                    }
                } else {
                    return Optional.of(mute);
                }
            }
        }
        if (ModerationConfig.get().muteBlocksIpAlts() && ip != null && !ip.isBlank()) {
            Optional<CachedPunishment> ipMute = findMatchingIpCache(ACTIVE_IP_MUTES, ip, nowMs, true);
            if (ipMute.isPresent()) {
                CachedPunishment cm = ipMute.get();
                return Optional.of(new ActiveMute(uuid, cm.expiresAtMs(), cm.reason()));
            }
        }
        return Optional.empty();
    }

    public static Optional<CachedPunishment> getActiveBanCached(UUID uuid, long nowMs) {
        if (uuid == null) {
            return Optional.empty();
        }
        CachedPunishment ban = ACTIVE_BANS.get(uuid);
        if (ban == null) {
            return Optional.empty();
        }
        if (ban.isExpired(nowMs)) {
            ACTIVE_BANS.remove(uuid, ban);
            if (DatabaseManager.isAvailable()) {
                DatabaseManager.runAsyncDbTask(() ->
                        EssentialsDatabase.deactivatePunishmentByIdSync(ban.id(), "expired", nowMs));
            }
            return Optional.empty();
        }
        return Optional.of(ban);
    }

    public static Optional<CachedPunishment> getActiveIpBanCached(String ip, long nowMs) {
        return findMatchingIpCache(ACTIVE_IP_BANS, ip, nowMs, false);
    }

    public static Optional<CachedPunishment> getActiveIpMuteCached(String ip, long nowMs) {
        return findMatchingIpCache(ACTIVE_IP_MUTES, ip, nowMs, true);
    }

    private static Optional<CachedPunishment> findMatchingIpCache(
            ConcurrentHashMap<String, CachedPunishment> cache,
            String candidateIp,
            long nowMs,
            boolean isMute
    ) {
        if (candidateIp == null || candidateIp.isBlank() || cache.isEmpty()) {
            return Optional.empty();
        }
        String norm = IpMatcher.normalize(candidateIp);
        CachedPunishment exact = cache.get(norm);
        if (exact != null) {
            if (exact.isExpired(nowMs)) {
                cache.remove(norm, exact);
                deactivateAsync(exact.id(), nowMs);
            } else {
                return Optional.of(exact);
            }
        }
        for (Map.Entry<String, CachedPunishment> entry : cache.entrySet()) {
            String pattern = entry.getKey();
            if (!IpMatcher.isWildcard(pattern)) {
                continue;
            }
            CachedPunishment rec = entry.getValue();
            if (rec.isExpired(nowMs)) {
                cache.remove(pattern, rec);
                deactivateAsync(rec.id(), nowMs);
                continue;
            }
            if (IpMatcher.matches(pattern, norm)) {
                return Optional.of(rec);
            }
        }
        if (isMute && norm.isEmpty()) {
            return Optional.empty();
        }
        return Optional.empty();
    }

    private static void deactivateAsync(long id, long nowMs) {
        if (id > 0L && DatabaseManager.isAvailable()) {
            DatabaseManager.runAsyncDbTask(() -> EssentialsDatabase.deactivatePunishmentByIdSync(id, "expired", nowMs));
        }
    }

    public static void applyMuteCache(UUID uuid, long expiresAtMs, String reason) {
        if (uuid != null) {
            ACTIVE_MUTES.put(uuid, new ActiveMute(uuid, expiresAtMs, reason));
        }
    }

    public static void removeMuteCache(UUID uuid) {
        if (uuid != null) {
            ACTIVE_MUTES.remove(uuid);
        }
    }

    public static boolean isLockdownEnabled() {
        return LOCKDOWN_ENABLED.get();
    }

    public static String getLockdownReason() {
        return LOCKDOWN_REASON.get();
    }

    public static void setLockdown(boolean enabled, String reason, Path configRoot) {
        String safeReason = (reason == null || reason.isBlank())
                ? ModerationConfig.get().lockdownReason()
                : reason.trim();
        LOCKDOWN_ENABLED.set(enabled);
        LOCKDOWN_REASON.set(safeReason);
        if (configRoot != null) {
            ModerationConfig.saveLockdownState(configRoot, enabled, safeReason);
        }
    }

    public static boolean isChatMuted() {
        return CHAT_MUTED.get();
    }

    public static String getChatMuteReason() {
        return CHAT_MUTE_REASON.get();
    }

    public static void setChatMuted(boolean muted, String reason) {
        CHAT_MUTED.set(muted);
        if (reason != null && !reason.isBlank()) {
            CHAT_MUTE_REASON.set(reason.trim());
        } else {
            CHAT_MUTE_REASON.set("Chat is temporarily muted.");
        }
    }

    public static boolean isChatHidden(UUID uuid) {
        return uuid != null && TOGGLECHAT_HIDDEN.contains(uuid);
    }

    public static boolean toggleChatHidden(UUID uuid) {
        if (uuid == null) {
            return false;
        }
        if (TOGGLECHAT_HIDDEN.remove(uuid)) {
            return false;
        }
        TOGGLECHAT_HIDDEN.add(uuid);
        return true;
    }

    public static boolean hasAnyHiddenChatViewer() {
        return !TOGGLECHAT_HIDDEN.isEmpty();
    }

    public static ModerationPolicyEngine.Decision checkHierarchy(
            CommandSourceStack actorSource,
            ServerPlayer onlineTarget,
            UUID targetUuid,
            String targetName,
            String legacyExemptNode,
            String modExemptNode
    ) {
        if (!(actorSource.getEntity() instanceof ServerPlayer actor)) {
            return ModerationPolicyEngine.Decision.allow();
        }
        ModerationConfig.ModerationSnapshot cfg = ModerationConfig.get();
        boolean targetExempt = false;
        if (onlineTarget != null) {
            targetExempt = EssentialsPermissions.hasBypass(onlineTarget, EssentialsPermissions.MOD_EXEMPT)
                    || EssentialsPermissions.hasBypass(onlineTarget, modExemptNode)
                    || (legacyExemptNode != null && EssentialsPermissions.hasBypass(onlineTarget, legacyExemptNode));
        }
        boolean canBypass = EssentialsPermissions.hasBypass(actor, EssentialsPermissions.MOD_EXEMPT_BYPASS);
        int actorWeight = getLuckPermsPrimaryGroupWeight(actor.getUUID());
        int targetWeight = targetUuid != null ? getLuckPermsPrimaryGroupWeight(targetUuid) : 0;
        return ModerationPolicyEngine.evaluateHierarchy(
                false,
                targetExempt,
                cfg.allowExemptBypass(),
                canBypass,
                cfg.enforceLuckPermsWeight(),
                actorWeight,
                targetWeight,
                targetName
        );
    }

    public static ModerationPolicyEngine.Decision checkDurationLimit(
            CommandSourceStack actorSource,
            PunishmentType type,
            long durationMs
    ) {
        if (!(actorSource.getEntity() instanceof ServerPlayer actor)) {
            return ModerationPolicyEngine.Decision.allow();
        }
        boolean unlimited = EssentialsPermissions.hasBypass(actor, EssentialsPermissions.MOD_UNLIMITED);
        if (unlimited) {
            return ModerationPolicyEngine.Decision.allow();
        }
        ModerationConfig.ModerationSnapshot cfg = ModerationConfig.get();
        Map<String, String> limitsMap;
        String label;
        if (type.isBan()) {
            limitsMap = cfg.maxBanDurationByGroup();
            label = "ban";
        } else if (type.isMute()) {
            limitsMap = cfg.maxMuteDurationByGroup();
            label = "mute";
        } else if (type.isWarn()) {
            limitsMap = cfg.maxWarnDurationByGroup();
            label = "warn";
        } else {
            return ModerationPolicyEngine.Decision.allow();
        }
        List<String> groups = getLuckPermsGroupNames(actor.getUUID());
        String primary = getLuckPermsPrimaryGroupName(actor.getUUID());
        long maxMs = ModerationPolicyEngine.resolveMaxDurationMs(limitsMap, groups, primary);
        boolean isPerm = durationMs <= 0L;
        return ModerationPolicyEngine.evaluateDurationLimit(false, false, isPerm, durationMs, maxMs, label);
    }

    public static void banPlayer(
            MinecraftServer server,
            GameProfile profile,
            String targetIp,
            UUID actorUuid,
            String actorName,
            String reason,
            long expiresAtMs
    ) {
        long now = System.currentTimeMillis();
        long durMs = expiresAtMs > now ? expiresAtMs - now : 0L;
        executeBan(
                server, profile, targetIp, actorUuid, actorName, reason, durMs,
                null, PunishmentFlagParser.Visibility.PUBLIC, true
        );
    }

    public static PunishmentResult executeBan(
            MinecraftServer server,
            GameProfile profile,
            String targetIp,
            UUID actorUuid,
            String actorName,
            String reason,
            long durationMs,
            String templateId,
            PunishmentFlagParser.Visibility visibility,
            boolean overrideExisting
    ) {
        long now = System.currentTimeMillis();
        ModerationConfig.ModerationSnapshot cfg = ModerationConfig.get();
        Optional<CachedPunishment> existing = getActiveBanCached(profile.getId(), now);
        if (existing.isPresent() && !overrideExisting) {
            return PunishmentResult.fail(profile.getName() + " is already banned (#" + existing.get().id()
                    + "). Pass --override to replace it.");
        }
        String safeReason = (reason == null || reason.isBlank())
                ? (durationMs > 0L ? cfg.defaultTempBanReason() : cfg.defaultBanReason())
                : reason.trim();
        PunishmentType type = durationMs > 0L ? PunishmentType.TEMPBAN : PunishmentType.BAN;
        long expiresAt = durationMs > 0L ? now + durationMs : 0L;
        boolean silent = visibility == PunishmentFlagParser.Visibility.SILENT
                || visibility == PunishmentFlagParser.Visibility.EXTRA_SILENT;
        boolean extraSilent = visibility == PunishmentFlagParser.Visibility.EXTRA_SILENT;

        if (existing.isPresent()) {
            EssentialsDatabase.revokeActivePunishmentsByUuidWithReasonSync(
                    profile.getId(), actorName, "Overridden", now, "BAN", "TEMPBAN");
        }
        long id = EssentialsDatabase.insertPunishmentSync(
                type.name(), profile.getId(), profile.getName(), targetIp, actorUuid, actorName,
                safeReason, now, expiresAt, true, null, templateId, silent, false
        );
        ACTIVE_BANS.put(profile.getId(), new CachedPunishment(
                id, type, profile.getId(), profile.getName(), targetIp, actorName, safeReason, now, expiresAt, templateId
        ));

        if (server != null) {
            if (cfg.syncBansToVanilla()) {
                Date expiresDate = expiresAt > 0L ? new Date(expiresAt) : null;
                server.getPlayerList().getBans().add(new UserBanListEntry(profile, new Date(now), actorName, expiresDate, safeReason));
                try {
                    server.getPlayerList().getBans().save();
                } catch (IOException ex) {
                    LOGGER.error("[RareCandyEssentials] Failed saving banned-players.json: {}", ex.getMessage());
                }
            }
            ServerPlayer online = server.getPlayerList().getPlayer(profile.getId());
            if (online != null) {
                online.connection.disconnect(ColorUtils.format(formatBanScreen(id, type, safeReason, actorName, expiresAt, now)));
            }
        }

        int color = type == PunishmentType.BAN ? 0xFF5555 : 0xFF7733;
        sendWebhookAudit(type.name(), profile.getName(), actorName, safeReason, expiresAt, now, color, extraSilent);
        DiscordBridgeService.syncBanToDiscord(profile.getId(), safeReason);
        return PunishmentResult.success(id, type, expiresAt, safeReason, null);
    }

    public static Optional<UnbanTarget> resolveUnbanTarget(
            String rawQuery,
            Collection<UnbanTarget> dbActiveBans,
            Collection<UnbanTarget> vanillaBans,
            Collection<UnbanTarget> knownUsers
    ) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return Optional.empty();
        }
        String query = rawQuery.trim();
        UUID parsedUuid = null;
        try {
            parsedUuid = UUID.fromString(query);
        } catch (IllegalArgumentException ex) {
            parsedUuid = null;
        }
        Optional<UnbanTarget> match = findMatchingUnbanTarget(query, parsedUuid, dbActiveBans);
        if (match.isPresent()) {
            return match;
        }
        match = findMatchingUnbanTarget(query, parsedUuid, vanillaBans);
        if (match.isPresent()) {
            return match;
        }
        return findMatchingUnbanTarget(query, parsedUuid, knownUsers);
    }

    private static Optional<UnbanTarget> findMatchingUnbanTarget(
            String query,
            UUID parsedUuid,
            Collection<UnbanTarget> candidates
    ) {
        if (candidates == null || candidates.isEmpty()) {
            return Optional.empty();
        }
        for (UnbanTarget candidate : candidates) {
            if (candidate == null) {
                continue;
            }
            if (parsedUuid != null && parsedUuid.equals(candidate.uuid())) {
                return Optional.of(candidate);
            }
            if (candidate.name() != null && candidate.name().equalsIgnoreCase(query)) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }

    public static void unbanPlayer(MinecraftServer server, GameProfile profile, String actorName) {
        if (profile == null) {
            return;
        }
        unbanPlayer(server, profile.getName(), profile.getId(), actorName);
    }

    public static boolean unbanPlayer(MinecraftServer server, String targetName, UUID targetUuid, String actorName) {
        return unbanPlayer(server, targetName, targetUuid, actorName, null, PunishmentFlagParser.Visibility.PUBLIC);
    }

    public static boolean unbanPlayer(
            MinecraftServer server,
            String targetName,
            UUID targetUuid,
            String actorName,
            String reason,
            PunishmentFlagParser.Visibility visibility
    ) {
        long now = System.currentTimeMillis();
        String cleanName = targetName != null ? targetName.trim() : "";
        String safeReason = (reason == null || reason.isBlank()) ? "Unbanned" : reason.trim();
        int revoked = 0;
        Map<UUID, String> discordUnbans = new LinkedHashMap<>();

        if (targetUuid != null) {
            ACTIVE_BANS.remove(targetUuid);
            revoked += EssentialsDatabase.revokeActivePunishmentsByUuidWithReasonSync(
                    targetUuid, actorName, safeReason, now, "BAN", "TEMPBAN");
            discordUnbans.put(targetUuid, cleanName);
        }
        if (!cleanName.isEmpty()) {
            for (EssentialsDatabase.PunishmentRecord rec : EssentialsDatabase.findActiveBansByNameSync(cleanName)) {
                if (rec.targetUuid() != null) {
                    ACTIVE_BANS.remove(rec.targetUuid());
                    discordUnbans.putIfAbsent(rec.targetUuid(), rec.targetName());
                }
            }
            revoked += EssentialsDatabase.revokeActiveBansByNameSync(cleanName, actorName, now);
        }

        boolean removedVanilla = false;
        if (server != null) {
            UserBanList banList = server.getPlayerList().getBans();
            List<GameProfile> toRemove = new ArrayList<>();
            for (UnbanTarget entry : readVanillaBanTargets(banList)) {
                boolean uuidMatch = targetUuid != null && targetUuid.equals(entry.uuid());
                boolean nameMatch = !cleanName.isEmpty() && entry.name() != null && entry.name().equalsIgnoreCase(cleanName);
                if ((uuidMatch || nameMatch) && entry.uuid() != null) {
                    toRemove.add(new GameProfile(entry.uuid(), entry.name() != null ? entry.name() : cleanName));
                    discordUnbans.putIfAbsent(entry.uuid(), entry.name());
                }
            }
            for (GameProfile profile : toRemove) {
                banList.remove(profile);
                removedVanilla = true;
            }
            if (removedVanilla) {
                try {
                    banList.save();
                } catch (IOException ex) {
                    LOGGER.error("[RareCandyEssentials] Failed saving vanilla ban list after unbanning '{}': {}",
                            cleanName, ex.getMessage());
                }
            }
        }

        boolean extraSilent = visibility == PunishmentFlagParser.Visibility.EXTRA_SILENT;
        String displayTarget = !cleanName.isEmpty() ? cleanName : (targetUuid != null ? targetUuid.toString() : "unknown");
        sendWebhookAudit("UNBAN", displayTarget, actorName, safeReason, 0L, now, 0x55FF55, extraSilent);
        for (UUID uuid : discordUnbans.keySet()) {
            DiscordBridgeService.syncUnbanToDiscord(uuid);
        }
        return revoked > 0 || removedVanilla;
    }

    public static List<UnbanTarget> readVanillaBanTargets(UserBanList banList) {
        List<UnbanTarget> targets = new ArrayList<>();
        if (banList == null) {
            return targets;
        }
        File file = banList.getFile();
        if (file == null || !file.isFile()) {
            return targets;
        }
        try {
            String raw = Files.readString(file.toPath(), StandardCharsets.UTF_8);
            if (raw.isBlank()) {
                return targets;
            }
            JsonElement parsed = JsonParser.parseString(raw);
            if (!parsed.isJsonArray()) {
                return targets;
            }
            JsonArray arr = parsed.getAsJsonArray();
            for (JsonElement elem : arr) {
                if (!elem.isJsonObject()) {
                    continue;
                }
                JsonObject obj = elem.getAsJsonObject();
                String uuidStr = obj.has("uuid") && !obj.get("uuid").isJsonNull() ? obj.get("uuid").getAsString() : "";
                String name = obj.has("name") && !obj.get("name").isJsonNull() ? obj.get("name").getAsString() : "";
                UUID uuid = null;
                if (!uuidStr.isBlank()) {
                    try {
                        uuid = UUID.fromString(uuidStr.trim());
                    } catch (IllegalArgumentException ex) {
                        LOGGER.warn("[RareCandyEssentials] Skipping malformed UUID '{}' in banned-players.json.", uuidStr);
                    }
                }
                if (uuid != null || !name.isBlank()) {
                    targets.add(new UnbanTarget(uuid, name));
                }
            }
        } catch (Exception ex) {
            LOGGER.warn("[RareCandyEssentials] Failed reading vanilla ban list '{}': {}", file, ex.getMessage());
        }
        return targets;
    }

    public static void banIp(
            MinecraftServer server,
            String ip,
            UUID targetUuid,
            String targetName,
            UUID actorUuid,
            String actorName,
            String reason
    ) {
        executeIpBan(
                server, ip, targetUuid, targetName, actorUuid, actorName, reason, 0L,
                null, PunishmentFlagParser.Visibility.PUBLIC, true
        );
    }

    public static PunishmentResult executeIpBan(
            MinecraftServer server,
            String ipOrPattern,
            UUID targetUuid,
            String targetName,
            UUID actorUuid,
            String actorName,
            String reason,
            long durationMs,
            String templateId,
            PunishmentFlagParser.Visibility visibility,
            boolean overrideExisting
    ) {
        String normIp = IpMatcher.normalize(ipOrPattern);
        if (!IpMatcher.isValidIpOrWildcard(normIp)) {
            return PunishmentResult.fail("Invalid IP address or wildcard pattern: " + ipOrPattern);
        }
        if (isLoopbackIp(normIp) && !ModerationConfig.allowLoopbackIpBan()) {
            return PunishmentResult.fail("Refusing to IP-ban loopback address (" + normIp
                    + "). Set allow_loopback_ipban = true in config/moderation.toml to override.");
        }
        long now = System.currentTimeMillis();
        ModerationConfig.ModerationSnapshot cfg = ModerationConfig.get();
        CachedPunishment existing = ACTIVE_IP_BANS.get(normIp);
        if (existing != null && !existing.isExpired(now) && !overrideExisting) {
            return PunishmentResult.fail("IP " + normIp + " is already banned (#" + existing.id() + "). Pass --override to replace it.");
        }
        String safeReason = (reason == null || reason.isBlank()) ? cfg.defaultIpBanReason() : reason.trim();
        PunishmentType type = durationMs > 0L ? PunishmentType.TEMPBANIP : PunishmentType.BANIP;
        long expiresAt = durationMs > 0L ? now + durationMs : 0L;
        boolean silent = visibility != PunishmentFlagParser.Visibility.PUBLIC;
        boolean extraSilent = visibility == PunishmentFlagParser.Visibility.EXTRA_SILENT;
        String safeName = (targetName == null || targetName.isBlank()) ? normIp : targetName;

        EssentialsDatabase.revokeActiveIpBanSync(normIp, actorName, "Overridden", now);
        long id = EssentialsDatabase.insertPunishmentSync(
                type.name(), targetUuid, safeName, normIp, actorUuid, actorName,
                safeReason, now, expiresAt, true, null, templateId, silent, true
        );
        ACTIVE_IP_BANS.put(normIp, new CachedPunishment(
                id, type, targetUuid, safeName, normIp, actorName, safeReason, now, expiresAt, templateId
        ));

        if (server != null) {
            if (cfg.syncIpBansToVanilla() && !IpMatcher.isWildcard(normIp)) {
                Date expiresDate = expiresAt > 0L ? new Date(expiresAt) : null;
                server.getPlayerList().getIpBans().add(new IpBanListEntry(normIp, new Date(now), actorName, expiresDate, safeReason));
                try {
                    server.getPlayerList().getIpBans().save();
                } catch (IOException ex) {
                    LOGGER.error("[RareCandyEssentials] Failed saving banned-ips.json: {}", ex.getMessage());
                }
            }
            for (ServerPlayer online : new ArrayList<>(server.getPlayerList().getPlayers())) {
                if (IpMatcher.matches(normIp, online.getIpAddress())) {
                    online.connection.disconnect(ColorUtils.format(formatBanScreen(id, type, safeReason, actorName, expiresAt, now)));
                }
            }
        }
        sendWebhookAudit(type.name(), safeName + " (" + normIp + ")", actorName, safeReason, expiresAt, now, 0xAA0000, extraSilent);
        if (targetUuid != null) {
            DiscordBridgeService.syncBanToDiscord(targetUuid, safeReason);
        }
        return PunishmentResult.success(id, type, expiresAt, safeReason, null);
    }

    public static void unbanIp(MinecraftServer server, String ip, String actorName) {
        unbanIp(server, ip, actorName, null, PunishmentFlagParser.Visibility.PUBLIC);
    }

    public static boolean unbanIp(
            MinecraftServer server,
            String ipOrPattern,
            String actorName,
            String reason,
            PunishmentFlagParser.Visibility visibility
    ) {
        String normIp = IpMatcher.normalize(ipOrPattern);
        long now = System.currentTimeMillis();
        String safeReason = (reason == null || reason.isBlank()) ? "IP unbanned" : reason.trim();
        CachedPunishment removed = ACTIVE_IP_BANS.remove(normIp);
        int dbCount = EssentialsDatabase.revokeActiveIpBanSync(normIp, actorName, safeReason, now);
        boolean vanillaRemoved = false;
        if (server != null && !IpMatcher.isWildcard(normIp)) {
            IpBanList ipBans = server.getPlayerList().getIpBans();
            if (ipBans.isBanned(normIp)) {
                ipBans.remove(normIp);
                vanillaRemoved = true;
                try {
                    ipBans.save();
                } catch (IOException ex) {
                    LOGGER.error("[RareCandyEssentials] Failed saving banned-ips.json: {}", ex.getMessage());
                }
            }
        }
        boolean extraSilent = visibility == PunishmentFlagParser.Visibility.EXTRA_SILENT;
        sendWebhookAudit("UNBANIP", normIp, actorName, safeReason, 0L, now, 0x55FF55, extraSilent);
        return removed != null || dbCount > 0 || vanillaRemoved;
    }

    public static void recordKick(UUID targetUuid, String targetName, UUID actorUuid, String actorName, String reason) {
        executeKickRecord(targetUuid, targetName, actorUuid, actorName, reason, null, PunishmentFlagParser.Visibility.PUBLIC);
    }

    public static long executeKickRecord(
            UUID targetUuid,
            String targetName,
            UUID actorUuid,
            String actorName,
            String reason,
            String templateId,
            PunishmentFlagParser.Visibility visibility
    ) {
        long now = System.currentTimeMillis();
        String safeReason = (reason == null || reason.isBlank()) ? ModerationConfig.get().defaultKickReason() : reason.trim();
        boolean silent = visibility != PunishmentFlagParser.Visibility.PUBLIC;
        boolean extraSilent = visibility == PunishmentFlagParser.Visibility.EXTRA_SILENT;
        long id = EssentialsDatabase.insertPunishmentSync(
                PunishmentType.KICK.name(), targetUuid, targetName, null, actorUuid, actorName,
                safeReason, now, 0L, false, null, templateId, silent, false
        );
        sendWebhookAudit("KICK", targetName, actorName, safeReason, 0L, now, 0xFFAA00, extraSilent);
        return id;
    }

    public static void mutePlayer(
            UUID targetUuid,
            String targetName,
            UUID actorUuid,
            String actorName,
            String reason,
            long expiresAtMs
    ) {
        long now = System.currentTimeMillis();
        long durMs = expiresAtMs > now ? expiresAtMs - now : 0L;
        executeMute(
                targetUuid, targetName, null, actorUuid, actorName, reason, durMs,
                null, PunishmentFlagParser.Visibility.PUBLIC, true
        );
    }

    public static PunishmentResult executeMute(
            UUID targetUuid,
            String targetName,
            String targetIp,
            UUID actorUuid,
            String actorName,
            String reason,
            long durationMs,
            String templateId,
            PunishmentFlagParser.Visibility visibility,
            boolean overrideExisting
    ) {
        long now = System.currentTimeMillis();
        Optional<ActiveMute> existing = getActiveMute(targetUuid, null, now);
        if (existing.isPresent() && !overrideExisting) {
            return PunishmentResult.fail(targetName + " is already muted. Pass --override to replace it.");
        }
        String safeReason = (reason == null || reason.isBlank()) ? ModerationConfig.get().defaultMuteReason() : reason.trim();
        PunishmentType type = durationMs > 0L ? PunishmentType.TEMPMUTE : PunishmentType.MUTE;
        long expiresAt = durationMs > 0L ? now + durationMs : 0L;
        boolean silent = visibility != PunishmentFlagParser.Visibility.PUBLIC;
        boolean extraSilent = visibility == PunishmentFlagParser.Visibility.EXTRA_SILENT;

        EssentialsDatabase.revokeActivePunishmentsByUuidWithReasonSync(
                targetUuid, actorName, "Overridden", now, "MUTE", "TEMPMUTE");
        long id = EssentialsDatabase.insertPunishmentSync(
                type.name(), targetUuid, targetName, targetIp, actorUuid, actorName,
                safeReason, now, expiresAt, true, null, templateId, silent, false
        );
        applyMuteCache(targetUuid, expiresAt, safeReason);
        sendWebhookAudit(type.name(), targetName, actorName, safeReason, expiresAt, now, 0xFFFF55, extraSilent);
        DiscordBridgeService.syncMuteToDiscord(targetUuid, expiresAt, safeReason);
        return PunishmentResult.success(id, type, expiresAt, safeReason, null);
    }

    public static PunishmentResult executeIpMute(
            MinecraftServer server,
            String ipOrPattern,
            UUID targetUuid,
            String targetName,
            UUID actorUuid,
            String actorName,
            String reason,
            long durationMs,
            String templateId,
            PunishmentFlagParser.Visibility visibility,
            boolean overrideExisting
    ) {
        String normIp = IpMatcher.normalize(ipOrPattern);
        if (!IpMatcher.isValidIpOrWildcard(normIp)) {
            return PunishmentResult.fail("Invalid IP address or wildcard pattern: " + ipOrPattern);
        }
        if (isLoopbackIp(normIp) && !ModerationConfig.allowLoopbackIpBan()) {
            return PunishmentResult.fail("Refusing to IP-ban loopback address (" + normIp
                    + "). Set allow_loopback_ipban = true in config/moderation.toml to override.");
        }
        long now = System.currentTimeMillis();
        CachedPunishment existing = ACTIVE_IP_MUTES.get(normIp);
        if (existing != null && !existing.isExpired(now) && !overrideExisting) {
            return PunishmentResult.fail("IP " + normIp + " is already muted (#" + existing.id() + "). Pass --override to replace it.");
        }
        String safeReason = (reason == null || reason.isBlank()) ? ModerationConfig.get().defaultMuteReason() : reason.trim();
        PunishmentType type = durationMs > 0L ? PunishmentType.TEMPMUTEIP : PunishmentType.MUTEIP;
        long expiresAt = durationMs > 0L ? now + durationMs : 0L;
        boolean silent = visibility != PunishmentFlagParser.Visibility.PUBLIC;
        boolean extraSilent = visibility == PunishmentFlagParser.Visibility.EXTRA_SILENT;
        String safeName = (targetName == null || targetName.isBlank()) ? normIp : targetName;

        EssentialsDatabase.revokeActiveIpMuteSync(normIp, actorName, "Overridden", now);
        long id = EssentialsDatabase.insertPunishmentSync(
                type.name(), targetUuid, safeName, normIp, actorUuid, actorName,
                safeReason, now, expiresAt, true, null, templateId, silent, true
        );
        ACTIVE_IP_MUTES.put(normIp, new CachedPunishment(
                id, type, targetUuid, safeName, normIp, actorName, safeReason, now, expiresAt, templateId
        ));
        sendWebhookAudit(type.name(), safeName + " (" + normIp + ")", actorName, safeReason, expiresAt, now, 0xFFCC33, extraSilent);
        if (targetUuid != null) {
            DiscordBridgeService.syncMuteToDiscord(targetUuid, expiresAt, safeReason);
        }
        if (server != null && ModerationConfig.get().notifyTargetOnMute()) {
            String durLabel = formatDurationLabel(expiresAt, now);
            for (ServerPlayer online : server.getPlayerList().getPlayers()) {
                if (IpMatcher.matches(normIp, online.getIpAddress())) {
                    MessageUtil.send(online, "&cYou have been IP-muted (" + durLabel + "): &f" + safeReason);
                }
            }
        }
        return PunishmentResult.success(id, type, expiresAt, safeReason, null);
    }

    public static void unmutePlayer(UUID targetUuid, String targetName, String actorName) {
        unmutePlayer(targetUuid, targetName, actorName, null, PunishmentFlagParser.Visibility.PUBLIC);
    }

    public static boolean unmutePlayer(
            UUID targetUuid,
            String targetName,
            String actorName,
            String reason,
            PunishmentFlagParser.Visibility visibility
    ) {
        long now = System.currentTimeMillis();
        String safeReason = (reason == null || reason.isBlank()) ? "Unmuted" : reason.trim();
        int revoked = EssentialsDatabase.revokeActivePunishmentsByUuidWithReasonSync(
                targetUuid, actorName, safeReason, now, "MUTE", "TEMPMUTE");
        boolean hadCache = ACTIVE_MUTES.remove(targetUuid) != null;
        boolean extraSilent = visibility == PunishmentFlagParser.Visibility.EXTRA_SILENT;
        sendWebhookAudit("UNMUTE", targetName, actorName, safeReason, 0L, now, 0x55FF55, extraSilent);
        DiscordBridgeService.syncUnmuteToDiscord(targetUuid);
        return revoked > 0 || hadCache;
    }

    public static boolean unmuteIp(
            String ipOrPattern,
            String actorName,
            String reason,
            PunishmentFlagParser.Visibility visibility
    ) {
        String normIp = IpMatcher.normalize(ipOrPattern);
        long now = System.currentTimeMillis();
        String safeReason = (reason == null || reason.isBlank()) ? "IP unmuted" : reason.trim();
        CachedPunishment removed = ACTIVE_IP_MUTES.remove(normIp);
        int dbCount = EssentialsDatabase.revokeActiveIpMuteSync(normIp, actorName, safeReason, now);
        boolean extraSilent = visibility == PunishmentFlagParser.Visibility.EXTRA_SILENT;
        sendWebhookAudit("UNMUTEIP", normIp, actorName, safeReason, 0L, now, 0x55FF55, extraSilent);
        return removed != null || dbCount > 0;
    }

    public static PunishmentResult executeWarn(
            MinecraftServer server,
            GameProfile profile,
            String targetIp,
            UUID actorUuid,
            String actorName,
            String reason,
            long durationMs,
            String templateId,
            PunishmentFlagParser.Visibility visibility
    ) {
        long now = System.currentTimeMillis();
        ModerationConfig.ModerationSnapshot cfg = ModerationConfig.get();
        String safeReason = (reason == null || reason.isBlank()) ? cfg.defaultWarnReason() : reason.trim();
        long effectiveDuration = durationMs > 0L ? durationMs : cfg.defaultWarnExpiryMs();
        PunishmentType type = effectiveDuration > 0L ? PunishmentType.TEMPWARN : PunishmentType.WARN;
        long expiresAt = effectiveDuration > 0L ? now + effectiveDuration : 0L;
        boolean silent = visibility != PunishmentFlagParser.Visibility.PUBLIC;
        boolean extraSilent = visibility == PunishmentFlagParser.Visibility.EXTRA_SILENT;

        long id = EssentialsDatabase.insertPunishmentSync(
                type.name(), profile.getId(), profile.getName(), targetIp, actorUuid, actorName,
                safeReason, now, expiresAt, true, null, templateId, silent, false
        );
        sendWebhookAudit(type.name(), profile.getName(), actorName, safeReason, expiresAt, now, 0xFFEE55, extraSilent);

        if (server != null) {
            ServerPlayer online = server.getPlayerList().getPlayer(profile.getId());
            if (online != null) {
                MessageUtil.send(online, "&eYou have been warned by &f" + actorName + "&e: &f" + safeReason
                        + (expiresAt > 0L ? " &7(expires in " + PunishmentDurationParser.formatRemaining(expiresAt, now) + ")" : ""));
            }
        }

        List<EssentialsDatabase.PunishmentRecord> activeWarns = EssentialsDatabase.loadActiveWarningsSync(profile.getId(), now);
        Optional<ModerationPolicyEngine.WarningActionRule> matchedRule =
                ModerationPolicyEngine.matchWarningAction(cfg.warningActions(), activeWarns.size());
        String autoSummary = null;
        if (matchedRule.isPresent()) {
            ModerationPolicyEngine.WarningActionRule rule = matchedRule.get();
            PunishmentType actionType = rule.type();
            if (actionType == PunishmentType.KICK && server != null) {
                ServerPlayer online = server.getPlayerList().getPlayer(profile.getId());
                executeKickRecord(profile.getId(), profile.getName(), null, "AutoMod", rule.reason(), null, visibility);
                if (online != null) {
                    online.connection.disconnect(ColorUtils.format(formatKickScreen(rule.reason(), "AutoMod")));
                }
            } else if (actionType.isMute()) {
                executeMute(profile.getId(), profile.getName(), targetIp, null, "AutoMod",
                        rule.reason(), rule.durationMs(), null, visibility, true);
            } else if (actionType.isBan()) {
                executeBan(server, profile, targetIp, null, "AutoMod",
                        rule.reason(), rule.durationMs(), null, visibility, true);
            }
            if (cfg.clearWarnsAfterAction()) {
                EssentialsDatabase.revokeAllWarningsSync(profile.getId(), "AutoMod", "Cleared after escalation", now);
            }
            autoSummary = actionType.displayName()
                    + (rule.durationMs() > 0L ? " (" + PunishmentDurationParser.formatDuration(rule.durationMs()) + ")" : "");
        }
        return PunishmentResult.success(id, type, expiresAt, safeReason, autoSummary);
    }

    public static void applyRollbackSideEffects(
            MinecraftServer server,
            List<EssentialsDatabase.PunishmentRecord> rolledBack
    ) {
        if (rolledBack == null || rolledBack.isEmpty()) {
            return;
        }
        for (EssentialsDatabase.PunishmentRecord rec : rolledBack) {
            PunishmentType type = PunishmentType.fromDb(rec.punishmentType());
            if (type == PunishmentType.BAN || type == PunishmentType.TEMPBAN) {
                if (rec.targetUuid() != null) {
                    ACTIVE_BANS.remove(rec.targetUuid());
                    if (server != null) {
                        server.getPlayerList().getBans().remove(new GameProfile(rec.targetUuid(), rec.targetName()));
                    }
                    DiscordBridgeService.syncUnbanToDiscord(rec.targetUuid());
                }
            } else if (type == PunishmentType.BANIP || type == PunishmentType.TEMPBANIP) {
                if (rec.targetIp() != null) {
                    String norm = IpMatcher.normalize(rec.targetIp());
                    ACTIVE_IP_BANS.remove(norm);
                    if (server != null && !IpMatcher.isWildcard(norm)) {
                        server.getPlayerList().getIpBans().remove(norm);
                    }
                }
            } else if (type == PunishmentType.MUTE || type == PunishmentType.TEMPMUTE) {
                if (rec.targetUuid() != null) {
                    ACTIVE_MUTES.remove(rec.targetUuid());
                    DiscordBridgeService.syncUnmuteToDiscord(rec.targetUuid());
                }
            } else if (type == PunishmentType.MUTEIP || type == PunishmentType.TEMPMUTEIP) {
                if (rec.targetIp() != null) {
                    ACTIVE_IP_MUTES.remove(IpMatcher.normalize(rec.targetIp()));
                }
            }
        }
        if (server != null) {
            try {
                server.getPlayerList().getBans().save();
                server.getPlayerList().getIpBans().save();
            } catch (IOException ex) {
                LOGGER.warn("[RareCandyEssentials] Failed saving vanilla ban lists after rollback: {}", ex.getMessage());
            }
        }
    }

    public static Optional<String> checkLoginBanByIdentity(UUID uuid, String username, String ip, long nowMs) {
        Optional<CachedPunishment> banOpt = getActiveBanCached(uuid, nowMs);
        if (banOpt.isPresent()) {
            CachedPunishment ban = banOpt.get();
            return Optional.of(formatBanScreen(ban.id(), ban.type(), ban.reason(), ban.actorName(), ban.expiresAtMs(), nowMs));
        }
        if (username != null && !username.isBlank()) {
            String lowerName = username.trim().toLowerCase(Locale.ROOT);
            for (CachedPunishment ban : ACTIVE_BANS.values()) {
                if (ban.isExpired(nowMs)) {
                    continue;
                }
                if (ban.targetName() != null && ban.targetName().trim().toLowerCase(Locale.ROOT).equals(lowerName)) {
                    return Optional.of(formatBanScreen(ban.id(), ban.type(), ban.reason(), ban.actorName(), ban.expiresAtMs(), nowMs));
                }
            }
        }
        if (ip != null && !ip.isBlank() && !isIpAllowlisted(uuid, username)) {
            Optional<CachedPunishment> ipBanOpt = getActiveIpBanCached(ip, nowMs);
            if (ipBanOpt.isPresent()) {
                CachedPunishment ban = ipBanOpt.get();
                return Optional.of(formatBanScreen(ban.id(), ban.type(), ban.reason(), ban.actorName(), ban.expiresAtMs(), nowMs));
            }
        }
        return Optional.empty();
    }

    public static Optional<String> checkLoginBan(ServerPlayer player, long nowMs) {
        if (player == null) {
            return Optional.empty();
        }
        if (LOCKDOWN_ENABLED.get() && !EssentialsPermissions.hasBypass(player, EssentialsPermissions.MOD_LOCKDOWN_BYPASS)) {
            return Optional.of(formatLockdownScreen(LOCKDOWN_REASON.get()));
        }
        String username = player.getGameProfile().getName();
        String ip = player.getIpAddress();
        Optional<String> identityBan = checkLoginBanByIdentity(player.getUUID(), username, ip, nowMs);
        if (identityBan.isPresent()) {
            return identityBan;
        }
        ModerationConfig.ModerationSnapshot cfg = ModerationConfig.get();
        if (cfg.checkVanillaBanlistOnLogin() && player.getServer() != null) {
            UserBanList userBans = player.getServer().getPlayerList().getBans();
            if (userBans.isBanned(player.getGameProfile())) {
                UserBanListEntry entry = userBans.get(player.getGameProfile());
                long exp = (entry != null && entry.getExpires() != null) ? entry.getExpires().getTime() : 0L;
                String rsn = entry != null && entry.getReason() != null ? entry.getReason() : cfg.defaultBanReason();
                String src = entry != null && entry.getSource() != null ? entry.getSource() : "Console";
                return Optional.of(formatBanScreen(0L, exp > 0L ? PunishmentType.TEMPBAN : PunishmentType.BAN, rsn, src, exp, nowMs));
            }
            if (ip != null && !ip.isBlank() && !isIpAllowlisted(player.getUUID(), username)) {
                IpBanList ipBans = player.getServer().getPlayerList().getIpBans();
                if (ipBans.isBanned(ip)) {
                    IpBanListEntry entry = ipBans.get(ip);
                    long exp = (entry != null && entry.getExpires() != null) ? entry.getExpires().getTime() : 0L;
                    String rsn = entry != null && entry.getReason() != null ? entry.getReason() : cfg.defaultIpBanReason();
                    String src = entry != null && entry.getSource() != null ? entry.getSource() : "Console";
                    return Optional.of(formatBanScreen(0L, exp > 0L ? PunishmentType.TEMPBANIP : PunishmentType.BANIP, rsn, src, exp, nowMs));
                }
            }
        }
        return Optional.empty();
    }

    public static void sweepExpiredMutes(long nowMs) {
        for (Map.Entry<UUID, ActiveMute> entry : ACTIVE_MUTES.entrySet()) {
            if (entry.getValue().isExpired(nowMs)) {
                UUID uuid = entry.getKey();
                ACTIVE_MUTES.remove(uuid, entry.getValue());
                if (DatabaseManager.isAvailable()) {
                    DatabaseManager.runAsyncDbTask(() ->
                            EssentialsDatabase.revokeActivePunishmentsByUuidWithReasonSync(
                                    uuid, "expired", "Expired", nowMs, "MUTE", "TEMPMUTE"));
                }
            }
        }
        for (Map.Entry<String, CachedPunishment> entry : ACTIVE_IP_MUTES.entrySet()) {
            if (entry.getValue().isExpired(nowMs)) {
                ACTIVE_IP_MUTES.remove(entry.getKey(), entry.getValue());
                deactivateAsync(entry.getValue().id(), nowMs);
            }
        }
        for (Map.Entry<UUID, CachedPunishment> entry : ACTIVE_BANS.entrySet()) {
            if (entry.getValue().isExpired(nowMs)) {
                ACTIVE_BANS.remove(entry.getKey(), entry.getValue());
                deactivateAsync(entry.getValue().id(), nowMs);
            }
        }
        for (Map.Entry<String, CachedPunishment> entry : ACTIVE_IP_BANS.entrySet()) {
            if (entry.getValue().isExpired(nowMs)) {
                ACTIVE_IP_BANS.remove(entry.getKey(), entry.getValue());
                deactivateAsync(entry.getValue().id(), nowMs);
            }
        }
    }

    public static String formatBanScreen(String reason, long expiresAtMs, long nowMs) {
        PunishmentType type = expiresAtMs > 0L ? PunishmentType.TEMPBAN : PunishmentType.BAN;
        return formatBanScreen(0L, type, reason, "Console", expiresAtMs, nowMs);
    }

    public static String formatBanScreen(
            long id,
            PunishmentType type,
            String reason,
            String actorName,
            long expiresAtMs,
            long nowMs
    ) {
        ModerationConfig.ModerationSnapshot cfg = ModerationConfig.get();
        String template;
        if (type == PunishmentType.BANIP) {
            template = cfg.screens().ipBanScreen();
        } else if (type == PunishmentType.TEMPBANIP) {
            template = cfg.screens().tempIpBanScreen();
        } else if (type == PunishmentType.TEMPBAN) {
            template = cfg.screens().tempBanScreen();
        } else {
            template = cfg.screens().banScreen();
        }
        return ModerationPolicyEngine.render(template, Map.of(
                "id", id > 0L ? String.valueOf(id) : "-",
                "server", cfg.serverName(),
                "reason", reason != null ? reason : cfg.defaultBanReason(),
                "actor", actorName != null ? actorName : "Console",
                "duration", formatDurationLabel(expiresAtMs, nowMs),
                "remaining", PunishmentDurationParser.formatRemaining(expiresAtMs, nowMs),
                "expires", ModerationPolicyEngine.formatExpiryTimestamp(expiresAtMs)
        ));
    }

    public static String formatKickScreen(String reason, String actorName) {
        ModerationConfig.ModerationSnapshot cfg = ModerationConfig.get();
        return ModerationPolicyEngine.render(cfg.screens().kickScreen(), Map.of(
                "server", cfg.serverName(),
                "reason", reason != null ? reason : cfg.defaultKickReason(),
                "actor", actorName != null ? actorName : "Console"
        ));
    }

    public static String formatLockdownScreen(String reason) {
        ModerationConfig.ModerationSnapshot cfg = ModerationConfig.get();
        return ModerationPolicyEngine.render(cfg.screens().lockdownScreen(), Map.of(
                "server", cfg.serverName(),
                "reason", reason != null ? reason : cfg.lockdownReason()
        ));
    }

    public static void broadcastIfEnabled(String message) {
        if (ModerationConfig.get().broadcastPunishments()) {
            MessageUtil.broadcast(message);
        }
    }

    public static void broadcastPunishment(
            MinecraftServer server,
            String bodyMessage,
            String hoverTooltip,
            PunishmentFlagParser.Visibility visibility
    ) {
        ModerationConfig.ModerationSnapshot cfg = ModerationConfig.get();
        String prefix = (visibility == PunishmentFlagParser.Visibility.SILENT
                || visibility == PunishmentFlagParser.Visibility.EXTRA_SILENT)
                ? cfg.broadcasts().silentPrefix()
                : "";
        Component plain = ColorUtils.format(prefix + bodyMessage);
        Component withHover = attachHover(plain, hoverTooltip);

        if (server != null) {
            server.sendSystemMessage(plain);
            if (visibility == PunishmentFlagParser.Visibility.EXTRA_SILENT) {
                return;
            }
            if (visibility == PunishmentFlagParser.Visibility.PUBLIC && !cfg.broadcastPunishments()) {
                return;
            }
            for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
                if (visibility == PunishmentFlagParser.Visibility.SILENT
                        && !EssentialsPermissions.hasBypass(viewer, EssentialsPermissions.MOD_NOTIFY_SILENT)) {
                    continue;
                }
                boolean canHover = EssentialsPermissions.hasBypass(viewer, EssentialsPermissions.MOD_HOVER_TEXT);
                MessageUtil.send(viewer, canHover ? withHover : plain);
            }
        }
    }

    public static Component attachHover(Component base, String hoverText) {
        if (base == null || hoverText == null || hoverText.isBlank()) {
            return base;
        }
        MutableComponent copy = base.copy();
        Style style = copy.getStyle().withHoverEvent(new HoverEvent(
                HoverEvent.Action.SHOW_TEXT,
                ColorUtils.format(hoverText)
        ));
        copy.setStyle(style);
        return copy;
    }

    public static void sendWebhookAudit(
            String action,
            String target,
            String actor,
            String reason,
            long expiresAtMs,
            long nowMs,
            int colorRgb
    ) {
        sendWebhookAudit(action, target, actor, reason, expiresAtMs, nowMs, colorRgb, false);
    }

    public static void sendWebhookAudit(
            String action,
            String target,
            String actor,
            String reason,
            long expiresAtMs,
            long nowMs,
            int colorRgb,
            boolean extraSilent
    ) {
        if (extraSilent) {
            return;
        }
        EssentialsConfig.ConfigSnapshot config = EssentialsConfig.get();
        String duration = expiresAtMs > 0L ? PunishmentDurationParser.formatRemaining(expiresAtMs, nowMs) : "Permanent/Instant";
        if (DiscordBridgeService.relayModeration(action, target, actor, reason, duration, colorRgb, false)) {
            return;
        }
        String webhookUrl = DiscordBridgeService.isBridgeEnabled()
                && DiscordWebhookHelper.isValidHttpsUrl(DiscordConfig.get().moderationWebhookUrl())
                ? DiscordConfig.get().moderationWebhookUrl()
                : (config.moderationWebhookEnabled() ? config.moderationWebhookUrl() : "");
        if (!DiscordWebhookHelper.isValidHttpsUrl(webhookUrl)) {
            return;
        }
        DiscordWebhookHelper.sendEmbedAsync(
                webhookUrl,
                "RareCandyEssentials",
                action,
                "Moderation action recorded.",
                colorRgb,
                "RareCandyEssentials Audit",
                Instant.ofEpochMilli(nowMs),
                List.of(
                        new DiscordWebhookHelper.EmbedField("Target", target != null ? target : "unknown", true),
                        new DiscordWebhookHelper.EmbedField("Actor", actor != null ? actor : "Console", true),
                        new DiscordWebhookHelper.EmbedField("Duration", duration, true),
                        new DiscordWebhookHelper.EmbedField("Reason", reason != null ? reason : "", false)
                )
        );
    }

    public static String formatDurationLabel(long expiresAtMs, long nowMs) {
        return expiresAtMs > 0L ? PunishmentDurationParser.formatRemaining(expiresAtMs, nowMs) : "Permanent";
    }

    public static int getActiveMuteCount() {
        return ACTIVE_MUTES.size() + ACTIVE_IP_MUTES.size();
    }

    public static int getActiveBanCount() {
        return ACTIVE_BANS.size() + ACTIVE_IP_BANS.size();
    }

    public static void unloadPlayer(UUID uuid) {
        if (uuid != null) {
            TOGGLECHAT_HIDDEN.remove(uuid);
        }
    }

    public static void clearAll() {
        ACTIVE_BANS.clear();
        ACTIVE_IP_BANS.clear();
        ACTIVE_MUTES.clear();
        ACTIVE_IP_MUTES.clear();
        LOCKDOWN_ENABLED.set(false);
        CHAT_MUTED.set(false);
        TOGGLECHAT_HIDDEN.clear();
    }

    private static Object getLuckPermsInstance() {
        try {
            Class<?> provider = Class.forName("net.luckperms.api.LuckPermsProvider");
            return provider.getMethod("get").invoke(null);
        } catch (ReflectiveOperationException | IllegalStateException ex) {
            return null;
        }
    }

    public static int getLuckPermsPrimaryGroupWeight(UUID uuid) {
        if (uuid == null) {
            return 0;
        }
        try {
            Object lp = getLuckPermsInstance();
            if (lp == null) {
                return 0;
            }
            Object userManager = lp.getClass().getMethod("getUserManager").invoke(lp);
            Object user = userManager.getClass().getMethod("getUser", UUID.class).invoke(userManager, uuid);
            if (user == null) {
                return 0;
            }
            Object primaryObj = user.getClass().getMethod("getPrimaryGroup").invoke(user);
            if (!(primaryObj instanceof String primary) || primary.isBlank()) {
                return 0;
            }
            Object groupManager = lp.getClass().getMethod("getGroupManager").invoke(lp);
            Object group = groupManager.getClass().getMethod("getGroup", String.class).invoke(groupManager, primary);
            if (group == null) {
                return 0;
            }
            Object weightOpt = group.getClass().getMethod("getWeight").invoke(group);
            if (weightOpt instanceof java.util.OptionalInt optInt && optInt.isPresent()) {
                return optInt.getAsInt();
            }
            return 0;
        } catch (ReflectiveOperationException | IllegalStateException ex) {
            LOGGER.debug("[RareCandyEssentials] LuckPerms weight lookup unavailable for {}: {}", uuid, ex.getMessage());
            return 0;
        }
    }

    public static String getLuckPermsPrimaryGroupName(UUID uuid) {
        if (uuid == null) {
            return "default";
        }
        try {
            Object lp = getLuckPermsInstance();
            if (lp == null) {
                return "default";
            }
            Object userManager = lp.getClass().getMethod("getUserManager").invoke(lp);
            Object user = userManager.getClass().getMethod("getUser", UUID.class).invoke(userManager, uuid);
            if (user == null) {
                return "default";
            }
            Object primaryObj = user.getClass().getMethod("getPrimaryGroup").invoke(user);
            return primaryObj instanceof String s && !s.isBlank() ? s.toLowerCase(Locale.ROOT) : "default";
        } catch (ReflectiveOperationException | IllegalStateException ex) {
            return "default";
        }
    }

    public static List<String> getLuckPermsGroupNames(UUID uuid) {
        List<String> groups = new ArrayList<>();
        if (uuid == null) {
            return groups;
        }
        try {
            Object lp = getLuckPermsInstance();
            if (lp == null) {
                return groups;
            }
            Object userManager = lp.getClass().getMethod("getUserManager").invoke(lp);
            Object user = userManager.getClass().getMethod("getUser", UUID.class).invoke(userManager, uuid);
            if (user == null) {
                return groups;
            }
            Object queryOpts = lp.getClass().getMethod("getContextManager").invoke(lp);
            Method staticOpts = queryOpts.getClass().getMethod("getStaticQueryOptions");
            Object opts = staticOpts.invoke(queryOpts);
            Object inherited = user.getClass().getMethod("getInheritedGroups", opts.getClass().getInterfaces().length > 0
                    ? opts.getClass().getInterfaces()[0]
                    : opts.getClass()).invoke(user, opts);
            if (inherited instanceof Collection<?> col) {
                for (Object g : col) {
                    if (g == null) {
                        continue;
                    }
                    Object name = g.getClass().getMethod("getName").invoke(g);
                    if (name instanceof String s && !s.isBlank()) {
                        groups.add(s.toLowerCase(Locale.ROOT));
                    }
                }
            }
        } catch (ReflectiveOperationException | IllegalStateException ex) {
            LOGGER.debug("[RareCandyEssentials] LuckPerms group list unavailable for {}: {}", uuid, ex.getMessage());
        }
        String primary = getLuckPermsPrimaryGroupName(uuid);
        if (!groups.contains(primary)) {
            groups.add(primary);
        }
        return groups;
    }
}
