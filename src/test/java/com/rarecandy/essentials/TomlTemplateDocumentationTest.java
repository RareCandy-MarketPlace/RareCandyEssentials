package com.rarecandy.essentials;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.rarecandy.essentials.config.TomlConfigLoader;
import com.rarecandy.essentials.crates.CrateAnimationType;
import com.rarecandy.essentials.crates.CrateConfigStore;
import com.rarecandy.essentials.crates.CrateDefinition;
import com.rarecandy.essentials.crates.CrateKeyMode;
import com.rarecandy.essentials.crates.CrateRarity;
import com.rarecandy.essentials.crates.CrateReward;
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
        assertEquals(22, tomlFiles.size(), "Expected 22 bundled TOML templates");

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

        CommentedConfig connections = parsePath(cfgRoot.resolve("connections.toml"));
        for (String p : List.of(
                "discord.bot_token", "discord.chat_webhook_url", "discord.staff_webhook_url", "discord.moderation_webhook_url",
                "database.host", "database.port", "database.database", "database.username", "database.password", "database.jdbc_params"
        )) {
            assertTrue(connections.contains(List.of(p.split("\\."))), "Missing in connections.toml: " + p);
        }

        CommentedConfig core = parsePath(cfgRoot.resolve("config/core.toml"));
        for (String p : List.of(
                "config_version", "debug", "automatic_configuration_upgrade",
                "libraries.auto_download_libraries", "libraries.maven_repository", "libraries.download_timeout_seconds",
                "database.type", "database.sqlite_file",
                "modules.enable_essentials_core", "modules.enable_moderation", "modules.enable_kits",
                "modules.enable_rewards", "modules.enable_crates", "modules.enable_discord",
                "permissions.strict_luckperms_mode", "permissions.strict_luckperms_op_bypass",
                "coexistence.respect_ecobridge", "coexistence.enable_root_eco_commands",
                "coexistence.override_vanilla_moderation", "gui.homes_gui_default", "gui.warps_gui_default", "gui.staff_gui_enabled"
        )) {
            assertTrue(core.contains(List.of(p.split("\\."))), "Missing in core.toml: " + p);
        }

        CommentedConfig discord = parsePath(cfgRoot.resolve("config/discord.toml"));
        for (String p : List.of(
                "connection.enabled", "connection.guild_id",
                "channels.chat_channel_id", "channels.staff_chat_channel_id", "channels.console_channel_id",
                "channels.moderation_channel_id", "channels.link_channel_id",
                "avatar_provider.online_uuid_template", "avatar_provider.offline_name_template", "avatar_provider.default_url",
                "chat_and_commands.log_discord_chat_to_console", "chat_and_commands.mc_to_discord_bot_format",
                "events.first_join_embed_color", "events.ignore_if_left_within_ms",
                "console_relay.filter_duplicate_exceptions_minutes", "console_commands.global_blocked_commands",
                "presence_and_topic.offline_topic_template", "channel_updater.text_channels", "channel_updater.voice_channels",
                "linking_and_rewards.grant_type", "linking_and_rewards.needs_online", "linking_and_rewards.online_role_id",
                "linking_pestering.mode", "punishment_sync.mute_sync.muted_role_id", "punishment_sync.ban_sync.direction",
                "debug.categories"
        )) {
            assertTrue(discord.contains(List.of(p.split("\\."))), "Missing in discord.toml: " + p);
        }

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

        CommentedConfig crates = parsePath(cfgRoot.resolve("config/crates.toml"));
        for (String p : List.of(
                "general.enable_crates", "general.default_animation", "general.anti_dupe_key_tag",
                "general.particle_and_hologram_radius", "general.max_concurrent_world_animations"
        )) {
            assertTrue(crates.contains(List.of(p.split("\\."))), "Missing in crates.toml: " + p);
        }
    }

    @Test
    void programmaticWritersEmitDocumentedTomlAndRoundTrip(@TempDir Path tempDir) throws Exception {
        KitDefinition kit = new KitDefinition(
                "doc_event", "&eEvent Kit", "event", "minecraft:diamond", 5,
                List.of("&7Event pack"), "rarecandyessentials.kit.doc_event",
                3600L, false, false, BigDecimal.TEN, "dollars", true, false,
                List.of("minecraft:diamond x2"), List.of("eco give {player} 100"),
                List.of("&a$100"), "Admin", 1000L
        );
        assertTrue(KitConfigStore.saveKit(tempDir, kit));
        String kitText = Files.readString(KitConfigStore.resolveKitFile(tempDir, "doc_event"), StandardCharsets.UTF_8);
        assertAscii("doc_event.toml", kitText);
        assertTrue(kitText.contains("RareCandyEssentials - Kit Definition (doc_event)"));
        assertTrue(kitText.contains("ItemCodecHelper"));
        KitDefinition loadedKit = KitConfigStore.loadAll(tempDir, Map.of()).kits().get("doc_event");
        assertNotNull(loadedKit);
        assertEquals("event", loadedKit.category());
        assertEquals(List.of("minecraft:diamond x2"), loadedKit.itemsRaw());

        RewardTier tier = new RewardTier(
                1, "&aDay 1", "minecraft:emerald", List.of("&7Bonus"), false, "",
                "dollars", BigDecimal.valueOf(250), List.of("minecraft:emerald x2"),
                List.of("crate key give {player} vote 1 --virtual"), "", "", "", "", false
        );
        assertTrue(RewardConfigStore.saveTrackTiers(tempDir, RewardTrackType.DAILY, List.of(tier)));
        String rewardText = Files.readString(RewardConfigStore.resolveTrackFile(tempDir, RewardTrackType.DAILY), StandardCharsets.UTF_8);
        assertAscii("daily.toml", rewardText);
        assertTrue(rewardText.contains("Daily Reward Track"));
        assertTrue(rewardText.contains("ItemCodecHelper"));
        List<RewardTier> loadedTiers = RewardConfigStore.loadAll(tempDir).tiersByTrack().get(RewardTrackType.DAILY);
        assertEquals(1, loadedTiers.size());
        assertEquals(BigDecimal.valueOf(250), loadedTiers.get(0).economyAmount());

        CrateReward reward = new CrateReward(
                "gem", "&bGem", CrateRarity.RARE, 10.0, false, false,
                "minecraft:diamond", List.of(), List.of("minecraft:diamond x3"),
                List.of(), 0, List.of()
        );
        CrateDefinition crate = new CrateDefinition(
                "event_crate", "&dEvent Crate", true, "", CrateAnimationType.CSGO,
                CrateKeyMode.BOTH, "minecraft:tripwire_hook", 0, "&dEvent Key",
                List.of(), true, true, List.of("{crate_name}", "{keys_owned}"),
                "minecraft:block.note_block.hat", "minecraft:entity.player.levelup",
                "minecraft:happy_villager", true, 10, 0, "dollars", BigDecimal.ZERO,
                4, List.of(reward)
        );
        assertTrue(CrateConfigStore.saveCrate(tempDir, crate));
        String crateText = Files.readString(CrateConfigStore.resolveCrateFile(tempDir, "event_crate"), StandardCharsets.UTF_8);
        assertAscii("event_crate.toml", crateText);
        assertTrue(crateText.contains("Crate Definition (event_crate)"));
        assertTrue(crateText.contains("CSGO | ROULETTE | WHEEL | COSMIC | WONDER | QUICK | INSTANT"));
        CrateDefinition loadedCrate = CrateConfigStore.loadAll(tempDir).crates().get("event_crate");
        assertNotNull(loadedCrate);
        assertEquals(CrateAnimationType.CSGO, loadedCrate.animationType());
        assertEquals(1, loadedCrate.rewards().size());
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
