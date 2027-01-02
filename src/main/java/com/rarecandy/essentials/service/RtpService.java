package com.rarecandy.essentials.service;

import com.mojang.logging.LogUtils;
import com.rarecandy.essentials.config.EssentialsConfig;
import com.rarecandy.essentials.config.LocaleConfig;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.storage.StoredLocation;
import com.rarecandy.rarecandyapi.bridge.OptionalMods;
import com.rarecandy.essentials.command.CommandHelper;
import com.rarecandy.rarecandyapi.cooldown.CooldownManager;
import com.rarecandy.rarecandyapi.pokemon.PokemonHelper;
import com.rarecandy.rarecandyapi.util.TimeUtil;
import com.rarecandy.rarecandyapi.util.WarmupManager;
import com.rarecandy.rarecandyapi.world.WorldUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import org.slf4j.Logger;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public final class RtpService {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final CooldownManager<UUID> RTP_COOLDOWNS = CooldownManager.create();
    private static final Set<UUID> IN_FLIGHT = ConcurrentHashMap.newKeySet();

    public record CandidateCoord(int x, int z) {
    }

    public record SearchResult(Optional<StoredLocation> destination, Map<String, Integer> rejections) {
        public String formatRejections() {
            if (rejections == null || rejections.isEmpty()) {
                return "none";
            }
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, Integer> entry : rejections.entrySet()) {
                if (sb.length() > 0) {
                    sb.append(", ");
                }
                sb.append(entry.getKey()).append('=').append(entry.getValue());
            }
            return sb.toString();
        }
    }

    private RtpService() {
    }

    public static String normalizeDimensionId(String rawWorldId) {
        if (rawWorldId == null || rawWorldId.isBlank()) {
            return "";
        }
        String lower = rawWorldId.trim().toLowerCase(Locale.ROOT);
        if (!lower.contains(":")) {
            return "minecraft:" + lower;
        }
        return lower;
    }

    public static CandidateCoord pickRandomCoord(
            double centerX,
            double centerZ,
            int minRadius,
            int maxRadius,
            double angleRadians,
            double radiusFraction
    ) {
        int safeMin = Math.max(0, minRadius);
        int safeMax = Math.max(safeMin + 1, maxRadius);
        double clampedFrac = Math.max(0.0, Math.min(1.0, radiusFraction));
        double distance = safeMin + clampedFrac * (safeMax - safeMin);
        int x = (int) Math.floor(centerX + Math.cos(angleRadians) * distance);
        int z = (int) Math.floor(centerZ + Math.sin(angleRadians) * distance);
        return new CandidateCoord(x, z);
    }

    public static CandidateCoord clampToBorder(
            int x,
            int z,
            double borderCenterX,
            double borderCenterZ,
            double borderSize,
            int marginBlocks
    ) {
        double half = Math.max(1.0, (borderSize / 2.0) - Math.max(0, marginBlocks));
        int minX = (int) Math.ceil(borderCenterX - half);
        int maxX = (int) Math.floor(borderCenterX + half);
        int minZ = (int) Math.ceil(borderCenterZ - half);
        int maxZ = (int) Math.floor(borderCenterZ + half);
        int cx = Math.max(minX, Math.min(maxX, x));
        int cz = Math.max(minZ, Math.min(maxZ, z));
        return new CandidateCoord(cx, cz);
    }

    public static boolean isWorldAllowed(String worldId, List<String> allowedWorlds, boolean bypass) {
        if (bypass) {
            return true;
        }
        if (worldId == null || worldId.isBlank() || allowedWorlds == null || allowedWorlds.isEmpty()) {
            return false;
        }
        String normalizedTarget = normalizeDimensionId(worldId);
        for (String allowed : allowedWorlds) {
            if (normalizedTarget.equals(normalizeDimensionId(allowed))) {
                return true;
            }
        }
        return false;
    }

    public static boolean isBiomeBlocked(String biomeId, List<String> blockedBiomes) {
        if (biomeId == null || biomeId.isBlank() || blockedBiomes == null || blockedBiomes.isEmpty()) {
            return false;
        }
        String normalizedTarget = normalizeDimensionId(biomeId);
        for (String blocked : blockedBiomes) {
            if (normalizedTarget.equals(normalizeDimensionId(blocked))) {
                return true;
            }
        }
        return false;
    }

    public static boolean isOceanOrRiverBiome(String biomeId) {
        String normalized = normalizeDimensionId(biomeId);
        return normalized.contains("ocean") || normalized.contains("river");
    }

    public static boolean isUnsafeGroundBlock(Block block) {
        return block == null
                || block == Blocks.AIR
                || block == Blocks.CAVE_AIR
                || block == Blocks.VOID_AIR
                || block == Blocks.WATER
                || block == Blocks.LAVA
                || block == Blocks.MAGMA_BLOCK
                || block == Blocks.CACTUS
                || block == Blocks.FIRE
                || block == Blocks.SOUL_FIRE
                || block == Blocks.POWDER_SNOW
                || block == Blocks.SWEET_BERRY_BUSH
                || block == Blocks.WITHER_ROSE
                || block == Blocks.CAMPFIRE
                || block == Blocks.SOUL_CAMPFIRE
                || block == Blocks.LAVA_CAULDRON
                || block == Blocks.POWDER_SNOW_CAULDRON
                || block == Blocks.BAMBOO
                || block == Blocks.BEDROCK
                || block instanceof LeavesBlock;
    }

    public static boolean isSafeGroundState(BlockState floorState, BlockState feetState, BlockState headState, int y, boolean isNether) {
        if (floorState == null || feetState == null || headState == null) {
            return false;
        }
        if (isNether && y >= 120) {
            return false;
        }
        if (isUnsafeGroundBlock(floorState.getBlock())) {
            return false;
        }
        if (WorldUtil.isHazardBlock(floorState) || WorldUtil.isHazardBlock(feetState) || WorldUtil.isHazardBlock(headState)) {
            return false;
        }
        if (!floorState.getFluidState().isEmpty() || !feetState.getFluidState().isEmpty() || !headState.getFluidState().isEmpty()) {
            return false;
        }
        return WorldUtil.isSafeFloor(floorState)
                && WorldUtil.isSafePassable(feetState)
                && WorldUtil.isSafePassable(headState);
    }

    public static String classifyUnsafeFlags(
            boolean hasFloorState,
            boolean isLiquid,
            boolean isHazard,
            int standY,
            int minBuildHeight,
            int maxBuildHeight,
            boolean isNether,
            boolean floorSolid,
            boolean feetEmpty,
            boolean headEmpty
    ) {
        if (standY <= minBuildHeight || standY >= maxBuildHeight) {
            return "unloaded_height";
        }
        if (isNether && standY >= 120) {
            return "nether_ceiling";
        }
        if (!hasFloorState) {
            return "unloaded_height";
        }
        if (isLiquid) {
            return "liquid";
        }
        if (isHazard) {
            return "hazard";
        }
        if (!floorSolid) {
            return "unsafe_floor";
        }
        if (!feetEmpty || !headEmpty) {
            return "obstructed_head";
        }
        return null;
    }

    public static String classifyUnsafePosition(
            BlockState floorState,
            BlockState feetState,
            BlockState headState,
            int standY,
            int minBuildHeight,
            int maxBuildHeight,
            boolean isNether,
            boolean floorSolid,
            boolean feetEmpty,
            boolean headEmpty
    ) {
        boolean hasAll = floorState != null && feetState != null && headState != null;
        boolean isLiquid = hasAll && (
                !floorState.getFluidState().isEmpty()
                        || !feetState.getFluidState().isEmpty()
                        || !headState.getFluidState().isEmpty()
                        || floorState.getBlock() == Blocks.WATER
                        || floorState.getBlock() == Blocks.LAVA
        );
        boolean isHazard = hasAll && (
                WorldUtil.isHazardBlock(floorState)
                        || WorldUtil.isHazardBlock(feetState)
                        || WorldUtil.isHazardBlock(headState)
                        || isUnsafeGroundBlock(floorState.getBlock())
        );
        return classifyUnsafeFlags(
                hasAll, isLiquid, isHazard, standY, minBuildHeight, maxBuildHeight, isNether, floorSolid, feetEmpty, headEmpty
        );
    }

    public static int standYFromChunkHeight(int chunkHeight) {
        return chunkHeight + 1;
    }

    public static boolean isSafeGroundPosition(ServerLevel level, int x, int standY, int z, boolean isNether) {
        int groundY = standY - 1;
        BlockPos floorPos = new BlockPos(x, groundY, z);
        BlockPos feetPos = new BlockPos(x, standY, z);
        BlockPos headPos = new BlockPos(x, standY + 1, z);
        BlockState floor = level.getBlockState(floorPos);
        BlockState feet = level.getBlockState(feetPos);
        BlockState head = level.getBlockState(headPos);
        boolean floorSolid = floor.isFaceSturdy(level, floorPos, Direction.UP);
        boolean feetEmpty = feet.getCollisionShape(level, feetPos).isEmpty();
        boolean headEmpty = head.getCollisionShape(level, headPos).isEmpty();
        return classifyUnsafePosition(
                floor,
                feet,
                head,
                standY,
                level.getMinBuildHeight(),
                WorldUtil.getEffectiveMaxBuildY(level),
                isNether,
                floorSolid,
                feetEmpty,
                headEmpty
        ) == null;
    }

    public static BigDecimal parseRtpCost(String rawCost) {
        if (rawCost == null || rawCost.isBlank()) {
            return BigDecimal.ZERO;
        }
        try {
            BigDecimal val = new BigDecimal(rawCost.trim());
            return val.compareTo(BigDecimal.ZERO) > 0 ? val : BigDecimal.ZERO;
        } catch (NumberFormatException ex) {
            return BigDecimal.ZERO;
        }
    }

    public static Optional<StoredLocation> findSafeRtpDestination(ServerLevel level, EssentialsConfig.ConfigSnapshot config) {
        return searchSafeRtpDestination(level, config).destination();
    }

    public static SearchResult searchSafeRtpDestination(ServerLevel level, EssentialsConfig.ConfigSnapshot config) {
        Map<String, Integer> rejections = new LinkedHashMap<>();
        if (level == null || config == null) {
            increment(rejections, "invalid_context");
            return new SearchResult(Optional.empty(), rejections);
        }
        String worldId = normalizeDimensionId(level.dimension().location().toString());
        EssentialsConfig.RtpCenter centerCfg = lookupCenter(config.rtpCenterByWorld(), worldId);
        double centerX = centerCfg != null ? centerCfg.x() : level.getSharedSpawnPos().getX();
        double centerZ = centerCfg != null ? centerCfg.z() : level.getSharedSpawnPos().getZ();
        int minRadius = centerCfg != null ? Math.max(0, centerCfg.minRadius()) : Math.max(0, config.rtpMinRadius());
        int maxRadius = centerCfg != null ? Math.max(minRadius + 1, centerCfg.maxRadius()) : Math.max(minRadius + 1, config.rtpMaxRadius());
        boolean isNether = worldId.contains("nether");
        boolean hasCeiling = isNether || level.dimensionType().hasCeiling();
        WorldBorder border = level.getWorldBorder();
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        int maxAttempts = Math.max(1, config.rtpMaxAttempts());
        int minBuildY = level.getMinBuildHeight();
        int maxBuildY = WorldUtil.getEffectiveMaxBuildY(level);
        boolean avoidOcean = config.rtpAvoidOceanBiomes();

        for (int attempt = 0; attempt < maxAttempts; attempt++) {
            double angle = rng.nextDouble(0.0, Math.PI * 2.0);
            double frac = rng.nextDouble(0.0, 1.0);
            CandidateCoord raw = pickRandomCoord(centerX, centerZ, minRadius, maxRadius, angle, frac);
            CandidateCoord clamped = clampToBorder(raw.x(), raw.z(), border.getCenterX(), border.getCenterZ(), border.getSize(), 16);
            if (!border.isWithinBounds(clamped.x() + 0.5, clamped.z() + 0.5)) {
                increment(rejections, "border");
                continue;
            }

            ChunkAccess chunk = level.getChunk(clamped.x() >> 4, clamped.z() >> 4, ChunkStatus.FULL, true);
            if (chunk == null) {
                increment(rejections, "unloaded_height");
                continue;
            }

            int probeY = hasCeiling ? Math.min(64, maxBuildY) : Math.max(minBuildY + 1, 64);
            BlockPos probe = new BlockPos(clamped.x(), probeY, clamped.z());
            Holder<Biome> biomeHolder = level.getBiome(probe);
            Optional<ResourceKey<Biome>> keyOpt = biomeHolder.unwrapKey();
            if (keyOpt.isPresent()) {
                String biomeId = keyOpt.get().location().toString();
                if (isBiomeBlocked(biomeId, config.rtpBlockedBiomes())) {
                    increment(rejections, "biome_blocked");
                    continue;
                }
                if (avoidOcean && isOceanOrRiverBiome(biomeId)) {
                    increment(rejections, "biome_blocked");
                    continue;
                }
            }

            int standY;
            if (hasCeiling) {
                Optional<Integer> ceilingStandY = findCeilingDimensionStandY(level, clamped.x(), clamped.z(), isNether);
                if (ceilingStandY.isEmpty()) {
                    increment(rejections, isNether ? "nether_ceiling" : "unsafe_floor");
                    continue;
                }
                standY = ceilingStandY.get();
                return new SearchResult(
                        Optional.of(new StoredLocation(worldId, clamped.x() + 0.5, standY, clamped.z() + 0.5, 0.0f, 0.0f)),
                        rejections
                );
            }

            int groundY = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, clamped.x() & 15, clamped.z() & 15);
            standY = standYFromChunkHeight(groundY);
            if (standY <= minBuildY || standY >= maxBuildY) {
                increment(rejections, "unloaded_height");
                continue;
            }

            BlockPos floorPos = new BlockPos(clamped.x(), groundY, clamped.z());
            BlockPos feetPos = new BlockPos(clamped.x(), standY, clamped.z());
            BlockPos headPos = new BlockPos(clamped.x(), standY + 1, clamped.z());
            BlockState floor = level.getBlockState(floorPos);
            BlockState feet = level.getBlockState(feetPos);
            BlockState head = level.getBlockState(headPos);
            boolean floorSolid = floor.isFaceSturdy(level, floorPos, Direction.UP);
            boolean feetEmpty = feet.getCollisionShape(level, feetPos).isEmpty();
            boolean headEmpty = head.getCollisionShape(level, headPos).isEmpty();
            String reason = classifyUnsafePosition(
                    floor, feet, head, standY, minBuildY, maxBuildY, false, floorSolid, feetEmpty, headEmpty
            );
            if (reason == null) {
                return new SearchResult(
                        Optional.of(new StoredLocation(worldId, clamped.x() + 0.5, standY, clamped.z() + 0.5, 0.0f, 0.0f)),
                        rejections
                );
            }
            increment(rejections, reason);
        }
        return new SearchResult(Optional.empty(), rejections);
    }

    private static EssentialsConfig.RtpCenter lookupCenter(Map<String, EssentialsConfig.RtpCenter> centers, String normalizedWorldId) {
        if (centers == null || centers.isEmpty()) {
            return null;
        }
        EssentialsConfig.RtpCenter direct = centers.get(normalizedWorldId);
        if (direct != null) {
            return direct;
        }
        for (Map.Entry<String, EssentialsConfig.RtpCenter> entry : centers.entrySet()) {
            if (normalizedWorldId.equals(normalizeDimensionId(entry.getKey()))) {
                return entry.getValue();
            }
        }
        return null;
    }

    private static void increment(Map<String, Integer> map, String key) {
        map.merge(key, 1, Integer::sum);
    }

    private static Optional<Integer> findCeilingDimensionStandY(ServerLevel level, int x, int z, boolean isNether) {
        int minY = Math.max(level.getMinBuildHeight() + 2, isNether ? 32 : level.getMinBuildHeight() + 2);
        int maxY = Math.min(isNether ? 118 : WorldUtil.getEffectiveMaxBuildY(level) - 2, WorldUtil.getEffectiveMaxBuildY(level) - 1);
        for (int y = maxY; y >= minY; y--) {
            int standY = y + 1;
            if (isSafeGroundPosition(level, x, standY, z, isNether)) {
                return Optional.of(standY);
            }
        }
        return Optional.empty();
    }

    public static boolean initiateRtp(ServerPlayer player, ServerLevel targetLevel, boolean instant) {
        if (player == null || targetLevel == null) {
            return false;
        }
        UUID uuid = player.getUUID();
        EssentialsConfig.ConfigSnapshot config = EssentialsConfig.get();
        LocaleConfig.LocaleSnapshot locale = LocaleConfig.get();
        if (!config.rtpEnabled()) {
            CommandHelper.sendError(player.createCommandSourceStack(),
                    LocaleConfig.withPrefix(locale, "&cRandom teleport is currently disabled."));
            return false;
        }
        String worldId = normalizeDimensionId(targetLevel.dimension().location().toString());
        boolean anyWorld = EssentialsPermissions.hasBypass(player, EssentialsPermissions.RTP_ANYWORLD);
        if (!isWorldAllowed(worldId, config.rtpAllowedWorlds(), anyWorld)) {
            CommandHelper.sendError(player.createCommandSourceStack(), LocaleConfig.withPrefix(locale,
                    LocaleConfig.render(locale.rtpWorldDisallowed(), Map.of("world", worldId))));
            return false;
        }
        if (!IN_FLIGHT.add(uuid)) {
            CommandHelper.sendError(player.createCommandSourceStack(),
                    LocaleConfig.withPrefix(locale, "&cA random teleport search is already in progress."));
            return false;
        }
        try {
            if (!instant) {
                if (JailService.isJailed(uuid)) {
                    CommandHelper.sendError(player.createCommandSourceStack(),
                            LocaleConfig.withPrefix(locale, locale.jailBlockedAction()));
                    return false;
                }
                if (config.blockTeleportInBattle() && OptionalMods.isPixelmonPresent()
                        && !EssentialsPermissions.hasBypass(player, EssentialsPermissions.BYPASS_INBATTLE)) {
                    try {
                        if (PokemonHelper.isInBattle(player)) {
                            CommandHelper.sendError(player.createCommandSourceStack(),
                                    LocaleConfig.withPrefix(locale, locale.teleportBlockedBattle()));
                            return false;
                        }
                    } catch (Throwable ex) {
                        LOGGER.warn("[RareCandyEssentials] RTP battle check failed for {}: {}", player.getGameProfile().getName(), ex.getMessage());
                    }
                }
                if (config.rtpCooldownSeconds() > 0 && !EssentialsPermissions.hasBypass(player, EssentialsPermissions.RTP_COOLDOWN_BYPASS)) {
                    long remaining = RTP_COOLDOWNS.getRemainingMillis(uuid);
                    if (remaining > 0L) {
                        CommandHelper.sendError(player.createCommandSourceStack(), LocaleConfig.withPrefix(locale,
                                LocaleConfig.render(locale.rtpCooldown(), Map.of("remaining", TimeUtil.formatDuration(remaining)))));
                        return false;
                    }
                }
            }

            BigDecimal cost = instant ? BigDecimal.ZERO : parseRtpCost(config.rtpCost());
            String currency = config.defaultCurrency();
            if (cost.compareTo(BigDecimal.ZERO) > 0 && !EconomyService.hasBalance(uuid, currency, cost)) {
                CommandHelper.sendError(player.createCommandSourceStack(), LocaleConfig.withPrefix(locale,
                        LocaleConfig.render(locale.rtpInsufficientFunds(), Map.of("cost", EconomyService.format(currency, cost)))));
                return false;
            }

            CommandHelper.sendSuccess(player.createCommandSourceStack(), LocaleConfig.withPrefix(locale,
                    LocaleConfig.render(locale.rtpStart(), Map.of("world", worldId))));
            SearchResult search = searchSafeRtpDestination(targetLevel, config);
            if (search.destination().isEmpty()) {
                LOGGER.warn("[RareCandyEssentials] RTP failed for {} in {} after {} attempt(s) (rejections: {}).",
                        player.getGameProfile().getName(), worldId, config.rtpMaxAttempts(), search.formatRejections());
                CommandHelper.sendError(player.createCommandSourceStack(), LocaleConfig.withPrefix(locale,
                        LocaleConfig.render(locale.rtpFailed(), Map.of("attempts", String.valueOf(config.rtpMaxAttempts())))));
                return false;
            }
            StoredLocation dest = search.destination().get();
            boolean charged = false;
            if (cost.compareTo(BigDecimal.ZERO) > 0) {
                if (!EconomyService.withdraw(uuid, currency, cost)) {
                    CommandHelper.sendError(player.createCommandSourceStack(), LocaleConfig.withPrefix(locale,
                            LocaleConfig.render(locale.rtpInsufficientFunds(), Map.of("cost", EconomyService.format(currency, cost)))));
                    return false;
                }
                charged = true;
            }
            final boolean didCharge = charged;

            Runnable finish = () -> {
                if (player.hasDisconnected()) {
                    if (didCharge) {
                        EconomyService.deposit(uuid, currency, cost);
                    }
                    return;
                }
                StoredLocation previous = TeleportService.captureLocation(player);
                boolean moved = WorldUtil.teleportSafe(player, targetLevel, dest.x(), dest.y(), dest.z(), 0.0f, 0.0f, false);
                if (!moved) {
                    if (didCharge) {
                        EconomyService.deposit(uuid, currency, cost);
                    }
                    CommandHelper.sendError(player.createCommandSourceStack(), LocaleConfig.withPrefix(LocaleConfig.get(), LocaleConfig.get().teleportUnsafe()));
                    return;
                }
                if (config.saveBackOnTeleport()) {
                    TeleportService.recordBackLocation(uuid, previous, TeleportService.BackReason.TELEPORT);
                }
                if (!instant && config.rtpCooldownSeconds() > 0 && !EssentialsPermissions.hasBypass(player, EssentialsPermissions.RTP_COOLDOWN_BYPASS)) {
                    RTP_COOLDOWNS.setCooldown(uuid, Duration.ofSeconds(config.rtpCooldownSeconds()));
                }
                CommandHelper.sendSuccess(player.createCommandSourceStack(), LocaleConfig.withPrefix(LocaleConfig.get(),
                        LocaleConfig.render(LocaleConfig.get().rtpSuccess(), Map.of(
                                "world", worldId,
                                "x", dest.formatX(),
                                "y", dest.formatY(),
                                "z", dest.formatZ()
                        ))));
            };

            if (instant || config.rtpWarmupSeconds() <= 0 || EssentialsPermissions.hasBypass(player, EssentialsPermissions.BYPASS_WARMUP)) {
                finish.run();
                return true;
            }

            double threshold = config.warmupMoveThresholdBlocks();
            WarmupManager.start(player, new WarmupManager.WarmupRequest(
                    config.rtpWarmupSeconds(),
                    config.cancelWarmupOnMove(),
                    threshold * threshold,
                    config.cancelWarmupOnDamage(),
                    true,
                    secondsLeft -> CommandHelper.sendSuccess(player.createCommandSourceStack(),
                            LocaleConfig.withPrefix(LocaleConfig.get(),
                                    LocaleConfig.render(LocaleConfig.get().teleportWarmupTick(), Map.of("seconds", String.valueOf(secondsLeft))))),
                    finish,
                    reason -> {
                        if (didCharge) {
                            EconomyService.deposit(uuid, currency, cost);
                        }
                        if (!player.hasDisconnected() && reason != WarmupManager.CancelReason.REPLACED) {
                            LocaleConfig.LocaleSnapshot l = LocaleConfig.get();
                            String msg = switch (reason) {
                                case MOVED -> l.teleportCancelledMove();
                                case DAMAGED -> l.teleportCancelledDamage();
                                default -> l.teleportCancelledOther();
                            };
                            CommandHelper.sendError(player.createCommandSourceStack(), LocaleConfig.withPrefix(l, msg));
                        }
                    }
            ));
            return true;
        } finally {
            IN_FLIGHT.remove(uuid);
        }
    }

    public static void cleanupPlayer(UUID uuid) {
        if (uuid != null) {
            RTP_COOLDOWNS.resetCooldown(uuid);
            IN_FLIGHT.remove(uuid);
        }
    }

    public static void clearAll() {
        IN_FLIGHT.clear();
    }
}
