package com.rarecandy.essentials;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.rarecandy.essentials.config.TomlConfigLoader;
import com.rarecandy.essentials.kits.KitConfigStore;
import com.rarecandy.essentials.kits.KitDefinition;
import com.rarecandy.essentials.rewards.RewardConfigStore;
import com.rarecandy.essentials.rewards.RewardTier;
import com.rarecandy.essentials.rewards.RewardTrackType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TomlTemplateDocumentationTest {

    @Test
    void allBundledDefaultsParseAreAsciiAndHaveHeaderBanners() throws Exception {
        Path defaultsRoot = Path.of("src", "main", "resources", "defaults", "rarecandyessentials");
        assertTrue(Files.isDirectory(defaultsRoot), "Missing defaults directory: " + defaultsRoot.toAbsolutePath());

        List<Path> tomlFiles = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(defaultsRoot)) {
            walk.filter(p -> Files.isRegularFile(p) && p.getFileName().toString().endsWith(".toml"))
                    .sorted()
                    .forEach(tomlFiles::add);
        }
        assertEquals(15, tomlFiles.size(), "Expected 15 bundled TOML templates");

        for (Path file : tomlFiles) {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            assertAscii(file.toString(), text);
            assertTrue(text.trim().startsWith("#"), "Missing # header banner in " + file);
            CommentedConfig parsed = TomlConfigLoader.parseString(text, file.toString());
            assertNotNull(parsed);
            assertFalse(parsed.entrySet().isEmpty(), "Parsed empty TOML: " + file);
        }
    }

    @Test
    void configTemplatesContainExpectedKeysAcrossSections() throws Exception {
        Path cfgRoot = Path.of("src", "main", "resources", "defaults", "rarecandyessentials");

        CommentedConfig core = parsePath(cfgRoot.resolve("config/core.toml"));
        for (String p : List.of(
                "config_version", "debug", "automatic_configuration_upgrade",
                "database.type", "database.sqlite_file",
                "modules.enable_essentials_core", "modules.enable_moderation",
                "modules.enable_kits", "modules.enable_rewards",
                "permissions.strict_luckperms_mode", "permissions.strict_luckperms_op_bypass",
                "permissions.fix_pixelmon_missing_permission_nodes",
                "coexistence.respect_ecobridge", "coexistence.enable_root_eco_commands",
                "coexistence.override_vanilla_moderation", "gui.homes_gui_default", "gui.warps_gui_default", "gui.staff_gui_enabled"
        )) {
            assertTrue(core.contains(List.of(p.split("\\."))), "Missing in core.toml: " + p);
        }

        CommentedConfig gameplay = parsePath(cfgRoot.resolve("config/gameplay.toml"));
        assertTrue(gameplay.contains(List.of("rtp", "avoid_ocean_biomes")), "Missing rtp.avoid_ocean_biomes in gameplay.toml");

        CommentedConfig moderation = parsePath(cfgRoot.resolve("config/moderation.toml"));
        for (String p : List.of(
                "general.allow_loopback_ipban", "vanilla_sync.sync_bans_to_vanilla",
                "exempt_and_limits.enforce_luckperms_weight", "mute_settings.mute_blocks_ip_alts",
                "warnings_and_actions.default_warn_duration", "templates.enabled", "lockdown.enabled",
                "screens.ban_screen", "broadcasts.hover_tooltip"
        )) {
            assertTrue(moderation.contains(List.of(p.split("\\."))), "Missing in moderation.toml: " + p);
        }

        CommentedConfig kits = parsePath(cfgRoot.resolve("config/kits.toml"));
        for (String p : List.of(
                "settings.enabled", "settings.skip_category_menu_when_single", "settings.default_require_inventory_space",
                "settings.drop_overflow_items", "settings.drop_on_full_inventory", "settings.claim_kit_short_command",
                "settings.default_currency"
        )) {
            assertTrue(kits.contains(List.of(p.split("\\."))), "Missing in kits.toml: " + p);
        }

        CommentedConfig rewards = parsePath(cfgRoot.resolve("config/rewards.toml"));
        for (String p : List.of(
                "general.enabled", "general.max_claims_per_ip", "playtime_gate.min_playtime_minutes",
                "join_reminder.auto_claim_on_join", "hologram_and_chest.hub_label",
                "tracks.daily.reset_mode", "tracks.weekly.cooldown_seconds", "tracks.monthly.streak_reset_hours"
        )) {
            assertTrue(rewards.contains(List.of(p.split("\\."))), "Missing in rewards.toml: " + p);
        }
    }

    @Test
    void programmaticWritersEmitJsonAndRoundTrip(@TempDir Path tempDir) throws Exception {
        KitDefinition kit = new KitDefinition(
                "doc_event", "&eEvent Kit", "event", "minecraft:diamond", 5,
                List.of("&7Event pack"), "rarecandyessentials.kit.doc_event",
                3600L, false, false, BigDecimal.TEN, "dollars", true, false,
                List.of("minecraft:diamond x2"), List.of("eco give {player} 100"),
                List.of("&a$100"), "Admin", 1000L
        );
        assertTrue(KitConfigStore.saveKit(tempDir, kit));
        Path kitFile = KitConfigStore.resolveKitFile(tempDir, "doc_event");
        assertTrue(kitFile.getFileName().toString().endsWith(".json"));
        String kitText = Files.readString(kitFile, StandardCharsets.UTF_8);
        assertAscii("doc_event.json", kitText);
        assertTrue(kitText.trim().startsWith("{"));
        KitDefinition loadedKit = KitConfigStore.loadAll(tempDir, Map.of()).kits().get("doc_event");
        assertNotNull(loadedKit);
        assertEquals("event", loadedKit.category());
        assertEquals(List.of("minecraft:diamond x2"), loadedKit.itemsRaw());

        RewardTier tier = new RewardTier(
                1, "&aDay 1", "minecraft:emerald", List.of("&7Bonus"), false, "",
                "dollars", BigDecimal.valueOf(250), List.of("minecraft:emerald x2"),
                List.of("eco give {player} 500"), "", "", "", "", false
        );
        assertTrue(RewardConfigStore.saveTrackTiers(tempDir, RewardTrackType.DAILY, List.of(tier)));
        Path rewardFile = RewardConfigStore.resolveTrackFile(tempDir, RewardTrackType.DAILY);
        assertTrue(rewardFile.getFileName().toString().endsWith(".json"));
        String rewardText = Files.readString(rewardFile, StandardCharsets.UTF_8);
        assertAscii("daily.json", rewardText);
        assertTrue(rewardText.trim().startsWith("{"));
        List<RewardTier> loadedTiers = RewardConfigStore.loadAll(tempDir).tiersByTrack().get(RewardTrackType.DAILY);
        assertEquals(1, loadedTiers.size());
        assertEquals(BigDecimal.valueOf(250), loadedTiers.get(0).economyAmount());
    }

    private static CommentedConfig parsePath(Path path) throws Exception {
        String text = Files.readString(path, StandardCharsets.UTF_8);
        return TomlConfigLoader.parseString(text, path.toString());
    }

    private static void assertAscii(String label, String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            assertTrue(c <= 127, "Non-ASCII char (code " + (int) c + ") at index " + i + " in " + label);
        }
    }
}
