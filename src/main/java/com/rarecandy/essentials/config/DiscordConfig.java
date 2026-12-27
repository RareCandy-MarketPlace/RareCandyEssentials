package com.rarecandy.essentials.config;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.mojang.logging.LogUtils;
import com.rarecandy.essentials.discord.DiscordAvatarResolver;
import com.rarecandy.essentials.discord.DiscordConsolePermissionPolicy;
import org.slf4j.Logger;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

public final class DiscordConfig {

    public static final String DISCORD_FILE_NAME = "discord.toml";

    public static final List<String> DEFAULT_CONSOLE_FILTER_PATTERNS = List.of(
            "Can't keep up!",
            "moved too quickly!",
            "moved wrongly!",
            "Fetching packet for removed entity"
    );

    public static final List<String> DEFAULT_GLOBAL_BLOCKED_COMMANDS = List.of(
            "op",
            "deop",
            "stop"
    );

    public static final List<String> DEPRECATED_PATHS = List.of(
            "console_commands.allowed_role_ids",
            "console_commands.blocked_commands"
    );

    private static final Set<String> SKIP_MERGE_SECTIONS = Set.of(
            "linking_and_rewards.group_role_map",
            "console_commands.role_permissions"
    );

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final AtomicReference<DiscordSnapshot> SNAPSHOT = new AtomicReference<>(DiscordSnapshot.defaults());
    private static volatile Set<String> DEBUG_CATEGORIES = Set.of();

    public static Set<String> getDebugCategories() {
        return DEBUG_CATEGORIES;
    }

    public static boolean isDebugCategoryEnabled(String category) {
        if (category == null || category.isBlank()) {
            return false;
        }
        return DEBUG_CATEGORIES.contains(category.trim().toUpperCase(Locale.ROOT));
    }

    public static void setDebugCategoriesForTest(Set<String> categories) {
        java.util.Set<String> norm = new java.util.LinkedHashSet<>();
        if (categories != null) {
            for (String c : categories) {
                if (c != null && !c.isBlank()) {
                    norm.add(c.trim().toUpperCase(Locale.ROOT));
                }
            }
        }
        DEBUG_CATEGORIES = Collections.unmodifiableSet(norm);
    }

    public record TextChannelUpdater(
            String channelId,
            int intervalSeconds,
            String topicFormat,
            String shutdownTopicFormat
    ) {
        public TextChannelUpdater {
            channelId = channelId == null ? "" : channelId.trim();
            intervalSeconds = Math.max(600, Math.min(86400, intervalSeconds));
            topicFormat = topicFormat == null ? "" : topicFormat;
            shutdownTopicFormat = shutdownTopicFormat == null ? "" : shutdownTopicFormat.trim();
        }
    }

    public record VoiceChannelUpdater(
            String channelId,
            int intervalSeconds,
            String nameFormat,
            String shutdownNameFormat
    ) {
        public VoiceChannelUpdater {
            channelId = channelId == null ? "" : channelId.trim();
            intervalSeconds = Math.max(600, Math.min(86400, intervalSeconds));
            nameFormat = nameFormat == null ? "" : nameFormat;
            shutdownNameFormat = shutdownNameFormat == null ? "" : shutdownNameFormat.trim();
        }
    }

    private DiscordConfig() {
    }

    public static DiscordSnapshot get() {
        return SNAPSHOT.get();
    }

    public static DiscordSnapshot load(Path configRootDir) {
        Path baseDir = EssentialsConfig.resolveModDir(configRootDir);
        TomlConfigLoader.ensureDirectories(baseDir);
        boolean autoUpgrade = EssentialsConfig.get().automaticConfigurationUpgrade();
        ConnectionsConfig.ConnectionsSnapshot connections = ConnectionsConfig.load(configRootDir, autoUpgrade);
        Path file = resolveDiscordFile(configRootDir);
        boolean userHasGlobalBlocked = false;
        CommentedConfig preMergeCfg = null;
        if (Files.exists(file)) {
            try {
                String existingText = Files.readString(file, StandardCharsets.UTF_8);
                if (!existingText.isBlank()) {
                    preMergeCfg = TomlConfigLoader.parseString(existingText, file.toString());
                    userHasGlobalBlocked = preMergeCfg.contains(List.of("console_commands", "global_blocked_commands"));
                }
            } catch (Exception ex) {
                LOGGER.debug("[RareCandyEssentials] Deferring invalid '{}' to TomlConfigLoader recovery: {}",
                        file.getFileName(), ex.getMessage());
            }
        }
        CommentedConfig cfg = TomlConfigLoader.load(
                file,
                "config/" + DISCORD_FILE_NAME,
                TomlConfigLoader.backupsDir(baseDir),
                SKIP_MERGE_SECTIONS,
                DEPRECATED_PATHS,
                autoUpgrade
        );
        if (preMergeCfg != null) {
            List<String> migratedSecrets = ConnectionsConfig.migrateDiscordSecretsIfPresent(
                    configRootDir, file, cfg, preMergeCfg);
            if (!migratedSecrets.isEmpty()) {
                connections = ConnectionsConfig.get();
            }
            boolean dirty = false;
            if (!userHasGlobalBlocked && preMergeCfg.contains(List.of("console_commands", "blocked_commands"))) {
                List<String> legacyBlocked = TomlConfigLoader.getStringList(
                        preMergeCfg, List.of("console_commands", "blocked_commands"), List.of());
                cfg.set(List.of("console_commands", "global_blocked_commands"), new ArrayList<>(legacyBlocked));
                userHasGlobalBlocked = true;
                dirty = true;
            }
            Map<String, List<String>> existingRolePerms = readStringListMap(cfg, List.of("console_commands", "role_permissions"));
            if (existingRolePerms.isEmpty() && preMergeCfg.contains(List.of("console_commands", "allowed_role_ids"))) {
                List<String> legacyRoles = TomlConfigLoader.getStringList(
                        preMergeCfg, List.of("console_commands", "allowed_role_ids"), List.of());
                CommentedConfig migrated = TomlConfigLoader.newOrderedConfig();
                for (String roleId : legacyRoles) {
                    if (roleId != null && !roleId.isBlank()) {
                        migrated.set(List.of(roleId.trim()), new ArrayList<>(List.of("*")));
                    }
                }
                cfg.set(List.of("console_commands", "role_permissions"), migrated);
                dirty = true;
            }
            if (dirty) {
                TomlConfigLoader.save(file, cfg);
            }
        }
        List<String> debugCats = TomlConfigLoader.getStringList(cfg, List.of("debug", "categories"), List.of());
        setDebugCategoriesForTest(new java.util.LinkedHashSet<>(debugCats));
        RawDiscordConfig raw = fromToml(cfg, connections, userHasGlobalBlocked);
        DiscordSnapshot snapshot = DiscordSnapshot.fromRaw(raw);
        SNAPSHOT.set(snapshot);
        return snapshot;
    }

    public static boolean save(Path configRootDir, DiscordSnapshot s) {
        if (configRootDir == null || s == null) {
            return false;
        }
        Path baseDir = EssentialsConfig.resolveModDir(configRootDir);
        TomlConfigLoader.ensureDirectories(baseDir);
        ConnectionsConfig.ConnectionsSnapshot currentConn = ConnectionsConfig.load(configRootDir, true);
        ConnectionsConfig.ConnectionsSnapshot updatedConn = currentConn.withDiscordSecrets(
                s.botToken(),
                s.chatWebhookUrl(),
                s.staffWebhookUrl(),
                s.moderationWebhookUrl()
        );
        ConnectionsConfig.save(configRootDir, updatedConn);

        Path file = resolveDiscordFile(configRootDir);
        CommentedConfig cfg = TomlConfigLoader.load(
                file, "config/" + DISCORD_FILE_NAME, TomlConfigLoader.backupsDir(baseDir), SKIP_MERGE_SECTIONS);
        applyToToml(cfg, s);
        boolean ok = TomlConfigLoader.save(file, cfg);
        if (ok) {
            SNAPSHOT.set(s);
        }
        return ok;
    }

    private static void applyToToml(CommentedConfig cfg, DiscordSnapshot s) {
        cfg.set(List.of("connection", "enabled"), s.enabled());
        cfg.set(List.of("connection", "guild_id"), s.guildId());

        cfg.set(List.of("channels", "chat_channel_id"), s.chatChannelId());
        cfg.set(List.of("channels", "staff_chat_channel_id"), s.staffChatChannelId());
        cfg.set(List.of("channels", "console_channel_id"), s.consoleChannelId());
        cfg.set(List.of("channels", "moderation_channel_id"), s.moderationChannelId());
        cfg.set(List.of("channels", "link_channel_id"), s.linkChannelId());

        cfg.set(List.of("avatar_provider", "online_uuid_template"), s.avatarOnlineUuidTemplate());
        cfg.set(List.of("avatar_provider", "offline_name_template"), s.avatarOfflineNameTemplate());
        cfg.set(List.of("avatar_provider", "default_url"), s.avatarDefaultUrl());

        cfg.set(List.of("chat_and_commands", "relay_chat_mc_to_discord"), s.relayChatMcToDiscord());
        cfg.set(List.of("chat_and_commands", "relay_chat_discord_to_mc"), s.relayChatDiscordToMc());
        cfg.set(List.of("chat_and_commands", "log_discord_chat_to_console"), s.logDiscordChatToConsole());
        cfg.set(List.of("chat_and_commands", "relay_staff_chat"), s.relayStaffChat());
        cfg.set(List.of("chat_and_commands", "relay_helpop"), s.relayHelpOp());
        cfg.set(List.of("chat_and_commands", "sanitize_everyone_here"), s.sanitizeEveryoneHereMentions());
        cfg.set(List.of("chat_and_commands", "delay_millis"), s.discordToMcDelayMillis());
        cfg.set(List.of("chat_and_commands", "content_filters"), new ArrayList<>(s.discordToMcContentFilters()));
        cfg.set(List.of("chat_and_commands", "discord_to_mc_format"), s.discordToMcFormat());
        cfg.set(List.of("chat_and_commands", "discord_staff_to_mc_format"), s.discordStaffToMcFormat());
        cfg.set(List.of("chat_and_commands", "show_reply_tag"), s.showReplyTag());
        cfg.set(List.of("chat_and_commands", "show_attachments"), s.showAttachments());
        cfg.set(List.of("chat_and_commands", "command_prefix"), s.discordCommandPrefix());
        cfg.set(List.of("chat_and_commands", "chat_commands_enabled"), s.discordChatCommandsEnabled());
        cfg.set(List.of("chat_and_commands", "allow_chat_commands_in_staff_channel"), s.allowChatCommandsInStaffChannel());
        cfg.set(List.of("chat_and_commands", "mc_to_discord_bot_format"), s.mcToDiscordBotFormat());
        cfg.set(List.of("chat_and_commands", "mc_to_discord_webhook_name_format"), s.mcToDiscordWebhookNameFormat());
        cfg.set(List.of("chat_and_commands", "mc_to_discord_staff_format"), s.mcToDiscordStaffFormat());

        cfg.set(List.of("events", "relay_join_quit"), s.relayJoinQuit());
        cfg.set(List.of("events", "relay_deaths"), s.relayDeaths());
        cfg.set(List.of("events", "relay_advancements"), s.relayAdvancements());
        cfg.set(List.of("events", "relay_server_start_stop"), s.relayServerStartStop());
        cfg.set(List.of("events", "first_join_embed_color"), s.firstJoinEmbedColor());
        cfg.set(List.of("events", "join_embed_color"), s.joinEmbedColor());
        cfg.set(List.of("events", "leave_embed_color"), s.leaveEmbedColor());
        cfg.set(List.of("events", "ignore_if_left_within_ms"), s.ignoreIfLeftWithinMs());
        cfg.set(List.of("events", "send_fake_join_leave_on_vanish"), s.sendFakeJoinLeaveOnVanish());
        cfg.set(List.of("events", "send_for_vanished_players"), s.sendForVanishedPlayers());

        cfg.set(List.of("console_relay", "enabled"), s.consoleRelayEnabled());
        cfg.set(List.of("console_relay", "admin_role_ids"), new ArrayList<>(s.consoleAdminRoleIds()));
        cfg.set(List.of("console_relay", "batch_interval_millis"), s.consoleBatchIntervalMillis());
        cfg.set(List.of("console_relay", "filter_duplicate_exceptions_minutes"), s.consoleDuplicateExceptionMinutes());
        cfg.set(List.of("console_relay", "edit_last_console_message"), s.consoleEditLastMessage());
        cfg.set(List.of("console_relay", "filter_patterns"), new ArrayList<>(s.consoleFilterPatterns()));

        cfg.set(List.of("console_commands", "enabled"), s.consoleCommandsEnabled());
        cfg.set(List.of("console_commands", "prefix"), s.consoleCommandsPrefix());
        cfg.set(List.of("console_commands", "allowed_channel_ids"), new ArrayList<>(s.consoleCommandsAllowedChannelIds()));
        cfg.set(List.of("console_commands", "global_blocked_commands"), new ArrayList<>(s.consoleCommandsGlobalBlockedCommands()));
        cfg.set(List.of("console_commands", "delete_command_message"), s.consoleCommandsDeleteMessage());
        cfg.set(List.of("console_commands", "reply_max_length"), s.consoleCommandsReplyMaxLength());
        CommentedConfig rolePermCfg = TomlConfigLoader.newOrderedConfig();
        for (Map.Entry<String, List<String>> e : s.consoleCommandsRolePermissions().entrySet()) {
            rolePermCfg.set(List.of(e.getKey()), new ArrayList<>(e.getValue()));
        }
        cfg.set(List.of("console_commands", "role_permissions"), rolePermCfg);

        cfg.set(List.of("presence_and_topic", "presence_enabled"), s.botPresenceEnabled());
        cfg.set(List.of("presence_and_topic", "presence_template"), s.botPresenceTemplate());
        cfg.set(List.of("presence_and_topic", "presence_update_seconds"), s.botPresenceUpdateSeconds());
        cfg.set(List.of("presence_and_topic", "topic_updater_enabled"), s.channelTopicUpdaterEnabled());
        cfg.set(List.of("presence_and_topic", "topic_interval_seconds"), s.channelTopicIntervalSeconds());
        cfg.set(List.of("presence_and_topic", "topic_template"), s.channelTopicTemplate());
        cfg.set(List.of("presence_and_topic", "offline_topic_template"), s.offlineTopicTemplate());

        List<CommentedConfig> textList = new ArrayList<>();
        for (TextChannelUpdater entry : s.textChannelUpdaters()) {
            CommentedConfig c = TomlConfigLoader.newOrderedConfig();
            c.set(List.of("channel_id"), entry.channelId());
            c.set(List.of("interval_seconds"), entry.intervalSeconds());
            c.set(List.of("topic_format"), entry.topicFormat());
            c.set(List.of("shutdown_topic_format"), entry.shutdownTopicFormat());
            textList.add(c);
        }
        cfg.set(List.of("channel_updater", "text_channels"), textList);

        List<CommentedConfig> voiceList = new ArrayList<>();
        for (VoiceChannelUpdater entry : s.voiceChannelUpdaters()) {
            CommentedConfig c = TomlConfigLoader.newOrderedConfig();
            c.set(List.of("channel_id"), entry.channelId());
            c.set(List.of("interval_seconds"), entry.intervalSeconds());
            c.set(List.of("name_format"), entry.nameFormat());
            c.set(List.of("shutdown_name_format"), entry.shutdownNameFormat());
            voiceList.add(c);
        }
        cfg.set(List.of("channel_updater", "voice_channels"), voiceList);

        cfg.set(List.of("linking_and_rewards", "link_code_expire_seconds"), s.linkCodeExpireSeconds());
        cfg.set(List.of("linking_and_rewards", "rewards_enabled"), s.linkRewardsEnabled());
        cfg.set(List.of("linking_and_rewards", "grant_type"), s.linkRewardGrantType());
        cfg.set(List.of("linking_and_rewards", "needs_online"), s.linkRewardNeedsOnline());
        cfg.set(List.of("linking_and_rewards", "reward_currency"), s.linkRewardCurrency());
        cfg.set(List.of("linking_and_rewards", "reward_amount"), s.linkRewardAmount());
        cfg.set(List.of("linking_and_rewards", "reward_kit"), s.linkRewardKit());
        cfg.set(List.of("linking_and_rewards", "online_role_id"), s.onlineRoleId());
        cfg.set(List.of("linking_and_rewards", "online_role_delay_ms"), s.onlineRoleDelayMs());
        cfg.set(List.of("linking_and_rewards", "online_role_give_to_vanished"), s.onlineRoleGiveToVanished());
        CommentedConfig roleMapCfg = TomlConfigLoader.newOrderedConfig();
        for (Map.Entry<String, String> e : s.luckPermsGroupToDiscordRoleMap().entrySet()) {
            roleMapCfg.set(List.of(e.getKey()), e.getValue());
        }
        cfg.set(List.of("linking_and_rewards", "group_role_map"), roleMapCfg);

        cfg.set(List.of("linking_pestering", "enabled"), s.linkingPesterEnabled());
        cfg.set(List.of("linking_pestering", "mode"), s.linkingPesterMode());
        cfg.set(List.of("linking_pestering", "interval_minutes"), s.linkingPesterIntervalMinutes());
        cfg.set(List.of("linking_pestering", "message"), s.linkingPesterMessage());

        cfg.set(List.of("punishment_sync", "mute_sync", "enabled"), s.muteSyncEnabled());
        cfg.set(List.of("punishment_sync", "mute_sync", "muted_role_id"), s.mutedRoleId());
        cfg.set(List.of("punishment_sync", "mute_sync", "sync_unmute"), s.muteSyncUnmute());
        cfg.set(List.of("punishment_sync", "ban_sync", "enabled"), s.banSyncEnabled());
        cfg.set(List.of("punishment_sync", "ban_sync", "direction"), s.banSyncDirection());

        cfg.set(List.of("advanced", "sync_nicknames"), s.syncDiscordNicknames());
        cfg.set(List.of("advanced", "nickname_format"), s.discordNicknameFormat());
        cfg.set(List.of("advanced", "sync_bans"), s.syncBansToDiscord());
        cfg.set(List.of("advanced", "require_link_to_join"), s.requireLinkToJoin());
        cfg.set(List.of("advanced", "required_role_ids"), new ArrayList<>(s.requiredDiscordRoleIds()));
        cfg.set(List.of("advanced", "link_to_join_kick_message"), s.linkToJoinKickMessage());
    }

    private static RawDiscordConfig fromToml(
            CommentedConfig cfg,
            ConnectionsConfig.ConnectionsSnapshot connections,
            boolean userHasGlobalBlocked
    ) {
        RawDiscordConfig raw = RawDiscordConfig.defaults();
        raw.enabled = TomlConfigLoader.getBool(cfg, List.of("connection", "enabled"), raw.enabled);
        raw.botToken = connections.botToken();
        raw.guildId = TomlConfigLoader.getString(cfg, List.of("connection", "guild_id"), raw.guildId);

        raw.chatChannelId = TomlConfigLoader.getString(cfg, List.of("channels", "chat_channel_id"), raw.chatChannelId);
        raw.chatWebhookUrl = connections.chatWebhookUrl();
        raw.staffWebhookUrl = connections.staffWebhookUrl();
        raw.staffChatChannelId = TomlConfigLoader.getString(cfg, List.of("channels", "staff_chat_channel_id"), raw.staffChatChannelId);
        raw.consoleChannelId = TomlConfigLoader.getString(cfg, List.of("channels", "console_channel_id"), raw.consoleChannelId);
        raw.moderationChannelId = TomlConfigLoader.getString(cfg, List.of("channels", "moderation_channel_id"), raw.moderationChannelId);
        raw.moderationWebhookUrl = connections.moderationWebhookUrl();
        raw.linkChannelId = TomlConfigLoader.getString(cfg, List.of("channels", "link_channel_id"), raw.linkChannelId);

        String legacyAvatar = TomlConfigLoader.getString(cfg, List.of("chat_and_commands", "avatar_url_template"), "");
        raw.avatarOnlineUuidTemplate = TomlConfigLoader.getString(
                cfg,
                List.of("avatar_provider", "online_uuid_template"),
                !legacyAvatar.isBlank() ? legacyAvatar : raw.avatarOnlineUuidTemplate
        );
        raw.avatarOfflineNameTemplate = TomlConfigLoader.getString(
                cfg, List.of("avatar_provider", "offline_name_template"), raw.avatarOfflineNameTemplate);
        raw.avatarDefaultUrl = TomlConfigLoader.getString(
                cfg, List.of("avatar_provider", "default_url"), raw.avatarDefaultUrl);
        raw.avatarUrlTemplate = raw.avatarOnlineUuidTemplate;

        raw.relayChatMcToDiscord = TomlConfigLoader.getBool(cfg, List.of("chat_and_commands", "relay_chat_mc_to_discord"), raw.relayChatMcToDiscord);
        raw.relayChatDiscordToMc = TomlConfigLoader.getBool(cfg, List.of("chat_and_commands", "relay_chat_discord_to_mc"), raw.relayChatDiscordToMc);
        raw.logDiscordChatToConsole = TomlConfigLoader.getBool(cfg, List.of("chat_and_commands", "log_discord_chat_to_console"), raw.logDiscordChatToConsole);
        raw.relayStaffChat = TomlConfigLoader.getBool(cfg, List.of("chat_and_commands", "relay_staff_chat"), raw.relayStaffChat);
        raw.relayHelpOp = TomlConfigLoader.getBool(cfg, List.of("chat_and_commands", "relay_helpop"), raw.relayHelpOp);
        raw.discordToMcFormat = TomlConfigLoader.getString(cfg, List.of("chat_and_commands", "discord_to_mc_format"), raw.discordToMcFormat);
        raw.discordStaffToMcFormat = TomlConfigLoader.getString(cfg, List.of("chat_and_commands", "discord_staff_to_mc_format"), raw.discordStaffToMcFormat);
        raw.sanitizeEveryoneHereMentions = TomlConfigLoader.getBool(cfg, List.of("chat_and_commands", "sanitize_everyone_here"), raw.sanitizeEveryoneHereMentions);
        raw.discordToMcDelayMillis = TomlConfigLoader.getLong(cfg, List.of("chat_and_commands", "delay_millis"), raw.discordToMcDelayMillis);
        raw.discordToMcContentFilters = TomlConfigLoader.getStringList(cfg, List.of("chat_and_commands", "content_filters"), raw.discordToMcContentFilters);
        raw.showReplyTag = TomlConfigLoader.getBool(cfg, List.of("chat_and_commands", "show_reply_tag"), raw.showReplyTag);
        raw.showAttachments = TomlConfigLoader.getBool(cfg, List.of("chat_and_commands", "show_attachments"), raw.showAttachments);
        raw.discordCommandPrefix = TomlConfigLoader.getString(cfg, List.of("chat_and_commands", "command_prefix"), raw.discordCommandPrefix);
        raw.discordChatCommandsEnabled = TomlConfigLoader.getBool(cfg, List.of("chat_and_commands", "chat_commands_enabled"), raw.discordChatCommandsEnabled);
        raw.allowChatCommandsInStaffChannel = TomlConfigLoader.getBool(cfg, List.of("chat_and_commands", "allow_chat_commands_in_staff_channel"), raw.allowChatCommandsInStaffChannel);
        raw.mcToDiscordBotFormat = TomlConfigLoader.getString(cfg, List.of("chat_and_commands", "mc_to_discord_bot_format"), raw.mcToDiscordBotFormat);
        raw.mcToDiscordWebhookNameFormat = TomlConfigLoader.getString(cfg, List.of("chat_and_commands", "mc_to_discord_webhook_name_format"), raw.mcToDiscordWebhookNameFormat);
        raw.mcToDiscordStaffFormat = TomlConfigLoader.getString(cfg, List.of("chat_and_commands", "mc_to_discord_staff_format"), raw.mcToDiscordStaffFormat);

        raw.relayJoinQuit = TomlConfigLoader.getBool(cfg, List.of("events", "relay_join_quit"), raw.relayJoinQuit);
        raw.relayDeaths = TomlConfigLoader.getBool(cfg, List.of("events", "relay_deaths"), raw.relayDeaths);
        raw.relayAdvancements = TomlConfigLoader.getBool(cfg, List.of("events", "relay_advancements"), raw.relayAdvancements);
        raw.relayServerStartStop = TomlConfigLoader.getBool(cfg, List.of("events", "relay_server_start_stop"), raw.relayServerStartStop);
        raw.firstJoinEmbedColor = TomlConfigLoader.getString(cfg, List.of("events", "first_join_embed_color"), raw.firstJoinEmbedColor);
        raw.joinEmbedColor = TomlConfigLoader.getString(cfg, List.of("events", "join_embed_color"), raw.joinEmbedColor);
        raw.leaveEmbedColor = TomlConfigLoader.getString(cfg, List.of("events", "leave_embed_color"), raw.leaveEmbedColor);
        raw.ignoreIfLeftWithinMs = TomlConfigLoader.getLong(cfg, List.of("events", "ignore_if_left_within_ms"), raw.ignoreIfLeftWithinMs);
        raw.sendFakeJoinLeaveOnVanish = TomlConfigLoader.getBool(cfg, List.of("events", "send_fake_join_leave_on_vanish"), raw.sendFakeJoinLeaveOnVanish);
        raw.sendForVanishedPlayers = TomlConfigLoader.getBool(cfg, List.of("events", "send_for_vanished_players"), raw.sendForVanishedPlayers);

        raw.consoleRelayEnabled = TomlConfigLoader.getBool(cfg, List.of("console_relay", "enabled"), raw.consoleRelayEnabled);
        raw.consoleAdminRoleIds = TomlConfigLoader.getStringList(cfg, List.of("console_relay", "admin_role_ids"), raw.consoleAdminRoleIds);
        raw.consoleBatchIntervalMillis = TomlConfigLoader.getLong(cfg, List.of("console_relay", "batch_interval_millis"), raw.consoleBatchIntervalMillis);
        raw.consoleDuplicateExceptionMinutes = TomlConfigLoader.getInt(
                cfg, List.of("console_relay", "filter_duplicate_exceptions_minutes"), raw.consoleDuplicateExceptionMinutes);
        raw.consoleEditLastMessage = TomlConfigLoader.getBool(
                cfg, List.of("console_relay", "edit_last_console_message"), raw.consoleEditLastMessage);
        raw.consoleFilterPatterns = TomlConfigLoader.getStringList(cfg, List.of("console_relay", "filter_patterns"), raw.consoleFilterPatterns);

        raw.consoleCommandsEnabled = TomlConfigLoader.getBool(cfg, List.of("console_commands", "enabled"), raw.consoleCommandsEnabled);
        raw.consoleCommandsPrefix = TomlConfigLoader.getString(cfg, List.of("console_commands", "prefix"), raw.consoleCommandsPrefix);
        raw.consoleCommandsAllowedChannelIds = TomlConfigLoader.getStringList(cfg, List.of("console_commands", "allowed_channel_ids"), raw.consoleCommandsAllowedChannelIds);
        if (userHasGlobalBlocked) {
            raw.consoleCommandsGlobalBlockedCommands = TomlConfigLoader.getStringList(
                    cfg, List.of("console_commands", "global_blocked_commands"), raw.consoleCommandsGlobalBlockedCommands);
        } else if (cfg.contains(List.of("console_commands", "blocked_commands"))) {
            raw.consoleCommandsGlobalBlockedCommands = TomlConfigLoader.getStringList(
                    cfg, List.of("console_commands", "blocked_commands"), raw.consoleCommandsGlobalBlockedCommands);
        } else {
            raw.consoleCommandsGlobalBlockedCommands = TomlConfigLoader.getStringList(
                    cfg, List.of("console_commands", "global_blocked_commands"), raw.consoleCommandsGlobalBlockedCommands);
        }
        raw.consoleCommandsDeleteMessage = TomlConfigLoader.getBool(cfg, List.of("console_commands", "delete_command_message"), raw.consoleCommandsDeleteMessage);
        raw.consoleCommandsReplyMaxLength = TomlConfigLoader.getInt(cfg, List.of("console_commands", "reply_max_length"), raw.consoleCommandsReplyMaxLength);
        Map<String, List<String>> parsedRolePerms = readStringListMap(cfg, List.of("console_commands", "role_permissions"));
        if (parsedRolePerms.isEmpty() && cfg.contains(List.of("console_commands", "allowed_role_ids"))) {
            List<String> legacyRoles = TomlConfigLoader.getStringList(cfg, List.of("console_commands", "allowed_role_ids"), List.of());
            Map<String, List<String>> migrated = new LinkedHashMap<>();
            for (String roleId : legacyRoles) {
                if (roleId != null && !roleId.isBlank()) {
                    migrated.put(roleId.trim(), List.of("*"));
                }
            }
            raw.consoleCommandsRolePermissions = migrated;
        } else {
            raw.consoleCommandsRolePermissions = parsedRolePerms;
        }

        raw.botPresenceEnabled = TomlConfigLoader.getBool(cfg, List.of("presence_and_topic", "presence_enabled"), raw.botPresenceEnabled);
        raw.botPresenceTemplate = TomlConfigLoader.getString(cfg, List.of("presence_and_topic", "presence_template"), raw.botPresenceTemplate);
        raw.botPresenceUpdateSeconds = TomlConfigLoader.getInt(cfg, List.of("presence_and_topic", "presence_update_seconds"), raw.botPresenceUpdateSeconds);
        raw.channelTopicUpdaterEnabled = TomlConfigLoader.getBool(cfg, List.of("presence_and_topic", "topic_updater_enabled"), raw.channelTopicUpdaterEnabled);
        raw.channelTopicIntervalSeconds = TomlConfigLoader.getInt(cfg, List.of("presence_and_topic", "topic_interval_seconds"), raw.channelTopicIntervalSeconds);
        raw.channelTopicTemplate = TomlConfigLoader.getString(cfg, List.of("presence_and_topic", "topic_template"), raw.channelTopicTemplate);
        raw.offlineTopicTemplate = TomlConfigLoader.getString(cfg, List.of("presence_and_topic", "offline_topic_template"), raw.offlineTopicTemplate);

        raw.textChannelUpdaters = readTextChannelUpdaters(cfg);
        raw.voiceChannelUpdaters = readVoiceChannelUpdaters(cfg);

        raw.linkCodeExpireSeconds = TomlConfigLoader.getInt(cfg, List.of("linking_and_rewards", "link_code_expire_seconds"), raw.linkCodeExpireSeconds);
        raw.linkRewardsEnabled = TomlConfigLoader.getBool(cfg, List.of("linking_and_rewards", "rewards_enabled"), raw.linkRewardsEnabled);
        raw.linkRewardGrantType = TomlConfigLoader.getString(cfg, List.of("linking_and_rewards", "grant_type"), raw.linkRewardGrantType);
        raw.linkRewardNeedsOnline = TomlConfigLoader.getBool(cfg, List.of("linking_and_rewards", "needs_online"), raw.linkRewardNeedsOnline);
        raw.linkRewardCurrency = TomlConfigLoader.getString(cfg, List.of("linking_and_rewards", "reward_currency"), raw.linkRewardCurrency);
        raw.linkRewardAmount = TomlConfigLoader.getString(cfg, List.of("linking_and_rewards", "reward_amount"), raw.linkRewardAmount);
        raw.linkRewardKit = TomlConfigLoader.getString(cfg, List.of("linking_and_rewards", "reward_kit"), raw.linkRewardKit);
        raw.onlineRoleId = TomlConfigLoader.getString(cfg, List.of("linking_and_rewards", "online_role_id"), raw.onlineRoleId);
        raw.onlineRoleDelayMs = TomlConfigLoader.getLong(cfg, List.of("linking_and_rewards", "online_role_delay_ms"), raw.onlineRoleDelayMs);
        raw.onlineRoleGiveToVanished = TomlConfigLoader.getBool(cfg, List.of("linking_and_rewards", "online_role_give_to_vanished"), raw.onlineRoleGiveToVanished);
        raw.luckPermsGroupToDiscordRoleMap = TomlConfigLoader.getStringMap(cfg, List.of("linking_and_rewards", "group_role_map"), raw.luckPermsGroupToDiscordRoleMap);

        raw.linkingPesterEnabled = TomlConfigLoader.getBool(cfg, List.of("linking_pestering", "enabled"), raw.linkingPesterEnabled);
        raw.linkingPesterMode = TomlConfigLoader.getString(cfg, List.of("linking_pestering", "mode"), raw.linkingPesterMode);
        raw.linkingPesterIntervalMinutes = TomlConfigLoader.getInt(cfg, List.of("linking_pestering", "interval_minutes"), raw.linkingPesterIntervalMinutes);
        raw.linkingPesterMessage = TomlConfigLoader.getString(cfg, List.of("linking_pestering", "message"), raw.linkingPesterMessage);

        raw.muteSyncEnabled = TomlConfigLoader.getBool(cfg, List.of("punishment_sync", "mute_sync", "enabled"), raw.muteSyncEnabled);
        raw.mutedRoleId = TomlConfigLoader.getString(cfg, List.of("punishment_sync", "mute_sync", "muted_role_id"), raw.mutedRoleId);
        raw.muteSyncUnmute = TomlConfigLoader.getBool(cfg, List.of("punishment_sync", "mute_sync", "sync_unmute"), raw.muteSyncUnmute);
        raw.banSyncEnabled = TomlConfigLoader.getBool(cfg, List.of("punishment_sync", "ban_sync", "enabled"), raw.banSyncEnabled);
        raw.banSyncDirection = TomlConfigLoader.getString(cfg, List.of("punishment_sync", "ban_sync", "direction"), raw.banSyncDirection);

        raw.syncDiscordNicknames = TomlConfigLoader.getBool(cfg, List.of("advanced", "sync_nicknames"), raw.syncDiscordNicknames);
        raw.discordNicknameFormat = TomlConfigLoader.getString(cfg, List.of("advanced", "nickname_format"), raw.discordNicknameFormat);
        raw.syncBansToDiscord = TomlConfigLoader.getBool(cfg, List.of("advanced", "sync_bans"), raw.syncBansToDiscord);
        raw.requireLinkToJoin = TomlConfigLoader.getBool(cfg, List.of("advanced", "require_link_to_join"), raw.requireLinkToJoin);
        raw.requiredDiscordRoleIds = TomlConfigLoader.getStringList(cfg, List.of("advanced", "required_role_ids"), raw.requiredDiscordRoleIds);
        raw.linkToJoinKickMessage = TomlConfigLoader.getString(cfg, List.of("advanced", "link_to_join_kick_message"), raw.linkToJoinKickMessage);
        return raw;
    }

    private static List<TextChannelUpdater> readTextChannelUpdaters(CommentedConfig cfg) {
        Object val = cfg != null ? cfg.get(List.of("channel_updater", "text_channels")) : null;
        if (!(val instanceof List<?> rawList)) {
            return List.of();
        }
        List<TextChannelUpdater> out = new ArrayList<>();
        for (Object item : rawList) {
            if (item instanceof UnmodifiableConfig entry) {
                String ch = entry.get("channel_id") instanceof String s ? s : "";
                int interval = entry.get("interval_seconds") instanceof Number n ? n.intValue() : 660;
                String topic = entry.get("topic_format") instanceof String s ? s : "";
                String shutdown = entry.get("shutdown_topic_format") instanceof String s ? s : "";
                if (!ch.isBlank()) {
                    out.add(new TextChannelUpdater(ch, interval, topic, shutdown));
                }
            }
        }
        return Collections.unmodifiableList(out);
    }

    private static List<VoiceChannelUpdater> readVoiceChannelUpdaters(CommentedConfig cfg) {
        Object val = cfg != null ? cfg.get(List.of("channel_updater", "voice_channels")) : null;
        if (!(val instanceof List<?> rawList)) {
            return List.of();
        }
        List<VoiceChannelUpdater> out = new ArrayList<>();
        for (Object item : rawList) {
            if (item instanceof UnmodifiableConfig entry) {
                String ch = entry.get("channel_id") instanceof String s ? s : "";
                int interval = entry.get("interval_seconds") instanceof Number n ? n.intValue() : 660;
                String name = entry.get("name_format") instanceof String s ? s : "";
                String shutdown = entry.get("shutdown_name_format") instanceof String s ? s : "";
                if (!ch.isBlank()) {
                    out.add(new VoiceChannelUpdater(ch, interval, name, shutdown));
                }
            }
        }
        return Collections.unmodifiableList(out);
    }

    private static Map<String, List<String>> readStringListMap(CommentedConfig cfg, List<String> path) {
        Object val = cfg != null ? cfg.get(path) : null;
        if (!(val instanceof UnmodifiableConfig sub)) {
            return Map.of();
        }
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (UnmodifiableConfig.Entry entry : sub.entrySet()) {
            String key = entry.getKey();
            Object entryValue = entry.getValue();
            if (key == null || key.isBlank() || !(entryValue instanceof List<?> rawList)) {
                continue;
            }
            List<String> rules = new ArrayList<>();
            for (Object item : rawList) {
                if (item != null) {
                    String norm = DiscordConsolePermissionPolicy.normalizeCommand(String.valueOf(item));
                    if (!norm.isEmpty()) {
                        rules.add(norm);
                    }
                }
            }
            out.put(key.trim(), Collections.unmodifiableList(rules));
        }
        return out;
    }

    public static Path resolveDiscordFile(Path configRootDir) {
        return EssentialsConfig.resolveConfigDir(configRootDir).resolve(DISCORD_FILE_NAME);
    }

    public static boolean isPlaceholderToken(String token) {
        if (token == null || token.isBlank()) {
            return true;
        }
        String upper = token.trim().toUpperCase(Locale.ROOT);
        return upper.contains("YOUR_BOT_TOKEN")
                || upper.contains("CHANGE_ME")
                || upper.contains("BOT_TOKEN_HERE")
                || upper.equals("TOKEN")
                || upper.equals("NONE");
    }

    public static class RawDiscordConfig {
        public Boolean enabled;
        public String botToken;
        public String guildId;
        public String chatChannelId;
        public String chatWebhookUrl;
        public String staffWebhookUrl;
        public String staffChatChannelId;
        public String consoleChannelId;
        public String moderationChannelId;
        public String moderationWebhookUrl;
        public String linkChannelId;
        public List<String> consoleAdminRoleIds;
        public Boolean relayChatMcToDiscord;
        public Boolean relayChatDiscordToMc;
        public Boolean logDiscordChatToConsole;
        public Boolean relayJoinQuit;
        public Boolean relayDeaths;
        public Boolean relayAdvancements;
        public Boolean relayServerStartStop;
        public Boolean relayStaffChat;
        public Boolean relayHelpOp;
        public Boolean consoleRelayEnabled;
        public Long consoleBatchIntervalMillis;
        public Integer consoleDuplicateExceptionMinutes;
        public Boolean consoleEditLastMessage;
        public List<String> consoleFilterPatterns;
        public String avatarUrlTemplate;
        public String avatarOnlineUuidTemplate;
        public String avatarOfflineNameTemplate;
        public String avatarDefaultUrl;
        public String discordToMcFormat;
        public String discordStaffToMcFormat;
        public Long discordToMcDelayMillis;
        public List<String> discordToMcContentFilters;
        public Boolean showReplyTag;
        public Boolean showAttachments;
        public Boolean botPresenceEnabled;
        public String botPresenceTemplate;
        public Integer botPresenceUpdateSeconds;
        public Integer linkCodeExpireSeconds;
        public Map<String, String> luckPermsGroupToDiscordRoleMap;
        public Boolean sanitizeEveryoneHereMentions;
        public String discordCommandPrefix;
        public Boolean discordChatCommandsEnabled;
        public Boolean allowChatCommandsInStaffChannel;
        public String mcToDiscordBotFormat;
        public String mcToDiscordWebhookNameFormat;
        public String mcToDiscordStaffFormat;
        public Boolean consoleCommandsEnabled;
        public String consoleCommandsPrefix;
        public List<String> consoleCommandsAllowedChannelIds;
        public List<String> consoleCommandsGlobalBlockedCommands;
        public Map<String, List<String>> consoleCommandsRolePermissions;
        public Boolean consoleCommandsDeleteMessage;
        public Integer consoleCommandsReplyMaxLength;
        public Boolean linkRewardsEnabled;
        public String linkRewardGrantType;
        public Boolean linkRewardNeedsOnline;
        public String linkRewardCurrency;
        public String linkRewardAmount;
        public String linkRewardKit;
        public String onlineRoleId;
        public Long onlineRoleDelayMs;
        public Boolean onlineRoleGiveToVanished;
        public Boolean linkingPesterEnabled;
        public String linkingPesterMode;
        public Integer linkingPesterIntervalMinutes;
        public String linkingPesterMessage;
        public Boolean muteSyncEnabled;
        public String mutedRoleId;
        public Boolean muteSyncUnmute;
        public Boolean banSyncEnabled;
        public String banSyncDirection;
        public Boolean syncDiscordNicknames;
        public String discordNicknameFormat;
        public Boolean channelTopicUpdaterEnabled;
        public Integer channelTopicIntervalSeconds;
        public String channelTopicTemplate;
        public String offlineTopicTemplate;
        public List<TextChannelUpdater> textChannelUpdaters;
        public List<VoiceChannelUpdater> voiceChannelUpdaters;
        public String firstJoinEmbedColor;
        public String joinEmbedColor;
        public String leaveEmbedColor;
        public Long ignoreIfLeftWithinMs;
        public Boolean sendFakeJoinLeaveOnVanish;
        public Boolean sendForVanishedPlayers;
        public Boolean syncBansToDiscord;
        public Boolean requireLinkToJoin;
        public List<String> requiredDiscordRoleIds;
        public String linkToJoinKickMessage;

        public static RawDiscordConfig defaults() {
            return fromSnapshot(DiscordSnapshot.defaults());
        }

        public static RawDiscordConfig fromSnapshot(DiscordSnapshot s) {
            RawDiscordConfig raw = new RawDiscordConfig();
            raw.enabled = s.enabled();
            raw.botToken = s.botToken();
            raw.guildId = s.guildId();
            raw.chatChannelId = s.chatChannelId();
            raw.chatWebhookUrl = s.chatWebhookUrl();
            raw.staffWebhookUrl = s.staffWebhookUrl();
            raw.staffChatChannelId = s.staffChatChannelId();
            raw.consoleChannelId = s.consoleChannelId();
            raw.moderationChannelId = s.moderationChannelId();
            raw.moderationWebhookUrl = s.moderationWebhookUrl();
            raw.linkChannelId = s.linkChannelId();
            raw.consoleAdminRoleIds = new ArrayList<>(s.consoleAdminRoleIds());
            raw.relayChatMcToDiscord = s.relayChatMcToDiscord();
            raw.relayChatDiscordToMc = s.relayChatDiscordToMc();
            raw.logDiscordChatToConsole = s.logDiscordChatToConsole();
            raw.relayJoinQuit = s.relayJoinQuit();
            raw.relayDeaths = s.relayDeaths();
            raw.relayAdvancements = s.relayAdvancements();
            raw.relayServerStartStop = s.relayServerStartStop();
            raw.relayStaffChat = s.relayStaffChat();
            raw.relayHelpOp = s.relayHelpOp();
            raw.consoleRelayEnabled = s.consoleRelayEnabled();
            raw.consoleBatchIntervalMillis = s.consoleBatchIntervalMillis();
            raw.consoleDuplicateExceptionMinutes = s.consoleDuplicateExceptionMinutes();
            raw.consoleEditLastMessage = s.consoleEditLastMessage();
            raw.consoleFilterPatterns = new ArrayList<>(s.consoleFilterPatterns());
            raw.avatarUrlTemplate = s.avatarUrlTemplate();
            raw.avatarOnlineUuidTemplate = s.avatarOnlineUuidTemplate();
            raw.avatarOfflineNameTemplate = s.avatarOfflineNameTemplate();
            raw.avatarDefaultUrl = s.avatarDefaultUrl();
            raw.discordToMcFormat = s.discordToMcFormat();
            raw.discordStaffToMcFormat = s.discordStaffToMcFormat();
            raw.discordToMcDelayMillis = s.discordToMcDelayMillis();
            raw.discordToMcContentFilters = new ArrayList<>(s.discordToMcContentFilters());
            raw.showReplyTag = s.showReplyTag();
            raw.showAttachments = s.showAttachments();
            raw.botPresenceEnabled = s.botPresenceEnabled();
            raw.botPresenceTemplate = s.botPresenceTemplate();
            raw.botPresenceUpdateSeconds = s.botPresenceUpdateSeconds();
            raw.linkCodeExpireSeconds = s.linkCodeExpireSeconds();
            raw.luckPermsGroupToDiscordRoleMap = new LinkedHashMap<>(s.luckPermsGroupToDiscordRoleMap());
            raw.sanitizeEveryoneHereMentions = s.sanitizeEveryoneHereMentions();
            raw.discordCommandPrefix = s.discordCommandPrefix();
            raw.discordChatCommandsEnabled = s.discordChatCommandsEnabled();
            raw.allowChatCommandsInStaffChannel = s.allowChatCommandsInStaffChannel();
            raw.mcToDiscordBotFormat = s.mcToDiscordBotFormat();
            raw.mcToDiscordWebhookNameFormat = s.mcToDiscordWebhookNameFormat();
            raw.mcToDiscordStaffFormat = s.mcToDiscordStaffFormat();
            raw.consoleCommandsEnabled = s.consoleCommandsEnabled();
            raw.consoleCommandsPrefix = s.consoleCommandsPrefix();
            raw.consoleCommandsAllowedChannelIds = new ArrayList<>(s.consoleCommandsAllowedChannelIds());
            raw.consoleCommandsGlobalBlockedCommands = new ArrayList<>(s.consoleCommandsGlobalBlockedCommands());
            raw.consoleCommandsRolePermissions = new LinkedHashMap<>(s.consoleCommandsRolePermissions());
            raw.consoleCommandsDeleteMessage = s.consoleCommandsDeleteMessage();
            raw.consoleCommandsReplyMaxLength = s.consoleCommandsReplyMaxLength();
            raw.linkRewardsEnabled = s.linkRewardsEnabled();
            raw.linkRewardGrantType = s.linkRewardGrantType();
            raw.linkRewardNeedsOnline = s.linkRewardNeedsOnline();
            raw.linkRewardCurrency = s.linkRewardCurrency();
            raw.linkRewardAmount = s.linkRewardAmount();
            raw.linkRewardKit = s.linkRewardKit();
            raw.onlineRoleId = s.onlineRoleId();
            raw.onlineRoleDelayMs = s.onlineRoleDelayMs();
            raw.onlineRoleGiveToVanished = s.onlineRoleGiveToVanished();
            raw.linkingPesterEnabled = s.linkingPesterEnabled();
            raw.linkingPesterMode = s.linkingPesterMode();
            raw.linkingPesterIntervalMinutes = s.linkingPesterIntervalMinutes();
            raw.linkingPesterMessage = s.linkingPesterMessage();
            raw.muteSyncEnabled = s.muteSyncEnabled();
            raw.mutedRoleId = s.mutedRoleId();
            raw.muteSyncUnmute = s.muteSyncUnmute();
            raw.banSyncEnabled = s.banSyncEnabled();
            raw.banSyncDirection = s.banSyncDirection();
            raw.syncDiscordNicknames = s.syncDiscordNicknames();
            raw.discordNicknameFormat = s.discordNicknameFormat();
            raw.channelTopicUpdaterEnabled = s.channelTopicUpdaterEnabled();
            raw.channelTopicIntervalSeconds = s.channelTopicIntervalSeconds();
            raw.channelTopicTemplate = s.channelTopicTemplate();
            raw.offlineTopicTemplate = s.offlineTopicTemplate();
            raw.textChannelUpdaters = new ArrayList<>(s.textChannelUpdaters());
            raw.voiceChannelUpdaters = new ArrayList<>(s.voiceChannelUpdaters());
            raw.firstJoinEmbedColor = s.firstJoinEmbedColor();
            raw.joinEmbedColor = s.joinEmbedColor();
            raw.leaveEmbedColor = s.leaveEmbedColor();
            raw.ignoreIfLeftWithinMs = s.ignoreIfLeftWithinMs();
            raw.sendFakeJoinLeaveOnVanish = s.sendFakeJoinLeaveOnVanish();
            raw.sendForVanishedPlayers = s.sendForVanishedPlayers();
            raw.syncBansToDiscord = s.syncBansToDiscord();
            raw.requireLinkToJoin = s.requireLinkToJoin();
            raw.requiredDiscordRoleIds = new ArrayList<>(s.requiredDiscordRoleIds());
            raw.linkToJoinKickMessage = s.linkToJoinKickMessage();
            return raw;
        }
    }

    public record DiscordSnapshot(
            boolean enabled,
            String botToken,
            String guildId,
            String chatChannelId,
            String chatWebhookUrl,
            String staffWebhookUrl,
            String staffChatChannelId,
            String consoleChannelId,
            String moderationChannelId,
            String moderationWebhookUrl,
            String linkChannelId,
            List<String> consoleAdminRoleIds,
            boolean relayChatMcToDiscord,
            boolean relayChatDiscordToMc,
            boolean logDiscordChatToConsole,
            boolean relayJoinQuit,
            boolean relayDeaths,
            boolean relayAdvancements,
            boolean relayServerStartStop,
            boolean relayStaffChat,
            boolean relayHelpOp,
            boolean consoleRelayEnabled,
            long consoleBatchIntervalMillis,
            int consoleDuplicateExceptionMinutes,
            boolean consoleEditLastMessage,
            List<String> consoleFilterPatterns,
            String avatarUrlTemplate,
            String avatarOnlineUuidTemplate,
            String avatarOfflineNameTemplate,
            String avatarDefaultUrl,
            String discordToMcFormat,
            String discordStaffToMcFormat,
            long discordToMcDelayMillis,
            List<String> discordToMcContentFilters,
            boolean showReplyTag,
            boolean showAttachments,
            boolean botPresenceEnabled,
            String botPresenceTemplate,
            int botPresenceUpdateSeconds,
            int linkCodeExpireSeconds,
            Map<String, String> luckPermsGroupToDiscordRoleMap,
            boolean sanitizeEveryoneHereMentions,
            String discordCommandPrefix,
            boolean discordChatCommandsEnabled,
            boolean allowChatCommandsInStaffChannel,
            String mcToDiscordBotFormat,
            String mcToDiscordWebhookNameFormat,
            String mcToDiscordStaffFormat,
            boolean consoleCommandsEnabled,
            String consoleCommandsPrefix,
            List<String> consoleCommandsAllowedChannelIds,
            List<String> consoleCommandsGlobalBlockedCommands,
            Map<String, List<String>> consoleCommandsRolePermissions,
            boolean consoleCommandsDeleteMessage,
            int consoleCommandsReplyMaxLength,
            boolean linkRewardsEnabled,
            String linkRewardGrantType,
            boolean linkRewardNeedsOnline,
            String linkRewardCurrency,
            String linkRewardAmount,
            String linkRewardKit,
            String onlineRoleId,
            long onlineRoleDelayMs,
            boolean onlineRoleGiveToVanished,
            boolean linkingPesterEnabled,
            String linkingPesterMode,
            int linkingPesterIntervalMinutes,
            String linkingPesterMessage,
            boolean muteSyncEnabled,
            String mutedRoleId,
            boolean muteSyncUnmute,
            boolean banSyncEnabled,
            String banSyncDirection,
            boolean syncDiscordNicknames,
            String discordNicknameFormat,
            boolean channelTopicUpdaterEnabled,
            int channelTopicIntervalSeconds,
            String channelTopicTemplate,
            String offlineTopicTemplate,
            List<TextChannelUpdater> textChannelUpdaters,
            List<VoiceChannelUpdater> voiceChannelUpdaters,
            String firstJoinEmbedColor,
            String joinEmbedColor,
            String leaveEmbedColor,
            long ignoreIfLeftWithinMs,
            boolean sendFakeJoinLeaveOnVanish,
            boolean sendForVanishedPlayers,
            boolean syncBansToDiscord,
            boolean requireLinkToJoin,
            List<String> requiredDiscordRoleIds,
            String linkToJoinKickMessage
    ) {
        public DiscordSnapshot {
            botToken = safeTrim(botToken);
            guildId = safeTrim(guildId);
            chatChannelId = safeTrim(chatChannelId);
            chatWebhookUrl = safeTrim(chatWebhookUrl);
            staffWebhookUrl = safeTrim(staffWebhookUrl);
            staffChatChannelId = safeTrim(staffChatChannelId);
            consoleChannelId = safeTrim(consoleChannelId);
            moderationChannelId = safeTrim(moderationChannelId);
            moderationWebhookUrl = safeTrim(moderationWebhookUrl);
            linkChannelId = safeTrim(linkChannelId);
            consoleAdminRoleIds = normalizeList(consoleAdminRoleIds, List.of());
            consoleBatchIntervalMillis = Math.max(500L, Math.min(30_000L, consoleBatchIntervalMillis));
            consoleDuplicateExceptionMinutes = Math.max(0, Math.min(120, consoleDuplicateExceptionMinutes));
            consoleFilterPatterns = normalizeList(consoleFilterPatterns, DEFAULT_CONSOLE_FILTER_PATTERNS);
            avatarOnlineUuidTemplate = nonBlank(avatarOnlineUuidTemplate, DiscordAvatarResolver.DEFAULT_ONLINE_UUID_TEMPLATE);
            avatarOfflineNameTemplate = nonBlank(avatarOfflineNameTemplate, DiscordAvatarResolver.DEFAULT_OFFLINE_NAME_TEMPLATE);
            avatarDefaultUrl = nonBlank(avatarDefaultUrl, DiscordAvatarResolver.DEFAULT_FALLBACK_URL);
            avatarUrlTemplate = nonBlank(avatarUrlTemplate, avatarOnlineUuidTemplate);
            discordToMcFormat = nonBlank(discordToMcFormat, "&9[Discord] &f{user}&7: &f{message}");
            discordStaffToMcFormat = nonBlank(discordStaffToMcFormat, "&9[Discord] &b[Staff] &f{user}&7: &f{message}");
            discordToMcDelayMillis = Math.max(0L, Math.min(10_000L, discordToMcDelayMillis));
            discordToMcContentFilters = normalizeList(discordToMcContentFilters, List.of());
            botPresenceTemplate = nonBlank(botPresenceTemplate, "Pixelmon | {online}/{max} online");
            botPresenceUpdateSeconds = Math.max(15, Math.min(600, botPresenceUpdateSeconds));
            linkCodeExpireSeconds = Math.max(60, Math.min(1800, linkCodeExpireSeconds));
            luckPermsGroupToDiscordRoleMap = normalizeLowerKeyMap(luckPermsGroupToDiscordRoleMap);
            discordCommandPrefix = nonBlank(discordCommandPrefix, "!");
            mcToDiscordBotFormat = nonBlank(mcToDiscordBotFormat, "{rank}{displayname}: {message}");
            mcToDiscordWebhookNameFormat = nonBlank(mcToDiscordWebhookNameFormat, "{rank}{displayname}");
            mcToDiscordStaffFormat = nonBlank(mcToDiscordStaffFormat, "{rank}{displayname}: {message}");
            consoleCommandsPrefix = nonBlank(consoleCommandsPrefix, "!c").trim();
            consoleCommandsAllowedChannelIds = normalizeList(consoleCommandsAllowedChannelIds, List.of());
            consoleCommandsGlobalBlockedCommands = normalizeCommandList(consoleCommandsGlobalBlockedCommands);
            consoleCommandsRolePermissions = normalizeRolePermissions(consoleCommandsRolePermissions);
            consoleCommandsReplyMaxLength = Math.max(200, Math.min(1900, consoleCommandsReplyMaxLength));
            linkRewardGrantType = normalizeGrantType(linkRewardGrantType);
            linkRewardCurrency = nonBlank(linkRewardCurrency, "tokens");
            linkRewardAmount = nonBlank(linkRewardAmount, "0");
            linkRewardKit = safeTrim(linkRewardKit).toLowerCase(Locale.ROOT);
            onlineRoleId = safeTrim(onlineRoleId);
            onlineRoleDelayMs = Math.max(0L, Math.min(60_000L, onlineRoleDelayMs));
            linkingPesterMode = normalizePesterMode(linkingPesterMode);
            linkingPesterIntervalMinutes = Math.max(1, Math.min(240, linkingPesterIntervalMinutes));
            linkingPesterMessage = nonBlank(linkingPesterMessage, "&eLink your Discord account for perks! Run &f/discord link&e.");
            mutedRoleId = safeTrim(mutedRoleId);
            banSyncDirection = normalizeBanDirection(banSyncDirection);
            discordNicknameFormat = nonBlank(discordNicknameFormat, "{player}");
            channelTopicIntervalSeconds = Math.max(600, Math.min(86400, channelTopicIntervalSeconds));
            channelTopicTemplate = nonBlank(channelTopicTemplate, "Online: {online}/{max} | TPS: {tps} | Uptime: {uptime}");
            offlineTopicTemplate = safeTrim(offlineTopicTemplate);
            textChannelUpdaters = textChannelUpdaters == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(textChannelUpdaters));
            voiceChannelUpdaters = voiceChannelUpdaters == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(voiceChannelUpdaters));
            firstJoinEmbedColor = nonBlank(firstJoinEmbedColor, "#ffaa00");
            joinEmbedColor = nonBlank(joinEmbedColor, "#55ff55");
            leaveEmbedColor = nonBlank(leaveEmbedColor, "#ff5555");
            ignoreIfLeftWithinMs = Math.max(0L, Math.min(10_000L, ignoreIfLeftWithinMs));
            requiredDiscordRoleIds = normalizeList(requiredDiscordRoleIds, List.of());
            linkToJoinKickMessage = nonBlank(linkToJoinKickMessage, "Link your Discord account to join! Post this code in #link: {code}");
        }

        public boolean isTokenConfigured() {
            return !isPlaceholderToken(botToken);
        }

        public boolean isConnectable() {
            return enabled && isTokenConfigured();
        }

        public boolean isBanSyncMcToDiscord() {
            if (syncBansToDiscord) {
                return true;
            }
            return banSyncEnabled && ("mc_to_discord".equals(banSyncDirection) || "bidirectional".equals(banSyncDirection));
        }

        public boolean isBanSyncDiscordToMc() {
            return banSyncEnabled && ("discord_to_mc".equals(banSyncDirection) || "bidirectional".equals(banSyncDirection));
        }

        public static DiscordSnapshot defaults() {
            return new DiscordSnapshot(
                    false,
                    "",
                    "",
                    "",
                    "",
                    "",
                    "",
                    "",
                    "",
                    "",
                    "",
                    List.of(),
                    true,
                    true,
                    true,
                    true,
                    true,
                    true,
                    true,
                    true,
                    true,
                    false,
                    1500L,
                    5,
                    true,
                    DEFAULT_CONSOLE_FILTER_PATTERNS,
                    DiscordAvatarResolver.DEFAULT_ONLINE_UUID_TEMPLATE,
                    DiscordAvatarResolver.DEFAULT_ONLINE_UUID_TEMPLATE,
                    DiscordAvatarResolver.DEFAULT_OFFLINE_NAME_TEMPLATE,
                    DiscordAvatarResolver.DEFAULT_FALLBACK_URL,
                    "&9[Discord] &f{user}&7: &f{message}",
                    "&9[Discord] &b[Staff] &f{user}&7: &f{message}",
                    0L,
                    List.of(),
                    true,
                    true,
                    true,
                    "Pixelmon | {online}/{max} online",
                    60,
                    300,
                    Map.of(),
                    true,
                    "!",
                    true,
                    true,
                    "{rank}{displayname}: {message}",
                    "{rank}{displayname}",
                    "{rank}{displayname}: {message}",
                    false,
                    "!c",
                    List.of(),
                    DEFAULT_GLOBAL_BLOCKED_COMMANDS,
                    Map.of(),
                    false,
                    1900,
                    false,
                    "once_per_both",
                    true,
                    "tokens",
                    "0",
                    "",
                    "",
                    2000L,
                    false,
                    false,
                    "join",
                    15,
                    "&eLink your Discord account for perks! Run &f/discord link&e.",
                    false,
                    "",
                    true,
                    false,
                    "mc_to_discord",
                    false,
                    "{player}",
                    false,
                    660,
                    "Online: {online}/{max} | TPS: {tps} | Uptime: {uptime}",
                    "Server Offline | Total Joined: {total_joined_server}",
                    List.of(),
                    List.of(),
                    "#ffaa00",
                    "#55ff55",
                    "#ff5555",
                    250L,
                    true,
                    false,
                    false,
                    false,
                    List.of(),
                    "Link your Discord account to join! Post this code in #link: {code}"
            );
        }

        public static DiscordSnapshot fromRaw(RawDiscordConfig raw) {
            DiscordSnapshot d = defaults();
            if (raw == null) {
                return d;
            }
            return new DiscordSnapshot(
                    raw.enabled != null ? raw.enabled : d.enabled,
                    raw.botToken != null ? raw.botToken : d.botToken,
                    raw.guildId != null ? raw.guildId : d.guildId,
                    raw.chatChannelId != null ? raw.chatChannelId : d.chatChannelId,
                    raw.chatWebhookUrl != null ? raw.chatWebhookUrl : d.chatWebhookUrl,
                    raw.staffWebhookUrl != null ? raw.staffWebhookUrl : d.staffWebhookUrl,
                    raw.staffChatChannelId != null ? raw.staffChatChannelId : d.staffChatChannelId,
                    raw.consoleChannelId != null ? raw.consoleChannelId : d.consoleChannelId,
                    raw.moderationChannelId != null ? raw.moderationChannelId : d.moderationChannelId,
                    raw.moderationWebhookUrl != null ? raw.moderationWebhookUrl : d.moderationWebhookUrl,
                    raw.linkChannelId != null ? raw.linkChannelId : d.linkChannelId,
                    raw.consoleAdminRoleIds != null ? raw.consoleAdminRoleIds : d.consoleAdminRoleIds,
                    raw.relayChatMcToDiscord != null ? raw.relayChatMcToDiscord : d.relayChatMcToDiscord,
                    raw.relayChatDiscordToMc != null ? raw.relayChatDiscordToMc : d.relayChatDiscordToMc,
                    raw.logDiscordChatToConsole != null ? raw.logDiscordChatToConsole : d.logDiscordChatToConsole,
                    raw.relayJoinQuit != null ? raw.relayJoinQuit : d.relayJoinQuit,
                    raw.relayDeaths != null ? raw.relayDeaths : d.relayDeaths,
                    raw.relayAdvancements != null ? raw.relayAdvancements : d.relayAdvancements,
                    raw.relayServerStartStop != null ? raw.relayServerStartStop : d.relayServerStartStop,
                    raw.relayStaffChat != null ? raw.relayStaffChat : d.relayStaffChat,
                    raw.relayHelpOp != null ? raw.relayHelpOp : d.relayHelpOp,
                    raw.consoleRelayEnabled != null ? raw.consoleRelayEnabled : d.consoleRelayEnabled,
                    raw.consoleBatchIntervalMillis != null ? raw.consoleBatchIntervalMillis : d.consoleBatchIntervalMillis,
                    raw.consoleDuplicateExceptionMinutes != null ? raw.consoleDuplicateExceptionMinutes : d.consoleDuplicateExceptionMinutes,
                    raw.consoleEditLastMessage != null ? raw.consoleEditLastMessage : d.consoleEditLastMessage,
                    raw.consoleFilterPatterns != null ? raw.consoleFilterPatterns : d.consoleFilterPatterns,
                    raw.avatarUrlTemplate != null ? raw.avatarUrlTemplate : d.avatarUrlTemplate,
                    raw.avatarOnlineUuidTemplate != null ? raw.avatarOnlineUuidTemplate : d.avatarOnlineUuidTemplate,
                    raw.avatarOfflineNameTemplate != null ? raw.avatarOfflineNameTemplate : d.avatarOfflineNameTemplate,
                    raw.avatarDefaultUrl != null ? raw.avatarDefaultUrl : d.avatarDefaultUrl,
                    raw.discordToMcFormat != null ? raw.discordToMcFormat : d.discordToMcFormat,
                    raw.discordStaffToMcFormat != null ? raw.discordStaffToMcFormat : d.discordStaffToMcFormat,
                    raw.discordToMcDelayMillis != null ? raw.discordToMcDelayMillis : d.discordToMcDelayMillis,
                    raw.discordToMcContentFilters != null ? raw.discordToMcContentFilters : d.discordToMcContentFilters,
                    raw.showReplyTag != null ? raw.showReplyTag : d.showReplyTag,
                    raw.showAttachments != null ? raw.showAttachments : d.showAttachments,
                    raw.botPresenceEnabled != null ? raw.botPresenceEnabled : d.botPresenceEnabled,
                    raw.botPresenceTemplate != null ? raw.botPresenceTemplate : d.botPresenceTemplate,
                    raw.botPresenceUpdateSeconds != null ? raw.botPresenceUpdateSeconds : d.botPresenceUpdateSeconds,
                    raw.linkCodeExpireSeconds != null ? raw.linkCodeExpireSeconds : d.linkCodeExpireSeconds,
                    raw.luckPermsGroupToDiscordRoleMap != null ? raw.luckPermsGroupToDiscordRoleMap : d.luckPermsGroupToDiscordRoleMap,
                    raw.sanitizeEveryoneHereMentions != null ? raw.sanitizeEveryoneHereMentions : d.sanitizeEveryoneHereMentions,
                    raw.discordCommandPrefix != null ? raw.discordCommandPrefix : d.discordCommandPrefix,
                    raw.discordChatCommandsEnabled != null ? raw.discordChatCommandsEnabled : d.discordChatCommandsEnabled,
                    raw.allowChatCommandsInStaffChannel != null ? raw.allowChatCommandsInStaffChannel : d.allowChatCommandsInStaffChannel,
                    raw.mcToDiscordBotFormat != null ? raw.mcToDiscordBotFormat : d.mcToDiscordBotFormat,
                    raw.mcToDiscordWebhookNameFormat != null ? raw.mcToDiscordWebhookNameFormat : d.mcToDiscordWebhookNameFormat,
                    raw.mcToDiscordStaffFormat != null ? raw.mcToDiscordStaffFormat : d.mcToDiscordStaffFormat,
                    raw.consoleCommandsEnabled != null ? raw.consoleCommandsEnabled : d.consoleCommandsEnabled,
                    raw.consoleCommandsPrefix != null ? raw.consoleCommandsPrefix : d.consoleCommandsPrefix,
                    raw.consoleCommandsAllowedChannelIds != null ? raw.consoleCommandsAllowedChannelIds : d.consoleCommandsAllowedChannelIds,
                    raw.consoleCommandsGlobalBlockedCommands != null ? raw.consoleCommandsGlobalBlockedCommands : d.consoleCommandsGlobalBlockedCommands,
                    raw.consoleCommandsRolePermissions != null ? raw.consoleCommandsRolePermissions : d.consoleCommandsRolePermissions,
                    raw.consoleCommandsDeleteMessage != null ? raw.consoleCommandsDeleteMessage : d.consoleCommandsDeleteMessage,
                    raw.consoleCommandsReplyMaxLength != null ? raw.consoleCommandsReplyMaxLength : d.consoleCommandsReplyMaxLength,
                    raw.linkRewardsEnabled != null ? raw.linkRewardsEnabled : d.linkRewardsEnabled,
                    raw.linkRewardGrantType != null ? raw.linkRewardGrantType : d.linkRewardGrantType,
                    raw.linkRewardNeedsOnline != null ? raw.linkRewardNeedsOnline : d.linkRewardNeedsOnline,
                    raw.linkRewardCurrency != null ? raw.linkRewardCurrency : d.linkRewardCurrency,
                    raw.linkRewardAmount != null ? raw.linkRewardAmount : d.linkRewardAmount,
                    raw.linkRewardKit != null ? raw.linkRewardKit : d.linkRewardKit,
                    raw.onlineRoleId != null ? raw.onlineRoleId : d.onlineRoleId,
                    raw.onlineRoleDelayMs != null ? raw.onlineRoleDelayMs : d.onlineRoleDelayMs,
                    raw.onlineRoleGiveToVanished != null ? raw.onlineRoleGiveToVanished : d.onlineRoleGiveToVanished,
                    raw.linkingPesterEnabled != null ? raw.linkingPesterEnabled : d.linkingPesterEnabled,
                    raw.linkingPesterMode != null ? raw.linkingPesterMode : d.linkingPesterMode,
                    raw.linkingPesterIntervalMinutes != null ? raw.linkingPesterIntervalMinutes : d.linkingPesterIntervalMinutes,
                    raw.linkingPesterMessage != null ? raw.linkingPesterMessage : d.linkingPesterMessage,
                    raw.muteSyncEnabled != null ? raw.muteSyncEnabled : d.muteSyncEnabled,
                    raw.mutedRoleId != null ? raw.mutedRoleId : d.mutedRoleId,
                    raw.muteSyncUnmute != null ? raw.muteSyncUnmute : d.muteSyncUnmute,
                    raw.banSyncEnabled != null ? raw.banSyncEnabled : d.banSyncEnabled,
                    raw.banSyncDirection != null ? raw.banSyncDirection : d.banSyncDirection,
                    raw.syncDiscordNicknames != null ? raw.syncDiscordNicknames : d.syncDiscordNicknames,
                    raw.discordNicknameFormat != null ? raw.discordNicknameFormat : d.discordNicknameFormat,
                    raw.channelTopicUpdaterEnabled != null ? raw.channelTopicUpdaterEnabled : d.channelTopicUpdaterEnabled,
                    raw.channelTopicIntervalSeconds != null ? raw.channelTopicIntervalSeconds : d.channelTopicIntervalSeconds,
                    raw.channelTopicTemplate != null ? raw.channelTopicTemplate : d.channelTopicTemplate,
                    raw.offlineTopicTemplate != null ? raw.offlineTopicTemplate : d.offlineTopicTemplate,
                    raw.textChannelUpdaters != null ? raw.textChannelUpdaters : d.textChannelUpdaters,
                    raw.voiceChannelUpdaters != null ? raw.voiceChannelUpdaters : d.voiceChannelUpdaters,
                    raw.firstJoinEmbedColor != null ? raw.firstJoinEmbedColor : d.firstJoinEmbedColor,
                    raw.joinEmbedColor != null ? raw.joinEmbedColor : d.joinEmbedColor,
                    raw.leaveEmbedColor != null ? raw.leaveEmbedColor : d.leaveEmbedColor,
                    raw.ignoreIfLeftWithinMs != null ? raw.ignoreIfLeftWithinMs : d.ignoreIfLeftWithinMs,
                    raw.sendFakeJoinLeaveOnVanish != null ? raw.sendFakeJoinLeaveOnVanish : d.sendFakeJoinLeaveOnVanish,
                    raw.sendForVanishedPlayers != null ? raw.sendForVanishedPlayers : d.sendForVanishedPlayers,
                    raw.syncBansToDiscord != null ? raw.syncBansToDiscord : d.syncBansToDiscord,
                    raw.requireLinkToJoin != null ? raw.requireLinkToJoin : d.requireLinkToJoin,
                    raw.requiredDiscordRoleIds != null ? raw.requiredDiscordRoleIds : d.requiredDiscordRoleIds,
                    raw.linkToJoinKickMessage != null ? raw.linkToJoinKickMessage : d.linkToJoinKickMessage
            );
        }

        private static String safeTrim(String value) {
            return value == null ? "" : value.trim();
        }

        private static String nonBlank(String value, String fallback) {
            return (value != null && !value.isBlank()) ? value : fallback;
        }

        private static String normalizeGrantType(String raw) {
            if (raw == null || raw.isBlank()) {
                return "once_per_both";
            }
            return switch (raw.trim().toLowerCase(Locale.ROOT)) {
                case "once_per_player", "player" -> "once_per_player";
                case "once_per_discord", "discord" -> "once_per_discord";
                case "always", "repeat" -> "always";
                default -> "once_per_both";
            };
        }

        private static String normalizePesterMode(String raw) {
            if (raw == null || raw.isBlank()) {
                return "join";
            }
            return switch (raw.trim().toLowerCase(Locale.ROOT)) {
                case "timer" -> "timer";
                case "both" -> "both";
                default -> "join";
            };
        }

        private static String normalizeBanDirection(String raw) {
            if (raw == null || raw.isBlank()) {
                return "mc_to_discord";
            }
            return switch (raw.trim().toLowerCase(Locale.ROOT)) {
                case "discord_to_mc" -> "discord_to_mc";
                case "bidirectional", "both" -> "bidirectional";
                default -> "mc_to_discord";
            };
        }

        private static List<String> normalizeList(List<String> input, List<String> fallback) {
            if (input == null) {
                return Collections.unmodifiableList(new ArrayList<>(fallback));
            }
            List<String> clean = new ArrayList<>();
            for (String entry : input) {
                if (entry != null && !entry.isBlank()) {
                    clean.add(entry.trim());
                }
            }
            return Collections.unmodifiableList(clean);
        }

        private static List<String> normalizeCommandList(List<String> input) {
            if (input == null) {
                return List.of();
            }
            List<String> clean = new ArrayList<>();
            for (String entry : input) {
                String normalized = DiscordConsolePermissionPolicy.normalizeCommand(entry);
                if (!normalized.isEmpty()) {
                    clean.add(normalized);
                }
            }
            return Collections.unmodifiableList(clean);
        }

        private static Map<String, List<String>> normalizeRolePermissions(Map<String, List<String>> input) {
            Map<String, List<String>> clean = new LinkedHashMap<>();
            if (input != null) {
                for (Map.Entry<String, List<String>> entry : input.entrySet()) {
                    if (entry.getKey() == null || entry.getKey().isBlank()) {
                        continue;
                    }
                    clean.put(entry.getKey().trim(), normalizeCommandList(entry.getValue()));
                }
            }
            return Collections.unmodifiableMap(clean);
        }

        private static Map<String, String> normalizeLowerKeyMap(Map<String, String> input) {
            Map<String, String> clean = new LinkedHashMap<>();
            if (input != null) {
                for (Map.Entry<String, String> entry : input.entrySet()) {
                    if (entry.getKey() != null && !entry.getKey().isBlank()
                            && entry.getValue() != null && !entry.getValue().isBlank()) {
                        clean.put(entry.getKey().trim().toLowerCase(Locale.ROOT), entry.getValue().trim());
                    }
                }
            }
            return Collections.unmodifiableMap(clean);
        }
    }
}
