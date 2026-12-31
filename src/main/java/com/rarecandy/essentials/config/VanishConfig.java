package com.rarecandy.essentials.config;

import com.electronwill.nightconfig.core.CommentedConfig;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

public final class VanishConfig {

    private static final AtomicReference<Snapshot> SNAPSHOT = new AtomicReference<>(Snapshot.defaults());

    private VanishConfig() {
    }

    public static Snapshot get() {
        return SNAPSHOT.get();
    }

    public static Snapshot load(Path configRootDir) {
        Path baseDir = EssentialsConfig.resolveModDir(configRootDir);
        TomlConfigLoader.ensureDirectories(baseDir);
        Path file = TomlConfigLoader.configDir(baseDir).resolve(SplitTomlConfigs.SOCIAL_FILE);
        CommentedConfig cfg = TomlConfigLoader.load(
                file,
                "config/" + SplitTomlConfigs.SOCIAL_FILE,
                TomlConfigLoader.backupsDir(baseDir),
                Set.of("chat_formatting.group_formats", "command_cooldowns.commands")
        );
        Snapshot snap = readFrom(cfg);
        SNAPSHOT.set(snap);
        return snap;
    }

    static Snapshot readFrom(CommentedConfig cfg) {
        Snapshot d = Snapshot.defaults();
        return new Snapshot(
                TomlConfigLoader.getBool(cfg, List.of("vanish", "fake_quit_on_enable"), d.fakeQuitOnEnable()),
                TomlConfigLoader.getBool(cfg, List.of("vanish", "fake_join_on_disable"), d.fakeJoinOnDisable()),
                TomlConfigLoader.getBool(cfg, List.of("vanish", "action_bar_indicator"), d.actionBarIndicator()),
                TomlConfigLoader.getString(cfg, List.of("vanish", "action_bar_text"), d.actionBarText()),
                TomlConfigLoader.getBool(cfg, List.of("vanish", "notify_staff"), d.notifyStaff()),
                TomlConfigLoader.getString(cfg, List.of("vanish", "notify_staff_vanish"), d.notifyStaffVanish()),
                TomlConfigLoader.getString(cfg, List.of("vanish", "notify_staff_unvanish"), d.notifyStaffUnvanish()),
                TomlConfigLoader.getBool(cfg, List.of("vanish", "auto_fly_on_vanish"), d.autoFlyOnVanish()),
                TomlConfigLoader.getBool(cfg, List.of("vanish", "auto_night_vision"), d.autoNightVision()),
                TomlConfigLoader.getBool(cfg, List.of("vanish", "block_game_events"), d.blockGameEvents()),
                TomlConfigLoader.getBool(cfg, List.of("vanish", "block_xp_pickup"), d.blockXpPickup()),
                TomlConfigLoader.getBool(cfg, List.of("vanish", "block_farmland_trample"), d.blockFarmlandTrample()),
                TomlConfigLoader.getBool(cfg, List.of("vanish", "block_projectile_hit"), d.blockProjectileHit()),
                TomlConfigLoader.getBool(cfg, List.of("vanish", "silent_sleep"), d.silentSleep()),
                TomlConfigLoader.getBool(cfg, List.of("vanish", "layered_vanish_levels"), d.layeredVanishLevels()),
                TomlConfigLoader.getBool(cfg, List.of("vanish", "hide_in_tab_complete"), d.hideInTabComplete()),
                TomlConfigLoader.getString(cfg, List.of("vanish", "fake_quit_message"), d.fakeQuitMessage()),
                TomlConfigLoader.getString(cfg, List.of("vanish", "fake_join_message"), d.fakeJoinMessage())
        );
    }

    public static void setForTest(Snapshot snapshot) {
        SNAPSHOT.set(snapshot != null ? snapshot : Snapshot.defaults());
    }

    public record Snapshot(
            boolean fakeQuitOnEnable,
            boolean fakeJoinOnDisable,
            boolean actionBarIndicator,
            String actionBarText,
            boolean notifyStaff,
            String notifyStaffVanish,
            String notifyStaffUnvanish,
            boolean autoFlyOnVanish,
            boolean autoNightVision,
            boolean blockGameEvents,
            boolean blockXpPickup,
            boolean blockFarmlandTrample,
            boolean blockProjectileHit,
            boolean silentSleep,
            boolean layeredVanishLevels,
            boolean hideInTabComplete,
            String fakeQuitMessage,
            String fakeJoinMessage
    ) {
        public static Snapshot defaults() {
            return new Snapshot(
                    false,
                    false,
                    true,
                    "&b[VANISHED] &7You are hidden from players.",
                    true,
                    "&8[Vanish] &e{player} &7is now vanished.",
                    "&8[Vanish] &e{player} &7is no longer vanished.",
                    true,
                    false,
                    true,
                    true,
                    true,
                    true,
                    true,
                    true,
                    true,
                    "&e{player} left the game",
                    "&e{player} joined the game"
            );
        }
    }
}
