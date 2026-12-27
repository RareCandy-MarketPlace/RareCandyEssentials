package com.rarecandy.essentials.service;

import com.mojang.logging.LogUtils;
import com.rarecandy.essentials.config.EssentialsConfig;
import com.rarecandy.essentials.crates.CrateAnimationState;
import com.rarecandy.essentials.crates.CrateAnimationType;
import com.rarecandy.essentials.crates.CrateConfigStore;
import com.rarecandy.essentials.crates.CrateDefinition;
import com.rarecandy.essentials.crates.CrateKeyMode;
import com.rarecandy.essentials.crates.CrateReward;
import com.rarecandy.essentials.crates.CrateRollEngine;
import com.rarecandy.essentials.discord.DiscordBridgeService;
import com.rarecandy.essentials.kits.KitItemSerializer;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.storage.EssentialsDatabase;
import com.rarecandy.rarecandyapi.command.CommandHelper;
import com.rarecandy.rarecandyapi.database.DatabaseManager;
import com.rarecandy.rarecandyapi.economy.EconomyHelper;
import com.rarecandy.rarecandyapi.gui.RareCandyGui;
import com.rarecandy.rarecandyapi.item.ItemBuilder;
import com.rarecandy.rarecandyapi.scheduler.Scheduler;
import com.rarecandy.rarecandyapi.text.MessageUtil;
import com.rarecandy.rarecandyapi.util.ColorUtils;
import com.rarecandy.rarecandyapi.util.TimeUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.Fireworks;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public final class CrateService {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String HOLO_ROOT_TAG = "rce_crate_holo";
    private static final String QUICK_ENTITY_TAG = "rce_crate_quick";
    public static final String KEY_SERIAL_TAG = "rce_key_serial";
    public static final String PORTABLE_CRATE_TAG = "rce_portable_crate";
    private static final Random RNG = new Random();

    public record EditorPrompt(String crateId, String rewardId, String field) {
    }

    public static final class ActiveSpinSession {
        private final UUID playerUuid;
        private final String playerName;
        private final CrateDefinition crate;
        private final CrateAnimationState state;
        private final CrateRollEngine.RollOutcome outcome;
        private final long pendingClaimId;
        private final boolean testSpin;
        private final BlockPos anchorPos;
        private final String worldId;
        private final AtomicBoolean completed = new AtomicBoolean(false);
        private volatile RareCandyGui gui;
        private volatile Entity quickItemEntity;
        private volatile Entity quickTextEntity;

        public ActiveSpinSession(
                UUID playerUuid,
                String playerName,
                CrateDefinition crate,
                CrateAnimationState state,
                CrateRollEngine.RollOutcome outcome,
                long pendingClaimId,
                boolean testSpin,
                BlockPos anchorPos,
                String worldId
        ) {
            this.playerUuid = playerUuid;
            this.playerName = playerName;
            this.crate = crate;
            this.state = state;
            this.outcome = outcome;
            this.pendingClaimId = pendingClaimId;
            this.testSpin = testSpin;
            this.anchorPos = anchorPos;
            this.worldId = worldId;
        }

        public UUID playerUuid() {
            return playerUuid;
        }

        public String playerName() {
            return playerName;
        }

        public CrateDefinition crate() {
            return crate;
        }

        public CrateAnimationState state() {
            return state;
        }

        public CrateRollEngine.RollOutcome outcome() {
            return outcome;
        }

        public long pendingClaimId() {
            return pendingClaimId;
        }

        public boolean testSpin() {
            return testSpin;
        }

        public BlockPos anchorPos() {
            return anchorPos;
        }

        public String worldId() {
            return worldId;
        }

        public AtomicBoolean completed() {
            return completed;
        }

        public RareCandyGui gui() {
            return gui;
        }

        public void setGui(RareCandyGui gui) {
            this.gui = gui;
        }

        public Entity quickItemEntity() {
            return quickItemEntity;
        }

        public void setQuickItemEntity(Entity quickItemEntity) {
            this.quickItemEntity = quickItemEntity;
        }

        public Entity quickTextEntity() {
            return quickTextEntity;
        }

        public void setQuickTextEntity(Entity quickTextEntity) {
            this.quickTextEntity = quickTextEntity;
        }

        public void discardQuickEntities() {
            if (quickItemEntity != null) {
                try {
                    quickItemEntity.discard();
                } catch (Exception ex) {
                    LOGGER.debug("[RareCandyEssentials] Failed discarding quick item display: {}", ex.getMessage());
                }
                quickItemEntity = null;
            }
            if (quickTextEntity != null) {
                try {
                    quickTextEntity.discard();
                } catch (Exception ex) {
                    LOGGER.debug("[RareCandyEssentials] Failed discarding quick text display: {}", ex.getMessage());
                }
                quickTextEntity = null;
            }
        }
    }

    private static final AtomicReference<CrateConfigStore.CratesSettings> SETTINGS =
            new AtomicReference<>(CrateConfigStore.CratesSettings.defaults());
    private static final ConcurrentHashMap<String, CrateDefinition> CRATES = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, EssentialsDatabase.CrateLocationRow> LOCATIONS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<UUID, ConcurrentHashMap<String, EssentialsDatabase.CrateKeyRow>> KEY_CACHE =
            new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Integer> WIN_COUNTS_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, AtomicInteger> CRATE_GLOBAL_OPENS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<UUID, Boolean> OPEN_LOCKS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Long> COOLDOWNS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<UUID, ActiveSpinSession> ACTIVE_SESSIONS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<UUID, EditorPrompt> PENDING_PROMPTS = new ConcurrentHashMap<>();

    private static volatile Path lastConfigRoot;

    private CrateService() {
    }

    public static CrateConfigStore.CratesSettings getSettings() {
        return SETTINGS.get();
    }

    public static int reload(Path configRootDir) {
        lastConfigRoot = configRootDir;
        CrateConfigStore.LoadedCrates loaded = CrateConfigStore.loadAll(configRootDir);
        SETTINGS.set(loaded.settings());
        CRATES.clear();
        CRATES.putAll(loaded.crates());
        return CRATES.size();
    }

    public static int reloadLocationsFromDatabase() {
        LOCATIONS.clear();
        if (!DatabaseManager.isAvailable()) {
            return 0;
        }
        List<EssentialsDatabase.CrateLocationRow> rows = EssentialsDatabase.loadAllCrateLocationsSync();
        for (EssentialsDatabase.CrateLocationRow row : rows) {
            LOCATIONS.put(locKey(row.world(), row.x(), row.y(), row.z()), row);
        }
        return LOCATIONS.size();
    }

    public static int size() {
        return CRATES.size();
    }

    public static int locationSize() {
        return LOCATIONS.size();
    }

    public static List<CrateDefinition> getAllCrates() {
        List<CrateDefinition> list = new ArrayList<>(CRATES.values());
        list.sort(Comparator.comparing(CrateDefinition::id));
        return list;
    }

    public static List<String> getCrateIds() {
        List<String> ids = new ArrayList<>(CRATES.keySet());
        Collections.sort(ids);
        return ids;
    }

    public static Optional<CrateDefinition> getCrate(String rawId) {
        if (rawId == null || rawId.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(CRATES.get(CrateDefinition.normalizeId(rawId)));
    }

    public static boolean updateCrateAndSave(CrateDefinition updated) {
        if (updated == null) {
            return false;
        }
        CRATES.put(updated.id(), updated);
        boolean saved = lastConfigRoot != null && CrateConfigStore.saveCrate(lastConfigRoot, updated);
        refreshAllHologramsForCrate(updated.id());
        return saved;
    }

    public static Optional<CrateDefinition> createCrate(String rawId, CrateAnimationType animationType) {
        String id = CrateDefinition.normalizeId(rawId);
        if (CRATES.containsKey(id)) {
            return Optional.empty();
        }
        CrateAnimationType anim = animationType != null ? animationType : SETTINGS.get().defaultAnimation();
        CrateDefinition def = new CrateDefinition(
                id,
                "&e&l" + id + " Crate",
                true,
                "",
                anim,
                CrateKeyMode.BOTH,
                "minecraft:tripwire_hook",
                0,
                "&e&l" + id + " Key",
                List.of("&7Right-click the " + id + " Crate to open!"),
                true,
                true,
                List.of("{crate_name}", "&7Left-click: Preview | Right-click: Open", "&7Opens: &f{total_opens}"),
                "minecraft:block.note_block.hat",
                "minecraft:entity.player.levelup",
                "minecraft:happy_villager",
                true,
                0,
                0,
                "dollars",
                BigDecimal.ZERO,
                6,
                List.of(new CrateReward(
                        "starter_emerald",
                        "&a4x Emeralds",
                        com.rarecandy.essentials.crates.CrateRarity.COMMON,
                        100.0,
                        false,
                        false,
                        "minecraft:emerald",
                        List.of("&7Starter crate reward."),
                        List.of("minecraft:emerald x4"),
                        List.of(),
                        0,
                        List.of()
                ))
        );
        CRATES.put(def.id(), def);
        if (lastConfigRoot != null) {
            CrateConfigStore.saveCrate(lastConfigRoot, def);
        }
        return Optional.of(def);
    }

    public static boolean deleteCrate(String rawId) {
        String id = CrateDefinition.normalizeId(rawId);
        CrateDefinition removed = CRATES.remove(id);
        if (removed == null) {
            return false;
        }
        if (lastConfigRoot != null) {
            CrateConfigStore.deleteCrateFile(lastConfigRoot, id);
        }
        List<String> keysToRemove = new ArrayList<>();
        for (Map.Entry<String, EssentialsDatabase.CrateLocationRow> entry : LOCATIONS.entrySet()) {
            if (entry.getValue().crateId().equalsIgnoreCase(id)) {
                keysToRemove.add(entry.getKey());
            }
        }
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        for (String key : keysToRemove) {
            EssentialsDatabase.CrateLocationRow row = LOCATIONS.remove(key);
            if (row != null) {
                if (server != null) {
                    for (ServerLevel level : server.getAllLevels()) {
                        if (level.dimension().location().toString().equals(row.world())) {
                            removeHologram(level, new BlockPos(row.x(), row.y(), row.z()));
                        }
                    }
                }
                if (DatabaseManager.isAvailable()) {
                    DatabaseManager.runAsyncDbTask(() ->
                            EssentialsDatabase.deleteCrateLocationSync(row.world(), row.x(), row.y(), row.z()));
                }
            }
        }
        return true;
    }

    public static CompletableFuture<Void> loadPlayerAsync(UUID uuid) {
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return CompletableFuture.completedFuture(null);
        }
        return DatabaseManager.runAsyncDbTask(() -> {
            Map<String, EssentialsDatabase.CrateKeyRow> rows = EssentialsDatabase.loadCrateKeysForUuidSync(uuid);
            ConcurrentHashMap<String, EssentialsDatabase.CrateKeyRow> map = new ConcurrentHashMap<>(rows);
            KEY_CACHE.put(uuid, map);
            for (String crateId : CRATES.keySet()) {
                Map<String, Integer> wins = EssentialsDatabase.loadCrateWinCountsSync(uuid, crateId);
                for (Map.Entry<String, Integer> e : wins.entrySet()) {
                    WIN_COUNTS_CACHE.put(winKey(uuid, crateId, e.getKey()), e.getValue());
                }
            }
        });
    }

    public static void deliverPendingClaimsAsync(ServerPlayer player) {
        if (player == null || !DatabaseManager.isAvailable()) {
            return;
        }
        UUID uuid = player.getUUID();
        DatabaseManager.supplyAsyncDbTask(
                () -> EssentialsDatabase.popAllCratePendingClaimsSync(uuid),
                List.<EssentialsDatabase.CratePendingRow>of()
        ).thenAccept(rows -> {
            if (rows == null || rows.isEmpty()) {
                return;
            }
            Scheduler.sync(() -> {
                if (player.hasDisconnected()) {
                    DatabaseManager.runAsyncDbTask(() -> {
                        for (EssentialsDatabase.CratePendingRow row : rows) {
                            EssentialsDatabase.insertCratePendingClaimSync(
                                    row.uuid(), row.crateId(), row.rewardId(), row.usedFallback(), row.createdAtMs());
                        }
                    });
                    return;
                }
                int delivered = 0;
                for (EssentialsDatabase.CratePendingRow row : rows) {
                    CrateDefinition crate = CRATES.get(CrateDefinition.normalizeId(row.crateId()));
                    if (crate == null) {
                        continue;
                    }
                    CrateReward reward = crate.findReward(row.rewardId());
                    if (reward == null) {
                        continue;
                    }
                    CrateRollEngine.RollOutcome outcome = new CrateRollEngine.RollOutcome(reward, false, false, row.usedFallback());
                    deliverRewardToOnlinePlayer(player, crate, outcome, true);
                    delivered++;
                }
                if (delivered > 0) {
                    CommandHelper.sendSuccess(player.createCommandSourceStack(),
                            "&a[Crates] Delivered &e" + delivered + " &apending crate reward(s)!");
                }
            });
        });
    }

    public static int getVirtualKeys(UUID uuid, String crateId) {
        if (uuid == null || crateId == null) {
            return 0;
        }
        ConcurrentHashMap<String, EssentialsDatabase.CrateKeyRow> map = KEY_CACHE.get(uuid);
        if (map == null) {
            return 0;
        }
        EssentialsDatabase.CrateKeyRow row = map.get(CrateDefinition.normalizeId(crateId));
        return row != null ? Math.max(0, row.amount()) : 0;
    }

    public static int getPityCounter(UUID uuid, String crateId) {
        if (uuid == null || crateId == null) {
            return 0;
        }
        ConcurrentHashMap<String, EssentialsDatabase.CrateKeyRow> map = KEY_CACHE.get(uuid);
        if (map == null) {
            return 0;
        }
        EssentialsDatabase.CrateKeyRow row = map.get(CrateDefinition.normalizeId(crateId));
        return row != null ? Math.max(0, row.pityCounter()) : 0;
    }

    public static int getTotalVirtualKeys(UUID uuid) {
        if (uuid == null) {
            return 0;
        }
        ConcurrentHashMap<String, EssentialsDatabase.CrateKeyRow> map = KEY_CACHE.get(uuid);
        if (map == null) {
            return 0;
        }
        int sum = 0;
        for (EssentialsDatabase.CrateKeyRow row : map.values()) {
            sum += Math.max(0, row.amount());
        }
        return sum;
    }

    public static int getTotalOpens(UUID uuid) {
        if (uuid == null) {
            return 0;
        }
        ConcurrentHashMap<String, EssentialsDatabase.CrateKeyRow> map = KEY_CACHE.get(uuid);
        if (map == null) {
            return 0;
        }
        int sum = 0;
        for (EssentialsDatabase.CrateKeyRow row : map.values()) {
            sum += Math.max(0, row.totalOpened());
        }
        return sum;
    }

    public static int getCrateGlobalOpens(String crateId) {
        AtomicInteger counter = CRATE_GLOBAL_OPENS.get(CrateDefinition.normalizeId(crateId));
        return counter != null ? counter.get() : 0;
    }

    public static Map<String, Integer> getCachedWinCounts(UUID uuid, String crateId) {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (uuid == null || crateId == null) {
            return out;
        }
        String prefix = uuid + ":" + CrateDefinition.normalizeId(crateId) + ":";
        for (Map.Entry<String, Integer> entry : WIN_COUNTS_CACHE.entrySet()) {
            if (entry.getKey().startsWith(prefix)) {
                out.put(entry.getKey().substring(prefix.length()), entry.getValue());
            }
        }
        return out;
    }

    public static void modifyVirtualKeys(UUID uuid, String crateId, int delta, boolean setExact) {
        if (uuid == null || crateId == null) {
            return;
        }
        String norm = CrateDefinition.normalizeId(crateId);
        KEY_CACHE.compute(uuid, (k, existing) -> {
            ConcurrentHashMap<String, EssentialsDatabase.CrateKeyRow> map = existing != null ? existing : new ConcurrentHashMap<>();
            EssentialsDatabase.CrateKeyRow cur = map.get(norm);
            int curAmt = cur != null ? cur.amount() : 0;
            int opened = cur != null ? cur.totalOpened() : 0;
            int pity = cur != null ? cur.pityCounter() : 0;
            int nextAmt = Math.max(0, setExact ? delta : curAmt + delta);
            map.put(norm, new EssentialsDatabase.CrateKeyRow(uuid, norm, nextAmt, opened, pity));
            return map;
        });
        if (DatabaseManager.isAvailable()) {
            DatabaseManager.runAsyncDbTask(() -> EssentialsDatabase.modifyVirtualKeysSync(uuid, norm, delta, setExact));
        }
    }

    public static ItemStack createPhysicalKey(CrateDefinition crate, int count) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return createPhysicalKey(crate, count, server != null ? server.registryAccess() : null);
    }

    public static ItemStack createPhysicalKey(
            CrateDefinition crate,
            int count,
            net.minecraft.core.HolderLookup.Provider registries
    ) {
        int safeCount = crate.serialKeys() ? 1 : Math.max(1, Math.min(64, count));
        ItemStack base = KitItemSerializer.resolveIconStack(
                crate.keyMaterial(),
                crate.keySnbt(),
                crate.keyComponents(),
                crate.keyCustomModelData() > 0 ? crate.keyCustomModelData() : null,
                crate.keyGlint(),
                registries,
                Items.TRIPWIRE_HOOK
        );
        ItemBuilder builder = ItemBuilder.of(base)
                .amount(safeCount)
                .name(crate.keyDisplayName())
                .lore(crate.keyLore())
                .glint(crate.keyGlint())
                .setTagString(SETTINGS.get().antiDupeKeyTag(), crate.id());
        if (crate.serialKeys()) {
            builder.setTagString(KEY_SERIAL_TAG, UUID.randomUUID().toString());
        }
        if (crate.keyCustomModelData() > 0) {
            builder.customModelData(crate.keyCustomModelData());
        }
        return builder.build();
    }

    public static Optional<String> getKeySerial(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return Optional.empty();
        }
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || data.isEmpty()) {
            return Optional.empty();
        }
        CompoundTag tag = data.copyTag();
        if (!tag.contains(KEY_SERIAL_TAG)) {
            return Optional.empty();
        }
        String s = tag.getString(KEY_SERIAL_TAG);
        return (s == null || s.isBlank()) ? Optional.empty() : Optional.of(s.trim());
    }

    public static ItemStack createPortableCrate(CrateDefinition crate, int count) {
        int safeCount = Math.max(1, Math.min(64, count));
        return ItemBuilder.of(Items.CHEST, safeCount)
                .name("&ePortable " + crate.displayName())
                .lore("&7Right-click anywhere to open this crate!")
                .glint(true)
                .setTagString(PORTABLE_CRATE_TAG, crate.id())
                .build();
    }

    public static Optional<String> getPortableCrateId(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return Optional.empty();
        }
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || data.isEmpty()) {
            return Optional.empty();
        }
        CompoundTag tag = data.copyTag();
        if (!tag.contains(PORTABLE_CRATE_TAG)) {
            return Optional.empty();
        }
        String id = tag.getString(PORTABLE_CRATE_TAG);
        return (id == null || id.isBlank()) ? Optional.empty() : Optional.of(CrateDefinition.normalizeId(id));
    }

    public static int countActiveWorldAnimations() {
        int count = 0;
        for (ActiveSpinSession session : ACTIVE_SESSIONS.values()) {
            if (session.state().type() == CrateAnimationType.QUICK && !session.state().isFinished()) {
                count++;
            }
        }
        return count;
    }

    public static CrateAnimationType resolveEffectiveAnimation(CrateAnimationType requested, int activeWorldAnims, int maxWorldAnims) {
        if (requested == CrateAnimationType.QUICK && activeWorldAnims >= Math.max(1, maxWorldAnims)) {
            return CrateAnimationType.CSGO;
        }
        return requested;
    }

    public static boolean isWithinEffectRadius(double px, double py, double pz, double bx, double by, double bz, int radius) {
        double dx = px - bx;
        double dz = pz - bz;
        return (dx * dx) + (dz * dz) <= ((double) radius * radius);
    }

    public static Optional<String> getPhysicalKeyCrateId(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return Optional.empty();
        }
        CustomData customData = stack.get(DataComponents.CUSTOM_DATA);
        if (customData == null || customData.isEmpty()) {
            return Optional.empty();
        }
        String tagKey = SETTINGS.get().antiDupeKeyTag();
        CompoundTag tag = customData.copyTag();
        if (!tag.contains(tagKey)) {
            return Optional.empty();
        }
        String id = tag.getString(tagKey);
        return (id == null || id.isBlank()) ? Optional.empty() : Optional.of(CrateDefinition.normalizeId(id));
    }

    public static boolean isPhysicalKey(ItemStack stack) {
        return getPhysicalKeyCrateId(stack).isPresent();
    }

    public static int countPhysicalKeys(ServerPlayer player, String crateId) {
        if (player == null || crateId == null) {
            return 0;
        }
        String norm = CrateDefinition.normalizeId(crateId);
        int total = 0;
        int size = player.getInventory().getContainerSize();
        for (int i = 0; i < size; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            Optional<String> found = getPhysicalKeyCrateId(stack);
            if (found.isPresent() && found.get().equals(norm)) {
                total += stack.getCount();
            }
        }
        return total;
    }

    public static void givePhysicalKeys(ServerPlayer player, CrateDefinition crate, int count) {
        if (player == null || crate == null || count <= 0) {
            return;
        }
        if (crate.serialKeys()) {
            for (int i = 0; i < count; i++) {
                ItemStack single = createPhysicalKey(crate, 1, player.registryAccess());
                if (!player.getInventory().add(single) && !single.isEmpty()) {
                    ItemEntity dropped = player.drop(single, false);
                    if (dropped != null) {
                        dropped.setNoPickUpDelay();
                    }
                }
            }
            return;
        }
        int remaining = count;
        ItemStack template = createPhysicalKey(crate, 1, player.registryAccess());
        int maxStack = Math.max(1, template.getMaxStackSize());
        while (remaining > 0) {
            int batch = Math.min(remaining, Math.min(64, maxStack));
            ItemStack keyStack = createPhysicalKey(crate, batch, player.registryAccess());
            boolean added = player.getInventory().add(keyStack);
            if (!added && !keyStack.isEmpty()) {
                ItemEntity dropped = player.drop(keyStack, false);
                if (dropped != null) {
                    dropped.setNoPickUpDelay();
                }
            }
            remaining -= batch;
        }
    }

    public static int consumePhysicalKeys(ServerPlayer player, String crateId, int needed) {
        if (player == null || crateId == null || needed <= 0) {
            return 0;
        }
        String norm = CrateDefinition.normalizeId(crateId);
        int removed = 0;

        ItemStack main = player.getMainHandItem();
        if (getPhysicalKeyCrateId(main).filter(norm::equals).isPresent()) {
            int take = Math.min(needed - removed, main.getCount());
            main.shrink(take);
            removed += take;
        }
        if (removed >= needed) {
            return removed;
        }
        ItemStack off = player.getOffhandItem();
        if (getPhysicalKeyCrateId(off).filter(norm::equals).isPresent()) {
            int take = Math.min(needed - removed, off.getCount());
            off.shrink(take);
            removed += take;
        }
        if (removed >= needed) {
            return removed;
        }
        int size = player.getInventory().getContainerSize();
        for (int i = 0; i < size && removed < needed; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (getPhysicalKeyCrateId(stack).filter(norm::equals).isPresent()) {
                int take = Math.min(needed - removed, stack.getCount());
                stack.shrink(take);
                removed += take;
            }
        }
        return removed;
    }

    public static boolean openCrate(
            ServerPlayer player,
            CrateDefinition crate,
            int requestedAmount,
            boolean forceInstant,
            BlockPos anchorPos,
            boolean testSpin
    ) {
        if (player == null || crate == null) {
            return false;
        }
        CrateConfigStore.CratesSettings settings = SETTINGS.get();
        if (!EssentialsConfig.get().isModuleEnabled("crates") || !settings.enableCrates()) {
            CommandHelper.sendError(player.createCommandSourceStack(), "&cCrates are currently disabled.");
            return false;
        }
        if (!crate.enabled() && !testSpin) {
            CommandHelper.sendError(player.createCommandSourceStack(), "&cThat crate is currently disabled.");
            return false;
        }
        if (!testSpin && !crate.permission().isBlank() && !EssentialsPermissions.hasBypass(player, crate.permission())) {
            CommandHelper.sendError(player.createCommandSourceStack(), "&cYou do not have permission to open this crate.");
            return false;
        }
        if (crate.rewards().isEmpty()) {
            CommandHelper.sendError(player.createCommandSourceStack(), "&cThis crate has no rewards configured.");
            return false;
        }

        UUID uuid = player.getUUID();
        long now = System.currentTimeMillis();
        if (!testSpin && crate.cooldownSeconds() > 0 && !EssentialsPermissions.hasBypass(player, EssentialsPermissions.CRATE_ADMIN)) {
            String cdKey = uuid + ":" + crate.id();
            Long readyAt = COOLDOWNS.get(cdKey);
            if (readyAt != null && now < readyAt) {
                CommandHelper.sendError(player.createCommandSourceStack(),
                        "&cWait &e" + TimeUtil.formatCompact(readyAt - now) + " &cbefore opening this crate again.");
                return false;
            }
        }

        int amount = Math.max(1, requestedAmount);
        if (amount > 1) {
            if (!settings.enableBulkOpen()) {
                CommandHelper.sendError(player.createCommandSourceStack(), "&cBulk crate opening is disabled.");
                return false;
            }
            if (settings.maxBulkOpen() > 0) {
                amount = Math.min(amount, settings.maxBulkOpen());
            }
        }

        boolean useInstant = forceInstant || amount > 1 || crate.animationType() == CrateAnimationType.INSTANT;
        if (OPEN_LOCKS.putIfAbsent(uuid, Boolean.TRUE) != null) {
            CommandHelper.sendError(player.createCommandSourceStack(), "&cYou are already opening a crate!");
            return false;
        }

        boolean keepLockForAnimation = false;
        try {
            if (!testSpin && !hasEnoughKeys(player, crate, amount)) {
                return false;
            }
            BigDecimal chargedFee = BigDecimal.ZERO;
            if (!testSpin && crate.costAmount().compareTo(BigDecimal.ZERO) > 0 && EconomyHelper.hasCurrency(crate.costCurrency())) {
                BigDecimal totalFee = crate.costAmount().multiply(BigDecimal.valueOf(amount));
                if (!EconomyHelper.hasBalance(uuid, crate.costCurrency(), totalFee)) {
                    CommandHelper.sendError(player.createCommandSourceStack(),
                            "&cInsufficient funds. Need &e" + EconomyHelper.format(crate.costCurrency(), totalFee) + "&c.");
                    return false;
                }
                if (!EconomyHelper.withdraw(uuid, crate.costCurrency(), totalFee)) {
                    CommandHelper.sendError(player.createCommandSourceStack(), "&cCould not charge crate fee.");
                    return false;
                }
                chargedFee = totalFee;
            }

            if (!testSpin && !deductKeysAtomic(player, crate, amount)) {
                if (chargedFee.compareTo(BigDecimal.ZERO) > 0) {
                    EconomyHelper.deposit(uuid, crate.costCurrency(), chargedFee);
                }
                return false;
            }

            if (!testSpin && crate.cooldownSeconds() > 0) {
                COOLDOWNS.put(uuid + ":" + crate.id(), now + (crate.cooldownSeconds() * 1000L));
            }

            int pity = getPityCounter(uuid, crate.id());
            Map<String, Integer> wins = new LinkedHashMap<>(getCachedWinCounts(uuid, crate.id()));

            if (useInstant) {
                Map<String, Integer> summaryCounts = new LinkedHashMap<>();
                Map<String, CrateReward> summaryRewards = new LinkedHashMap<>();
                for (int i = 0; i < amount; i++) {
                    CrateRollEngine.RollOutcome outcome = CrateRollEngine.roll(crate.rewards(), pity, crate.pityThreshold(), wins, RNG);
                    long pendingId = -1L;
                    if (!testSpin && DatabaseManager.isAvailable()) {
                        pendingId = EssentialsDatabase.insertCratePendingClaimSync(
                                uuid, crate.id(), outcome.reward().id(), outcome.usedFallback(), now);
                    }
                    if (!testSpin) {
                        pity = outcome.resetPity() ? 0 : pity + 1;
                        wins.put(outcome.reward().id(), wins.getOrDefault(outcome.reward().id(), 0) + 1);
                        recordOpenOutcome(uuid, player.getGameProfile().getName(), crate, outcome, now);
                    }
                    if (testSpin) {
                        CommandHelper.sendSuccess(player.createCommandSourceStack(),
                                "&e[Test Spin] Rolled: " + outcome.reward().displayName());
                    } else {
                        deliverRewardToOnlinePlayer(player, crate, outcome, false);
                        if (pendingId > 0L) {
                            long finalId = pendingId;
                            DatabaseManager.runAsyncDbTask(() -> EssentialsDatabase.deleteCratePendingClaimByIdSync(finalId));
                        }
                    }
                    summaryCounts.merge(outcome.reward().id(), 1, Integer::sum);
                    summaryRewards.putIfAbsent(outcome.reward().id(), outcome.reward());
                }
                if (amount > 1 && !testSpin) {
                    CommandHelper.sendSuccess(player.createCommandSourceStack(),
                            "&aOpened &e" + amount + "x " + crate.displayName() + "&a! Summary:");
                    for (Map.Entry<String, Integer> entry : summaryCounts.entrySet()) {
                        CrateReward r = summaryRewards.get(entry.getKey());
                        String label = r != null ? r.displayName() : entry.getKey();
                        CommandHelper.sendSuccess(player.createCommandSourceStack(),
                                "&7 - &e" + entry.getValue() + "x &f" + label);
                    }
                }
                return true;
            }

            CrateRollEngine.RollOutcome outcome = CrateRollEngine.roll(crate.rewards(), pity, crate.pityThreshold(), wins, RNG);
            long pendingId = -1L;
            if (!testSpin) {
                if (DatabaseManager.isAvailable()) {
                    pendingId = EssentialsDatabase.insertCratePendingClaimSync(
                            uuid, crate.id(), outcome.reward().id(), outcome.usedFallback(), now);
                }
                recordOpenOutcome(uuid, player.getGameProfile().getName(), crate, outcome, now);
            }

            CrateAnimationType effectiveAnim = resolveEffectiveAnimation(
                    crate.animationType(), countActiveWorldAnimations(), settings.maxConcurrentWorldAnimations());
            CrateAnimationState animState = new CrateAnimationState(effectiveAnim, outcome.reward(), crate.rewards(), RNG);
            String worldId = player.serverLevel().dimension().location().toString();
            BlockPos pos = anchorPos != null ? anchorPos : player.blockPosition();
            ActiveSpinSession session = new ActiveSpinSession(
                    uuid, player.getGameProfile().getName(), crate, animState, outcome, pendingId, testSpin, pos, worldId
            );
            ACTIVE_SESSIONS.put(uuid, session);
            keepLockForAnimation = true;
            CrateAnimationRunner.start(player, session);
            return true;
        } finally {
            if (!keepLockForAnimation) {
                OPEN_LOCKS.remove(uuid);
            }
        }
    }

    public static int countAvailableKeys(ServerPlayer player, CrateDefinition crate) {
        if (player == null || crate == null) {
            return 0;
        }
        CrateKeyMode mode = crate.keyMode();
        int phys = mode.allowsPhysical() ? countPhysicalKeys(player, crate.id()) : 0;
        int virt = mode.allowsVirtual() ? getVirtualKeys(player.getUUID(), crate.id()) : 0;
        return phys + virt;
    }

    private static boolean hasEnoughKeys(ServerPlayer player, CrateDefinition crate, int amount) {
        if (countAvailableKeys(player, crate) >= amount) {
            return true;
        }
        String hint = switch (crate.keyMode()) {
            case PHYSICAL -> "physical";
            case VIRTUAL -> "virtual";
            case BOTH -> "physical or virtual";
        };
        CommandHelper.sendError(player.createCommandSourceStack(),
                "&cYou need &e" + amount + " &c" + hint + " key(s) for " + crate.displayName() + "&c.");
        return false;
    }

    private static boolean deductKeysAtomic(ServerPlayer player, CrateDefinition crate, int amount) {
        CrateKeyMode mode = crate.keyMode();
        UUID uuid = player.getUUID();
        int physAvailable = mode.allowsPhysical() ? countPhysicalKeys(player, crate.id()) : 0;
        int virtAvailable = mode.allowsVirtual() ? getVirtualKeys(uuid, crate.id()) : 0;

        if (physAvailable + virtAvailable < amount) {
            String hint = switch (mode) {
                case PHYSICAL -> "physical";
                case VIRTUAL -> "virtual";
                case BOTH -> "physical or virtual";
            };
            CommandHelper.sendError(player.createCommandSourceStack(),
                    "&cYou need &e" + amount + " &c" + hint + " key(s) for " + crate.displayName() + "&c.");
            return false;
        }

        int usePhys = Math.min(amount, physAvailable);
        int useVirt = amount - usePhys;

        if (useVirt > 0) {
            if (DatabaseManager.isAvailable()) {
                boolean ok = EssentialsDatabase.consumeVirtualKeyAtomicSync(uuid, crate.id(), useVirt);
                if (!ok) {
                    CommandHelper.sendError(player.createCommandSourceStack(), "&cVirtual key check failed; please try again.");
                    return false;
                }
            }
            KEY_CACHE.compute(uuid, (k, existing) -> {
                ConcurrentHashMap<String, EssentialsDatabase.CrateKeyRow> map = existing != null ? existing : new ConcurrentHashMap<>();
                EssentialsDatabase.CrateKeyRow cur = map.get(crate.id());
                int curAmt = cur != null ? cur.amount() : 0;
                int opened = cur != null ? cur.totalOpened() : 0;
                int pity = cur != null ? cur.pityCounter() : 0;
                map.put(crate.id(), new EssentialsDatabase.CrateKeyRow(uuid, crate.id(), Math.max(0, curAmt - useVirt), opened, pity));
                return map;
            });
        }

        if (usePhys > 0) {
            if (crate.serialKeys() && !verifyAndSpendPhysicalSerials(player, crate, usePhys)) {
                return false;
            }
            int taken = consumePhysicalKeys(player, crate.id(), usePhys);
            if (taken < usePhys) {
                LOGGER.warn("[RareCandyEssentials] Physical key consumption mismatch for {} on {} ({}/{})",
                        player.getGameProfile().getName(), crate.id(), taken, usePhys);
            }
        }
        return true;
    }

    private static boolean verifyAndSpendPhysicalSerials(ServerPlayer player, CrateDefinition crate, int needed) {
        if (!DatabaseManager.isAvailable()) {
            return true;
        }
        List<ItemStack> candidates = new ArrayList<>();
        ItemStack main = player.getMainHandItem();
        if (getPhysicalKeyCrateId(main).filter(crate.id()::equals).isPresent()) {
            candidates.add(main);
        }
        ItemStack off = player.getOffhandItem();
        if (getPhysicalKeyCrateId(off).filter(crate.id()::equals).isPresent()) {
            candidates.add(off);
        }
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack s = player.getInventory().getItem(i);
            if (s != main && s != off && getPhysicalKeyCrateId(s).filter(crate.id()::equals).isPresent()) {
                candidates.add(s);
            }
        }
        int verified = 0;
        long now = System.currentTimeMillis();
        for (ItemStack stack : candidates) {
            if (verified >= needed) {
                break;
            }
            Optional<String> serialOpt = getKeySerial(stack);
            if (serialOpt.isEmpty()) {
                alertKeyDupe(player, crate.id(), "missing-serial");
                return false;
            }
            String serial = serialOpt.get();
            if (!EssentialsDatabase.trySpendKeySerialSync(serial, crate.id(), player.getUUID(), player.getGameProfile().getName(), now)) {
                stack.setCount(0);
                alertKeyDupe(player, crate.id(), serial);
                return false;
            }
            verified++;
        }
        return verified >= needed;
    }

    public static void alertKeyDupe(ServerPlayer player, String crateId, String serial) {
        String name = player != null ? player.getGameProfile().getName() : "unknown";
        String msg = "[SECURITY] Duped or invalid crate key detected: player=" + name
                + ", crate=" + crateId + ", serial=" + serial;
        LOGGER.warn("[RareCandyEssentials] {}", msg);
        if (player != null) {
            CommandHelper.sendError(player.createCommandSourceStack(),
                    "&cInvalid or already-used crate key detected! This incident has been logged.");
            MinecraftServer server = player.getServer();
            if (server != null) {
                for (ServerPlayer staff : server.getPlayerList().getPlayers()) {
                    if (EssentialsPermissions.hasBypass(staff, EssentialsPermissions.CRATE_ADMIN)) {
                        CommandHelper.sendError(staff.createCommandSourceStack(), "&c" + msg);
                    }
                }
            }
        }
        DiscordBridgeService.relaySecurityAlert("Crate Key Dupe Alert", msg);
    }

    private static void recordOpenOutcome(
            UUID uuid,
            String playerName,
            CrateDefinition crate,
            CrateRollEngine.RollOutcome outcome,
            long nowMs
    ) {
        String normCrate = crate.id();
        String normReward = outcome.reward().id();
        KEY_CACHE.compute(uuid, (k, existing) -> {
            ConcurrentHashMap<String, EssentialsDatabase.CrateKeyRow> map = existing != null ? existing : new ConcurrentHashMap<>();
            EssentialsDatabase.CrateKeyRow cur = map.get(normCrate);
            int amt = cur != null ? cur.amount() : 0;
            int opened = (cur != null ? cur.totalOpened() : 0) + 1;
            int pity = outcome.resetPity() ? 0 : (cur != null ? cur.pityCounter() : 0) + 1;
            map.put(normCrate, new EssentialsDatabase.CrateKeyRow(uuid, normCrate, amt, opened, pity));
            return map;
        });
        WIN_COUNTS_CACHE.merge(winKey(uuid, normCrate, normReward), 1, Integer::sum);
        CRATE_GLOBAL_OPENS.computeIfAbsent(normCrate, k -> new AtomicInteger(0)).incrementAndGet();

        if (DatabaseManager.isAvailable()) {
            DatabaseManager.runAsyncDbTask(() -> {
                EssentialsDatabase.recordCrateOpenStatsSync(uuid, normCrate, outcome.resetPity(), 1);
                EssentialsDatabase.incrementCrateWinCountSync(uuid, normCrate, normReward);
                if (SETTINGS.get().logOpeningsToDb()) {
                    EssentialsDatabase.insertCrateHistorySync(
                            uuid, playerName, normCrate, normReward, outcome.reward().rarity().name(), nowMs);
                }
            });
        }
    }

    public static void completeAndDeliverSession(UUID uuid) {
        if (uuid == null) {
            return;
        }
        ActiveSpinSession session = ACTIVE_SESSIONS.remove(uuid);
        if (session == null) {
            OPEN_LOCKS.remove(uuid);
            return;
        }
        if (!session.completed().compareAndSet(false, true)) {
            OPEN_LOCKS.remove(uuid);
            return;
        }
        session.discardQuickEntities();
        OPEN_LOCKS.remove(uuid);

        if (session.testSpin()) {
            MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
            if (server != null) {
                ServerPlayer online = server.getPlayerList().getPlayer(uuid);
                if (online != null && !online.hasDisconnected()) {
                    CommandHelper.sendSuccess(online.createCommandSourceStack(),
                            "&e[Test Spin] Finished " + session.crate().displayName()
                                    + " &7-> &f" + session.outcome().reward().displayName() + " &8(no reward given)");
                }
            }
            return;
        }

        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        ServerPlayer online = server != null ? server.getPlayerList().getPlayer(uuid) : null;
        if (online != null && !online.hasDisconnected()) {
            deliverRewardToOnlinePlayer(online, session.crate(), session.outcome(), false);
            long pendingId = session.pendingClaimId();
            if (pendingId > 0L && DatabaseManager.isAvailable()) {
                DatabaseManager.runAsyncDbTask(() -> EssentialsDatabase.deleteCratePendingClaimByIdSync(pendingId));
            }
        } else {
            LOGGER.info("[RareCandyEssentials] Player {} disconnected mid-spin; reward '{}' preserved in pending claims.",
                    session.playerName(), session.outcome().reward().id());
        }
    }

    public static void deliverRewardToOnlinePlayer(
            ServerPlayer player,
            CrateDefinition crate,
            CrateRollEngine.RollOutcome outcome,
            boolean silentClaimNote
    ) {
        CrateReward reward = outcome.reward();
        MinecraftServer server = player.getServer();
        String playerName = player.getGameProfile().getName();
        String uuidStr = player.getUUID().toString();

        boolean globalLimitHit = false;
        if (reward.globalMaxWins() > 0 && DatabaseManager.isAvailable()) {
            boolean allowed = EssentialsDatabase.tryConsumeCrateGlobalLimitSync(
                    crate.id(), reward.id(), reward.globalMaxWins(), reward.globalResetHours(), System.currentTimeMillis());
            if (!allowed) {
                globalLimitHit = true;
            }
        }

        if ((outcome.usedFallback() || globalLimitHit) && !reward.fallbackCommands().isEmpty()) {
            if (server != null) {
                for (String rawCmd : reward.fallbackCommands()) {
                    String cmd = CrateRollEngine.formatCommand(rawCmd, playerName, uuidStr, crate.id(), reward);
                    if (!cmd.isEmpty()) {
                        server.getCommands().performPrefixedCommand(
                                server.createCommandSourceStack().withSuppressedOutput(), cmd);
                    }
                }
            }
        } else if (globalLimitHit) {
            CommandHelper.sendError(player.createCommandSourceStack(),
                    "&eGlobal win limit reached for " + reward.displayName() + "&e.");
        } else {
            List<ItemStack> items = KitItemSerializer.resolveAllItems(reward.itemsRaw(), reward.itemSpecs(), player.registryAccess());
            if (items.isEmpty() && reward.giveDisplayItem()) {
                items = List.of(KitItemSerializer.resolveIconStack(
                        reward.icon(),
                        reward.iconSnbt(),
                        reward.iconComponents(),
                        reward.iconCustomModelData(),
                        reward.iconGlint(),
                        player.registryAccess(),
                        Items.CHEST
                ));
            }
            int droppedCount = 0;
            for (ItemStack stack : items) {
                ItemStack copy = stack.copy();
                if (!player.getInventory().add(copy) && !copy.isEmpty()) {
                    ItemEntity drop = player.drop(copy, false);
                    if (drop != null) {
                        drop.setNoPickUpDelay();
                    }
                    droppedCount++;
                }
            }
            if (droppedCount > 0) {
                CommandHelper.sendSuccess(player.createCommandSourceStack(),
                        "&eInventory full: dropped &f" + droppedCount + " &estack(s) at your feet.");
            }
            if (server != null) {
                for (String rawCmd : reward.commands()) {
                    String cmd = CrateRollEngine.formatCommand(rawCmd, playerName, uuidStr, crate.id(), reward);
                    if (!cmd.isEmpty()) {
                        server.getCommands().performPrefixedCommand(
                                server.createCommandSourceStack().withSuppressedOutput(), cmd);
                    }
                }
            }
            deliverGrantKeys(player, reward.grantKeys());
        }
        checkAndAwardMilestones(player, crate);

        if (!silentClaimNote) {
            String pityTag = outcome.pityTriggered() ? " &d[PITY!]" : "";
            CommandHelper.sendSuccess(player.createCommandSourceStack(),
                    "&aWon " + reward.displayName() + " &7(" + reward.rarity().colorCode() + reward.rarity().name()
                            + "&7) from " + crate.displayName() + pityTag);
        }

        playSound(player, crate.winSound(), 0.9f, 1.0f);
        if (crate.fireworkOnRareWin() && reward.rarity().isRareOrAbove()) {
            spawnCelebrationFirework(player.serverLevel(), player.getX(), player.getY() + 1.0, player.getZ(), reward.rarity().rgb());
        }
        if (reward.broadcast()) {
            MessageUtil.broadcast("&6[Crates] &e" + playerName + " &7opened " + crate.displayName()
                    + " &7and won " + reward.displayName() + "&7!");
        }
        CrateConfigStore.CratesSettings settings = SETTINGS.get();
        if (settings.logOpeningsToConsole()) {
            LOGGER.info("[RareCandyEssentials] [Crates] {} won {} ({}) from {} (pity={}, fallback={})",
                    playerName, reward.id(), reward.rarity().name(), crate.id(), outcome.pityTriggered(), outcome.usedFallback());
        }
        if (!settings.discordRareWinChannelId().isBlank() && (reward.broadcast() || reward.rarity().isEpicOrAbove())) {
            DiscordBridgeService.relayCrateRareWin(
                    settings.discordRareWinChannelId(),
                    playerName,
                    crate.displayName(),
                    reward.displayName(),
                    reward.rarity().name(),
                    reward.rarity().rgb()
            );
        }
    }

    private static void deliverGrantKeys(ServerPlayer player, List<String> grantKeys) {
        if (grantKeys == null || grantKeys.isEmpty()) {
            return;
        }
        for (String spec : grantKeys) {
            if (spec == null || spec.isBlank()) {
                continue;
            }
            String[] parts = spec.trim().split(":");
            if (parts.length < 2) {
                continue;
            }
            String targetCrateId = CrateDefinition.normalizeId(parts[0]);
            CrateDefinition targetCrate = CRATES.get(targetCrateId);
            if (targetCrate == null) {
                continue;
            }
            int amt;
            try {
                amt = Math.max(1, Integer.parseInt(parts[1].trim()));
            } catch (NumberFormatException ex) {
                LOGGER.warn("[RareCandyEssentials] Invalid grant_keys amount in '{}'.", spec);
                continue;
            }
            boolean physical = parts.length >= 3 && "physical".equalsIgnoreCase(parts[2].trim());
            if (physical) {
                givePhysicalKeys(player, targetCrate, amt);
            } else {
                modifyVirtualKeys(player.getUUID(), targetCrate.id(), amt, false);
            }
            CommandHelper.sendSuccess(player.createCommandSourceStack(),
                    "&aBonus key(s): &e" + amt + "x &f" + targetCrate.displayName()
                            + (physical ? " &7(physical)" : " &7(virtual)"));
        }
    }

    private static void checkAndAwardMilestones(ServerPlayer player, CrateDefinition crate) {
        if (crate.milestones().isEmpty()) {
            return;
        }
        ConcurrentHashMap<String, EssentialsDatabase.CrateKeyRow> map = KEY_CACHE.get(player.getUUID());
        EssentialsDatabase.CrateKeyRow row = map != null ? map.get(crate.id()) : null;
        int totalOpened = row != null ? row.totalOpened() : 0;
        if (totalOpened <= 0) {
            return;
        }
        MinecraftServer server = player.getServer();
        String playerName = player.getGameProfile().getName();
        String uuidStr = player.getUUID().toString();
        long now = System.currentTimeMillis();
        for (com.rarecandy.essentials.crates.CrateMilestone ms : crate.milestones()) {
            if (!ms.matchesOpenCount(totalOpened)) {
                continue;
            }
            if (!ms.repeatable() && DatabaseManager.isAvailable()) {
                if (!EssentialsDatabase.tryClaimCrateMilestoneSync(player.getUUID(), crate.id(), ms.opensRequired(), now)) {
                    continue;
                }
            }
            CommandHelper.sendSuccess(player.createCommandSourceStack(),
                    "&d&l[Milestone] &eReached &f" + totalOpened + " &eopens on " + crate.displayName() + "&e: " + ms.displayName());
            if (server != null) {
                for (String rawCmd : ms.commands()) {
                    String cmd = rawCmd.trim();
                    if (cmd.startsWith("/")) {
                        cmd = cmd.substring(1).trim();
                    }
                    cmd = cmd.replace("{player}", playerName)
                            .replace("{uuid}", uuidStr)
                            .replace("{crate}", crate.id())
                            .replace("{opens}", String.valueOf(totalOpened));
                    if (!cmd.isEmpty()) {
                        server.getCommands().performPrefixedCommand(
                                server.createCommandSourceStack().withSuppressedOutput(), cmd);
                    }
                }
            }
        }
    }

    public static void playSound(ServerPlayer player, String rawSoundId, float volume, float pitch) {
        if (player == null || rawSoundId == null || rawSoundId.isBlank()) {
            return;
        }
        try {
            ResourceLocation id = ResourceLocation.tryParse(rawSoundId.trim());
            if (id != null) {
                SoundEvent sound = BuiltInRegistries.SOUND_EVENT.getOptional(id).orElse(null);
                if (sound != null) {
                    player.playNotifySound(sound, SoundSource.PLAYERS, volume, pitch);
                }
            }
        } catch (Exception ex) {
            LOGGER.debug("[RareCandyEssentials] Invalid crate sound '{}': {}", rawSoundId, ex.getMessage());
        }
    }

    public static void spawnParticleAt(ServerLevel level, String rawParticleId, double x, double y, double z, int count, double spread) {
        if (level == null || rawParticleId == null || rawParticleId.isBlank()) {
            return;
        }
        try {
            ResourceLocation id = ResourceLocation.tryParse(rawParticleId.trim());
            ParticleOptions options = ParticleTypes.HAPPY_VILLAGER;
            if (id != null) {
                var opt = BuiltInRegistries.PARTICLE_TYPE.getOptional(id);
                if (opt.isPresent() && opt.get() instanceof SimpleParticleType simple) {
                    options = simple;
                }
            }
            level.sendParticles(options, x, y, z, count, spread, spread * 0.6, spread, 0.02);
        } catch (Exception ex) {
            LOGGER.debug("[RareCandyEssentials] Invalid crate particle '{}': {}", rawParticleId, ex.getMessage());
        }
    }

    public static void spawnCelebrationFirework(ServerLevel level, double x, double y, double z, int colorRgb) {
        try {
            ItemStack fw = new ItemStack(Items.FIREWORK_ROCKET);
            FireworkExplosion explosion = new FireworkExplosion(
                    FireworkExplosion.Shape.STAR,
                    it.unimi.dsi.fastutil.ints.IntList.of(colorRgb & 0xFFFFFF, 0xFFFFFF),
                    it.unimi.dsi.fastutil.ints.IntList.of(0xFFFFFF),
                    true,
                    true
            );
            fw.set(DataComponents.FIREWORKS, new Fireworks(1, List.of(explosion)));
            FireworkRocketEntity rocket = new FireworkRocketEntity(level, x, y, z, fw);
            level.addFreshEntity(rocket);
        } catch (Exception ex) {
            LOGGER.debug("[RareCandyEssentials] Failed spawning crate firework: {}", ex.getMessage());
        }
    }

    public static String locKey(String world, int x, int y, int z) {
        return world + ":" + x + ":" + y + ":" + z;
    }

    public static Optional<EssentialsDatabase.CrateLocationRow> getCrateLocation(String world, BlockPos pos) {
        if (world == null || pos == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(LOCATIONS.get(locKey(world, pos.getX(), pos.getY(), pos.getZ())));
    }

    public static void setCrateBlock(ServerLevel level, BlockPos pos, CrateDefinition crate) {
        if (level == null || pos == null || crate == null) {
            return;
        }
        String worldId = level.dimension().location().toString();
        EssentialsDatabase.CrateLocationRow row = new EssentialsDatabase.CrateLocationRow(
                worldId, pos.getX(), pos.getY(), pos.getZ(), crate.id());
        LOCATIONS.put(locKey(worldId, pos.getX(), pos.getY(), pos.getZ()), row);
        if (DatabaseManager.isAvailable()) {
            DatabaseManager.runAsyncDbTask(() -> EssentialsDatabase.saveCrateLocationSync(row));
        }
        removeHologram(level, pos);
        if (SETTINGS.get().enableHolograms() && crate.hologramEnabled()) {
            spawnHologram(level, pos, crate);
        }
    }

    public static boolean removeCrateBlock(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null) {
            return false;
        }
        String worldId = level.dimension().location().toString();
        EssentialsDatabase.CrateLocationRow removed = LOCATIONS.remove(locKey(worldId, pos.getX(), pos.getY(), pos.getZ()));
        removeHologram(level, pos);
        if (DatabaseManager.isAvailable()) {
            DatabaseManager.runAsyncDbTask(() ->
                    EssentialsDatabase.deleteCrateLocationSync(worldId, pos.getX(), pos.getY(), pos.getZ()));
        }
        return removed != null;
    }

    public static void spawnHologram(ServerLevel level, BlockPos pos, CrateDefinition crate) {
        try {
            Display.TextDisplay holo = new Display.TextDisplay(EntityType.TEXT_DISPLAY, level);
            String joined = buildHologramText(crate);
            Component textComp = ColorUtils.format(joined);
            String textJson = Component.Serializer.toJson(textComp, level.registryAccess());
            String specificTag = HOLO_ROOT_TAG + ":" + locKey(level.dimension().location().toString(), pos.getX(), pos.getY(), pos.getZ());
            CompoundTag tag = new CompoundTag();
            tag.putString("text", textJson);
            tag.putString("billboard", "center");
            tag.putString("alignment", "center");
            tag.putBoolean("shadow", true);
            tag.putBoolean("see_through", false);
            tag.putInt("background", 0x55000000);
            tag.putInt("line_width", 220);
            ListTag tags = new ListTag();
            tags.add(StringTag.valueOf(HOLO_ROOT_TAG));
            tags.add(StringTag.valueOf(specificTag));
            tag.put("Tags", tags);
            holo.load(tag);
            holo.setPos(pos.getX() + 0.5, pos.getY() + SETTINGS.get().hologramYOffset(), pos.getZ() + 0.5);
            level.addFreshEntity(holo);
        } catch (Exception ex) {
            LOGGER.warn("[RareCandyEssentials] Could not spawn crate hologram at {}: {}", pos, ex.getMessage());
        }
    }

    public static String buildHologramText(CrateDefinition crate) {
        List<String> lines = new ArrayList<>();
        String globalOpens = String.valueOf(getCrateGlobalOpens(crate.id()));
        for (String line : crate.hologramLines()) {
            lines.add(line
                    .replace("{crate_name}", crate.displayName())
                    .replace("{keys_owned}", "See /crate keys")
                    .replace("{total_opens}", globalOpens));
        }
        return String.join("\n", lines);
    }

    public static void removeHologram(ServerLevel level, BlockPos pos) {
        try {
            String specificTag = HOLO_ROOT_TAG + ":" + locKey(level.dimension().location().toString(), pos.getX(), pos.getY(), pos.getZ());
            List<Entity> matches = new ArrayList<>();
            level.getEntities(EntityType.TEXT_DISPLAY, e -> e.getTags().contains(specificTag), matches);
            for (Entity entity : matches) {
                entity.discard();
            }
        } catch (Exception ex) {
            LOGGER.debug("[RareCandyEssentials] Failed removing crate hologram at {}: {}", pos, ex.getMessage());
        }
    }

    public static void refreshAllHologramsForCrate(String crateId) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return;
        }
        CrateDefinition crate = CRATES.get(CrateDefinition.normalizeId(crateId));
        for (EssentialsDatabase.CrateLocationRow row : LOCATIONS.values()) {
            if (!row.crateId().equalsIgnoreCase(crateId)) {
                continue;
            }
            for (ServerLevel level : server.getAllLevels()) {
                if (level.dimension().location().toString().equals(row.world())) {
                    BlockPos pos = new BlockPos(row.x(), row.y(), row.z());
                    removeHologram(level, pos);
                    if (crate != null && SETTINGS.get().enableHolograms() && crate.hologramEnabled()) {
                        spawnHologram(level, pos, crate);
                    }
                }
            }
        }
    }

    public static void tickIdleParticles(MinecraftServer server) {
        if (server == null || LOCATIONS.isEmpty()) {
            return;
        }
        for (EssentialsDatabase.CrateLocationRow row : LOCATIONS.values()) {
            CrateDefinition crate = CRATES.get(CrateDefinition.normalizeId(row.crateId()));
            if (crate == null || !crate.enabled()) {
                continue;
            }
            for (ServerLevel level : server.getAllLevels()) {
                if (!level.dimension().location().toString().equals(row.world())) {
                    continue;
                }
                double cx = row.x() + 0.5;
                double cy = row.y() + 1.05;
                double cz = row.z() + 0.5;
                int radius = SETTINGS.get().particleAndHologramRadius();
                boolean nearby = false;
                for (ServerPlayer p : level.players()) {
                    if (isWithinEffectRadius(p.getX(), p.getY(), p.getZ(), cx, cy, cz, radius)) {
                        nearby = true;
                        break;
                    }
                }
                if (nearby) {
                    spawnParticleAt(level, crate.particleType(), cx, cy, cz, 4, 0.4);
                }
            }
        }
    }

    public static Map<UUID, ActiveSpinSession> getActiveSessions() {
        return ACTIVE_SESSIONS;
    }

    public static String getQuickEntityTag() {
        return QUICK_ENTITY_TAG;
    }

    public static void putEditorPrompt(UUID uuid, String crateId, String rewardId, String field) {
        if (uuid != null) {
            PENDING_PROMPTS.put(uuid, new EditorPrompt(crateId, rewardId, field));
        }
    }

    public static Optional<EditorPrompt> consumeEditorPrompt(UUID uuid) {
        if (uuid == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(PENDING_PROMPTS.remove(uuid));
    }

    public static void cleanupOnShutdown() {
        for (UUID uuid : new ArrayList<>(ACTIVE_SESSIONS.keySet())) {
            ActiveSpinSession session = ACTIVE_SESSIONS.remove(uuid);
            if (session != null) {
                session.discardQuickEntities();
            }
        }
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null) {
            for (ServerLevel level : server.getAllLevels()) {
                try {
                    List<Entity> quickItems = new ArrayList<>();
                    level.getEntities(EntityType.ITEM_DISPLAY, e -> e.getTags().contains(QUICK_ENTITY_TAG), quickItems);
                    for (Entity e : quickItems) {
                        e.discard();
                    }
                    List<Entity> quickTexts = new ArrayList<>();
                    level.getEntities(EntityType.TEXT_DISPLAY, e -> e.getTags().contains(QUICK_ENTITY_TAG), quickTexts);
                    for (Entity e : quickTexts) {
                        e.discard();
                    }
                } catch (Exception ex) {
                    LOGGER.debug("[RareCandyEssentials] Failed cleaning leftover quick crate displays: {}", ex.getMessage());
                }
            }
        }
    }

    public static void unloadPlayer(UUID uuid) {
        if (uuid == null) {
            return;
        }
        completeAndDeliverSession(uuid);
        KEY_CACHE.remove(uuid);
        OPEN_LOCKS.remove(uuid);
        PENDING_PROMPTS.remove(uuid);
        String prefix = uuid + ":";
        WIN_COUNTS_CACHE.keySet().removeIf(k -> k.startsWith(prefix));
        COOLDOWNS.keySet().removeIf(k -> k.startsWith(prefix));
    }

    public static void clearAll() {
        ACTIVE_SESSIONS.values().forEach(ActiveSpinSession::discardQuickEntities);
        ACTIVE_SESSIONS.clear();
        CRATES.clear();
        LOCATIONS.clear();
        KEY_CACHE.clear();
        WIN_COUNTS_CACHE.clear();
        CRATE_GLOBAL_OPENS.clear();
        OPEN_LOCKS.clear();
        COOLDOWNS.clear();
        PENDING_PROMPTS.clear();
    }

    private static String winKey(UUID uuid, String crateId, String rewardId) {
        return uuid + ":" + CrateDefinition.normalizeId(crateId) + ":" + CrateReward.normalizeId(rewardId);
    }
}
