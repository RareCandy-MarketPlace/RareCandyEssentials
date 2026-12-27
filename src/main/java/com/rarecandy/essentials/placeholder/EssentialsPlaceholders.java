package com.rarecandy.essentials.placeholder;

import com.rarecandy.essentials.config.EssentialsConfig;
import com.rarecandy.essentials.discord.DiscordBridgeService;
import com.rarecandy.essentials.service.AfkService;
import com.rarecandy.essentials.service.CrateService;
import com.rarecandy.essentials.service.EconomyService;
import com.rarecandy.essentials.service.HomeService;
import com.rarecandy.essentials.service.JailService;
import com.rarecandy.essentials.service.MailService;
import com.rarecandy.essentials.service.NicknameService;
import com.rarecandy.essentials.rewards.RewardPolicy;
import com.rarecandy.essentials.rewards.RewardTrackType;
import com.rarecandy.essentials.service.PlayerUtilityService;
import com.rarecandy.essentials.service.PunishmentService;
import com.rarecandy.essentials.service.RewardService;
import com.rarecandy.essentials.service.VanishService;
import com.rarecandy.essentials.service.WarpService;
import com.rarecandy.essentials.storage.UserData;
import com.rarecandy.essentials.storage.UserRepository;
import com.rarecandy.rarecandyapi.placeholder.PlaceholderRegistry;
import com.rarecandy.rarecandyapi.placeholder.RareCandyPlaceholders;
import com.rarecandy.rarecandyapi.util.ColorUtils;
import com.rarecandy.rarecandyapi.util.TimeUtil;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

public final class EssentialsPlaceholders {

    public static final String PREFIX = "ess";
    public static final List<String> ESS_KEYS = List.of(
            "warps_count", "online_visible",
            "nick", "nick_stripped", "realname", "homes_used", "homes_max",
            "afk", "afk_tag", "vanished", "playtime", "playtime_hours",
            "mail_unread", "bal", "bal_formatted", "world", "jail",
            "muted", "god", "fly", "discord_linked"
    );
    public static final List<String> RC_PLACEHOLDER_IDS = List.of(
            "rc_nickname",
            "rc_afk",
            "rc_vanished",
            "rc_homes",
            "rc_playtime",
            "rc_total_joined",
            "rc_daily_streak",
            "rc_daily_best_streak",
            "rc_daily_cooldown",
            "rc_weekly_cooldown",
            "rc_monthly_cooldown",
            "rc_rewards_ready",
            "rc_crate_keys_total",
            "rc_crate_opens_total"
    );

    private EssentialsPlaceholders() {
    }

    public static void register() {
        PlaceholderRegistry.register(PREFIX, EssentialsPlaceholders::resolve);
        registerRareCandyPlaceholders();
    }

    public static void registerRareCandyPlaceholders() {
        RareCandyPlaceholders.registerPlayer("rc_nickname", 500, EssentialsPlaceholders::resolveRcNickname);
        RareCandyPlaceholders.registerPlayer("rc_afk", 500, EssentialsPlaceholders::resolveRcAfk);
        RareCandyPlaceholders.registerPlayer("rc_vanished", 500, uuid -> String.valueOf(VanishService.isVanished(uuid)));
        RareCandyPlaceholders.registerPlayer("rc_homes", 1000, uuid -> String.valueOf(HomeService.getCachedHomeCount(uuid)));
        RareCandyPlaceholders.registerPlayer("rc_playtime", 1000, EssentialsPlaceholders::resolveRcPlaytime);
        RareCandyPlaceholders.registerServer("rc_total_joined", 5000,
                () -> String.valueOf(Math.max(0, DiscordBridgeService.getCachedTotalJoinedUsers())));
        RareCandyPlaceholders.registerPlayer("rc_daily_streak", 1000,
                uuid -> String.valueOf(RewardService.getProgress(uuid, RewardTrackType.DAILY).currentStreak()));
        RareCandyPlaceholders.registerPlayer("rc_daily_best_streak", 1000,
                uuid -> String.valueOf(RewardService.getProgress(uuid, RewardTrackType.DAILY).bestStreak()));
        RareCandyPlaceholders.registerPlayer("rc_daily_cooldown", 1000,
                uuid -> resolveRewardCooldown(uuid, RewardTrackType.DAILY));
        RareCandyPlaceholders.registerPlayer("rc_weekly_cooldown", 1000,
                uuid -> resolveRewardCooldown(uuid, RewardTrackType.WEEKLY));
        RareCandyPlaceholders.registerPlayer("rc_monthly_cooldown", 1000,
                uuid -> resolveRewardCooldown(uuid, RewardTrackType.MONTHLY));
        RareCandyPlaceholders.registerPlayer("rc_rewards_ready", 1000,
                uuid -> String.valueOf(RewardService.countReadyTracks(uuid, System.currentTimeMillis())));
        RareCandyPlaceholders.registerPlayer("rc_crate_keys_total", 1000,
                uuid -> String.valueOf(CrateService.getTotalVirtualKeys(uuid)));
        RareCandyPlaceholders.registerPlayer("rc_crate_opens_total", 1000,
                uuid -> String.valueOf(CrateService.getTotalOpens(uuid)));
    }

    private static String resolveRewardCooldown(UUID uuid, RewardTrackType track) {
        if (uuid == null || track == null) {
            return "Ready";
        }
        long next = RewardService.getProgress(uuid, track).nextClaimAt();
        long rem = Math.max(0L, next - System.currentTimeMillis());
        return RewardPolicy.formatCountdown(rem);
    }

    public static void unregisterRareCandyPlaceholders() {
        for (String id : RC_PLACEHOLDER_IDS) {
            RareCandyPlaceholders.unregister(id);
        }
    }

    public static int getEssKeyCount() {
        return ESS_KEYS.size();
    }

    public static int getRcRegisteredCount() {
        return RC_PLACEHOLDER_IDS.size();
    }

    public static int getTotalRegisteredCount() {
        return ESS_KEYS.size() + RC_PLACEHOLDER_IDS.size();
    }

    public static String resolveRcNickname(UUID uuid) {
        if (uuid == null) {
            return "";
        }
        String fallback = UserRepository.getCached(uuid)
                .map(UserData::getUsername)
                .orElse("");
        String display = NicknameService.getFormattedDisplayName(uuid, fallback);
        return ColorUtils.stripColors(display);
    }

    public static String resolveRcAfk(UUID uuid) {
        if (uuid == null || !AfkService.isAfk(uuid)) {
            return "";
        }
        String configured = ColorUtils.stripColors(EssentialsConfig.get().tablistAfkTag()).trim();
        return configured.isEmpty() ? "AFK" : configured;
    }

    public static String resolveRcPlaytime(UUID uuid) {
        if (uuid == null) {
            return "0s";
        }
        long ms = UserRepository.getCached(uuid)
                .map(u -> u.computeTotalPlaytimeMs(System.currentTimeMillis()))
                .orElse(0L);
        return TimeUtil.formatCompact(ms);
    }

    public static String resolve(ServerPlayer player, String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            return null;
        }
        String key = rawKey.trim().toLowerCase(Locale.ROOT);
        if ("warps_count".equals(key)) {
            return String.valueOf(WarpService.size());
        }
        if ("online_visible".equals(key)) {
            MinecraftServer server = player != null ? player.getServer() : ServerLifecycleHooks.getCurrentServer();
            if (server == null) {
                return "0";
            }
            int count = 0;
            for (ServerPlayer online : server.getPlayerList().getPlayers()) {
                if (!VanishService.isVanished(online.getUUID())) {
                    count++;
                }
            }
            return String.valueOf(count);
        }
        if (player == null) {
            return isKnownPlayerKey(key) ? "" : null;
        }

        UUID uuid = player.getUUID();
        String realName = player.getGameProfile().getName();
        long now = System.currentTimeMillis();

        return switch (key) {
            case "nick" -> NicknameService.getFormattedDisplayName(uuid, realName);
            case "nick_stripped" -> ColorUtils.stripColors(NicknameService.getFormattedDisplayName(uuid, realName));
            case "realname" -> realName;
            case "homes_used" -> String.valueOf(HomeService.getCachedHomeCount(uuid));
            case "homes_max" -> {
                int max = HomeService.resolveMaxHomes(player);
                yield max == Integer.MAX_VALUE ? "Unlimited" : String.valueOf(max);
            }
            case "afk" -> String.valueOf(AfkService.isAfk(uuid));
            case "afk_tag" -> AfkService.isAfk(uuid) ? "[AFK]" : "";
            case "vanished" -> String.valueOf(VanishService.isVanished(uuid));
            case "playtime" -> {
                Optional<UserData> user = UserRepository.getCached(uuid);
                long ms = user.map(u -> u.computeTotalPlaytimeMs(now)).orElse(0L);
                yield TimeUtil.formatCompact(ms);
            }
            case "playtime_hours" -> {
                Optional<UserData> user = UserRepository.getCached(uuid);
                long ms = user.map(u -> u.computeTotalPlaytimeMs(now)).orElse(0L);
                yield String.valueOf(ms / 3_600_000L);
            }
            case "mail_unread" -> String.valueOf(MailService.getCachedUnreadCount(uuid));
            case "bal" -> {
                BigDecimal bal = EconomyService.getBalance(uuid, null);
                yield bal.stripTrailingZeros().toPlainString();
            }
            case "bal_formatted" -> EconomyService.format(null, EconomyService.getBalance(uuid, null));
            case "world" -> player.serverLevel().dimension().location().getPath();
            case "jail" -> JailService.getActiveJail(uuid).map(JailService.ActiveJail::jailName).orElse("none");
            case "muted" -> String.valueOf(PunishmentService.getActiveMute(uuid, now).isPresent());
            case "god" -> String.valueOf(PlayerUtilityService.isGodMode(uuid));
            case "fly" -> String.valueOf(PlayerUtilityService.getOrCreate(uuid).isFlyEnabled());
            case "discord_linked" -> String.valueOf(DiscordBridgeService.isLinked(uuid));
            default -> null;
        };
    }

    public static boolean isKnownPlayerKey(String key) {
        return switch (key) {
            case "nick", "nick_stripped", "realname", "homes_used", "homes_max",
                 "afk", "afk_tag", "vanished", "playtime", "playtime_hours",
                 "mail_unread", "bal", "bal_formatted", "world", "jail",
                 "muted", "god", "fly", "discord_linked" -> true;
            default -> false;
        };
    }
}
