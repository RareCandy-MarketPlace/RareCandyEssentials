package com.rarecandy.essentials.listener;

import com.mojang.logging.LogUtils;
import com.rarecandy.essentials.service.InventoryInspectionService;
import com.rarecandy.essentials.ui.gui.GuiSecurityUtil;
import com.rarecandy.essentials.ui.gui.LockedChestMenu;
import com.rarecandy.essentials.ui.gui.SeamlessMenuNavigator;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

public final class GuiSecurityListener {

    private static final Logger LOGGER = LogUtils.getLogger();

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (GuiSecurityUtil.blockLockedItemIfPresent(player, event.getHand(), event.getItemStack(), "entity_interact")) {
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (GuiSecurityUtil.blockLockedItemIfPresent(player, event.getHand(), event.getItemStack(), "entity_interact_specific")) {
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (GuiSecurityUtil.blockLockedItemIfPresent(player, event.getHand(), event.getItemStack(), "right_click_item")) {
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (GuiSecurityUtil.blockLockedItemIfPresent(player, event.getHand(), event.getItemStack(), "right_click_block")) {
            event.setCancellationResult(InteractionResult.FAIL);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onUseItemStart(LivingEntityUseItemEvent.Start event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (GuiSecurityUtil.blockLockedItemIfPresent(player, null, event.getItem(), "use_item_start")) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onItemToss(ItemTossEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) {
            return;
        }
        ItemStack tossed = event.getEntity().getItem();
        if (GuiSecurityUtil.isLocked(tossed)) {
            event.setCanceled(true);
            event.getEntity().discard();
            GuiSecurityUtil.sweepPlayer(player, "item_toss");
            player.inventoryMenu.broadcastFullState();
            LOGGER.warn("[RareCandyEssentials] Blocked tossed locked GUI item ({}) from player {}.",
                    GuiSecurityUtil.LOCKED_TAG, player.getGameProfile().getName());
            return;
        }
        if (GuiSecurityUtil.sweepPlayer(player, "item_toss_sweep") > 0) {
            player.inventoryMenu.broadcastFullState();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onContainerClose(PlayerContainerEvent.Close event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (event.getContainer() instanceof LockedChestMenu) {
            boolean seamless = SeamlessMenuNavigator.isInSeamlessTransition(player.getUUID());
            if (player.containerMenu != null && GuiSecurityUtil.isLocked(player.containerMenu.getCarried())) {
                player.containerMenu.setCarried(ItemStack.EMPTY);
            }
            GuiSecurityUtil.sweepPlayer(player, seamless ? "container_swap" : "container_close");
            player.inventoryMenu.broadcastFullState();
            if (!seamless) {
                GuiSecurityUtil.registerPostCloseWatch(player.getUUID());
            }
            return;
        }
        if (GuiSecurityUtil.sweepPlayer(player, "container_close_other") > 0) {
            player.inventoryMenu.broadcastFullState();
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            if (GuiSecurityUtil.sweepPlayer(player, "login") > 0) {
                player.inventoryMenu.broadcastFullState();
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onServerTickPost(ServerTickEvent.Post event) {
        GuiSecurityUtil.tickPostCloseWatches(event.getServer());
        InventoryInspectionService.tickSessions(event.getServer());
    }
}
