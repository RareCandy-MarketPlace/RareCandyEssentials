package com.rarecandy.essentials.ui.gui;

import com.mojang.logging.LogUtils;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Predicate;

public final class GuiSecurityUtil {

    public static final String LOCKED_TAG = "rce_gui_locked";
    public static final long CLICK_DEBOUNCE_MS = 150L;
    public static final int POST_CLOSE_WATCH_TICKS = 10;
    private static final Set<Integer> POST_CLOSE_SWEEP_TICKS = Set.of(1, 3, 5, 10);
    private static final ConcurrentHashMap<UUID, Integer> POST_CLOSE_WATCHES = new ConcurrentHashMap<>();
    private static final Logger LOGGER = LogUtils.getLogger();

    private GuiSecurityUtil() {
    }

    public static CompoundTag stampTag(CompoundTag existing) {
        CompoundTag copy = existing != null ? existing.copy() : new CompoundTag();
        copy.putByte(LOCKED_TAG, (byte) 1);
        return copy;
    }

    public static boolean hasLockedTag(CompoundTag tag) {
        if (tag == null || !tag.contains(LOCKED_TAG)) {
            return false;
        }
        return tag.getByte(LOCKED_TAG) != (byte) 0;
    }

    public static CompoundTag stripTag(CompoundTag existing) {
        if (existing == null || existing.isEmpty()) {
            return new CompoundTag();
        }
        CompoundTag copy = existing.copy();
        copy.remove(LOCKED_TAG);
        return copy;
    }

    public static ItemStack stampLocked(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack copy = stack.copy();
        CustomData.update(DataComponents.CUSTOM_DATA, copy, tag -> tag.putByte(LOCKED_TAG, (byte) 1));
        return copy;
    }

    public static boolean isLocked(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || data.isEmpty()) {
            return false;
        }
        return hasLockedTag(data.copyTag());
    }

    public static ItemStack stripLockedTag(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack copy = stack.copy();
        CustomData data = copy.get(DataComponents.CUSTOM_DATA);
        if (data == null || data.isEmpty()) {
            return copy;
        }
        CompoundTag cleaned = stripTag(data.copyTag());
        if (cleaned.isEmpty()) {
            copy.remove(DataComponents.CUSTOM_DATA);
        } else {
            copy.set(DataComponents.CUSTOM_DATA, CustomData.of(cleaned));
        }
        return copy;
    }

    public static boolean shouldSweepAtElapsedTick(int elapsedTick) {
        return POST_CLOSE_SWEEP_TICKS.contains(elapsedTick);
    }

    public static void registerPostCloseWatch(UUID playerId) {
        if (playerId != null) {
            POST_CLOSE_WATCHES.put(playerId, 0);
        }
    }

    public static void clearPostCloseWatch(UUID playerId) {
        if (playerId != null) {
            POST_CLOSE_WATCHES.remove(playerId);
        }
    }

    public static void clearAllWatches() {
        POST_CLOSE_WATCHES.clear();
    }

    public static List<UUID> advancePostCloseWatch(Map<UUID, Integer> tracker, int maxTicks) {
        if (tracker == null || tracker.isEmpty()) {
            return List.of();
        }
        List<UUID> due = new ArrayList<>();
        Iterator<Map.Entry<UUID, Integer>> it = tracker.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Integer> entry = it.next();
            int nextTick = (entry.getValue() != null ? entry.getValue() : 0) + 1;
            if (shouldSweepAtElapsedTick(nextTick)) {
                due.add(entry.getKey());
            }
            if (nextTick >= maxTicks) {
                it.remove();
            } else {
                entry.setValue(nextTick);
            }
        }
        return due;
    }

    public static void tickPostCloseWatches(MinecraftServer server) {
        if (server == null || POST_CLOSE_WATCHES.isEmpty()) {
            return;
        }
        List<UUID> due = advancePostCloseWatch(POST_CLOSE_WATCHES, POST_CLOSE_WATCH_TICKS);
        if (due.isEmpty()) {
            return;
        }
        for (UUID uuid : due) {
            ServerPlayer player = server.getPlayerList().getPlayer(uuid);
            if (player != null && !player.hasDisconnected()) {
                int removed = sweepPlayer(player, "post_close_watch");
                if (removed > 0) {
                    player.inventoryMenu.broadcastFullState();
                }
            }
        }
    }

    public static boolean blockLockedItemIfPresent(ServerPlayer player, InteractionHand hand, ItemStack eventStack, String reason) {
        if (player == null) {
            return false;
        }
        boolean eventLocked = isLocked(eventStack);
        boolean mainLocked = isLocked(player.getMainHandItem());
        boolean offLocked = isLocked(player.getOffhandItem());
        if (!eventLocked && !mainLocked && !offLocked) {
            return false;
        }
        if (hand != null && eventLocked) {
            player.setItemInHand(hand, ItemStack.EMPTY);
        }
        if (mainLocked) {
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }
        if (offLocked) {
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        }
        sweepPlayer(player, reason);
        player.inventoryMenu.broadcastFullState();
        LOGGER.warn("[RareCandyEssentials] Blocked locked GUI item ({}) use by {} during {}.",
                LOCKED_TAG, player.getGameProfile().getName(), reason);
        return true;
    }

    public static int sweepPlayer(ServerPlayer player, String reason) {
        if (player == null) {
            return 0;
        }
        int removed = 0;
        if (player.containerMenu != null && isLocked(player.containerMenu.getCarried())) {
            player.containerMenu.setCarried(ItemStack.EMPTY);
            removed++;
        }
        Inventory inv = player.getInventory();
        int size = inv.getContainerSize();
        for (int i = 0; i < size; i++) {
            ItemStack slotStack = inv.getItem(i);
            if (isLocked(slotStack)) {
                inv.setItem(i, ItemStack.EMPTY);
                removed++;
            }
        }
        if (removed > 0) {
            LOGGER.warn("[RareCandyEssentials] Removed {} locked GUI item(s) ({}) from player {} ({}).",
                    removed, LOCKED_TAG, player.getGameProfile().getName(), reason);
            if (player.containerMenu != null) {
                player.containerMenu.broadcastFullState();
            }
            player.inventoryMenu.broadcastFullState();
        }
        return removed;
    }

    public static <T> int sweepList(List<T> items, Predicate<T> isLockedPredicate, Consumer<Integer> clearSlot) {
        if (items == null || isLockedPredicate == null || clearSlot == null) {
            return 0;
        }
        int removed = 0;
        for (int i = 0; i < items.size(); i++) {
            T entry = items.get(i);
            if (entry != null && isLockedPredicate.test(entry)) {
                clearSlot.accept(i);
                removed++;
            }
        }
        return removed;
    }

    public static boolean tryConsumeClick(Map<UUID, Long> tracker, UUID playerId, long nowMs, long debounceMs) {
        if (tracker == null || playerId == null) {
            return false;
        }
        long waitMs = Math.max(0L, debounceMs);
        Long previous = tracker.get(playerId);
        if (previous != null && (nowMs - previous) < waitMs) {
            return false;
        }
        tracker.put(playerId, nowMs);
        return true;
    }
}
