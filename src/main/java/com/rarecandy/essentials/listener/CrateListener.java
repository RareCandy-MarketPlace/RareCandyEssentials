package com.rarecandy.essentials.listener;

import com.rarecandy.essentials.config.EssentialsConfig;
import com.rarecandy.essentials.crates.CrateConfigStore;
import com.rarecandy.essentials.crates.CrateDefinition;
import com.rarecandy.essentials.crates.CrateReward;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.service.CrateAnimationRunner;
import com.rarecandy.essentials.service.CrateService;
import com.rarecandy.essentials.storage.EssentialsDatabase;
import com.rarecandy.essentials.ui.CrateEditorGui;
import com.rarecandy.essentials.ui.CratePreviewGui;
import com.rarecandy.rarecandyapi.command.CommandHelper;
import com.rarecandy.rarecandyapi.scheduler.Scheduler;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CrafterBlock;
import net.minecraft.world.level.block.CraftingTableBlock;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.DropperBlock;
import net.minecraft.world.level.block.HopperBlock;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.AnvilUpdateEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class CrateListener {

    private int idleTickCounter = 0;

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onChatPrompt(ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        if (player == null) {
            return;
        }
        Optional<CrateService.EditorPrompt> promptOpt = CrateService.consumeEditorPrompt(player.getUUID());
        if (promptOpt.isEmpty()) {
            return;
        }
        event.setCanceled(true);
        CrateService.EditorPrompt prompt = promptOpt.get();
        String msg = event.getRawText() != null ? event.getRawText().trim() : "";
        if ("cancel".equalsIgnoreCase(msg) || msg.isEmpty()) {
            CommandHelper.sendSuccess(player.createCommandSourceStack(), "&eCrate edit cancelled.");
            CrateService.getCrate(prompt.crateId()).ifPresent(crate -> {
                CrateReward reward = crate.findReward(prompt.rewardId());
                Scheduler.sync(() -> {
                    if (reward != null) {
                        CrateEditorGui.openRewardDetail(player, crate, reward);
                    } else {
                        CrateEditorGui.openSettings(player, crate);
                    }
                });
            });
            return;
        }
        if ("command".equals(prompt.field())) {
            String normalized = msg.startsWith("/") ? msg.substring(1).trim() : msg;
            CrateService.getCrate(prompt.crateId()).ifPresent(crate -> {
                CrateReward target = crate.findReward(prompt.rewardId());
                if (target == null) {
                    return;
                }
                List<String> nextCmds = new ArrayList<>(target.commands());
                nextCmds.add(normalized);
                CrateReward updatedReward = target.withCommands(nextCmds);
                List<CrateReward> nextRewards = new ArrayList<>();
                for (CrateReward existing : crate.rewards()) {
                    nextRewards.add(existing.id().equals(updatedReward.id()) ? updatedReward : existing);
                }
                CrateDefinition updatedCrate = crate.withRewards(nextRewards);
                CrateService.updateCrateAndSave(updatedCrate);
                CommandHelper.sendSuccess(player.createCommandSourceStack(),
                        "&aAdded command to " + crate.id() + "/" + updatedReward.id() + ": &f" + normalized);
                Scheduler.sync(() -> CrateEditorGui.openRewardDetail(player, updatedCrate, updatedReward));
            });
        }
    }

    @SubscribeEvent
    public void onAnvilUpdate(AnvilUpdateEvent event) {
        if (CrateService.isPhysicalKey(event.getLeft()) || CrateService.isPhysicalKey(event.getRight())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onEntityPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        Item placedItem = event.getPlacedBlock().getBlock().asItem();
        ItemStack main = player.getMainHandItem();
        ItemStack off = player.getOffhandItem();
        if ((CrateService.isPhysicalKey(main) && main.getItem() == placedItem)
                || (CrateService.isPhysicalKey(off) && off.getItem() == placedItem)) {
            event.setCanceled(true);
            CommandHelper.sendError(player.createCommandSourceStack(), "&cYou cannot place a crate key!");
        }
    }

    @SubscribeEvent
    public void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (event.getTarget() instanceof ItemFrame) {
            ItemStack held = player.getItemInHand(event.getHand());
            if (CrateService.isPhysicalKey(held)) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.FAIL);
                CommandHelper.sendError(player.createCommandSourceStack(), "&cYou cannot place a crate key in an item frame!");
            }
        }
    }

    @SubscribeEvent
    public void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (!EssentialsConfig.get().isModuleEnabled("crates")) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ServerLevel level = player.serverLevel();
        BlockPos pos = event.getPos();
        Optional<EssentialsDatabase.CrateLocationRow> locOpt = CrateService.getCrateLocation(
                level.dimension().location().toString(), pos);
        if (locOpt.isEmpty()) {
            return;
        }
        if (player.isShiftKeyDown() && EssentialsPermissions.hasBypass(player, EssentialsPermissions.CRATE_ADMIN)) {
            return;
        }
        event.setCanceled(true);
        CrateService.getCrate(locOpt.get().crateId()).ifPresent(crate -> CratePreviewGui.open(player, crate));
    }

    @SubscribeEvent
    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (!EssentialsConfig.get().isModuleEnabled("crates")) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ServerLevel level = player.serverLevel();
        BlockPos pos = event.getPos();
        Optional<EssentialsDatabase.CrateLocationRow> locOpt = CrateService.getCrateLocation(
                level.dimension().location().toString(), pos);
        if (locOpt.isEmpty()) {
            ItemStack held = player.getItemInHand(event.getHand());
            Optional<String> portableId = CrateService.getPortableCrateId(held);
            if (portableId.isPresent()) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.SUCCESS);
                CrateService.getCrate(portableId.get()).ifPresent(c -> {
                    if (c.portableItemEnabled()) {
                        if (CrateService.openCrate(player, c, 1, false, pos, false)) {
                            held.shrink(1);
                        }
                    } else {
                        CommandHelper.sendError(player.createCommandSourceStack(), "&cPortable opening is disabled for this crate.");
                    }
                });
                return;
            }
            if (CrateService.isPhysicalKey(held)) {
                Block clickedBlock = level.getBlockState(pos).getBlock();
                if (clickedBlock instanceof HopperBlock
                        || clickedBlock instanceof DropperBlock
                        || clickedBlock instanceof DispenserBlock
                        || clickedBlock instanceof CraftingTableBlock
                        || clickedBlock instanceof CrafterBlock
                        || clickedBlock instanceof AnvilBlock) {
                    event.setCanceled(true);
                    event.setCancellationResult(InteractionResult.FAIL);
                    CommandHelper.sendError(player.createCommandSourceStack(), "&cCrate keys cannot be used inside this block!");
                }
            }
            return;
        }

        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        Optional<CrateDefinition> crateOpt = CrateService.getCrate(locOpt.get().crateId());
        if (crateOpt.isEmpty()) {
            CommandHelper.sendError(player.createCommandSourceStack(), "&cThis crate configuration no longer exists.");
            return;
        }
        CrateDefinition crate = crateOpt.get();
        int available = CrateService.countAvailableKeys(player, crate);
        if (available <= 0) {
            double dx = player.getX() - (pos.getX() + 0.5);
            double dz = player.getZ() - (pos.getZ() + 0.5);
            double len = Math.max(0.01, Math.sqrt((dx * dx) + (dz * dz)));
            player.push((dx / len) * 0.45, 0.25, (dz / len) * 0.45);
            player.hurtMarked = true;
            CommandHelper.sendError(player.createCommandSourceStack(),
                    "&cYou need a key to open " + crate.displayName() + "&c!");
            return;
        }
        CrateConfigStore.CratesSettings settings = CrateService.getSettings();
        if (player.isShiftKeyDown() && settings.shiftClickInstantOpen()) {
            int bulk = settings.enableBulkOpen() ? Math.min(available, settings.maxBulkOpen()) : 1;
            CrateService.openCrate(player, crate, bulk, true, pos, false);
        } else {
            CrateService.openCrate(player, crate, 1, false, pos, false);
        }
    }

    @SubscribeEvent
    public void onBreakBlock(BlockEvent.BreakEvent event) {
        if (!EssentialsConfig.get().isModuleEnabled("crates")) {
            return;
        }
        if (!(event.getPlayer() instanceof ServerPlayer player)) {
            return;
        }
        ServerLevel level = player.serverLevel();
        BlockPos pos = event.getPos();
        if (CrateService.getCrateLocation(level.dimension().location().toString(), pos).isEmpty()) {
            return;
        }
        if (player.isShiftKeyDown() && EssentialsPermissions.hasBypass(player, EssentialsPermissions.CRATE_ADMIN)) {
            CrateService.removeCrateBlock(level, pos);
            CommandHelper.sendSuccess(player.createCommandSourceStack(), "&eRemoved crate block binding and hologram.");
            return;
        }
        event.setCanceled(true);
        CommandHelper.sendError(player.createCommandSourceStack(),
                "&cYou cannot break a crate block. (Admins: sneak+break or /crate removeblock)");
    }

    @SubscribeEvent
    public void onExplosion(ExplosionEvent.Detonate event) {
        if (!EssentialsConfig.get().isModuleEnabled("crates")) {
            return;
        }
        String worldId = event.getLevel().dimension().location().toString();
        event.getAffectedBlocks().removeIf(pos -> CrateService.getCrateLocation(worldId, pos).isPresent());
    }

    @SubscribeEvent
    public void onServerTick(ServerTickEvent.Post event) {
        if (!EssentialsConfig.get().isModuleEnabled("crates")) {
            return;
        }
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return;
        }
        CrateAnimationRunner.tickAll(server);
        idleTickCounter++;
        if (idleTickCounter >= 20) {
            idleTickCounter = 0;
            CrateService.tickIdleParticles(server);
        }
    }
}
