package com.rarecandy.essentials.crates;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.mojang.logging.LogUtils;
import com.rarecandy.essentials.config.EssentialsConfig;
import com.rarecandy.essentials.config.TomlConfigLoader;
import com.rarecandy.essentials.kits.KitItemSerializer;
import com.rarecandy.rarecandyapi.item.ItemSpec;
import org.slf4j.Logger;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

public final class CrateConfigStore {

    public static final String CONFIG_FILE_NAME = "crates.toml";
    private static final List<String> BUNDLED_CRATES = List.of("vote.toml", "rare.toml", "legendary.toml");
    private static final Logger LOGGER = LogUtils.getLogger();

    public record CratesSettings(
            boolean enableCrates,
            CrateAnimationType defaultAnimation,
            boolean enableHolograms,
            double hologramYOffset,
            boolean shiftClickInstantOpen,
            boolean enableBulkOpen,
            int maxBulkOpen,
            boolean logOpeningsToDb,
            boolean logOpeningsToConsole,
            String discordRareWinChannelId,
            String antiDupeKeyTag,
            int particleAndHologramRadius,
            int maxConcurrentWorldAnimations
    ) {
        public CratesSettings(
                boolean enableCrates,
                CrateAnimationType defaultAnimation,
                boolean enableHolograms,
                double hologramYOffset,
                boolean shiftClickInstantOpen,
                boolean enableBulkOpen,
                int maxBulkOpen,
                boolean logOpeningsToDb,
                boolean logOpeningsToConsole,
                String discordRareWinChannelId,
                String antiDupeKeyTag
        ) {
            this(enableCrates, defaultAnimation, enableHolograms, hologramYOffset, shiftClickInstantOpen,
                    enableBulkOpen, maxBulkOpen, logOpeningsToDb, logOpeningsToConsole,
                    discordRareWinChannelId, antiDupeKeyTag, 24, 3);
        }

        public static CratesSettings defaults() {
            return new CratesSettings(
                    true,
                    CrateAnimationType.CSGO,
                    true,
                    1.75,
                    true,
                    true,
                    64,
                    true,
                    false,
                    "",
                    "rce_crate_key",
                    24,
                    3
            );
        }
    }

    public record LoadedCrates(CratesSettings settings, Map<String, CrateDefinition> crates) {
    }

    private CrateConfigStore() {
    }

    public static Path resolveConfigFile(Path configRootDir) {
        return EssentialsConfig.resolveSectionFile(configRootDir, CONFIG_FILE_NAME);
    }

    public static Path resolveCratesDir(Path configRootDir) {
        return EssentialsConfig.resolveModDir(configRootDir).resolve("crates");
    }

    public static Path resolveCrateFile(Path configRootDir, String crateId) {
        return resolveCratesDir(configRootDir).resolve(CrateDefinition.normalizeId(crateId) + ".toml");
    }

    public static LoadedCrates loadAll(Path configRootDir) {
        Path baseDir = EssentialsConfig.resolveModDir(configRootDir);
        TomlConfigLoader.ensureDirectories(baseDir);
        Path backupsDir = TomlConfigLoader.backupsDir(baseDir);
        Path cratesDir = resolveCratesDir(configRootDir);
        try {
            Files.createDirectories(cratesDir);
        } catch (IOException ex) {
            LOGGER.error("[RareCandyEssentials] Failed creating crates dir '{}': {}", cratesDir, ex.getMessage());
        }

        CommentedConfig cfg = TomlConfigLoader.load(
                resolveConfigFile(configRootDir),
                "config/" + CONFIG_FILE_NAME,
                backupsDir,
                Set.of()
        );
        CratesSettings settings = readSettings(cfg);

        if (isEmptyOfToml(cratesDir)) {
            seedDefaults(cratesDir);
        }

        Map<String, CrateDefinition> crates = new LinkedHashMap<>();
        try (Stream<Path> stream = Files.list(cratesDir)) {
            List<Path> files = stream
                    .filter(p -> Files.isRegularFile(p) && p.getFileName().toString().toLowerCase().endsWith(".toml"))
                    .sorted()
                    .toList();
            for (Path file : files) {
                try {
                    String fileName = file.getFileName().toString();
                    String fallbackId = fileName.substring(0, fileName.length() - 5);
                    CommentedConfig crateCfg = TomlConfigLoader.parseString(
                            Files.readString(file, java.nio.charset.StandardCharsets.UTF_8), fileName
                    );
                    CrateDefinition def = readCrate(crateCfg, fallbackId, settings);
                    crates.put(def.id(), def);
                } catch (Exception ex) {
                    LOGGER.error("[RareCandyEssentials] Failed loading crate file '{}': {}", file.getFileName(), ex.getMessage());
                }
            }
        } catch (IOException ex) {
            LOGGER.error("[RareCandyEssentials] Failed listing crates directory '{}': {}", cratesDir, ex.getMessage());
        }
        return new LoadedCrates(settings, Collections.unmodifiableMap(crates));
    }

    public static boolean saveCrate(Path configRootDir, CrateDefinition def) {
        if (configRootDir == null || def == null) {
            return false;
        }
        Path file = resolveCrateFile(configRootDir, def.id());
        CommentedConfig root = TomlConfigLoader.newOrderedConfig();
        root.set(List.of("config_version"), 1);
        root.setComment(List.of("config_version"), String.join("\n",
                " =============================================================================",
                " RareCandyEssentials - Crate Definition (" + def.id() + ")",
                " =============================================================================",
                " Edit via /crate edit " + def.id() + " OR directly here and run /crate reload.",
                " Animation Modes: CSGO | ROULETTE | WHEEL | COSMIC | WONDER | QUICK | INSTANT",
                " Key Modes:       BOTH | VIRTUAL | PHYSICAL",
                " Weighted Odds:   chance = weight / sum_of_all_weights * 100%",
                " Pity vs Milestones: pity_threshold guarantees EPIC/LEGENDARY; [[milestones]]",
                "   grants fixed bonus commands at total open counts.",
                " All 4 Item Formats (RareCandyAPI 1.1.0 ItemCodecHelper):",
                "   Shorthand | \"@item:<id> x<count>\" | Inline components | Full 1.21.1 SNBT",
                " Hologram Placeholders: {crate_name}, {keys_owned}, {total_opens}",
                " Command Placeholders:  {player}, {uuid}, {crate}, {reward}, {tier}",
                " Permissions: rarecandyessentials.crate.use | .crate.edit | .crate.admin",
                " Documentation: docs/crates.md | docs/permissions.md",
                " ============================================================================="
        ));
        root.set("id", def.id());
        root.set("display_name", def.displayName());
        root.set("enabled", def.enabled());
        root.set("permission", def.permission());
        root.set("animation_type", def.animationType().name());
        root.setComment(List.of("animation_type"), " Valid options: CSGO | ROULETTE | WHEEL | COSMIC | WONDER | QUICK | INSTANT");

        root.set(List.of("key", "mode"), def.keyMode().name());
        root.setComment(List.of("key"), " Key appearance, mode (BOTH | VIRTUAL | PHYSICAL), and anti-dupe flags. Optional: snbt, components.");
        root.set(List.of("key", "material"), def.keyMaterial());
        root.set(List.of("key", "custom_model_data"), def.keyCustomModelData());
        root.set(List.of("key", "display_name"), def.keyDisplayName());
        root.set(List.of("key", "lore"), new ArrayList<>(def.keyLore()));
        root.set(List.of("key", "glint"), def.keyGlint());
        root.set(List.of("key", "serial_keys"), def.serialKeys());
        root.set(List.of("key", "portable_item_enabled"), def.portableItemEnabled());
        if (!def.keySnbt().isEmpty()) {
            root.set(List.of("key", "snbt"), def.keySnbt());
        }
        if (!def.keyComponents().isEmpty()) {
            root.set(List.of("key", "components"), def.keyComponents());
        }

        root.set(List.of("hologram", "enabled"), def.hologramEnabled());
        root.setComment(List.of("hologram"), " Floating TextDisplay hologram above bound blocks (placeholders: {crate_name}, {keys_owned}, {total_opens}).");
        root.set(List.of("hologram", "lines"), new ArrayList<>(def.hologramLines()));

        root.set(List.of("effects", "spin_sound"), def.spinSound());
        root.setComment(List.of("effects"), " SoundEvents, particle types, and fireworks on EPIC/LEGENDARY wins.");
        root.set(List.of("effects", "win_sound"), def.winSound());
        root.set(List.of("effects", "particle_type"), def.particleType());
        root.set(List.of("effects", "firework_on_rare_win"), def.fireworkOnRareWin());

        root.set(List.of("mechanics", "pity_threshold"), def.pityThreshold());
        root.setComment(List.of("mechanics"), " pity_threshold (0 = off), cooldown_seconds, economy fee, and preview_rows (3..6).");
        root.set(List.of("mechanics", "cooldown_seconds"), def.cooldownSeconds());
        root.set(List.of("mechanics", "cost_currency"), def.costCurrency());
        root.set(List.of("mechanics", "cost_amount"), def.costAmount().stripTrailingZeros().toPlainString());
        root.set(List.of("mechanics", "preview_rows"), def.previewRows());

        List<CommentedConfig> rewardsOut = new ArrayList<>();
        for (CrateReward reward : def.rewards()) {
            CommentedConfig rCfg = TomlConfigLoader.newOrderedConfig();
            rCfg.set("id", reward.id());
            rCfg.set("display_name", reward.displayName());
            rCfg.set("rarity_tier", reward.rarity().name());
            rCfg.set("weight", reward.weight());
            rCfg.set("broadcast", reward.broadcast());
            rCfg.set("give_display_item", reward.giveDisplayItem());
            rCfg.set("icon", reward.icon());
            rCfg.set("lore", new ArrayList<>(reward.lore()));
            rCfg.set("items", new ArrayList<>(reward.itemsRaw()));
            rCfg.set("commands", new ArrayList<>(reward.commands()));
            rCfg.set("max_wins_per_player", reward.maxWinsPerPlayer());
            rCfg.set("fallback_commands", new ArrayList<>(reward.fallbackCommands()));
            rCfg.set("global_max_wins", reward.globalMaxWins());
            rCfg.set("global_reset_hours", reward.globalResetHours());
            if (!reward.grantKeys().isEmpty()) {
                rCfg.set("grant_keys", new ArrayList<>(reward.grantKeys()));
            }
            if (!reward.iconSnbt().isEmpty()) {
                rCfg.set("icon_snbt", reward.iconSnbt());
            }
            if (!reward.iconComponents().isEmpty()) {
                rCfg.set("icon_components", reward.iconComponents());
            }
            if (reward.iconCustomModelData() != null && reward.iconCustomModelData() > 0) {
                rCfg.set("icon_custom_model_data", reward.iconCustomModelData());
            }
            if (reward.iconGlint() != null) {
                rCfg.set("icon_glint", reward.iconGlint());
            }
            KitItemSerializer.writeItemSpecs(rCfg, "item_specs", reward.itemSpecs());
            rewardsOut.add(rCfg);
        }
        root.set("rewards", rewardsOut);
        if (!def.milestones().isEmpty()) {
            List<CommentedConfig> msOut = new ArrayList<>();
            for (CrateMilestone m : def.milestones()) {
                CommentedConfig mCfg = TomlConfigLoader.newOrderedConfig();
                mCfg.set("opens_required", m.opensRequired());
                mCfg.set("repeatable", m.repeatable());
                mCfg.set("display_name", m.displayName());
                mCfg.set("commands", new ArrayList<>(m.commands()));
                msOut.add(mCfg);
            }
            root.set("milestones", msOut);
        }
        return TomlConfigLoader.save(file, root);
    }

    public static boolean deleteCrateFile(Path configRootDir, String crateId) {
        if (configRootDir == null || crateId == null || crateId.isBlank()) {
            return false;
        }
        Path file = resolveCrateFile(configRootDir, crateId);
        try {
            return Files.deleteIfExists(file);
        } catch (IOException ex) {
            LOGGER.error("[RareCandyEssentials] Failed deleting crate file '{}': {}", file, ex.getMessage());
            return false;
        }
    }

    private static void seedDefaults(Path cratesDir) {
        for (String name : BUNDLED_CRATES) {
            String raw = TomlConfigLoader.readDefaultResource("crates/" + name);
            if (!raw.isEmpty()) {
                TomlConfigLoader.writeStringAtomically(cratesDir.resolve(name), raw);
            }
        }
    }

    private static boolean isEmptyOfToml(Path dir) {
        try (Stream<Path> s = Files.list(dir)) {
            return s.noneMatch(p -> Files.isRegularFile(p) && p.getFileName().toString().toLowerCase().endsWith(".toml"));
        } catch (IOException ex) {
            return true;
        }
    }

    private static CratesSettings readSettings(CommentedConfig cfg) {
        CratesSettings d = CratesSettings.defaults();
        boolean enabled = TomlConfigLoader.getBool(cfg, List.of("general", "enable_crates"), d.enableCrates());
        String animRaw = TomlConfigLoader.getString(cfg, List.of("general", "default_animation"), d.defaultAnimation().name());
        boolean holo = TomlConfigLoader.getBool(cfg, List.of("general", "enable_holograms"), d.enableHolograms());
        double holoY = TomlConfigLoader.getDouble(cfg, List.of("general", "hologram_y_offset"), d.hologramYOffset());
        boolean shiftInstant = TomlConfigLoader.getBool(cfg, List.of("general", "shift_click_instant_open"), d.shiftClickInstantOpen());
        boolean bulk = TomlConfigLoader.getBool(cfg, List.of("general", "enable_bulk_open"), d.enableBulkOpen());
        int rawMaxBulk = TomlConfigLoader.getInt(cfg, List.of("general", "max_bulk_open"), d.maxBulkOpen());
        int maxBulk = rawMaxBulk < 0 ? -1 : Math.max(1, Math.min(64, rawMaxBulk));
        boolean logDb = TomlConfigLoader.getBool(cfg, List.of("general", "log_openings_to_db"), d.logOpeningsToDb());
        boolean logConsole = TomlConfigLoader.getBool(cfg, List.of("general", "log_openings_to_console"), d.logOpeningsToConsole());
        String discordChannel = TomlConfigLoader.getString(cfg, List.of("general", "discord_rare_win_channel_id"), d.discordRareWinChannelId());
        String keyTag = TomlConfigLoader.getString(cfg, List.of("general", "anti_dupe_key_tag"), d.antiDupeKeyTag());
        if (keyTag == null || keyTag.isBlank()) {
            keyTag = "rce_crate_key";
        }
        int radius = Math.max(4, Math.min(128, TomlConfigLoader.getInt(cfg, List.of("general", "particle_and_hologram_radius"), 24)));
        int maxWorldAnims = Math.max(1, Math.min(20, TomlConfigLoader.getInt(cfg, List.of("general", "max_concurrent_world_animations"), 3)));
        return new CratesSettings(enabled, CrateAnimationType.fromString(animRaw), holo, holoY, shiftInstant, bulk, maxBulk,
                logDb, logConsole, discordChannel != null ? discordChannel.trim() : "", keyTag.trim(), radius, maxWorldAnims);
    }

    private static CrateDefinition readCrate(CommentedConfig cfg, String fallbackId, CratesSettings settings) {
        String id = TomlConfigLoader.getString(cfg, List.of("id"), fallbackId);
        String displayName = TomlConfigLoader.getString(cfg, List.of("display_name"), "&e" + id);
        boolean enabled = TomlConfigLoader.getBool(cfg, List.of("enabled"), true);
        String permission = TomlConfigLoader.getString(cfg, List.of("permission"), "");
        String animRaw = TomlConfigLoader.getString(cfg, List.of("animation_type"), settings.defaultAnimation().name());

        String modeRaw = TomlConfigLoader.getString(cfg, List.of("key", "mode"), "BOTH");
        String keyMat = TomlConfigLoader.getString(cfg, List.of("key", "material"), "minecraft:tripwire_hook");
        int keyCmd = TomlConfigLoader.getInt(cfg, List.of("key", "custom_model_data"), 0);
        String keyName = TomlConfigLoader.getString(cfg, List.of("key", "display_name"), "&e" + id + " Key");
        List<String> keyLore = TomlConfigLoader.getStringList(cfg, List.of("key", "lore"), List.of());
        boolean keyGlint = TomlConfigLoader.getBool(cfg, List.of("key", "glint"), true);
        boolean serialKeys = TomlConfigLoader.getBool(cfg, List.of("key", "serial_keys"), false);
        boolean portableItem = TomlConfigLoader.getBool(cfg, List.of("key", "portable_item_enabled"), false);
        String keySnbt = TomlConfigLoader.getString(cfg, List.of("key", "snbt"), "");
        String keyComponents = TomlConfigLoader.getString(cfg, List.of("key", "components"), "");

        boolean holoEnabled = TomlConfigLoader.getBool(cfg, List.of("hologram", "enabled"), true);
        List<String> holoLines = TomlConfigLoader.getStringList(cfg, List.of("hologram", "lines"),
                List.of("{crate_name}", "&7Keys Owned: &e{keys_owned}"));

        String spinSound = TomlConfigLoader.getString(cfg, List.of("effects", "spin_sound"), "minecraft:block.note_block.hat");
        String winSound = TomlConfigLoader.getString(cfg, List.of("effects", "win_sound"), "minecraft:entity.player.levelup");
        String particle = TomlConfigLoader.getString(cfg, List.of("effects", "particle_type"), "minecraft:happy_villager");
        boolean firework = TomlConfigLoader.getBool(cfg, List.of("effects", "firework_on_rare_win"), true);

        int pity = TomlConfigLoader.getInt(cfg, List.of("mechanics", "pity_threshold"), 0);
        int cd = TomlConfigLoader.getInt(cfg, List.of("mechanics", "cooldown_seconds"), 0);
        String costCurr = TomlConfigLoader.getString(cfg, List.of("mechanics", "cost_currency"), "dollars");
        BigDecimal costAmt = parseMoney(TomlConfigLoader.getString(cfg, List.of("mechanics", "cost_amount"), "0"));
        int previewRows = TomlConfigLoader.getInt(cfg, List.of("mechanics", "preview_rows"), 6);

        List<CrateReward> rewards = readRewards(cfg);
        List<CrateMilestone> milestones = readMilestones(cfg);
        return new CrateDefinition(
                id, displayName, enabled, permission, CrateAnimationType.fromString(animRaw),
                CrateKeyMode.fromString(modeRaw), keyMat, keyCmd, keyName, keyLore, keyGlint,
                holoEnabled, holoLines, spinSound, winSound, particle, firework,
                pity, cd, costCurr, costAmt, previewRows, rewards,
                serialKeys, portableItem, milestones, keySnbt, keyComponents
        );
    }

    private static List<CrateReward> readRewards(CommentedConfig cfg) {
        Object raw = cfg != null ? cfg.get("rewards") : null;
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<CrateReward> out = new ArrayList<>();
        int idx = 1;
        for (Object item : list) {
            if (!(item instanceof UnmodifiableConfig entry)) {
                continue;
            }
            String id = readString(entry, "id", "reward_" + idx);
            idx++;
            String name = readString(entry, "display_name", "&f" + id);
            CrateRarity rarity = CrateRarity.fromString(readString(entry, "rarity_tier", "COMMON"));
            Object rawWeight = entry.get("weight");
            double weight = rawWeight instanceof Number n ? n.doubleValue() : 10.0;
            Object rawBroadcast = entry.get("broadcast");
            boolean broadcast = rawBroadcast instanceof Boolean b && b;
            Object rawGiveDisplay = entry.get("give_display_item");
            boolean giveDisplay = rawGiveDisplay instanceof Boolean b && b;
            String icon = readString(entry, "icon", "minecraft:chest");
            List<String> lore = readStringList(entry, "lore");
            List<String> items = readStringList(entry, "items");
            List<String> cmds = readStringList(entry, "commands");
            Object rawMaxWins = entry.get("max_wins_per_player");
            int maxWins = rawMaxWins instanceof Number n ? n.intValue() : 0;
            List<String> fallbackCmds = readStringList(entry, "fallback_commands");
            Object rawGlobalMax = entry.get("global_max_wins");
            int globalMax = rawGlobalMax instanceof Number n ? n.intValue() : 0;
            Object rawGlobalReset = entry.get("global_reset_hours");
            int globalReset = rawGlobalReset instanceof Number n ? n.intValue() : 0;
            List<String> grantKeys = readStringList(entry, "grant_keys");
            String iconSnbt = readFallbackString(entry, "icon_snbt", "snbt");
            String iconComponents = readFallbackString(entry, "icon_components", "components");
            Integer iconCmd = readFallbackPositiveInt(entry, "icon_custom_model_data", "custom_model_data");
            Boolean iconGlint = readFallbackBoolean(entry, "icon_glint", "glint");
            List<ItemSpec> itemSpecs = KitItemSerializer.readItemSpecs(entry, "item_specs");

            out.add(new CrateReward(id, name, rarity, weight, broadcast, giveDisplay, icon, lore, items, cmds,
                    maxWins, fallbackCmds, globalMax, globalReset, grantKeys,
                    iconSnbt, iconComponents, iconCmd, iconGlint, itemSpecs));
        }
        return Collections.unmodifiableList(out);
    }

    private static List<CrateMilestone> readMilestones(CommentedConfig cfg) {
        Object raw = cfg != null ? cfg.get("milestones") : null;
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<CrateMilestone> out = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof UnmodifiableConfig entry)) {
                continue;
            }
            Object rawReq = entry.get("opens_required");
            int opens = rawReq instanceof Number n ? n.intValue() : 0;
            if (opens <= 0) {
                continue;
            }
            Object rawRep = entry.get("repeatable");
            boolean repeatable = rawRep instanceof Boolean b && b;
            String displayName = readString(entry, "display_name", "&eMilestone (" + opens + " opens)");
            List<String> cmds = readStringList(entry, "commands");
            out.add(new CrateMilestone(opens, repeatable, displayName, cmds));
        }
        return Collections.unmodifiableList(out);
    }

    private static String readString(UnmodifiableConfig cfg, String key, String fallback) {
        Object val = cfg.get(key);
        return val != null ? String.valueOf(val) : fallback;
    }

    private static String readFallbackString(UnmodifiableConfig cfg, String primary, String fallback) {
        Object val = cfg.get(primary);
        if (val == null) {
            val = cfg.get(fallback);
        }
        return val != null ? String.valueOf(val).trim() : "";
    }

    private static Integer readFallbackPositiveInt(UnmodifiableConfig cfg, String primary, String fallback) {
        Object val = cfg.get(primary);
        if (val == null) {
            val = cfg.get(fallback);
        }
        if (val instanceof Number n && n.intValue() > 0) {
            return n.intValue();
        }
        return null;
    }

    private static Boolean readFallbackBoolean(UnmodifiableConfig cfg, String primary, String fallback) {
        Object val = cfg.get(primary);
        if (val == null) {
            val = cfg.get(fallback);
        }
        return val instanceof Boolean b ? b : null;
    }

    private static List<String> readStringList(UnmodifiableConfig cfg, String key) {
        Object val = cfg.get(key);
        if (!(val instanceof List<?> raw)) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (Object item : raw) {
            if (item != null) {
                String text = String.valueOf(item);
                if (!text.isBlank()) {
                    out.add(text);
                }
            }
        }
        return Collections.unmodifiableList(out);
    }

    private static BigDecimal parseMoney(String raw) {
        if (raw == null || raw.isBlank()) {
            return BigDecimal.ZERO;
        }
        try {
            BigDecimal parsed = new BigDecimal(raw.trim());
            return parsed.compareTo(BigDecimal.ZERO) < 0 ? BigDecimal.ZERO : parsed;
        } catch (NumberFormatException ex) {
            LOGGER.warn("[RareCandyEssentials] Invalid crate cost_amount '{}'; defaulting to 0.", raw);
            return BigDecimal.ZERO;
        }
    }
}
