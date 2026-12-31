package com.rarecandy.essentials.rewards;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.mojang.logging.LogUtils;
import com.rarecandy.essentials.config.EssentialsConfig;
import com.rarecandy.essentials.config.TomlConfigLoader;
import com.rarecandy.essentials.kits.KitItemSerializer;
import com.rarecandy.rarecandyapi.item.ItemSpec;
import org.slf4j.Logger;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class RewardConfigStore {

    public static final String CONFIG_FILE_NAME = "rewards.json";
    private static final String CONFIG_DEFAULT_RESOURCE = "config/rewards.toml";
    private static final Logger LOGGER = LogUtils.getLogger();

    public record TrackSettings(
            boolean enabled,
            RewardPolicy.ResetMode resetMode,
            long cooldownSeconds,
            long streakResetHours,
            boolean loopAfterFinalDay,
            long minPlaytimeMinutes,
            RewardPolicy.PlaytimeMode playtimeMode
    ) {
        public TrackSettings(
                boolean enabled,
                RewardPolicy.ResetMode resetMode,
                long cooldownSeconds,
                long streakResetHours,
                boolean loopAfterFinalDay
        ) {
            this(enabled, resetMode, cooldownSeconds, streakResetHours, loopAfterFinalDay,
                    -1L, RewardPolicy.PlaytimeMode.LIFETIME);
        }

        public long streakResetMs() {
            return streakResetHours <= 0L ? 0L : streakResetHours * 3_600_000L;
        }

        public static TrackSettings defaultFor(RewardTrackType type) {
            return switch (type) {
                case DAILY -> new TrackSettings(true, RewardPolicy.ResetMode.COOLDOWN, 86_400L, 48L, true,
                        10L, RewardPolicy.PlaytimeMode.DAY_AFTER_RESET);
                case WEEKLY -> new TrackSettings(true, RewardPolicy.ResetMode.COOLDOWN, 604_800L, 336L, true,
                        30L, RewardPolicy.PlaytimeMode.SINCE_RESET_CAPPED);
                case MONTHLY -> new TrackSettings(true, RewardPolicy.ResetMode.COOLDOWN, 2_592_000L, 1440L, true,
                        60L, RewardPolicy.PlaytimeMode.SINCE_RESET_CAPPED);
            };
        }
    }

    public record RewardsSettings(
            boolean enabled,
            String timezone,
            String overflowMode,
            String defaultCurrency,
            String defaultSound,
            String defaultParticle,
            long minPlaytimeMinutes,
            boolean joinReminderEnabled,
            int joinReminderDelaySeconds,
            boolean hologramEnabled,
            double hologramHeightOffset,
            boolean chestParticlesEnabled,
            String hubLabel,
            String dailyLabel,
            String weeklyLabel,
            String monthlyLabel,
            Map<RewardTrackType, TrackSettings> tracks
    ) {
        public TrackSettings track(RewardTrackType type) {
            return tracks.getOrDefault(type, TrackSettings.defaultFor(type));
        }

        public boolean requiresInventorySpace() {
            return "REQUIRE_SPACE".equalsIgnoreCase(overflowMode);
        }

        public String chestLabel(String trackOrHub) {
            if (trackOrHub == null) {
                return hubLabel;
            }
            return switch (trackOrHub.toLowerCase()) {
                case "daily" -> dailyLabel;
                case "weekly" -> weeklyLabel;
                case "monthly" -> monthlyLabel;
                default -> hubLabel;
            };
        }

        public static RewardsSettings defaults() {
            Map<RewardTrackType, TrackSettings> map = new EnumMap<>(RewardTrackType.class);
            for (RewardTrackType t : RewardTrackType.values()) {
                map.put(t, TrackSettings.defaultFor(t));
            }
            return new RewardsSettings(
                    true,
                    "UTC",
                    "DROP",
                    "dollars",
                    "minecraft:entity.player.levelup",
                    "minecraft:happy_villager",
                    15L,
                    true,
                    5,
                    true,
                    1.65,
                    true,
                    "&6&lREWARDS CHEST\n&eRight-click to claim!",
                    "&a&lDAILY REWARDS\n&7Right-click to open calendar",
                    "&b&lWEEKLY REWARDS\n&7Right-click to claim",
                    "&d&lMONTHLY REWARDS\n&7Right-click to claim",
                    Collections.unmodifiableMap(map)
            );
        }
    }

    public record LoadedRewards(
            RewardsSettings settings,
            Map<RewardTrackType, List<RewardTier>> tiersByTrack
    ) {
    }

    private static volatile int maxClaimsPerIp = 0;
    private static volatile boolean autoClaimOnJoin = false;

    private RewardConfigStore() {
    }

    public static int maxClaimsPerIp() {
        return maxClaimsPerIp;
    }

    public static boolean autoClaimOnJoin() {
        return autoClaimOnJoin;
    }

    public static void setMaxClaimsPerIpForTest(int cap) {
        maxClaimsPerIp = cap < 0 ? -1 : cap;
    }

    public static Path resolveConfigFile(Path configRootDir) {
        return EssentialsConfig.resolveSectionFile(configRootDir, CONFIG_FILE_NAME);
    }

    public static Path resolveRewardsDir(Path configRootDir) {
        return EssentialsConfig.resolveModDir(configRootDir).resolve("rewards");
    }

    public static Path resolveTrackFile(Path configRootDir, RewardTrackType track) {
        return resolveRewardsDir(configRootDir).resolve(track.id() + ".json");
    }

    public static LoadedRewards loadAll(Path configRootDir) {
        Path baseDir = EssentialsConfig.resolveModDir(configRootDir);
        TomlConfigLoader.ensureDirectories(baseDir);
        Path backupsDir = TomlConfigLoader.backupsDir(baseDir);
        Path cfgFile = resolveConfigFile(configRootDir);

        CommentedConfig cfg = TomlConfigLoader.load(
                cfgFile,
                CONFIG_DEFAULT_RESOURCE,
                backupsDir,
                Set.of()
        );
        RewardsSettings settings = readSettings(cfg);
        Map<RewardTrackType, List<RewardTier>> map = new EnumMap<>(RewardTrackType.class);
        for (RewardTrackType track : RewardTrackType.values()) {
            Path trackFile = resolveTrackFile(configRootDir, track);
            CommentedConfig trackCfg = TomlConfigLoader.load(
                    trackFile,
                    "rewards/" + track.id() + ".toml",
                    backupsDir,
                    Set.of("tiers")
            );
            map.put(track, readTiers(trackCfg, track, settings.defaultCurrency()));
        }
        return new LoadedRewards(settings, Collections.unmodifiableMap(map));
    }

    public static boolean saveTrackTiers(Path configRootDir, RewardTrackType track, List<RewardTier> tiers) {
        if (configRootDir == null || track == null || tiers == null) {
            return false;
        }
        Path file = resolveTrackFile(configRootDir, track);
        CommentedConfig root = TomlConfigLoader.newOrderedConfig();
        root.set(List.of("config_version"), 1);
        root.setComment(List.of("config_version"), String.join("\n",
                " =============================================================================",
                " RareCandyEssentials - " + track.displayName() + " Reward Track",
                " =============================================================================",
                " Edit via /daily edit " + track.id() + " OR directly and run /daily reload.",
                " All 4 Item Formats (RareCandyAPI 1.1.0 ItemCodecHelper):",
                "   1) Shorthand:         \"minecraft:emerald x2\"",
                "   2) Named custom ref:  \"@item:<id> x2\" (via /rcapi item save <id>)",
                "   3) Inline components: \"minecraft:paper[custom_model_data=1005] x1\"",
                "   4) Lossless SNBT:     '{id:\"minecraft:diamond\",count:2}' (via /rcapi iteminfo)",
                " Command Placeholders: {player}, {uuid}, {day}, {streak}, {track}",
                " Economy Example: commands = [\"eco give {player} 500\"]",
                " VIP Bypass: rewards.resetbypass | .playtimebypass | .ipbypass | .autoclaim",
                " Documentation: docs/rewards.md | docs/permissions.md",
                " ============================================================================="
        ));

        List<RewardTier> sorted = new ArrayList<>(tiers);
        sorted.sort(Comparator.comparingInt(RewardTier::day));
        List<CommentedConfig> outList = new ArrayList<>();
        for (RewardTier tier : sorted) {
            CommentedConfig entry = TomlConfigLoader.newOrderedConfig();
            entry.set("day", tier.day());
            entry.set("display_name", tier.displayName());
            entry.set("icon", tier.icon());
            entry.set("lore", new ArrayList<>(tier.lore()));
            entry.set("milestone", tier.milestone());
            entry.set("permission", tier.permission());
            entry.set("currency", tier.currency());
            entry.set("economy_amount", tier.economyAmount().stripTrailingZeros().toPlainString());
            entry.set("items", new ArrayList<>(tier.itemsRaw()));
            entry.set("commands", new ArrayList<>(tier.commands()));
            entry.set("sound", tier.sound());
            entry.set("particle", tier.particle());
            entry.set("title", tier.title());
            entry.set("subtitle", tier.subtitle());
            entry.set("broadcast", tier.broadcast());
            if (!tier.iconSnbt().isEmpty()) {
                entry.set("icon_snbt", tier.iconSnbt());
            }
            if (!tier.iconComponents().isEmpty()) {
                entry.set("icon_components", tier.iconComponents());
            }
            if (tier.iconCustomModelData() != null && tier.iconCustomModelData() > 0) {
                entry.set("icon_custom_model_data", tier.iconCustomModelData());
            }
            if (tier.iconGlint() != null) {
                entry.set("icon_glint", tier.iconGlint());
            }
            KitItemSerializer.writeItemSpecs(entry, "item_specs", tier.itemSpecs());
            outList.add(entry);
        }
        root.set("tiers", outList);
        boolean ok = TomlConfigLoader.save(file, root);
        if (!ok) {
            LOGGER.error("[RareCandyEssentials] Failed saving rewards track file '{}'.", file);
        }
        return ok;
    }

    private static RewardsSettings readSettings(CommentedConfig cfg) {
        RewardsSettings d = RewardsSettings.defaults();
        boolean enabled = TomlConfigLoader.getBool(cfg, List.of("general", "enabled"), d.enabled());
        String timezone = TomlConfigLoader.getString(cfg, List.of("general", "timezone"), d.timezone());
        String overflow = TomlConfigLoader.getString(cfg, List.of("general", "overflow_mode"), d.overflowMode());
        String currency = TomlConfigLoader.getString(cfg, List.of("general", "default_currency"), d.defaultCurrency());
        String sound = TomlConfigLoader.getString(cfg, List.of("general", "default_sound"), d.defaultSound());
        String particle = TomlConfigLoader.getString(cfg, List.of("general", "default_particle"), d.defaultParticle());
        int rawIpCap = TomlConfigLoader.getInt(cfg, List.of("general", "max_claims_per_ip"), 0);
        maxClaimsPerIp = rawIpCap < 0 ? -1 : rawIpCap;
        long minPlay = Math.max(0L, TomlConfigLoader.getLong(cfg, List.of("playtime_gate", "min_playtime_minutes"), d.minPlaytimeMinutes()));
        boolean reminderEnabled = TomlConfigLoader.getBool(cfg, List.of("join_reminder", "enabled"), d.joinReminderEnabled());
        int reminderDelay = Math.max(1, Math.min(60, TomlConfigLoader.getInt(cfg, List.of("join_reminder", "delay_seconds"), d.joinReminderDelaySeconds())));
        autoClaimOnJoin = TomlConfigLoader.getBool(cfg, List.of("join_reminder", "auto_claim_on_join"), false);
        boolean holoEnabled = TomlConfigLoader.getBool(cfg, List.of("hologram_and_chest", "enabled"), d.hologramEnabled());
        double holoOffset = TomlConfigLoader.getDouble(cfg, List.of("hologram_and_chest", "height_offset"), d.hologramHeightOffset());
        boolean chestParticles = TomlConfigLoader.getBool(cfg, List.of("hologram_and_chest", "particles_enabled"), d.chestParticlesEnabled());
        String hubLabel = TomlConfigLoader.getString(cfg, List.of("hologram_and_chest", "hub_label"), d.hubLabel());
        String dailyLabel = TomlConfigLoader.getString(cfg, List.of("hologram_and_chest", "daily_label"), d.dailyLabel());
        String weeklyLabel = TomlConfigLoader.getString(cfg, List.of("hologram_and_chest", "weekly_label"), d.weeklyLabel());
        String monthlyLabel = TomlConfigLoader.getString(cfg, List.of("hologram_and_chest", "monthly_label"), d.monthlyLabel());

        Map<RewardTrackType, TrackSettings> tracks = new EnumMap<>(RewardTrackType.class);
        for (RewardTrackType t : RewardTrackType.values()) {
            TrackSettings td = TrackSettings.defaultFor(t);
            String sec = t.id();
            boolean tEnabled = TomlConfigLoader.getBool(cfg, List.of("tracks", sec, "enabled"), td.enabled());
            String modeRaw = TomlConfigLoader.getString(cfg, List.of("tracks", sec, "reset_mode"), td.resetMode().name());
            long cdSec = Math.max(1L, TomlConfigLoader.getLong(cfg, List.of("tracks", sec, "cooldown_seconds"), td.cooldownSeconds()));
            long resetHours = Math.max(0L, TomlConfigLoader.getLong(cfg, List.of("tracks", sec, "streak_reset_hours"), td.streakResetHours()));
            boolean loop = TomlConfigLoader.getBool(cfg, List.of("tracks", sec, "loop_after_final_day"), td.loopAfterFinalDay());
            long fallbackPlay = cfg.contains(List.of("playtime_gate", "min_playtime_minutes")) ? minPlay : td.minPlaytimeMinutes();
            long trackMinPlay = Math.max(0L, TomlConfigLoader.getLong(cfg, List.of("tracks", sec, "min_playtime_minutes"), fallbackPlay));
            String playModeRaw = TomlConfigLoader.getString(cfg, List.of("tracks", sec, "playtime_mode"), td.playtimeMode().name());
            RewardPolicy.PlaytimeMode playMode = RewardPolicy.PlaytimeMode.fromString(playModeRaw, td.playtimeMode());
            tracks.put(t, new TrackSettings(tEnabled, RewardPolicy.ResetMode.fromString(modeRaw), cdSec, resetHours, loop, trackMinPlay, playMode));
        }

        return new RewardsSettings(
                enabled, timezone, overflow, currency, sound, particle, minPlay,
                reminderEnabled, reminderDelay, holoEnabled, holoOffset, chestParticles,
                hubLabel, dailyLabel, weeklyLabel, monthlyLabel, Collections.unmodifiableMap(tracks)
        );
    }

    private static List<RewardTier> readTiers(CommentedConfig cfg, RewardTrackType track, String defaultCurrency) {
        Object raw = cfg != null ? cfg.get("tiers") : null;
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        Map<Integer, RewardTier> byDay = new LinkedHashMap<>();
        int autoDay = 1;
        for (Object item : list) {
            if (!(item instanceof UnmodifiableConfig entry)) {
                continue;
            }
            Object rawDay = entry.get("day");
            int day = rawDay instanceof Number n ? n.intValue() : autoDay;
            autoDay = Math.max(autoDay + 1, day + 1);
            String displayName = readString(entry, "display_name", "&e" + track.displayName() + " #" + day);
            String icon = readString(entry, "icon", "minecraft:emerald");
            List<String> lore = readStringList(entry, "lore");
            Object rawMilestone = entry.get("milestone");
            boolean milestone = rawMilestone instanceof Boolean b && b;
            String permission = readString(entry, "permission", "");
            String currency = readString(entry, "currency", defaultCurrency);
            BigDecimal ecoAmount = parseMoney(readString(entry, "economy_amount", "0"));
            List<String> items = readStringList(entry, "items");
            List<String> commands = readStringList(entry, "commands");
            String sound = readString(entry, "sound", "");
            String particle = readString(entry, "particle", "");
            String title = readString(entry, "title", "");
            String subtitle = readString(entry, "subtitle", "");
            Object rawBroadcast = entry.get("broadcast");
            boolean broadcast = rawBroadcast instanceof Boolean b && b;
            String iconSnbt = readFallbackString(entry, "icon_snbt", "snbt");
            String iconComponents = readFallbackString(entry, "icon_components", "components");
            Integer iconCmd = readFallbackPositiveInt(entry, "icon_custom_model_data", "custom_model_data");
            Boolean iconGlint = readFallbackBoolean(entry, "icon_glint", "glint");
            List<ItemSpec> itemSpecs = KitItemSerializer.readItemSpecs(entry, "item_specs");

            byDay.put(day, new RewardTier(
                    day, displayName, icon, lore, milestone, permission, currency, ecoAmount,
                    items, commands, sound, particle, title, subtitle, broadcast,
                    iconSnbt, iconComponents, iconCmd, iconGlint, itemSpecs
            ));
        }
        List<RewardTier> sorted = new ArrayList<>(byDay.values());
        sorted.sort(Comparator.comparingInt(RewardTier::day));
        return Collections.unmodifiableList(sorted);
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
            LOGGER.warn("[RareCandyEssentials] Invalid reward economy_amount '{}'; defaulting to 0.", raw);
            return BigDecimal.ZERO;
        }
    }
}
