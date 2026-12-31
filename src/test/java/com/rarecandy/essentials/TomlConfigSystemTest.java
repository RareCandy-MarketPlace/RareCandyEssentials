package com.rarecandy.essentials;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.rarecandy.essentials.config.EssentialsConfig;
import com.rarecandy.essentials.config.LocaleConfig;
import com.rarecandy.essentials.config.TomlConfigLoader;
import com.rarecandy.essentials.config.WorthConfig;
import com.rarecandy.essentials.service.DiagnosticsDumpService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TomlConfigSystemTest {

    private static final List<String> EXPECTED_CONFIG_FILES = List.of(
            "core.json",
            "economy.json",
            "gameplay.json",
            "moderation.json",
            "social.json"
    );

    @Test
    void emptyDirGeneratesExactFolderSeparatedJsonLayout(@TempDir Path tempDir) throws Exception {
        EssentialsConfig.load(tempDir);
        WorthConfig.load(tempDir);
        LocaleConfig.load(tempDir);

        Path modDir = EssentialsConfig.resolveModDir(tempDir);
        try (Stream<Path> rootFiles = Files.list(modDir)) {
            List<String> loose = rootFiles.filter(Files::isRegularFile).map(p -> p.getFileName().toString()).sorted().toList();
            assertEquals(List.of(), loose,
                    "Expected no loose files at baseDir root, found: " + loose);
        }

        assertTrue(Files.isDirectory(EssentialsConfig.resolveConfigDir(tempDir)));
        assertTrue(Files.isDirectory(EssentialsConfig.resolveLangDir(tempDir)));
        assertTrue(Files.isDirectory(EssentialsConfig.resolveDataDir(tempDir)));
        assertTrue(Files.isDirectory(EssentialsConfig.resolveDumpsDir(tempDir)));

        List<String> configFiles;
        try (Stream<Path> s = Files.list(EssentialsConfig.resolveConfigDir(tempDir))) {
            configFiles = s.filter(Files::isRegularFile).map(p -> p.getFileName().toString()).sorted().toList();
        }
        assertEquals(EXPECTED_CONFIG_FILES, configFiles);

        List<String> langFiles;
        try (Stream<Path> s = Files.list(EssentialsConfig.resolveLangDir(tempDir))) {
            langFiles = s.filter(Files::isRegularFile).map(p -> p.getFileName().toString()).sorted().toList();
        }
        assertEquals(List.of("messages.json"), langFiles);

        for (String name : EXPECTED_CONFIG_FILES) {
            verifyJsonFile(EssentialsConfig.resolveConfigDir(tempDir).resolve(name), name);
        }
        verifyJsonFile(EssentialsConfig.resolveLangDir(tempDir).resolve("messages.json"), "messages.json");
    }

    @Test
    void savingRtpCenterAndWorthPricePersistsJsonAndSortsPrices(@TempDir Path tempDir) throws Exception {
        EssentialsConfig.ConfigSnapshot initial = EssentialsConfig.load(tempDir);
        EssentialsConfig.ConfigSnapshot updated = initial.withRtpCenter(
                "minecraft:overworld", new EssentialsConfig.RtpCenter(100.0, -250.0, 300, 2500));
        assertTrue(EssentialsConfig.saveRtpCenters(tempDir, updated));

        Path gameplayFile = EssentialsConfig.resolveSectionFile(tempDir, "gameplay.json");
        String gameplayText = Files.readString(gameplayFile, StandardCharsets.UTF_8);
        assertTrue(gameplayText.contains("minecraft:overworld"));
        assertEquals(300, EssentialsConfig.load(tempDir).rtpCenterByWorld().get("minecraft:overworld").minRadius());

        WorthConfig.WorthSnapshot worth = WorthConfig.load(tempDir);
        assertTrue(WorthConfig.save(tempDir, worth.withPrice("minecraft:amethyst_shard", new BigDecimal("12.50"))));
        String economyText = Files.readString(WorthConfig.resolveWorthFile(tempDir), StandardCharsets.UTF_8);
        assertTrue(economyText.indexOf("minecraft:amethyst_shard") < economyText.indexOf("minecraft:birch_log"));
        assertEquals(new BigDecimal("12.5"), WorthConfig.load(tempDir).lookup("minecraft:amethyst_shard").orElseThrow());
    }

    @Test
    void legacyTomlAutoMigratesToJsonWithoutOverwritingUserValues(@TempDir Path tempDir) throws Exception {
        Path gameplayToml = EssentialsConfig.resolveSectionFile(tempDir, "gameplay.toml");
        Files.createDirectories(gameplayToml.getParent());
        Files.writeString(gameplayToml,
                "# Custom admin note\n[entity_safety]\nmax_killall_radius = 128\n",
                StandardCharsets.UTF_8);

        EssentialsConfig.ConfigSnapshot cfg = EssentialsConfig.load(tempDir);
        assertEquals(128, cfg.maxKillAllRadius());
        assertTrue(cfg.protectPixelmonOnKillAll());
        assertEquals("BED_THEN_SPAWN", cfg.respawnPriority());

        Path gameplayJson = EssentialsConfig.resolveSectionFile(tempDir, "gameplay.json");
        assertTrue(Files.exists(gameplayJson));
        assertTrue(Files.exists(gameplayToml));
        String merged = Files.readString(gameplayJson, StandardCharsets.UTF_8);
        assertTrue(merged.contains("\"protect_pixelmon_on_killall\": true"));
        assertTrue(merged.contains("\"respawn_priority\": \"BED_THEN_SPAWN\""));
    }

    @Test
    void corruptingEconomyJsonBacksUpViaJsonConfigHelper(@TempDir Path tempDir) throws Exception {
        EssentialsConfig.ConfigSnapshot initial = EssentialsConfig.load(tempDir);
        assertTrue(EssentialsConfig.saveModules(tempDir, initial.withDebug(true)));

        Path economyFile = EssentialsConfig.resolveSectionFile(tempDir, "economy.json");
        Files.writeString(economyFile, "{broken json", StandardCharsets.UTF_8);

        EssentialsConfig.ConfigSnapshot reloaded = EssentialsConfig.load(tempDir);
        assertTrue(reloaded.debug());
        assertTrue(reloaded.sellProtectCustomItems());

        try (Stream<Path> cfgFiles = Files.list(EssentialsConfig.resolveConfigDir(tempDir))) {
            List<String> names = cfgFiles.map(p -> p.getFileName().toString()).toList();
            assertTrue(names.stream().anyMatch(n -> n.startsWith("economy.json.broken-")));
        }
    }

    @Test
    void dumpWritesIntoDumpsDirAndRedactsSecrets(@TempDir Path tempDir) throws Exception {
        String raw = "bot_token=secret-toml-token-999 password=myDbPass! webhook_url=https://discord.com/api/webhooks/111/secretA";
        Path dumpFile = DiagnosticsDumpService.writeDumpFile(tempDir, raw);
        assertEquals(EssentialsConfig.resolveDumpsDir(tempDir), dumpFile.getParent());
        String content = Files.readString(dumpFile, StandardCharsets.UTF_8);
        assertFalse(content.contains("secret-toml-token-999"));
        assertFalse(content.contains("myDbPass!"));
        assertFalse(content.contains("secretA"));
        assertTrue(content.contains("[REDACTED]"));
    }

    private static void verifyJsonFile(Path file, String name) throws Exception {
        String raw = Files.readString(file, StandardCharsets.UTF_8);
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            assertTrue(ch <= 127, "Non-ASCII char 0x" + Integer.toHexString(ch) + " at index " + i + " in " + name);
        }
        assertTrue(raw.trim().startsWith("{"), "Expected JSON object in " + name);
        int expectedVersion = "core.json".equals(name) ? 2 : 1;
        assertTrue(raw.contains("\"config_version\": " + expectedVersion),
                "Expected config_version " + expectedVersion + " in " + name);
    }
}
