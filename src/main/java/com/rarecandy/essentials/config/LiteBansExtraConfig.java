package com.rarecandy.essentials.config;

import com.electronwill.nightconfig.core.CommentedConfig;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

public final class LiteBansExtraConfig {

    private static final AtomicReference<Snapshot> SNAPSHOT = new AtomicReference<>(Snapshot.defaults());

    private LiteBansExtraConfig() {
    }

    public static Snapshot get() {
        return SNAPSHOT.get();
    }

    public static Snapshot load(Path configRootDir) {
        Path baseDir = EssentialsConfig.resolveModDir(configRootDir);
        TomlConfigLoader.ensureDirectories(baseDir);
        Path file = TomlConfigLoader.configDir(baseDir).resolve(ModerationConfig.FILE_NAME);
        CommentedConfig cfg = TomlConfigLoader.load(
                file,
                "config/" + ModerationConfig.FILE_NAME,
                TomlConfigLoader.backupsDir(baseDir),
                Set.of(
                        "exempt_and_limits.max_ban_duration_by_group",
                        "exempt_and_limits.max_mute_duration_by_group",
                        "exempt_and_limits.max_warn_duration_by_group",
                        "templates",
                        "warnings_and_actions.actions"
                )
        );
        Snapshot snap = readFrom(cfg);
        SNAPSHOT.set(snap);
        return snap;
    }

    static Snapshot readFrom(CommentedConfig cfg) {
        Snapshot d = Snapshot.defaults();
        return new Snapshot(
                TomlConfigLoader.getBool(cfg, List.of("alt_detection", "alert_on_banned_alt_join"), d.alertOnBannedAltJoin()),
                TomlConfigLoader.getBool(cfg, List.of("alt_detection", "alert_on_muted_alt_join"), d.alertOnMutedAltJoin()),
                TomlConfigLoader.getInt(cfg, List.of("alt_detection", "max_accounts_per_ip"), d.maxAccountsPerIp()),
                TomlConfigLoader.getString(cfg, List.of("alt_detection", "max_accounts_kick_message"), d.maxAccountsKickMessage()),
                TomlConfigLoader.getBool(cfg, List.of("cross_server_sync", "enabled"), d.crossServerSyncEnabled()),
                Math.max(2, TomlConfigLoader.getInt(cfg, List.of("cross_server_sync", "interval_seconds"), d.crossServerSyncIntervalSeconds())),
                TomlConfigLoader.getBool(cfg, List.of("chat_filter", "enabled"), d.chatFilterEnabled()),
                TomlConfigLoader.getBool(cfg, List.of("chat_filter", "block_links"), d.chatFilterBlockLinks()),
                TomlConfigLoader.getBool(cfg, List.of("chat_filter", "block_ips"), d.chatFilterBlockIps()),
                TomlConfigLoader.getBool(cfg, List.of("chat_filter", "block_repeats"), d.chatFilterBlockRepeats()),
                Math.max(0, TomlConfigLoader.getInt(cfg, List.of("chat_filter", "repeat_cooldown_seconds"), d.chatFilterRepeatCooldownSeconds())),
                Math.max(0, Math.min(100, TomlConfigLoader.getInt(cfg, List.of("chat_filter", "max_caps_percent"), d.chatFilterMaxCapsPercent()))),
                Math.max(1, TomlConfigLoader.getInt(cfg, List.of("chat_filter", "min_caps_length"), d.chatFilterMinCapsLength())),
                TomlConfigLoader.getStringList(cfg, List.of("chat_filter", "blocked_words"), d.chatFilterBlockedWords()),
                TomlConfigLoader.getStringList(cfg, List.of("chat_filter", "allowed_domains"), d.chatFilterAllowedDomains()),
                TomlConfigLoader.getBool(cfg, List.of("geoip", "enabled"), d.geoipEnabled()),
                TomlConfigLoader.getString(cfg, List.of("geoip", "api_url_template"), d.geoipApiUrlTemplate()),
                Math.max(500, Math.min(15000, TomlConfigLoader.getInt(cfg, List.of("geoip", "timeout_ms"), d.geoipTimeoutMs())))
        );
    }

    public static void setForTest(Snapshot snapshot) {
        SNAPSHOT.set(snapshot != null ? snapshot : Snapshot.defaults());
    }

    public record Snapshot(
            boolean alertOnBannedAltJoin,
            boolean alertOnMutedAltJoin,
            int maxAccountsPerIp,
            String maxAccountsKickMessage,
            boolean crossServerSyncEnabled,
            int crossServerSyncIntervalSeconds,
            boolean chatFilterEnabled,
            boolean chatFilterBlockLinks,
            boolean chatFilterBlockIps,
            boolean chatFilterBlockRepeats,
            int chatFilterRepeatCooldownSeconds,
            int chatFilterMaxCapsPercent,
            int chatFilterMinCapsLength,
            List<String> chatFilterBlockedWords,
            List<String> chatFilterAllowedDomains,
            boolean geoipEnabled,
            String geoipApiUrlTemplate,
            int geoipTimeoutMs
    ) {
        public static Snapshot defaults() {
            return new Snapshot(
                    true,
                    true,
                    0,
                    "&cToo many accounts are already online from your IP address.",
                    false,
                    5,
                    false,
                    true,
                    true,
                    true,
                    3,
                    70,
                    8,
                    List.of(),
                    List.of(),
                    false,
                    "",
                    3000
            );
        }
    }
}
