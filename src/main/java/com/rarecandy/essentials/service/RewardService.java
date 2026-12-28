package com.rarecandy.essentials.service;

import com.mojang.logging.LogUtils;
import com.rarecandy.essentials.config.EssentialsConfig;
import com.rarecandy.essentials.kits.KitItemSerializer;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.rewards.RewardConfigStore;
import com.rarecandy.essentials.rewards.RewardPolicy;
import com.rarecandy.essentials.rewards.RewardTier;
import com.rarecandy.essentials.rewards.RewardTrackType;
import com.rarecandy.essentials.storage.EssentialsDatabase;
import com.rarecandy.essentials.storage.UserData;
import com.rarecandy.essentials.storage.UserRepository;
import com.rarecandy.rarecandyapi.database.DatabaseManager;
import com.rarecandy.rarecandyapi.economy.EconomyHelper;
import com.rarecandy.rarecandyapi.item.ItemUtil;
import com.rarecandy.rarecandyapi.scheduler.Scheduler;
import com.rarecandy.rarecandyapi.text.MessageUtil;
import com.rarecandy.rarecandyapi.text.TextBuilder;
import com.rarecandy.rarecandyapi.util.ColorUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.loading.FMLPaths;
import org.slf4j.Logger;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

public final class RewardService {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final DateTimeFormatter STAT_DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT);
    private static final String HOLO_ROOT_TAG = "rce_reward_holo";

    public record ClaimResponse(boolean ok, String message, RewardTier tier, RewardPolicy.ClaimPlan plan) {
        public static ClaimResponse fail(String message) {
            return new ClaimResponse(false, message, null, null);
        }

        public static ClaimResponse success(String message, RewardTier tier, RewardPolicy.ClaimPlan plan) {
            return new ClaimResponse(true, message, tier, plan);
        }
    }

    public record EditorPrompt(RewardTrackType track, int day, String field) {
    }

    private static final AtomicReference<RewardConfigStore.RewardsSettings> SETTINGS =
            new AtomicReference<>(RewardConfigStore.RewardsSettings.defaults());
    private static final ConcurrentHashMap<RewardTrackType, List<RewardTier>> TIERS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<UUID, ConcurrentHashMap<RewardTrackType, RewardPolicy.ProgressState>> PROGRESS =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<UUID, Long> LAST_PLAYTIME_TICK_MS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Boolean> DIRTY_PLAYTIME = new ConcurrentHashMap<>();
    private static final AtomicLong LAST_PLAYTIME_PERSIST_MS = new AtomicLong(0L);
    private static final ConcurrentHashMap<String, Object> CLAIM_LOCKS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, EssentialsDatabase.RewardChestRow> CHESTS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<UUID, EditorPrompt> PENDING_PROMPTS = new ConcurrentHashMap<>();
    private static final AtomicReference<List<EssentialsDatabase.RewardProgressRow>> TOP_CACHE =
            new AtomicReference<>(List.of());
    private static final AtomicLong TOP_CACHE_AT_MS = new AtomicLong(0L);
    private static volatile Path lastConfigRoot;

    private RewardService() {
    }

    public static RewardConfigStore.RewardsSettings getSettings() {
        return SETTINGS.get();
    }

    public static int reload(Path configRootDir) {
        lastConfigRoot = configRootDir;
        RewardConfigStore.LoadedRewards loaded = RewardConfigStore.loadAll(configRootDir);
        SETTINGS.set(loaded.settings());
        TIERS.clear();
        for (Map.Entry<RewardTrackType, List<RewardTier>> entry : loaded.tiersByTrack().entrySet()) {
            TIERS.put(entry.getKey(), entry.getValue());
        }
        int totalTiers = 0;
        for (List<RewardTier> list : TIERS.values()) {
            totalTiers += list.size();
        }
        return totalTiers;
    }

    public static int reloadChestsFromDatabase() {
        CHESTS.clear();
        if (!DatabaseManager.isAvailable()) {
            return 0;
        }
        for (EssentialsDatabase.RewardChestRow row : EssentialsDatabase.loadAllRewardChestsSync()) {
            CHESTS.put(chestKey(row.world(), row.x(), row.y(), row.z()), row);
        }
        return CHESTS.size();
    }

    public static List<RewardTier> getTiers(RewardTrackType track) {
        return TIERS.getOrDefault(track, List.of());
    }

    public static Optional<RewardTier> getTier(RewardTrackType track, int day) {
        for (RewardTier tier : getTiers(track)) {
            if (tier.day() == day) {
                return Optional.of(tier);
            }
        }
        return Optional.empty();
    }

    public static boolean updateTierAndSave(RewardTrackType track, RewardTier updated) {
        if (track == null || updated == null) {
            return false;
        }
        List<RewardTier> current = new ArrayList<>(getTiers(track));
        boolean replaced = false;
        for (int i = 0; i < current.size(); i++) {
            if (current.get(i).day() == updated.day()) {
                current.set(i, updated);
                replaced = true;
                break;
            }
        }
        if (!replaced) {
            current.add(updated);
        }
        Path root = lastConfigRoot != null ? lastConfigRoot : FMLPaths.CONFIGDIR.get();
        if (!RewardConfigStore.saveTrackTiers(root, track, current)) {
            return false;
        }
        TIERS.put(track, Collections.unmodifiableList(current));
        return true;
    }

    public static CompletableFuture<Void> loadPlayerAsync(UUID uuid) {
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return CompletableFuture.completedFuture(null);
        }
        return DatabaseManager.runAsyncDbTask(() -> {
            Map<String, EssentialsDatabase.RewardProgressRow> loaded =
                    EssentialsDatabase.loadRewardProgressForUuidSync(uuid);
            ConcurrentHashMap<RewardTrackType, RewardPolicy.ProgressState> cache = new ConcurrentHashMap<>();
            for (RewardTrackType t : RewardTrackType.values()) {
                EssentialsDatabase.RewardProgressRow row = loaded.get(t.id());
                if (row != null) {
                    cache.put(t, new RewardPolicy.ProgressState(
                            row.currentDay(), row.currentStreak(), row.bestStreak(),
                            row.totalClaims(), row.lastClaimAt(), row.nextClaimAt(),
                            row.cyclePlaytimeMs(), row.cycleDayKey()
                    ));
                }
            }
            PROGRESS.put(uuid, cache);
            LAST_PLAYTIME_TICK_MS.put(uuid, System.currentTimeMillis());
        });
    }

    public static RewardPolicy.ProgressState getProgress(UUID uuid, RewardTrackType track) {
        if (uuid == null || track == null) {
            return RewardPolicy.ProgressState.empty();
        }
        ConcurrentHashMap<RewardTrackType, RewardPolicy.ProgressState> map = PROGRESS.get(uuid);
        if (map == null) {
            return RewardPolicy.ProgressState.empty();
        }
        return map.getOrDefault(track, RewardPolicy.ProgressState.empty());
    }

    public static RewardPolicy.ProgressState getProgressSync(UUID uuid, RewardTrackType track) {
        if (uuid == null || track == null) {
            return RewardPolicy.ProgressState.empty();
        }
        if (PROGRESS.containsKey(uuid)) {
            return getProgress(uuid, track);
        }
        if (DatabaseManager.isAvailable()) {
            Map<String, EssentialsDatabase.RewardProgressRow> loaded =
                    EssentialsDatabase.loadRewardProgressForUuidSync(uuid);
            EssentialsDatabase.RewardProgressRow row = loaded.get(track.id());
            if (row != null) {
                return new RewardPolicy.ProgressState(
                        row.currentDay(), row.currentStreak(), row.bestStreak(),
                        row.totalClaims(), row.lastClaimAt(), row.nextClaimAt(),
                        row.cyclePlaytimeMs(), row.cycleDayKey()
                );
            }
        }
        return RewardPolicy.ProgressState.empty();
    }

    public static int countReadyTracks(UUID uuid, long nowMs) {
        if (uuid == null || !EssentialsConfig.get().isModuleEnabled("rewards") || !SETTINGS.get().enabled()) {
            return 0;
        }
        RewardConfigStore.RewardsSettings cfg = SETTINGS.get();
        int ready = 0;
        for (RewardTrackType track : RewardTrackType.values()) {
            if (!cfg.track(track).enabled()) {
                continue;
            }
            RewardPolicy.ProgressState state = getProgress(uuid, track);
            if (state.nextClaimAt() <= nowMs) {
                ready++;
            }
        }
        return ready;
    }

    public static boolean isAnyTrackReadyForPlayer(ServerPlayer player, long nowMs) {
        if (player == null || !EssentialsConfig.get().isModuleEnabled("rewards") || !SETTINGS.get().enabled()) {
            return false;
        }
        for (RewardTrackType track : RewardTrackType.values()) {
            if (evaluateForPlayer(player, track, nowMs).isReady()) {
                return true;
            }
        }
        return false;
    }

    public static void flushOnlinePlaytime(UUID uuid, long nowMs) {
        if (uuid == null || !EssentialsConfig.get().isModuleEnabled("rewards")) {
            return;
        }
        RewardConfigStore.RewardsSettings cfg = SETTINGS.get();
        if (!cfg.enabled()) {
            return;
        }
        Long prev = LAST_PLAYTIME_TICK_MS.put(uuid, nowMs);
        if (prev == null) {
            return;
        }
        long deltaMs = nowMs - prev;
        if (deltaMs <= 0L) {
            return;
        }
        long clampedDelta = Math.min(deltaMs, 60_000L);
        ZoneId zone = RewardPolicy.parseZoneId(cfg.timezone());
        ConcurrentHashMap<RewardTrackType, RewardPolicy.ProgressState> map =
                PROGRESS.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>());
        for (RewardTrackType track : RewardTrackType.values()) {
            RewardConfigStore.TrackSettings ts = cfg.track(track);
            if (!ts.enabled() || ts.playtimeMode() == RewardPolicy.PlaytimeMode.LIFETIME || ts.minPlaytimeMinutes() <= 0L) {
                continue;
            }
            RewardPolicy.ProgressState cur = map.getOrDefault(track, RewardPolicy.ProgressState.empty());
            RewardPolicy.ProgressState next = RewardPolicy.accumulateCyclePlaytime(
                    cur, ts.playtimeMode(), ts.minPlaytimeMinutes(), clampedDelta, zone, nowMs
            );
            if (next != cur) {
                map.put(track, next);
                String dirtyKey = uuid + ":" + track.id();
                long requiredMs = ts.minPlaytimeMinutes() * 60_000L;
                if (next.cyclePlaytimeMs() >= requiredMs && cur.cyclePlaytimeMs() < requiredMs) {
                    DIRTY_PLAYTIME.remove(dirtyKey);
                    persistCyclePlaytimeAsync(uuid, track, next);
                } else {
                    DIRTY_PLAYTIME.put(dirtyKey, Boolean.TRUE);
                }
            }
        }
    }

    public static void tickOnlinePlaytime(MinecraftServer server, long nowMs) {
        if (server == null || !EssentialsConfig.get().isModuleEnabled("rewards") || !SETTINGS.get().enabled()) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            flushOnlinePlaytime(player.getUUID(), nowMs);
        }
        long lastPersist = LAST_PLAYTIME_PERSIST_MS.get();
        if (nowMs - lastPersist >= 60_000L && LAST_PLAYTIME_PERSIST_MS.compareAndSet(lastPersist, nowMs)) {
            persistDirtyPlaytimeAsync(null);
        }
    }

    private static void persistCyclePlaytimeAsync(UUID uuid, RewardTrackType track, RewardPolicy.ProgressState state) {
        if (!DatabaseManager.isAvailable() || uuid == null || track == null || state == null) {
            return;
        }
        long ms = state.cyclePlaytimeMs();
        String dayKey = state.cycleDayKey();
        DatabaseManager.runAsyncDbTask(() ->
                EssentialsDatabase.updateRewardCyclePlaytimeSync(uuid, track.id(), ms, dayKey));
    }

    private static void persistDirtyPlaytimeAsync(UUID onlyUuid) {
        if (!DatabaseManager.isAvailable() || DIRTY_PLAYTIME.isEmpty()) {
            return;
        }
        List<String> keys = new ArrayList<>(DIRTY_PLAYTIME.keySet());
        for (String key : keys) {
            int sep = key.indexOf(':');
            if (sep <= 0) {
                DIRTY_PLAYTIME.remove(key);
                continue;
            }
            UUID u;
            try {
                u = UUID.fromString(key.substring(0, sep));
            } catch (IllegalArgumentException ex) {
                DIRTY_PLAYTIME.remove(key);
                continue;
            }
            if (onlyUuid != null && !onlyUuid.equals(u)) {
                continue;
            }
            RewardTrackType track = RewardTrackType.fromString(key.substring(sep + 1)).orElse(null);
            if (track == null) {
                DIRTY_PLAYTIME.remove(key);
                continue;
            }
            RewardPolicy.ProgressState st = getProgress(u, track);
            if (DIRTY_PLAYTIME.remove(key) != null) {
                persistCyclePlaytimeAsync(u, track, st);
            }
        }
    }

    public static long getEffectivePlaytimeMs(UUID uuid, RewardTrackType track, long nowMs) {
        if (uuid == null || track == null) {
            return 0L;
        }
        RewardConfigStore.RewardsSettings cfg = SETTINGS.get();
        RewardConfigStore.TrackSettings ts = cfg.track(track);
        RewardPolicy.ProgressState state = getProgress(uuid, track);
        long lifetimeMs = UserRepository.getCached(uuid)
                .map(u -> u.computeTotalPlaytimeMs(nowMs))
                .orElse(0L);
        ZoneId zone = RewardPolicy.parseZoneId(cfg.timezone());
        return RewardPolicy.effectivePlaytimeForWindow(state, ts.playtimeMode(), lifetimeMs, zone, nowMs);
    }

    public static RewardPolicy.StatusEvaluation evaluateForPlayer(ServerPlayer player, RewardTrackType track, long nowMs) {
        flushOnlinePlaytime(player.getUUID(), nowMs);
        RewardConfigStore.RewardsSettings cfg = SETTINGS.get();
        RewardConfigStore.TrackSettings ts = cfg.track(track);
        boolean enabled = cfg.enabled() && ts.enabled();
        RewardPolicy.ProgressState state = getProgress(player.getUUID(), track);
        List<RewardTier> tiers = getTiers(track);
        boolean resetBypass = EssentialsPermissions.hasBypass(player, EssentialsPermissions.REWARDS_RESET_BYPASS);
        int nextDay = RewardPolicy.previewNextDay(
                state, tiers.size(), ts.loopAfterFinalDay(), ts.streakResetMs(), resetBypass, nowMs
        );
        RewardTier nextTier = getTier(track, nextDay).orElse(tiers.isEmpty() ? null : tiers.get(0));
        boolean tierPerm = nextTier == null || nextTier.permission().isBlank()
                || EssentialsPermissions.has(player, nextTier.permission());
        boolean playtimeBypass = EssentialsPermissions.hasBypass(player, EssentialsPermissions.REWARDS_PLAYTIME_BYPASS);
        long effectivePlaytimeMs = getEffectivePlaytimeMs(player.getUUID(), track, nowMs);
        return RewardPolicy.evaluateStatus(
                enabled, state, ts.minPlaytimeMinutes(), effectivePlaytimeMs, playtimeBypass, tierPerm, nowMs
        );
    }

    public static ClaimResponse claim(ServerPlayer player, RewardTrackType track) {
        if (player == null || track == null) {
            return ClaimResponse.fail("Invalid reward request.");
        }
        RewardConfigStore.RewardsSettings cfg = SETTINGS.get();
        if (!EssentialsConfig.get().isModuleEnabled("rewards") || !cfg.enabled()) {
            return ClaimResponse.fail("Rewards are currently disabled.");
        }
        RewardConfigStore.TrackSettings ts = cfg.track(track);
        if (!ts.enabled()) {
            return ClaimResponse.fail(track.displayName() + " rewards are currently disabled.");
        }
        List<RewardTier> tiers = getTiers(track);
        if (tiers.isEmpty()) {
            return ClaimResponse.fail("No rewards are configured for the " + track.id() + " track.");
        }

        UUID uuid = player.getUUID();
        String lockKey = uuid + ":" + track.id();
        Object lock = CLAIM_LOCKS.computeIfAbsent(lockKey, k -> new Object());
        synchronized (lock) {
            long now = System.currentTimeMillis();
            RewardPolicy.StatusEvaluation eval = evaluateForPlayer(player, track, now);
            if (!eval.isReady()) {
                return switch (eval.status()) {
                    case ON_COOLDOWN -> ClaimResponse.fail(
                            "Next " + track.id() + " reward in " + RewardPolicy.formatCountdown(eval.remainingCooldownMs()) + ".");
                    case PLAYTIME_LOCKED -> ClaimResponse.fail(
                            "Play for " + RewardPolicy.formatCountdown(eval.remainingPlaytimeMs()) + " more before claiming.");
                    case PERMISSION_LOCKED -> ClaimResponse.fail("You do not have permission for this reward tier.");
                    case TRACK_DISABLED -> ClaimResponse.fail(track.displayName() + " rewards are disabled.");
                    case READY -> ClaimResponse.fail("Unable to claim right now.");
                };
            }

            RewardPolicy.ProgressState current = getProgress(uuid, track);
            boolean resetBypass = EssentialsPermissions.hasBypass(player, EssentialsPermissions.REWARDS_RESET_BYPASS);
            ZoneId zone = RewardPolicy.parseZoneId(cfg.timezone());
            RewardPolicy.ClaimPlan plan = RewardPolicy.planClaim(
                    track, current, tiers.size(), ts.loopAfterFinalDay(), ts.resetMode(),
                    ts.cooldownSeconds(), ts.streakResetMs(), zone, resetBypass, now
            );
            RewardTier tier = getTier(track, plan.nextDay()).orElse(tiers.get(0));
            List<ItemStack> items = KitItemSerializer.resolveAllItems(tier.itemsRaw(), tier.itemSpecs(), player.registryAccess());
            if (cfg.requiresInventorySpace() && !KitItemSerializer.hasInventorySpace(player, items)) {
                return ClaimResponse.fail("Not enough free inventory slots. Clear space and try again.");
            }

            String statDate = STAT_DATE_FMT.format(Instant.ofEpochMilli(now).atZone(zone).toLocalDate());
            int ipCap = RewardConfigStore.maxClaimsPerIp();
            String playerIp = player.getIpAddress();
            boolean ipBypass = EssentialsPermissions.hasBypass(player, EssentialsPermissions.REWARDS_IP_BYPASS);
            if (ipCap > 0 && !ipBypass && !isIpClaimAllowed(playerIp, track, uuid, statDate, ipCap)) {
                return ClaimResponse.fail("Maximum reward claims reached from this IP address (" + ipCap + ").");
            }
            if (DatabaseManager.isAvailable()) {
                boolean committed = EssentialsDatabase.claimRewardAtomicSync(
                        uuid, track.id(), plan.nextDay(), plan.nextStreak(), plan.nextBestStreak(),
                        plan.nextTotalClaims(), now, plan.nextClaimAt(), statDate
                );
                if (!committed) {
                    return ClaimResponse.fail("Reward already claimed or on cooldown.");
                }
                if (playerIp != null && !playerIp.isBlank()) {
                    EssentialsDatabase.recordRewardIpClaimSync(playerIp, track.id(), uuid, statDate, now);
                }
            }

            RewardPolicy.ProgressState nextState = new RewardPolicy.ProgressState(
                    plan.nextDay(), plan.nextStreak(), plan.nextBestStreak(),
                    plan.nextTotalClaims(), now, plan.nextClaimAt(), 0L, ""
            );
            PROGRESS.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>()).put(track, nextState);
            DIRTY_PLAYTIME.remove(uuid + ":" + track.id());

            deliverPayload(player, track, tier, plan, items, cfg);
            return ClaimResponse.success(
                    "Claimed " + track.displayName() + " Day " + tier.day() + " (Streak: " + plan.nextStreak() + ").",
                    tier,
                    plan
            );
        }
    }

    private static void deliverPayload(
            ServerPlayer player,
            RewardTrackType track,
            RewardTier tier,
            RewardPolicy.ClaimPlan plan,
            List<ItemStack> items,
            RewardConfigStore.RewardsSettings cfg
    ) {
        for (ItemStack stack : items) {
            ItemUtil.giveOrDrop(player, stack.copy());
        }
        player.inventoryMenu.broadcastChanges();

        if (tier.economyAmount().compareTo(BigDecimal.ZERO) > 0) {
            String currency = tier.currency().isBlank() ? cfg.defaultCurrency() : tier.currency();
            try {
                EconomyHelper.deposit(player.getUUID(), currency, tier.economyAmount());
            } catch (Exception ex) {
                LOGGER.error("[RareCandyEssentials] Failed depositing {} {} reward for {}: {}",
                        tier.economyAmount(), currency, player.getGameProfile().getName(), ex.getMessage());
            }
        }

        MinecraftServer server = player.getServer();
        String playerName = player.getGameProfile().getName();
        String uuidStr = player.getUUID().toString();
        if (server != null && !tier.commands().isEmpty()) {
            for (String rawCmd : tier.commands()) {
                String cmd = RewardPolicy.formatCommand(rawCmd, playerName, uuidStr, tier.day(), plan.nextStreak(), track.id());
                if (cmd.isBlank()) {
                    continue;
                }
                try {
                    server.getCommands().performPrefixedCommand(
                            server.createCommandSourceStack().withPermission(4).withSuppressedOutput(),
                            cmd
                    );
                } catch (Exception ex) {
                    LOGGER.error("[RareCandyEssentials] Reward command '{}' failed for {}: {}",
                            cmd, playerName, ex.getMessage());
                }
            }
        }

        String soundId = tier.sound().isBlank() ? cfg.defaultSound() : tier.sound();
        playSoundSafe(player, soundId);
        String particleId = tier.particle().isBlank() ? cfg.defaultParticle() : tier.particle();
        spawnParticleBurst(player.serverLevel(), player.getX(), player.getY() + 1.0, player.getZ(), particleId, 20);

        if (!tier.title().isBlank() || !tier.subtitle().isBlank()) {
            player.connection.send(new ClientboundSetTitlesAnimationPacket(10, 50, 15));
            player.connection.send(new ClientboundSetTitleTextPacket(ColorUtils.format(tier.title())));
            player.connection.send(new ClientboundSetSubtitleTextPacket(ColorUtils.format(tier.subtitle())));
        }

        if (tier.broadcast()) {
            MessageUtil.broadcast("&6[Rewards] &e" + playerName + " &7claimed &f" + tier.displayName()
                    + " &7(" + track.displayName() + " Streak: &a" + plan.nextStreak() + "&7)!");
        }
    }

    public static void playSoundSafe(ServerPlayer player, String soundId) {
        if (player == null || soundId == null || soundId.isBlank()) {
            return;
        }
        try {
            ResourceLocation rl = ResourceLocation.tryParse(soundId.trim().toLowerCase(Locale.ROOT));
            if (rl == null) {
                return;
            }
            Optional<SoundEvent> soundOpt = BuiltInRegistries.SOUND_EVENT.getOptional(rl);
            soundOpt.ifPresent(sound -> player.serverLevel().playSound(
                    null, player.getX(), player.getY(), player.getZ(), sound, SoundSource.PLAYERS, 0.8f, 1.0f
            ));
        } catch (Exception ex) {
            LOGGER.debug("[RareCandyEssentials] Could not play reward sound '{}': {}", soundId, ex.getMessage());
        }
    }

    public static void spawnParticleBurst(ServerLevel level, double x, double y, double z, String particleId, int count) {
        if (level == null || particleId == null || particleId.isBlank()) {
            return;
        }
        try {
            ResourceLocation rl = ResourceLocation.tryParse(particleId.trim().toLowerCase(Locale.ROOT));
            if (rl == null) {
                return;
            }
            var typeOpt = BuiltInRegistries.PARTICLE_TYPE.getOptional(rl);
            if (typeOpt.isPresent() && typeOpt.get() instanceof SimpleParticleType simple) {
                level.sendParticles((ParticleOptions) simple, x, y, z, count, 0.45, 0.45, 0.45, 0.04);
            } else {
                level.sendParticles(ParticleTypes.HAPPY_VILLAGER, x, y, z, count, 0.45, 0.45, 0.45, 0.04);
            }
        } catch (Exception ex) {
            LOGGER.debug("[RareCandyEssentials] Could not spawn reward particle '{}': {}", particleId, ex.getMessage());
        }
    }

    public static boolean resetStreak(UUID uuid, RewardTrackType trackOrNull) {
        if (uuid == null) {
            return false;
        }
        List<RewardTrackType> tracks = trackOrNull != null ? List.of(trackOrNull) : List.of(RewardTrackType.values());
        for (RewardTrackType track : tracks) {
            RewardPolicy.ProgressState cur = getProgressSync(uuid, track);
            RewardPolicy.ProgressState next = new RewardPolicy.ProgressState(
                    0, 0, cur.bestStreak(), cur.totalClaims(), cur.lastClaimAt(), cur.nextClaimAt()
            );
            applyProgressLocalAndDb(uuid, track, next);
        }
        return true;
    }

    public static boolean resetCooldown(UUID uuid, RewardTrackType trackOrNull) {
        if (uuid == null) {
            return false;
        }
        List<RewardTrackType> tracks = trackOrNull != null ? List.of(trackOrNull) : List.of(RewardTrackType.values());
        for (RewardTrackType track : tracks) {
            RewardPolicy.ProgressState cur = getProgressSync(uuid, track);
            RewardPolicy.ProgressState next = new RewardPolicy.ProgressState(
                    cur.currentDay(), cur.currentStreak(), cur.bestStreak(), cur.totalClaims(), cur.lastClaimAt(), 0L
            );
            applyProgressLocalAndDb(uuid, track, next);
        }
        return true;
    }

    public static boolean setDay(UUID uuid, RewardTrackType track, int day) {
        if (uuid == null || track == null || day < 0) {
            return false;
        }
        int clampedDay = Math.max(0, day);
        RewardPolicy.ProgressState cur = getProgressSync(uuid, track);
        int nextBest = Math.max(cur.bestStreak(), clampedDay);
        RewardPolicy.ProgressState next = new RewardPolicy.ProgressState(
                clampedDay, clampedDay, nextBest, Math.max(cur.totalClaims(), clampedDay), cur.lastClaimAt(), 0L
        );
        applyProgressLocalAndDb(uuid, track, next);
        return true;
    }

    private static void applyProgressLocalAndDb(UUID uuid, RewardTrackType track, RewardPolicy.ProgressState state) {
        PROGRESS.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>()).put(track, state);
        DIRTY_PLAYTIME.remove(uuid + ":" + track.id());
        if (DatabaseManager.isAvailable()) {
            EssentialsDatabase.saveRewardProgressSync(new EssentialsDatabase.RewardProgressRow(
                    uuid, track.id(), state.currentDay(), state.currentStreak(), state.bestStreak(),
                    state.totalClaims(), state.lastClaimAt(), state.nextClaimAt(),
                    state.cyclePlaytimeMs(), state.cycleDayKey()
            ));
        }
    }

    public static int eraseData(UUID uuidOrNull) {
        if (uuidOrNull == null) {
            PROGRESS.clear();
            TOP_CACHE.set(List.of());
            TOP_CACHE_AT_MS.set(0L);
        } else {
            PROGRESS.remove(uuidOrNull);
        }
        return EssentialsDatabase.eraseRewardDataSync(uuidOrNull);
    }

    public static List<EssentialsDatabase.RewardProgressRow> getCachedDailyTop(long nowMs) {
        long last = TOP_CACHE_AT_MS.get();
        if (nowMs - last > 60_000L && DatabaseManager.isAvailable()) {
            if (TOP_CACHE_AT_MS.compareAndSet(last, nowMs)) {
                DatabaseManager.runAsyncDbTask(() -> {
                    TOP_CACHE.set(EssentialsDatabase.loadRewardTopSync("daily", 10));
                });
            }
        }
        return TOP_CACHE.get();
    }

    public static CompletableFuture<List<EssentialsDatabase.RewardProgressRow>> loadTopFreshAsync(RewardTrackType track, int limit) {
        return DatabaseManager.supplyAsyncDbTask(
                () -> EssentialsDatabase.loadRewardTopSync(track.id(), limit),
                List.of()
        );
    }

    public static CompletableFuture<EssentialsDatabase.RewardStatsSummary> loadStatsAsync() {
        ZoneId zone = RewardPolicy.parseZoneId(SETTINGS.get().timezone());
        LocalDate today = LocalDate.now(zone);
        String todayStr = STAT_DATE_FMT.format(today);
        String weekStartStr = STAT_DATE_FMT.format(today.minusDays(6));
        return DatabaseManager.supplyAsyncDbTask(
                () -> EssentialsDatabase.loadRewardStatsSummarySync(todayStr, weekStartStr),
                new EssentialsDatabase.RewardStatsSummary(0L, 0L, 0L, 0, 0.0, "none")
        );
    }

    public static String chestKey(String world, int x, int y, int z) {
        return world + ":" + x + ":" + y + ":" + z;
    }

    public static Optional<EssentialsDatabase.RewardChestRow> getChest(String world, BlockPos pos) {
        if (world == null || pos == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(CHESTS.get(chestKey(world, pos.getX(), pos.getY(), pos.getZ())));
    }

    public static void setRewardChest(ServerLevel level, BlockPos pos, String trackOrHub) {
        if (level == null || pos == null) {
            return;
        }
        String worldId = level.dimension().location().toString();
        String target = (trackOrHub == null || trackOrHub.isBlank()) ? "hub" : trackOrHub.trim().toLowerCase(Locale.ROOT);
        EssentialsDatabase.RewardChestRow row = new EssentialsDatabase.RewardChestRow(
                worldId, pos.getX(), pos.getY(), pos.getZ(), target
        );
        CHESTS.put(chestKey(worldId, pos.getX(), pos.getY(), pos.getZ()), row);
        if (DatabaseManager.isAvailable()) {
            DatabaseManager.runAsyncDbTask(() -> EssentialsDatabase.saveRewardChestSync(row));
        }
        removeChestHologram(level, pos);
        if (SETTINGS.get().hologramEnabled()) {
            spawnChestHologram(level, pos, target);
        }
    }

    public static boolean removeRewardChest(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null) {
            return false;
        }
        String worldId = level.dimension().location().toString();
        EssentialsDatabase.RewardChestRow removed = CHESTS.remove(chestKey(worldId, pos.getX(), pos.getY(), pos.getZ()));
        removeChestHologram(level, pos);
        if (DatabaseManager.isAvailable()) {
            DatabaseManager.runAsyncDbTask(() ->
                    EssentialsDatabase.deleteRewardChestSync(worldId, pos.getX(), pos.getY(), pos.getZ()));
        }
        return removed != null;
    }

    public static void spawnChestHologram(ServerLevel level, BlockPos pos, String trackOrHub) {
        try {
            Display.TextDisplay holo = new Display.TextDisplay(EntityType.TEXT_DISPLAY, level);
            String label = SETTINGS.get().chestLabel(trackOrHub);
            Component textComp = ColorUtils.format(label);
            String textJson = Component.Serializer.toJson(textComp, level.registryAccess());
            String specificTag = HOLO_ROOT_TAG + ":" + chestKey(level.dimension().location().toString(), pos.getX(), pos.getY(), pos.getZ());

            CompoundTag tag = new CompoundTag();
            tag.putString("text", textJson);
            tag.putString("billboard", "center");
            tag.putString("alignment", "center");
            tag.putBoolean("shadow", true);
            tag.putBoolean("see_through", false);
            tag.putInt("background", 0x55000000);
            tag.putInt("line_width", 220);
            ListTag tagsList = new ListTag();
            tagsList.add(StringTag.valueOf(HOLO_ROOT_TAG));
            tagsList.add(StringTag.valueOf(specificTag));
            tag.put("Tags", tagsList);
            holo.load(tag);
            holo.setPos(pos.getX() + 0.5, pos.getY() + SETTINGS.get().hologramHeightOffset(), pos.getZ() + 0.5);
            level.addFreshEntity(holo);
        } catch (Exception ex) {
            LOGGER.warn("[RareCandyEssentials] Could not spawn reward chest hologram at {}: {}", pos, ex.getMessage());
        }
    }

    public static void removeChestHologram(ServerLevel level, BlockPos pos) {
        try {
            String specificTag = HOLO_ROOT_TAG + ":" + chestKey(level.dimension().location().toString(), pos.getX(), pos.getY(), pos.getZ());
            List<Entity> matches = new ArrayList<>();
            level.getEntities(EntityType.TEXT_DISPLAY, e -> e.getTags().contains(specificTag), matches);
            for (Entity entity : matches) {
                entity.discard();
            }
        } catch (Exception ex) {
            LOGGER.debug("[RareCandyEssentials] Failed removing reward chest hologram at {}: {}", pos, ex.getMessage());
        }
    }

    public static void tickChestParticles(MinecraftServer server) {
        if (server == null || CHESTS.isEmpty() || !SETTINGS.get().chestParticlesEnabled()) {
            return;
        }
        for (EssentialsDatabase.RewardChestRow chest : CHESTS.values()) {
            for (ServerLevel level : server.getAllLevels()) {
                if (!level.dimension().location().toString().equals(chest.world())) {
                    continue;
                }
                double cx = chest.x() + 0.5;
                double cy = chest.y() + 1.05;
                double cz = chest.z() + 0.5;
                boolean nearby = false;
                for (ServerPlayer player : level.players()) {
                    double dx = player.getX() - cx;
                    double dz = player.getZ() - cz;
                    if ((dx * dx) + (dz * dz) <= 576.0) {
                        nearby = true;
                        break;
                    }
                }
                if (nearby) {
                    level.sendParticles(ParticleTypes.ENCHANT, cx, cy, cz, 4, 0.35, 0.2, 0.35, 0.05);
                }
            }
        }
    }

    public static boolean isIpClaimAllowed(String ip, RewardTrackType track, UUID uuid, String windowKey, int maxClaimsPerIp) {
        if (maxClaimsPerIp <= 0 || ip == null || ip.isBlank() || !DatabaseManager.isAvailable()) {
            return true;
        }
        int othersCount = EssentialsDatabase.countRewardIpClaimsInWindowSync(ip, track.id(), windowKey, uuid);
        return othersCount < maxClaimsPerIp;
    }

    public static void scheduleJoinReminder(ServerPlayer player) {
        RewardConfigStore.RewardsSettings cfg = SETTINGS.get();
        if (player == null || !EssentialsConfig.get().isModuleEnabled("rewards")
                || !cfg.enabled()) {
            return;
        }
        long delayTicks = Math.max(20L, cfg.joinReminderDelaySeconds() * 20L);
        Scheduler.syncDelayed(() -> {
            if (player.hasDisconnected()) {
                return;
            }
            if (RewardConfigStore.autoClaimOnJoin()
                    && EssentialsPermissions.hasBypass(player, EssentialsPermissions.REWARDS_AUTOCLAIM)) {
                int claimed = 0;
                for (RewardTrackType track : RewardTrackType.values()) {
                    if (evaluateForPlayer(player, track, System.currentTimeMillis()).isReady()) {
                        ClaimResponse resp = claim(player, track);
                        if (resp.ok()) {
                            MessageUtil.send(player, "&a[Auto-Claim] " + resp.message());
                            claimed++;
                        }
                    }
                }
                if (claimed > 0) {
                    return;
                }
            }
            if (cfg.joinReminderEnabled() && isAnyTrackReadyForPlayer(player, System.currentTimeMillis())) {
                Component msg = TextBuilder.create()
                        .text("&6[Rewards] &eYou have rewards ready to claim! ")
                        .text("&a&l[Click to Claim Rewards]")
                        .clickRunCommand("/rewards")
                        .hoverText("&eOpen the Rewards Hub menu")
                        .build();
                MessageUtil.send(player, msg);
            }
        }, delayTicks);
    }

    public static void setEditorPrompt(UUID uuid, EditorPrompt prompt) {
        if (uuid != null && prompt != null) {
            PENDING_PROMPTS.put(uuid, prompt);
        }
    }

    public static Optional<EditorPrompt> consumeEditorPrompt(UUID uuid) {
        return uuid == null ? Optional.empty() : Optional.ofNullable(PENDING_PROMPTS.remove(uuid));
    }

    public static void applyProgressForTest(UUID uuid, RewardTrackType track, RewardPolicy.ProgressState state) {
        PROGRESS.computeIfAbsent(uuid, k -> new ConcurrentHashMap<>()).put(track, state);
    }

    public static void unloadPlayer(UUID uuid) {
        if (uuid != null) {
            flushOnlinePlaytime(uuid, System.currentTimeMillis());
            persistDirtyPlaytimeAsync(uuid);
            LAST_PLAYTIME_TICK_MS.remove(uuid);
            PROGRESS.remove(uuid);
            PENDING_PROMPTS.remove(uuid);
        }
    }

    public static void clearAll() {
        PROGRESS.clear();
        LAST_PLAYTIME_TICK_MS.clear();
        DIRTY_PLAYTIME.clear();
        LAST_PLAYTIME_PERSIST_MS.set(0L);
        CHESTS.clear();
        CLAIM_LOCKS.clear();
        PENDING_PROMPTS.clear();
        TOP_CACHE.set(List.of());
        TOP_CACHE_AT_MS.set(0L);
    }
}
