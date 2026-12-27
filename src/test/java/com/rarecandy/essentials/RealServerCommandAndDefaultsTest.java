package com.rarecandy.essentials;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.mojang.brigadier.CommandDispatcher;
import com.rarecandy.essentials.command.CommandRegistrar;
import com.rarecandy.essentials.config.DiscordConfig;
import com.rarecandy.essentials.config.EssentialsConfig;
import com.rarecandy.essentials.config.LocaleConfig;
import com.rarecandy.essentials.config.ModerationConfig;
import com.rarecandy.essentials.config.TomlConfigLoader;
import com.rarecandy.essentials.config.WorthConfig;
import com.rarecandy.essentials.crates.CrateConfigStore;
import com.rarecandy.essentials.crates.CrateDefinition;
import com.rarecandy.essentials.crates.CrateReward;
import com.rarecandy.essentials.customcmd.CustomCommandConfig;
import com.rarecandy.essentials.kits.KitConfigStore;
import com.rarecandy.essentials.kits.KitDefinition;
import com.rarecandy.essentials.kits.KitItemSerializer;
import com.rarecandy.essentials.rewards.RewardConfigStore;
import com.rarecandy.essentials.rewards.RewardTier;
import com.rarecandy.essentials.rewards.RewardTrackType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RealServerCommandAndDefaultsTest {

    private static final Set<String> VANILLA_ITEM_KEYS = collectVanillaItemFieldNames();

    private static Set<String> collectVanillaItemFieldNames() {
        Set<String> names = new HashSet<>();
        for (Field field : Items.class.getDeclaredFields()) {
            names.add(field.getName().toLowerCase(Locale.ROOT));
        }
        return names;
    }

    @Test
    void registersExpectedCommandsAndHonorsMasterModuleDisableSwitches(@TempDir Path tempDir) throws Exception {
        Path defaultsDir = tempDir.resolve("all_on");
        EssentialsConfig.load(defaultsDir);
        Path coreFile = EssentialsConfig.resolveSectionFile(defaultsDir, "core.toml");
        String coreAllOn = Files.readString(coreFile, StandardCharsets.UTF_8)
                .replace("discord = false", "discord = true");
        Files.writeString(coreFile, coreAllOn, StandardCharsets.UTF_8);

        List<String> issues = new ArrayList<>();
        EssentialsConfig.loadWithReport(defaultsDir, issues);
        assertTrue(issues.isEmpty(), "Unexpected core config issues: " + issues);

        CommandDispatcher<CommandSourceStack> fullDispatcher = new CommandDispatcher<>();
        CommandRegistrar.register(fullDispatcher);
        Set<String> fullRoots = fullDispatcher.getRoot().getChildren().stream()
                .map(n -> n.getName())
                .collect(java.util.stream.Collectors.toSet());

        List<String> requiredRoots = List.of(
                "ess", "essentials", "spawn", "motd", "rules", "home", "homes", "warp", "warps",
                "tpa", "back", "rtp", "eban", "tempban", "ipban", "unban", "mute", "warn", "ekick",
                "allow", "unlink", "ipreport", "namehistory", "lastuuid", "lockdown", "clearchat",
                "kit", "kits", "rewards", "daily", "weekly", "monthly", "crate", "crates",
                "balance", "worth", "sell", "discord"
        );
        for (String root : requiredRoots) {
            assertTrue(fullRoots.contains(root), "Missing expected root command: /" + root);
        }

        Map<String, List<String>> disableChecks = Map.of(
                "enable_crates", List.of("crate", "crates"),
                "enable_moderation", List.of("eban", "tempban", "ipban", "mute", "warn", "allow", "unlink", "ipreport", "lockdown"),
                "enable_kits", List.of("kit", "kits", "createkit", "delkit"),
                "enable_rewards", List.of("rewards", "daily", "weekly", "monthly"),
                "enable_discord", List.of("discord")
        );

        for (Map.Entry<String, List<String>> check : disableChecks.entrySet()) {
            Path modDir = tempDir.resolve("disable_" + check.getKey());
            EssentialsConfig.load(modDir);
            Path modCore = EssentialsConfig.resolveSectionFile(modDir, "core.toml");
            String text = Files.readString(modCore, StandardCharsets.UTF_8)
                    .replace("discord = false", "discord = true")
                    .replace(check.getKey() + " = true", check.getKey() + " = false");
            Files.writeString(modCore, text, StandardCharsets.UTF_8);

            EssentialsConfig.load(modDir);
            CommandDispatcher<CommandSourceStack> disp = new CommandDispatcher<>();
            CommandRegistrar.register(disp);
            Set<String> roots = disp.getRoot().getChildren().stream()
                    .map(n -> n.getName())
                    .collect(java.util.stream.Collectors.toSet());

            assertTrue(roots.contains("ess"), "Core /ess must remain registered when disabling " + check.getKey());
            for (String blocked : check.getValue()) {
                assertFalse(roots.contains(blocked),
                        "Command /" + blocked + " must not register when " + check.getKey() + " = false");
            }
        }

        EssentialsConfig.load(defaultsDir);
    }

    @Test
    void parsesAllBundledDefaultTomlsAndValidatesVanillaItemIds(@TempDir Path tempDir) throws Exception {
        Path defaultsRoot = Path.of("src", "main", "resources", "defaults", "rarecandyessentials");
        assertTrue(Files.isDirectory(defaultsRoot), "Missing bundled defaults directory");

        int tomlCount = 0;
        try (Stream<Path> stream = Files.walk(defaultsRoot)) {
            List<Path> tomlFiles = stream
                    .filter(p -> Files.isRegularFile(p) && p.getFileName().toString().endsWith(".toml"))
                    .sorted()
                    .toList();
            for (Path toml : tomlFiles) {
                String text = Files.readString(toml, StandardCharsets.UTF_8);
                CommentedConfig parsed = TomlConfigLoader.parseString(text, toml.toString());
                assertNotNull(parsed, "Failed parsing " + toml);
                tomlCount++;
            }
        }
        assertTrue(tomlCount >= 22, "Expected at least 22 bundled TOML files, found " + tomlCount);

        List<String> issues = new ArrayList<>();
        EssentialsConfig.loadWithReport(tempDir, issues);
        assertTrue(issues.isEmpty(), "Core/split TOML load issues: " + issues);
        assertNotNull(ModerationConfig.get());
        assertNotNull(DiscordConfig.load(tempDir));
        assertNotNull(WorthConfig.load(tempDir));
        assertNotNull(LocaleConfig.load(tempDir));
        assertNotNull(CustomCommandConfig.load(tempDir));

        KitConfigStore.LoadedData kits = KitConfigStore.loadAll(tempDir, Map.of());
        assertFalse(kits.kits().isEmpty());
        for (KitDefinition kit : kits.kits().values()) {
            assertVanillaItemIdIfMinecraft(kit.icon(), "kit:" + kit.id() + ":icon");
            for (String itemEntry : kit.itemsRaw()) {
                assertShorthandVanillaIfMinecraft(itemEntry, "kit:" + kit.id() + ":item");
            }
        }

        RewardConfigStore.LoadedRewards rewards = RewardConfigStore.loadAll(tempDir);
        for (RewardTrackType track : RewardTrackType.values()) {
            List<RewardTier> tiers = rewards.tiersByTrack().get(track);
            assertNotNull(tiers);
            assertFalse(tiers.isEmpty());
            for (RewardTier tier : tiers) {
                assertVanillaItemIdIfMinecraft(tier.icon(), "reward:" + track.id() + ":" + tier.day() + ":icon");
                for (String itemEntry : tier.itemsRaw()) {
                    assertShorthandVanillaIfMinecraft(itemEntry, "reward:" + track.id() + ":" + tier.day() + ":item");
                }
            }
        }

        CrateConfigStore.LoadedCrates crates = CrateConfigStore.loadAll(tempDir);
        assertEquals(3, crates.crates().size());
        for (CrateDefinition crate : crates.crates().values()) {
            assertVanillaItemIdIfMinecraft(crate.keyMaterial(), "crate:" + crate.id() + ":key");
            for (CrateReward reward : crate.rewards()) {
                assertVanillaItemIdIfMinecraft(reward.icon(), "crate:" + crate.id() + ":" + reward.id() + ":icon");
                for (String itemEntry : reward.itemsRaw()) {
                    assertShorthandVanillaIfMinecraft(itemEntry, "crate:" + crate.id() + ":" + reward.id() + ":item");
                }
            }
        }
    }

    private static void assertShorthandVanillaIfMinecraft(String entry, String context) {
        if (entry == null || entry.isBlank() || KitItemSerializer.isSnbtEntry(entry)) {
            return;
        }
        Optional<KitItemSerializer.ShorthandItem> parsed = KitItemSerializer.parseShorthand(entry);
        assertTrue(parsed.isPresent(), "Invalid item shorthand in " + context + ": " + entry);
        assertVanillaItemIdIfMinecraft(parsed.get().itemId(), context);
    }

    private static void assertVanillaItemIdIfMinecraft(String rawId, String context) {
        if (rawId == null || rawId.isBlank()) {
            return;
        }
        String norm = rawId.trim().toLowerCase(java.util.Locale.ROOT);
        if (!norm.contains(":")) {
            norm = "minecraft:" + norm;
        }
        if (!norm.startsWith("minecraft:")) {
            return;
        }
        ResourceLocation rl = ResourceLocation.tryParse(norm);
        assertNotNull(rl, "Invalid ResourceLocation in " + context + ": " + norm);
        assertTrue(VANILLA_ITEM_KEYS.contains(rl.getPath()),
                "Missing vanilla item in net.minecraft.world.item.Items for " + context + ": " + norm);
    }
}
