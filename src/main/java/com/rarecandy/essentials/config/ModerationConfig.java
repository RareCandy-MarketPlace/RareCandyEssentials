package com.rarecandy.essentials.config;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.rarecandy.essentials.moderation.ModerationPolicyEngine;
import com.rarecandy.essentials.moderation.PunishmentDurationParser;
import com.rarecandy.essentials.moderation.PunishmentType;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

public final class ModerationConfig {

    public static final String FILE_NAME = "moderation.json";
    public static final String DEFAULT_RESOURCE = "config/moderation.toml";

    private static final AtomicReference<ModerationSnapshot> SNAPSHOT =
            new AtomicReference<>(ModerationSnapshot.defaults());
    private static volatile boolean allowLoopbackIpBan = false;

    private ModerationConfig() {
    }

    public static boolean allowLoopbackIpBan() {
        return allowLoopbackIpBan;
    }

    public static void setAllowLoopbackIpBanForTest(boolean allow) {
        allowLoopbackIpBan = allow;
    }

    public static ModerationSnapshot get() {
        return SNAPSHOT.get();
    }

    public static Path resolveFile(Path configRootDir) {
        return EssentialsConfig.resolveSectionFile(configRootDir, FILE_NAME);
    }

    public static ModerationSnapshot load(Path configRootDir) {
        return load(configRootDir, true);
    }

    public static ModerationSnapshot load(Path configRootDir, boolean autoUpgrade) {
        Path baseDir = EssentialsConfig.resolveModDir(configRootDir);
        TomlConfigLoader.ensureDirectories(baseDir);
        Path file = TomlConfigLoader.configDir(baseDir).resolve(FILE_NAME);
        CommentedConfig cfg = TomlConfigLoader.load(
                file,
                DEFAULT_RESOURCE,
                TomlConfigLoader.backupsDir(baseDir),
                Set.of(
                        "exempt_and_limits.max_ban_duration_by_group",
                        "exempt_and_limits.max_mute_duration_by_group",
                        "exempt_and_limits.max_warn_duration_by_group",
                        "templates",
                        "warnings_and_actions.actions"
                ),
                List.of(),
                autoUpgrade
        );
        ModerationSnapshot snap = readSnapshot(cfg);
        SNAPSHOT.set(snap);
        return snap;
    }

    public static boolean saveLockdownState(Path configRootDir, boolean enabled, String reason) {
        Path baseDir = EssentialsConfig.resolveModDir(configRootDir);
        TomlConfigLoader.ensureDirectories(baseDir);
        Path file = TomlConfigLoader.configDir(baseDir).resolve(FILE_NAME);
        CommentedConfig cfg = TomlConfigLoader.load(
                file,
                DEFAULT_RESOURCE,
                TomlConfigLoader.backupsDir(baseDir),
                Set.of(
                        "exempt_and_limits.max_ban_duration_by_group",
                        "exempt_and_limits.max_mute_duration_by_group",
                        "exempt_and_limits.max_warn_duration_by_group",
                        "templates",
                        "warnings_and_actions.actions"
                ),
                List.of(),
                true
        );
        String safeReason = (reason == null || reason.isBlank()) ? "Server maintenance in progress." : reason.trim();
        cfg.set(List.of("lockdown", "enabled"), enabled);
        cfg.set(List.of("lockdown", "default_reason"), safeReason);
        boolean ok = TomlConfigLoader.save(file, cfg);
        if (ok) {
            SNAPSHOT.set(readSnapshot(cfg));
        }
        return ok;
    }

    private static ModerationSnapshot readSnapshot(CommentedConfig cfg) {
        ModerationSnapshot d = ModerationSnapshot.defaults();
        String serverName = TomlConfigLoader.getString(cfg, List.of("general", "server_name"), d.serverName());
        boolean silentByDefault = TomlConfigLoader.getBool(cfg, List.of("general", "silent_by_default"), d.silentByDefault());
        boolean broadcastPunishments = TomlConfigLoader.getBool(cfg, List.of("general", "broadcast_punishments"), d.broadcastPunishments());
        boolean requireReason = TomlConfigLoader.getBool(cfg, List.of("general", "require_reason"), d.requireReason());
        boolean recordIpHistory = TomlConfigLoader.getBool(cfg, List.of("general", "record_ip_history"), d.recordIpHistory());
        allowLoopbackIpBan = TomlConfigLoader.getBool(cfg, List.of("general", "allow_loopback_ipban"), false);
        String defaultBanReason = TomlConfigLoader.getString(cfg, List.of("general", "default_ban_reason"), d.defaultBanReason());
        String defaultTempBanReason = TomlConfigLoader.getString(cfg, List.of("general", "default_tempban_reason"), d.defaultTempBanReason());
        String defaultIpBanReason = TomlConfigLoader.getString(cfg, List.of("general", "default_ipban_reason"), d.defaultIpBanReason());
        String defaultMuteReason = TomlConfigLoader.getString(cfg, List.of("general", "default_mute_reason"), d.defaultMuteReason());
        String defaultWarnReason = TomlConfigLoader.getString(cfg, List.of("general", "default_warn_reason"), d.defaultWarnReason());
        String defaultKickReason = TomlConfigLoader.getString(cfg, List.of("general", "default_kick_reason"), d.defaultKickReason());
        int historyPerPage = clamp(TomlConfigLoader.getInt(cfg, List.of("general", "history_entries_per_page"), d.historyEntriesPerPage()), 1, 25);
        int banlistPerPage = clamp(TomlConfigLoader.getInt(cfg, List.of("general", "banlist_entries_per_page"), d.banlistEntriesPerPage()), 1, 25);
        int rawWarnExpiry = TomlConfigLoader.getInt(cfg, List.of("general", "warn_expiry_days"), d.warnExpiryDays());
        int warnExpiryDays = rawWarnExpiry < 0 ? -1 : clamp(rawWarnExpiry, 0, 3650);

        boolean syncBans = TomlConfigLoader.getBool(cfg, List.of("vanilla_sync", "sync_bans_to_vanilla"), d.syncBansToVanilla());
        boolean syncIpBans = TomlConfigLoader.getBool(cfg, List.of("vanilla_sync", "sync_ip_bans_to_vanilla"), d.syncIpBansToVanilla());
        boolean checkVanilla = TomlConfigLoader.getBool(cfg, List.of("vanilla_sync", "check_vanilla_banlist_on_login"), d.checkVanillaBanlistOnLogin());

        boolean allowExemptBypass = TomlConfigLoader.getBool(cfg, List.of("exempt_and_limits", "allow_exempt_bypass"), d.allowExemptBypass());
        boolean enforceWeight = TomlConfigLoader.getBool(cfg, List.of("exempt_and_limits", "enforce_luckperms_weight"), d.enforceLuckPermsWeight());
        Map<String, String> maxBanByGroup = lowerKeys(TomlConfigLoader.getStringMap(
                cfg, List.of("exempt_and_limits", "max_ban_duration_by_group"), d.maxBanDurationByGroup()));
        Map<String, String> maxMuteByGroup = lowerKeys(TomlConfigLoader.getStringMap(
                cfg, List.of("exempt_and_limits", "max_mute_duration_by_group"), d.maxMuteDurationByGroup()));
        Map<String, String> maxWarnByGroup = lowerKeys(TomlConfigLoader.getStringMap(
                cfg, List.of("exempt_and_limits", "max_warn_duration_by_group"), d.maxWarnDurationByGroup()));

        List<String> blockedCommands = normalizeLowerList(
                TomlConfigLoader.getStringList(cfg, List.of("mute_settings", "blocked_commands"), d.muteBlockedCommands()),
                d.muteBlockedCommands()
        );
        boolean notifyTargetMute = TomlConfigLoader.getBool(cfg, List.of("mute_settings", "notify_target_on_mute"), d.notifyTargetOnMute());
        boolean muteBlocksIpAlts = TomlConfigLoader.getBool(cfg, List.of("mute_settings", "mute_blocks_ip_alts"), d.muteBlocksIpAlts());

        String defaultWarnDuration = TomlConfigLoader.getString(cfg, List.of("warnings_and_actions", "default_warn_duration"), d.defaultWarnDuration());
        boolean clearWarnsAfterAction = TomlConfigLoader.getBool(cfg, List.of("warnings_and_actions", "clear_warns_after_action"), d.clearWarnsAfterAction());
        List<ModerationPolicyEngine.WarningActionRule> warningActions = readWarningActions(cfg, d.warningActions());

        boolean templatesEnabled = TomlConfigLoader.getBool(cfg, List.of("templates", "enabled"), d.templatesEnabled());
        Map<String, ModerationPolicyEngine.TemplateLadder> templates = readTemplates(cfg, d.templates());

        boolean lockdownEnabled = TomlConfigLoader.getBool(cfg, List.of("lockdown", "enabled"), d.lockdownEnabled());
        String lockdownReason = TomlConfigLoader.getString(cfg, List.of("lockdown", "default_reason"), d.lockdownReason());
        boolean lockdownKick = TomlConfigLoader.getBool(cfg, List.of("lockdown", "kick_non_bypass_on_enable"), d.lockdownKickOnEnable());

        ScreenTemplates screens = new ScreenTemplates(
                TomlConfigLoader.getString(cfg, List.of("screens", "ban_screen"), d.screens().banScreen()),
                TomlConfigLoader.getString(cfg, List.of("screens", "tempban_screen"), d.screens().tempBanScreen()),
                TomlConfigLoader.getString(cfg, List.of("screens", "ipban_screen"), d.screens().ipBanScreen()),
                TomlConfigLoader.getString(cfg, List.of("screens", "tempipban_screen"), d.screens().tempIpBanScreen()),
                TomlConfigLoader.getString(cfg, List.of("screens", "kick_screen"), d.screens().kickScreen()),
                TomlConfigLoader.getString(cfg, List.of("screens", "lockdown_screen"), d.screens().lockdownScreen())
        );

        BroadcastTemplates broadcasts = new BroadcastTemplates(
                TomlConfigLoader.getString(cfg, List.of("broadcasts", "silent_prefix"), d.broadcasts().silentPrefix()),
                TomlConfigLoader.getString(cfg, List.of("broadcasts", "hover_tooltip"), d.broadcasts().hoverTooltip()),
                TomlConfigLoader.getString(cfg, List.of("broadcasts", "ban"), d.broadcasts().ban()),
                TomlConfigLoader.getString(cfg, List.of("broadcasts", "tempban"), d.broadcasts().tempBan()),
                TomlConfigLoader.getString(cfg, List.of("broadcasts", "ipban"), d.broadcasts().ipBan()),
                TomlConfigLoader.getString(cfg, List.of("broadcasts", "tempipban"), d.broadcasts().tempIpBan()),
                TomlConfigLoader.getString(cfg, List.of("broadcasts", "unban"), d.broadcasts().unban()),
                TomlConfigLoader.getString(cfg, List.of("broadcasts", "unbanip"), d.broadcasts().unbanIp()),
                TomlConfigLoader.getString(cfg, List.of("broadcasts", "mute"), d.broadcasts().mute()),
                TomlConfigLoader.getString(cfg, List.of("broadcasts", "tempmute"), d.broadcasts().tempMute()),
                TomlConfigLoader.getString(cfg, List.of("broadcasts", "ipmute"), d.broadcasts().ipMute()),
                TomlConfigLoader.getString(cfg, List.of("broadcasts", "tempipmute"), d.broadcasts().tempIpMute()),
                TomlConfigLoader.getString(cfg, List.of("broadcasts", "unmute"), d.broadcasts().unmute()),
                TomlConfigLoader.getString(cfg, List.of("broadcasts", "unmuteip"), d.broadcasts().unmuteIp()),
                TomlConfigLoader.getString(cfg, List.of("broadcasts", "warn"), d.broadcasts().warn()),
                TomlConfigLoader.getString(cfg, List.of("broadcasts", "tempwarn"), d.broadcasts().tempWarn()),
                TomlConfigLoader.getString(cfg, List.of("broadcasts", "unwarn"), d.broadcasts().unwarn()),
                TomlConfigLoader.getString(cfg, List.of("broadcasts", "kick"), d.broadcasts().kick()),
                TomlConfigLoader.getString(cfg, List.of("broadcasts", "kickall"), d.broadcasts().kickAll()),
                TomlConfigLoader.getString(cfg, List.of("broadcasts", "clearchat"), d.broadcasts().clearChat()),
                TomlConfigLoader.getString(cfg, List.of("broadcasts", "mutechat_on"), d.broadcasts().muteChatOn()),
                TomlConfigLoader.getString(cfg, List.of("broadcasts", "mutechat_off"), d.broadcasts().muteChatOff()),
                TomlConfigLoader.getString(cfg, List.of("broadcasts", "lockdown_on"), d.broadcasts().lockdownOn()),
                TomlConfigLoader.getString(cfg, List.of("broadcasts", "lockdown_off"), d.broadcasts().lockdownOff())
        );

        return new ModerationSnapshot(
                nonBlank(serverName, "RareCandy Network"),
                silentByDefault,
                broadcastPunishments,
                requireReason,
                recordIpHistory,
                nonBlank(defaultBanReason, "Banned by an operator."),
                nonBlank(defaultTempBanReason, "Temporarily banned by an operator."),
                nonBlank(defaultIpBanReason, "IP banned by an operator."),
                nonBlank(defaultMuteReason, "Muted by an operator."),
                nonBlank(defaultWarnReason, "Warned by an operator."),
                nonBlank(defaultKickReason, "Kicked by an operator."),
                historyPerPage,
                banlistPerPage,
                warnExpiryDays,
                syncBans,
                syncIpBans,
                checkVanilla,
                allowExemptBypass,
                enforceWeight,
                maxBanByGroup,
                maxMuteByGroup,
                maxWarnByGroup,
                blockedCommands,
                notifyTargetMute,
                muteBlocksIpAlts,
                nonBlank(defaultWarnDuration, "30d"),
                clearWarnsAfterAction,
                warningActions,
                templatesEnabled,
                templates,
                lockdownEnabled,
                nonBlank(lockdownReason, "Server maintenance in progress."),
                lockdownKick,
                screens,
                broadcasts
        );
    }

    private static List<ModerationPolicyEngine.WarningActionRule> readWarningActions(
            CommentedConfig cfg,
            List<ModerationPolicyEngine.WarningActionRule> fallback
    ) {
        Object raw = cfg != null ? cfg.get(List.of("warnings_and_actions", "actions")) : null;
        if (!(raw instanceof List<?> list)) {
            return fallback;
        }
        List<ModerationPolicyEngine.WarningActionRule> out = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof UnmodifiableConfig entry)) {
                continue;
            }
            Object rawThreshold = entry.get("threshold");
            int threshold = rawThreshold instanceof Number n ? n.intValue() : 0;
            Object rawAction = entry.get("action");
            String actionStr = rawAction != null ? String.valueOf(rawAction) : "";
            Object rawDur = entry.get("duration");
            String durStr = rawDur != null ? String.valueOf(rawDur) : "perm";
            Object rawReason = entry.get("reason");
            String reason = rawReason != null ? String.valueOf(rawReason) : "Warning threshold reached.";
            if (threshold <= 0 || actionStr.isBlank()) {
                continue;
            }
            PunishmentType type = PunishmentType.fromDb(actionStr);
            long durMs = 0L;
            Optional<PunishmentDurationParser.ParsedDuration> parsedDur = PunishmentDurationParser.parse(durStr);
            if (parsedDur.isPresent() && !parsedDur.get().permanent()) {
                durMs = parsedDur.get().durationMs();
            }
            out.add(new ModerationPolicyEngine.WarningActionRule(threshold, type, durMs, reason));
        }
        return Collections.unmodifiableList(out);
    }

    private static Map<String, ModerationPolicyEngine.TemplateLadder> readTemplates(
            CommentedConfig cfg,
            Map<String, ModerationPolicyEngine.TemplateLadder> fallback
    ) {
        Object raw = cfg != null ? cfg.get(List.of("templates")) : null;
        if (!(raw instanceof UnmodifiableConfig sub)) {
            return fallback;
        }
        Map<String, ModerationPolicyEngine.TemplateLadder> out = new LinkedHashMap<>();
        for (UnmodifiableConfig.Entry entry : sub.entrySet()) {
            String key = entry.getKey();
            if ("enabled".equalsIgnoreCase(key) || !(entry.getValue() instanceof UnmodifiableConfig tCfg)) {
                continue;
            }
            String id = key.trim().toLowerCase(Locale.ROOT);
            Object rawReason = tCfg.get("reason");
            String reason = rawReason != null ? String.valueOf(rawReason) : id;
            Object rawSteps = tCfg.get("steps");
            List<ModerationPolicyEngine.TemplateStep> steps = new ArrayList<>();
            if (rawSteps instanceof List<?> list) {
                for (Object sObj : list) {
                    if (sObj != null) {
                        ModerationPolicyEngine.parseTemplateStep(String.valueOf(sObj)).ifPresent(steps::add);
                    }
                }
            }
            if (!steps.isEmpty()) {
                out.put(id, new ModerationPolicyEngine.TemplateLadder(id, reason, Collections.unmodifiableList(steps)));
            }
        }
        return Collections.unmodifiableMap(out);
    }

    private static Map<String, String> lowerKeys(Map<String, String> input) {
        Map<String, String> out = new LinkedHashMap<>();
        if (input != null) {
            for (Map.Entry<String, String> entry : input.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    out.put(entry.getKey().trim().toLowerCase(Locale.ROOT), entry.getValue().trim());
                }
            }
        }
        return Collections.unmodifiableMap(out);
    }

    private static List<String> normalizeLowerList(List<String> input, List<String> fallback) {
        if (input == null || input.isEmpty()) {
            return fallback;
        }
        List<String> out = new ArrayList<>();
        for (String item : input) {
            if (item != null && !item.isBlank()) {
                out.add(item.trim().toLowerCase(Locale.ROOT));
            }
        }
        return out.isEmpty() ? fallback : Collections.unmodifiableList(out);
    }

    private static String nonBlank(String value, String fallback) {
        return (value == null || value.isBlank()) ? fallback : value;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    public record ScreenTemplates(
            String banScreen,
            String tempBanScreen,
            String ipBanScreen,
            String tempIpBanScreen,
            String kickScreen,
            String lockdownScreen
    ) {
        public static ScreenTemplates defaults() {
            return new ScreenTemplates(
                    "&c&lYou are permanently banned from {server}\n&7Reason: &f{reason}\n&7Banned by: &e{actor}\n&8ID: #{id}",
                    "&c&lYou are temporarily banned from {server}\n&7Reason: &f{reason}\n&7Remaining: &e{remaining}\n&7Expires: &f{expires}\n&8ID: #{id}",
                    "&c&lYour IP is permanently banned from {server}\n&7Reason: &f{reason}\n&7Banned by: &e{actor}\n&8ID: #{id}",
                    "&c&lYour IP is temporarily banned from {server}\n&7Reason: &f{reason}\n&7Remaining: &e{remaining}\n&7Expires: &f{expires}\n&8ID: #{id}",
                    "&c&lKicked from {server}\n&7Reason: &f{reason}\n&7By: &e{actor}",
                    "&e&l{server} is in Lockdown\n&7Reason: &f{reason}\n&7Please try again shortly."
            );
        }
    }

    public record BroadcastTemplates(
            String silentPrefix,
            String hoverTooltip,
            String ban,
            String tempBan,
            String ipBan,
            String tempIpBan,
            String unban,
            String unbanIp,
            String mute,
            String tempMute,
            String ipMute,
            String tempIpMute,
            String unmute,
            String unmuteIp,
            String warn,
            String tempWarn,
            String unwarn,
            String kick,
            String kickAll,
            String clearChat,
            String muteChatOn,
            String muteChatOff,
            String lockdownOn,
            String lockdownOff
    ) {
        public static BroadcastTemplates defaults() {
            return new BroadcastTemplates(
                    "&8[Silent] &r",
                    "&7ID: &f#{id}\n&7Actor: &e{actor}\n&7Duration: &f{duration}\n&7Expires: &f{expires}\n&7Template: &f{template}\n&7Reason: &f{reason}",
                    "&c{actor} &7banned &f{target}&7: &e{reason}",
                    "&c{actor} &7temp-banned &f{target} &7for &f{duration}&7: &e{reason}",
                    "&c{actor} &7IP-banned &f{target}&7: &e{reason}",
                    "&c{actor} &7temp IP-banned &f{target} &7for &f{duration}&7: &e{reason}",
                    "&a{actor} &7unbanned &f{target}&7.",
                    "&a{actor} &7unbanned IP &f{target}&7.",
                    "&c{actor} &7muted &f{target}&7: &e{reason}",
                    "&c{actor} &7temp-muted &f{target} &7for &f{duration}&7: &e{reason}",
                    "&c{actor} &7IP-muted &f{target}&7: &e{reason}",
                    "&c{actor} &7temp IP-muted &f{target} &7for &f{duration}&7: &e{reason}",
                    "&a{actor} &7unmuted &f{target}&7.",
                    "&a{actor} &7unmuted IP &f{target}&7.",
                    "&e{actor} &7warned &f{target}&7: &f{reason}",
                    "&e{actor} &7warned &f{target} &7({duration}): &f{reason}",
                    "&a{actor} &7removed &f{count} &7warning(s) from &f{target}&7.",
                    "&c{actor} &7kicked &f{target}&7: &e{reason}",
                    "&c{actor} &7kicked &f{count} &7player(s): &e{reason}",
                    "&7Chat was cleared by &e{actor}&7.",
                    "&cChat has been muted by &e{actor}&c: &f{reason}",
                    "&aChat has been unmuted by &e{actor}&a.",
                    "&eServer lockdown enabled by &f{actor}&e: &f{reason}",
                    "&aServer lockdown disabled by &f{actor}&a."
            );
        }
    }

    public record ModerationSnapshot(
            String serverName,
            boolean silentByDefault,
            boolean broadcastPunishments,
            boolean requireReason,
            boolean recordIpHistory,
            String defaultBanReason,
            String defaultTempBanReason,
            String defaultIpBanReason,
            String defaultMuteReason,
            String defaultWarnReason,
            String defaultKickReason,
            int historyEntriesPerPage,
            int banlistEntriesPerPage,
            int warnExpiryDays,
            boolean syncBansToVanilla,
            boolean syncIpBansToVanilla,
            boolean checkVanillaBanlistOnLogin,
            boolean allowExemptBypass,
            boolean enforceLuckPermsWeight,
            Map<String, String> maxBanDurationByGroup,
            Map<String, String> maxMuteDurationByGroup,
            Map<String, String> maxWarnDurationByGroup,
            List<String> muteBlockedCommands,
            boolean notifyTargetOnMute,
            boolean muteBlocksIpAlts,
            String defaultWarnDuration,
            boolean clearWarnsAfterAction,
            List<ModerationPolicyEngine.WarningActionRule> warningActions,
            boolean templatesEnabled,
            Map<String, ModerationPolicyEngine.TemplateLadder> templates,
            boolean lockdownEnabled,
            String lockdownReason,
            boolean lockdownKickOnEnable,
            ScreenTemplates screens,
            BroadcastTemplates broadcasts
    ) {
        public static ModerationSnapshot defaults() {
            Map<String, String> banLimits = new LinkedHashMap<>();
            banLimits.put("helper", "0s");
            banLimits.put("mod", "7d");
            banLimits.put("sr_mod", "30d");
            banLimits.put("admin", "perm");

            Map<String, String> muteLimits = new LinkedHashMap<>();
            muteLimits.put("helper", "6h");
            muteLimits.put("mod", "7d");
            muteLimits.put("sr_mod", "30d");
            muteLimits.put("admin", "perm");

            Map<String, String> warnLimits = new LinkedHashMap<>();
            warnLimits.put("helper", "30d");
            warnLimits.put("mod", "90d");
            warnLimits.put("admin", "perm");

            List<String> blocked = List.of(
                    "msg", "m", "w", "tell", "emsg", "etell", "ewhisper",
                    "r", "reply", "me", "eme", "mail", "say", "esay",
                    "teammsg", "tm", "broadcast", "bc"
            );

            List<ModerationPolicyEngine.WarningActionRule> warnRules = List.of(
                    new ModerationPolicyEngine.WarningActionRule(3, PunishmentType.TEMPMUTE, 3_600_000L, "Automatic action: reached 3 active warnings."),
                    new ModerationPolicyEngine.WarningActionRule(5, PunishmentType.TEMPBAN, 86_400_000L, "Automatic action: reached 5 active warnings."),
                    new ModerationPolicyEngine.WarningActionRule(7, PunishmentType.TEMPBAN, 7L * 86_400_000L, "Automatic action: reached 7 active warnings.")
            );

            Map<String, ModerationPolicyEngine.TemplateLadder> ladders = new LinkedHashMap<>();
            ladders.put("hacking", new ModerationPolicyEngine.TemplateLadder(
                    "hacking",
                    "Unfair advantage or hacked client",
                    List.of(
                            new ModerationPolicyEngine.TemplateStep(PunishmentType.TEMPBAN, 7L * 86_400_000L),
                            new ModerationPolicyEngine.TemplateStep(PunishmentType.TEMPBAN, 30L * 86_400_000L),
                            new ModerationPolicyEngine.TemplateStep(PunishmentType.BAN, 0L)
                    )
            ));
            ladders.put("toxicity", new ModerationPolicyEngine.TemplateLadder(
                    "toxicity",
                    "Harassment or severe toxicity",
                    List.of(
                            new ModerationPolicyEngine.TemplateStep(PunishmentType.TEMPMUTE, 30L * 60_000L),
                            new ModerationPolicyEngine.TemplateStep(PunishmentType.TEMPMUTE, 6L * 3_600_000L),
                            new ModerationPolicyEngine.TemplateStep(PunishmentType.TEMPMUTE, 3L * 86_400_000L),
                            new ModerationPolicyEngine.TemplateStep(PunishmentType.TEMPBAN, 7L * 86_400_000L)
                    )
            ));
            ladders.put("spam", new ModerationPolicyEngine.TemplateLadder(
                    "spam",
                    "Chat spam or advertising",
                    List.of(
                            new ModerationPolicyEngine.TemplateStep(PunishmentType.WARN, 7L * 86_400_000L),
                            new ModerationPolicyEngine.TemplateStep(PunishmentType.TEMPMUTE, 15L * 60_000L),
                            new ModerationPolicyEngine.TemplateStep(PunishmentType.TEMPMUTE, 2L * 3_600_000L),
                            new ModerationPolicyEngine.TemplateStep(PunishmentType.TEMPMUTE, 86_400_000L)
                    )
            ));
            ladders.put("griefing", new ModerationPolicyEngine.TemplateLadder(
                    "griefing",
                    "Griefing or stealing",
                    List.of(
                            new ModerationPolicyEngine.TemplateStep(PunishmentType.TEMPBAN, 3L * 86_400_000L),
                            new ModerationPolicyEngine.TemplateStep(PunishmentType.TEMPBAN, 14L * 86_400_000L),
                            new ModerationPolicyEngine.TemplateStep(PunishmentType.BAN, 0L)
                    )
            ));

            return new ModerationSnapshot(
                    "RareCandy Network",
                    false,
                    true,
                    false,
                    true,
                    "Banned by an operator.",
                    "Temporarily banned by an operator.",
                    "IP banned by an operator.",
                    "Muted by an operator.",
                    "Warned by an operator.",
                    "Kicked by an operator.",
                    8,
                    10,
                    30,
                    true,
                    true,
                    true,
                    false,
                    true,
                    Collections.unmodifiableMap(banLimits),
                    Collections.unmodifiableMap(muteLimits),
                    Collections.unmodifiableMap(warnLimits),
                    blocked,
                    true,
                    true,
                    "30d",
                    false,
                    warnRules,
                    true,
                    Collections.unmodifiableMap(ladders),
                    false,
                    "Server maintenance in progress.",
                    false,
                    ScreenTemplates.defaults(),
                    BroadcastTemplates.defaults()
            );
        }

        public long defaultWarnExpiryMs() {
            if (warnExpiryDays > 0) {
                return warnExpiryDays * 86_400_000L;
            }
            Optional<PunishmentDurationParser.ParsedDuration> parsed = PunishmentDurationParser.parse(defaultWarnDuration);
            if (parsed.isPresent() && !parsed.get().permanent()) {
                return parsed.get().durationMs();
            }
            return 0L;
        }
    }
}
