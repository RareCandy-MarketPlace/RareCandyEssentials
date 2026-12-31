package com.rarecandy.essentials.config;

import com.electronwill.nightconfig.core.CommentedConfig;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

public final class EssentialsExtraConfig {

    private static final AtomicReference<Snapshot> SNAPSHOT = new AtomicReference<>(Snapshot.defaults());

    private EssentialsExtraConfig() {
    }

    public static Snapshot get() {
        return SNAPSHOT.get();
    }

    public static Snapshot load(Path configRootDir) {
        Path baseDir = EssentialsConfig.resolveModDir(configRootDir);
        TomlConfigLoader.ensureDirectories(baseDir);
        Path file = TomlConfigLoader.configDir(baseDir).resolve(SplitTomlConfigs.GAMEPLAY_FILE);
        CommentedConfig cfg = TomlConfigLoader.load(
                file,
                "config/" + SplitTomlConfigs.GAMEPLAY_FILE,
                TomlConfigLoader.backupsDir(baseDir),
                Set.of("rtp.centers")
        );
        Snapshot snap = readFrom(cfg);
        SNAPSHOT.set(snap);
        return snap;
    }

    static Snapshot readFrom(CommentedConfig cfg) {
        Snapshot d = Snapshot.defaults();
        return new Snapshot(
                TomlConfigLoader.getBool(cfg, List.of("antibuild", "enabled"), d.antiBuildEnabled()),
                normalizeIds(TomlConfigLoader.getStringList(cfg, List.of("antibuild", "blocked_break"), List.of())),
                normalizeIds(TomlConfigLoader.getStringList(cfg, List.of("antibuild", "blocked_place"), List.of())),
                normalizeIds(TomlConfigLoader.getStringList(cfg, List.of("antibuild", "blocked_use"), List.of())),
                TomlConfigLoader.getBool(cfg, List.of("antibuild", "block_pvp"), d.blockPvp())
        );
    }

    private static Set<String> normalizeIds(List<String> ids) {
        if (ids == null || ids.isEmpty()) {
            return Set.of();
        }
        return ids.stream()
                .filter(s -> s != null && !s.isBlank())
                .map(s -> s.trim().toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
    }

    public static void setForTest(Snapshot snapshot) {
        SNAPSHOT.set(snapshot != null ? snapshot : Snapshot.defaults());
    }

    public record Snapshot(
            boolean antiBuildEnabled,
            Set<String> blockedBreak,
            Set<String> blockedPlace,
            Set<String> blockedUse,
            boolean blockPvp
    ) {
        public static Snapshot defaults() {
            return new Snapshot(false, Set.of(), Set.of(), Set.of(), false);
        }

        public boolean isBreakBlocked(String id) {
            return antiBuildEnabled && id != null && blockedBreak.contains(id.toLowerCase(Locale.ROOT));
        }

        public boolean isPlaceBlocked(String id) {
            return antiBuildEnabled && id != null && blockedPlace.contains(id.toLowerCase(Locale.ROOT));
        }

        public boolean isUseBlocked(String id) {
            return antiBuildEnabled && id != null && blockedUse.contains(id.toLowerCase(Locale.ROOT));
        }
    }
}
