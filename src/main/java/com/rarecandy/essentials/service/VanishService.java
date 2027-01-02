package com.rarecandy.essentials.service;

import com.rarecandy.essentials.config.EssentialsConfig;
import com.rarecandy.essentials.config.LocaleConfig;
import com.rarecandy.essentials.config.VanishConfig;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.storage.EssentialsDatabase;
import com.rarecandy.rarecandyapi.text.MessageUtil;
import com.rarecandy.rarecandyapi.util.ColorUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.DropperBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.Team;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class VanishService {

    private static final String VANISH_TEAM_NAME = "rce_vanish";
    private static final ResourceLocation VANISH_FLY_MODIFIER_ID = ResourceLocation.fromNamespaceAndPath("rarecandyessentials", "vanish_flight");
    private static final int NIGHT_VISION_DURATION_TICKS = -1;
    private static final Set<UUID> VANISHED = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> VANISH_TEAM_SENT = ConcurrentHashMap.newKeySet();
    private static final Set<UUID> INTERACT_ALLOWED = ConcurrentHashMap.newKeySet();
    private static final Map<UUID, SavedFlightState> SAVED_FLIGHT = new ConcurrentHashMap<>();
    private static final Set<UUID> APPLIED_NIGHT_VISION = ConcurrentHashMap.newKeySet();

    public record SavedFlightState(boolean hadModifier, boolean flying) {
    }

    private VanishService() {
    }

    public static int reloadFromDatabase() {
        Set<UUID> loaded = EssentialsDatabase.loadAllVanishedUuidsSync();
        VANISHED.clear();
        VANISHED.addAll(loaded);
        return VANISHED.size();
    }

    public static boolean shouldShowTransparentGhost(boolean viewerHasSeePerm, UUID viewerId, UUID targetId, boolean targetVanished) {
        return targetVanished && canSee(viewerHasSeePerm, viewerId, targetId, true);
    }

    public static boolean shouldBlockWorldAction(UUID playerId) {
        return isVanished(playerId) && !canInteract(playerId);
    }

    public static boolean canInteract(UUID playerId) {
        return playerId != null && INTERACT_ALLOWED.contains(playerId);
    }

    public static boolean toggleInteract(UUID playerId) {
        if (playerId == null) {
            return false;
        }
        if (INTERACT_ALLOWED.contains(playerId)) {
            INTERACT_ALLOWED.remove(playerId);
            return false;
        }
        INTERACT_ALLOWED.add(playerId);
        return true;
    }

    public static void setInteract(UUID playerId, boolean allowed) {
        if (playerId == null) {
            return;
        }
        if (allowed) {
            INTERACT_ALLOWED.add(playerId);
        } else {
            INTERACT_ALLOWED.remove(playerId);
        }
    }

    public static boolean isVanished(UUID uuid) {
        return uuid != null && VANISHED.contains(uuid);
    }

    public static boolean canSee(boolean viewerHasSeePerm, UUID viewerId, UUID targetId, boolean targetVanished) {
        if (!targetVanished) {
            return true;
        }
        if (viewerId != null && viewerId.equals(targetId)) {
            return true;
        }
        return viewerHasSeePerm;
    }

    public static boolean canSeeWithLevels(
            boolean viewerHasSeePerm,
            int viewerLevel,
            int targetLevel,
            boolean layeredLevels,
            UUID viewerId,
            UUID targetId,
            boolean targetVanished
    ) {
        if (!targetVanished) {
            return true;
        }
        if (viewerId != null && viewerId.equals(targetId)) {
            return true;
        }
        if (!viewerHasSeePerm) {
            return false;
        }
        return !layeredLevels || viewerLevel >= targetLevel;
    }

    public static int getVanishLevel(ServerPlayer player) {
        if (player == null) {
            return 0;
        }
        return EssentialsPermissions.getHighestNumericSuffix(player, EssentialsPermissions.VANISH_LEVEL_PREFIX, 1, 100);
    }

    public static boolean canViewerSee(ServerPlayer viewer, ServerPlayer target) {
        if (target == null) {
            return false;
        }
        boolean targetVanished = isVanished(target.getUUID());
        if (!targetVanished) {
            return true;
        }
        if (viewer == null) {
            return true;
        }
        boolean hasSee = EssentialsPermissions.hasBypass(viewer, EssentialsPermissions.VANISH_SEE);
        if (!VanishConfig.get().layeredVanishLevels()) {
            return canSee(hasSee, viewer.getUUID(), target.getUUID(), true);
        }
        int viewerLevel = getVanishLevel(viewer);
        int targetLevel = getVanishLevel(target);
        return canSeeWithLevels(hasSee, viewerLevel, targetLevel, true, viewer.getUUID(), target.getUUID(), true);
    }

    public static void setVanished(ServerPlayer target, boolean vanished, boolean persist) {
        setVanished(target, vanished, persist, true);
    }

    public static void setVanished(ServerPlayer target, boolean vanished, boolean persist, boolean announceEffects) {
        if (target == null) {
            return;
        }
        UUID uuid = target.getUUID();
        boolean wasVanished = VANISHED.contains(uuid);
        VanishConfig.Snapshot vc = VanishConfig.get();

        if (vanished) {
            VANISHED.add(uuid);
            target.setInvisible(true);
            applyVanishBuffs(target, vc);
            syncVanishTeamForTarget(target, true);
            hideFromAllNonSeers(target);
            if (announceEffects && !wasVanished) {
                broadcastVanishToggle(target, true, vc);
            }
        } else {
            VANISHED.remove(uuid);
            INTERACT_ALLOWED.remove(uuid);
            target.setInvisible(false);
            restoreVanishBuffs(target);
            syncVanishTeamForTarget(target, false);
            showToAll(target);
            if (announceEffects && wasVanished) {
                broadcastVanishToggle(target, false, vc);
            }
        }
        if (persist && (!vanished || EssentialsConfig.get().vanishPersistAcrossRelog())) {
            EssentialsDatabase.saveVanishStateAsync(uuid, vanished, System.currentTimeMillis());
        }
    }

    private static void applyVanishBuffs(ServerPlayer target, VanishConfig.Snapshot vc) {
        UUID uuid = target.getUUID();
        if (vc.autoFlyOnVanish()) {
            AttributeInstance flightAttr = target.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
            if (flightAttr != null) {
                boolean hadModifier = flightAttr.hasModifier(VANISH_FLY_MODIFIER_ID);
                SAVED_FLIGHT.computeIfAbsent(uuid, ignored ->
                        new SavedFlightState(hadModifier, target.getAbilities().flying));
                if (!hadModifier) {
                    flightAttr.addOrUpdateTransientModifier(new AttributeModifier(
                            VANISH_FLY_MODIFIER_ID,
                            1.0,
                            AttributeModifier.Operation.ADD_VALUE
                    ));
                }
                target.onUpdateAbilities();
            }
        }
        if (vc.autoNightVision() && !target.hasEffect(MobEffects.NIGHT_VISION)) {
            target.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, NIGHT_VISION_DURATION_TICKS, 0, false, false, false));
            APPLIED_NIGHT_VISION.add(uuid);
        }
    }

    private static void restoreVanishBuffs(ServerPlayer target) {
        UUID uuid = target.getUUID();
        SavedFlightState saved = SAVED_FLIGHT.remove(uuid);
        if (saved != null) {
            AttributeInstance flightAttr = target.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
            if (flightAttr != null && !saved.hadModifier()) {
                flightAttr.removeModifier(VANISH_FLY_MODIFIER_ID);
            }
            if (!target.isCreative() && !target.isSpectator()) {
                target.getAbilities().flying = saved.flying() && target.mayFly();
            }
            target.onUpdateAbilities();
        }
        if (APPLIED_NIGHT_VISION.remove(uuid)) {
            target.removeEffect(MobEffects.NIGHT_VISION);
        }
    }

    private static void broadcastVanishToggle(ServerPlayer target, boolean vanished, VanishConfig.Snapshot vc) {
        MinecraftServer server = target.getServer();
        if (server == null) {
            return;
        }
        String name = target.getGameProfile().getName();
        String displayName = NicknameService.getFormattedDisplayName(target.getUUID(), name);
        Map<String, String> placeholders = Map.of("player", name, "displayname", displayName);

        if (vanished && vc.fakeQuitOnEnable()) {
            String fakeQuit = LocaleConfig.render(vc.fakeQuitMessage(), placeholders);
            for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
                if (!canViewerSee(viewer, target)) {
                    MessageUtil.send(viewer, fakeQuit);
                }
            }
        } else if (!vanished && vc.fakeJoinOnDisable()) {
            String fakeJoin = LocaleConfig.render(vc.fakeJoinMessage(), placeholders);
            for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
                if (!viewer.getUUID().equals(target.getUUID())) {
                    MessageUtil.send(viewer, fakeJoin);
                }
            }
        }

        if (vc.notifyStaff()) {
            String tpl = vanished ? vc.notifyStaffVanish() : vc.notifyStaffUnvanish();
            String msg = LocaleConfig.render(tpl, placeholders);
            for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
                if (viewer.getUUID().equals(target.getUUID())) {
                    continue;
                }
                if (canViewerSee(viewer, target) && EssentialsPermissions.hasBypass(viewer, EssentialsPermissions.VANISH_SEE)) {
                    MessageUtil.send(viewer, msg);
                }
            }
        }
    }

    public static String buildJoinVanishNotice(boolean persisted) {
        if (persisted) {
            return "&b[Vanish] &7You rejoined while still vanished. Use &e/vanish off &7to become visible.";
        }
        return "&b[Vanish] &7Auto-vanish enabled on join. Use &e/vanish off &7to become visible.";
    }

    public static void loadVanishOnJoin(ServerPlayer player) {
        if (player == null) {
            return;
        }
        UUID uuid = player.getUUID();
        boolean persisted = EssentialsConfig.get().vanishPersistAcrossRelog() && VANISHED.contains(uuid);
        boolean autoJoin = EssentialsPermissions.hasExplicitOptIn(player, EssentialsPermissions.VANISH_JOIN);
        if (persisted || autoJoin) {
            setVanished(player, true, false, false);
            MessageUtil.send(player, buildJoinVanishNotice(persisted));
        }
        applyAllVanishedToViewer(player);
    }

    public static void reapplyVanishState(ServerPlayer player) {
        if (player == null) {
            return;
        }
        if (isVanished(player.getUUID())) {
            player.setInvisible(true);
            applyVanishBuffs(player, VanishConfig.get());
            syncVanishTeamForTarget(player, true);
            hideFromAllNonSeers(player);
        }
        applyAllVanishedToViewer(player);
    }

    public static void refreshVanishTeams(MinecraftServer server) {
        if (server == null || VANISHED.isEmpty()) {
            return;
        }
        for (ServerPlayer vanished : server.getPlayerList().getPlayers()) {
            if (isVanished(vanished.getUUID())) {
                syncVanishTeamForTarget(vanished, true);
            }
        }
    }

    public static void applyAllVanishedToViewer(ServerPlayer viewer) {
        if (viewer == null || viewer.getServer() == null) {
            return;
        }
        if (isVanished(viewer.getUUID())) {
            sendVanishTeamMember(viewer, viewer, true);
        }
        for (ServerPlayer candidate : viewer.getServer().getPlayerList().getPlayers()) {
            if (candidate.getUUID().equals(viewer.getUUID())) {
                continue;
            }
            if (!isVanished(candidate.getUUID())) {
                continue;
            }
            if (canViewerSee(viewer, candidate)) {
                sendVanishTeamMember(viewer, candidate, true);
            } else {
                hideFromViewer(viewer, candidate);
            }
        }
    }

    private static void syncVanishTeamForTarget(ServerPlayer target, boolean add) {
        MinecraftServer server = target.getServer();
        sendVanishTeamMember(target, target, add);
        if (server == null) {
            return;
        }
        for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
            if (viewer.getUUID().equals(target.getUUID())) {
                continue;
            }
            if (!add || canViewerSee(viewer, target)) {
                sendVanishTeamMember(viewer, target, add);
            }
        }
    }

    private static void sendVanishTeamMember(ServerPlayer viewer, ServerPlayer member, boolean add) {
        if (viewer == null || member == null || viewer.connection == null) {
            return;
        }
        PlayerTeam vanishTeam = buildClientVanishTeam();
        String memberName = member.getGameProfile().getName();
        if (add) {
            boolean firstTime = VANISH_TEAM_SENT.add(viewer.getUUID());
            viewer.connection.send(ClientboundSetPlayerTeamPacket.createAddOrModifyPacket(vanishTeam, firstTime));
            viewer.connection.send(ClientboundSetPlayerTeamPacket.createPlayerPacket(
                    vanishTeam, memberName, ClientboundSetPlayerTeamPacket.Action.ADD));
            return;
        }
        if (VANISH_TEAM_SENT.contains(viewer.getUUID())) {
            viewer.connection.send(ClientboundSetPlayerTeamPacket.createPlayerPacket(
                    vanishTeam, memberName, ClientboundSetPlayerTeamPacket.Action.REMOVE));
        }
        PlayerTeam realTeam = member.getScoreboard().getPlayersTeam(memberName);
        if (realTeam != null) {
            viewer.connection.send(ClientboundSetPlayerTeamPacket.createPlayerPacket(
                    realTeam, memberName, ClientboundSetPlayerTeamPacket.Action.ADD));
        }
    }

    private static PlayerTeam buildClientVanishTeam() {
        PlayerTeam team = new PlayerTeam(new Scoreboard(), VANISH_TEAM_NAME);
        team.setSeeFriendlyInvisibles(true);
        team.setCollisionRule(Team.CollisionRule.NEVER);
        team.setNameTagVisibility(Team.Visibility.ALWAYS);
        return team;
    }

    public static void hideFromAllNonSeers(ServerPlayer vanished) {
        MinecraftServer server = vanished.getServer();
        if (server == null) {
            return;
        }
        for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
            if (viewer.getUUID().equals(vanished.getUUID())) {
                continue;
            }
            if (!canViewerSee(viewer, vanished)) {
                hideFromViewer(viewer, vanished);
            }
        }
    }

    public static void showToAll(ServerPlayer target) {
        MinecraftServer server = target.getServer();
        if (server == null) {
            return;
        }
        ClientboundPlayerInfoUpdatePacket infoPacket = ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(target));
        for (ServerPlayer viewer : server.getPlayerList().getPlayers()) {
            if (viewer.getUUID().equals(target.getUUID())) {
                continue;
            }
            viewer.connection.send(infoPacket);
        }
        target.serverLevel().getChunkSource().removeEntity(target);
        target.serverLevel().getChunkSource().addEntity(target);
    }

    public static int[] toEntityIdArray(int rootId, List<Integer> passengerIds) {
        LinkedHashSet<Integer> ids = new LinkedHashSet<>();
        ids.add(rootId);
        if (passengerIds != null) {
            ids.addAll(passengerIds);
        }
        int[] result = new int[ids.size()];
        int idx = 0;
        for (Integer id : ids) {
            result[idx++] = id;
        }
        return result;
    }

    public static void hideFromViewer(ServerPlayer viewer, ServerPlayer vanished) {
        if (viewer == null || vanished == null) {
            return;
        }
        if (EssentialsConfig.get().vanishHideFromTabList()) {
            viewer.connection.send(new ClientboundPlayerInfoRemovePacket(List.of(vanished.getUUID())));
        }
        if (VANISH_TEAM_SENT.contains(viewer.getUUID())) {
            viewer.connection.send(ClientboundSetPlayerTeamPacket.createPlayerPacket(
                    buildClientVanishTeam(),
                    vanished.getGameProfile().getName(),
                    ClientboundSetPlayerTeamPacket.Action.REMOVE
            ));
        }
        List<Integer> passengerIds = new ArrayList<>();
        for (Entity passenger : vanished.getIndirectPassengers()) {
            passengerIds.add(passenger.getId());
        }
        viewer.connection.send(new ClientboundRemoveEntitiesPacket(toEntityIdArray(vanished.getId(), passengerIds)));
    }

    public static void tickActionBar(MinecraftServer server) {
        VanishConfig.Snapshot vc = VanishConfig.get();
        if (server == null || !vc.actionBarIndicator() || VANISHED.isEmpty()) {
            return;
        }
        Component msg = ColorUtils.format(vc.actionBarText());
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (isVanished(player.getUUID())) {
                player.displayClientMessage(msg, true);
            }
        }
    }

    public static void trySilentSleep(MinecraftServer server) {
        if (server == null || !VanishConfig.get().silentSleep() || VANISHED.isEmpty()) {
            return;
        }
        for (ServerLevel level : server.getAllLevels()) {
            List<ServerPlayer> players = level.players();
            if (players.isEmpty() || level.isDay()) {
                continue;
            }
            int activeTotal = 0;
            int sleepingEnough = 0;
            boolean hasVanishedInLevel = false;
            for (ServerPlayer p : players) {
                if (isVanished(p.getUUID())) {
                    hasVanishedInLevel = true;
                    continue;
                }
                if (p.isSpectator()) {
                    continue;
                }
                activeTotal++;
                if (p.isSleepingLongEnough()) {
                    sleepingEnough++;
                }
            }
            int percentage = level.getGameRules().getInt(GameRules.RULE_PLAYERS_SLEEPING_PERCENTAGE);
            if (!shouldTriggerSilentSleepSkip(hasVanishedInLevel, activeTotal, sleepingEnough, percentage)) {
                continue;
            }
            long currentTime = level.getDayTime();
            long nextDay = currentTime + 24000L - (currentTime % 24000L);
            level.setDayTime(nextDay);
            for (ServerPlayer sleeper : players) {
                if (sleeper.isSleeping()) {
                    sleeper.stopSleepInBed(false, false);
                }
            }
            if (level.getGameRules().getBoolean(GameRules.RULE_WEATHER_CYCLE) && level.isRaining()) {
                level.resetWeatherCycle();
            }
        }
    }

    public static boolean shouldTriggerSilentSleepSkip(
            boolean hasVanishedInLevel,
            int activeNonVanishedCount,
            int sleepingLongEnoughCount,
            int requiredPercentage
    ) {
        if (!hasVanishedInLevel || activeNonVanishedCount <= 0 || sleepingLongEnoughCount <= 0) {
            return false;
        }
        int needed = Math.max(1, (int) Math.ceil(activeNonVanishedCount * (Math.max(0, requiredPercentage) / 100.0)));
        return sleepingLongEnoughCount >= needed;
    }

    public static List<String> listVanishedNames(MinecraftServer server, ServerPlayer viewer) {
        List<String> names = new ArrayList<>();
        if (server == null) {
            return names;
        }
        for (ServerPlayer online : server.getPlayerList().getPlayers()) {
            if (isVanished(online.getUUID()) && (viewer == null || canViewerSee(viewer, online))) {
                names.add(online.getGameProfile().getName());
            }
        }
        return names;
    }

    public static List<String> filterVisibleOnlineNames(MinecraftServer server, ServerPlayer viewer) {
        List<String> names = new ArrayList<>();
        if (server == null) {
            return names;
        }
        boolean hide = VanishConfig.get().hideInTabComplete();
        for (ServerPlayer online : server.getPlayerList().getPlayers()) {
            if (!hide || viewer == null || canViewerSee(viewer, online)) {
                names.add(online.getGameProfile().getName());
            }
        }
        return names;
    }

    public static void putLocal(UUID uuid, boolean vanished) {
        if (uuid == null) {
            return;
        }
        if (vanished) {
            VANISHED.add(uuid);
        } else {
            VANISHED.remove(uuid);
            INTERACT_ALLOWED.remove(uuid);
        }
    }

    public static int getVanishedCount() {
        return VANISHED.size();
    }

    public static int resolveContainerRows(int containerSize) {
        if (containerSize <= 9) {
            return 1;
        }
        if (containerSize <= 18) {
            return 2;
        }
        if (containerSize <= 27) {
            return 3;
        }
        if (containerSize <= 36) {
            return 4;
        }
        if (containerSize <= 45) {
            return 5;
        }
        return 6;
    }

    private static MenuType<ChestMenu> menuTypeForRows(int rows) {
        return switch (rows) {
            case 1 -> MenuType.GENERIC_9x1;
            case 2 -> MenuType.GENERIC_9x2;
            case 3 -> MenuType.GENERIC_9x3;
            case 4 -> MenuType.GENERIC_9x4;
            case 5 -> MenuType.GENERIC_9x5;
            default -> MenuType.GENERIC_9x6;
        };
    }

    public static boolean trySilentContainerPeek(ServerPlayer viewer, ServerLevel level, BlockPos pos) {
        if (viewer == null || level == null || pos == null) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        Container source = null;
        String title = "Container Peek (Read-Only)";
        if (state.getBlock() instanceof ChestBlock chestBlock) {
            source = ChestBlock.getContainer(chestBlock, state, level, pos, true);
            title = "Chest Peek (Read-Only)";
        } else if (state.getBlock() instanceof EnderChestBlock) {
            source = viewer.getEnderChestInventory();
            title = "Ender Chest Peek (Read-Only)";
        } else {
            BlockEntity be = level.getBlockEntity(pos);
            if (be instanceof BarrelBlockEntity barrel) {
                source = barrel;
                title = "Barrel Peek (Read-Only)";
            } else if (be instanceof ShulkerBoxBlockEntity shulker) {
                source = shulker;
                title = "Shulker Peek (Read-Only)";
            } else if (be instanceof AbstractFurnaceBlockEntity furnace) {
                source = furnace;
                title = "Furnace Peek (Read-Only)";
            } else if (be instanceof HopperBlockEntity hopper) {
                source = hopper;
                title = "Hopper Peek (Read-Only)";
            } else if (be instanceof DropperBlockEntity dropper) {
                source = dropper;
                title = "Dropper Peek (Read-Only)";
            } else if (be instanceof DispenserBlockEntity dispenser) {
                source = dispenser;
                title = "Dispenser Peek (Read-Only)";
            } else if (be instanceof BrewingStandBlockEntity brewingStand) {
                source = brewingStand;
                title = "Brewing Stand Peek (Read-Only)";
            } else if (be instanceof BaseContainerBlockEntity containerBe) {
                source = containerBe;
            }
        }
        if (source == null) {
            return false;
        }
        int rows = resolveContainerRows(source.getContainerSize());
        int slots = rows * 9;
        SimpleContainer snapshot = new SimpleContainer(slots);
        int limit = Math.min(slots, source.getContainerSize());
        for (int i = 0; i < limit; i++) {
            snapshot.setItem(i, source.getItem(i).copy());
        }
        MenuType<ChestMenu> type = menuTypeForRows(rows);
        viewer.openMenu(new SimpleMenuProvider(
                (id, inv, p) -> new ChestMenu(type, id, inv, snapshot, rows) {
                    @Override
                    public ItemStack quickMoveStack(Player pViewer, int index) {
                        return ItemStack.EMPTY;
                    }

                    @Override
                    public void clicked(int slotId, int button, ClickType clickType, Player pViewer) {
                        broadcastFullState();
                    }

                    @Override
                    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
                        return false;
                    }

                    @Override
                    public boolean canDragTo(Slot slot) {
                        return false;
                    }
                },
                Component.literal(title)
        ));
        return true;
    }

    public static boolean shouldClearInvisibilityOnLogout(boolean persistAcrossRelog) {
        return !persistAcrossRelog;
    }

    public static void unloadPlayer(ServerPlayer player) {
        if (player == null) {
            return;
        }
        UUID uuid = player.getUUID();
        if (APPLIED_NIGHT_VISION.contains(uuid)) {
            player.removeEffect(MobEffects.NIGHT_VISION);
        }
        SavedFlightState saved = SAVED_FLIGHT.get(uuid);
        if (saved != null && !saved.hadModifier()) {
            AttributeInstance flightAttr = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
            if (flightAttr != null) {
                flightAttr.removeModifier(VANISH_FLY_MODIFIER_ID);
            }
        }
        if (shouldClearInvisibilityOnLogout(EssentialsConfig.get().vanishPersistAcrossRelog()) && VANISHED.contains(uuid)) {
            player.setInvisible(false);
        }
        unloadPlayer(uuid);
    }

    public static void unloadPlayer(UUID uuid) {
        if (uuid == null) {
            return;
        }
        VANISH_TEAM_SENT.remove(uuid);
        INTERACT_ALLOWED.remove(uuid);
        SAVED_FLIGHT.remove(uuid);
        APPLIED_NIGHT_VISION.remove(uuid);
        if (!EssentialsConfig.get().vanishPersistAcrossRelog()) {
            VANISHED.remove(uuid);
        }
    }

    public static void clearAll() {
        VANISHED.clear();
        VANISH_TEAM_SENT.clear();
        INTERACT_ALLOWED.clear();
        SAVED_FLIGHT.clear();
        APPLIED_NIGHT_VISION.clear();
    }
}
