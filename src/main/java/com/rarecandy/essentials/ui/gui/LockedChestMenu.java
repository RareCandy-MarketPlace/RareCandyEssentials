package com.rarecandy.essentials.ui.gui;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

public final class LockedChestMenu extends AbstractContainerMenu {

    public record ClickContext(ServerPlayer player, int slotId, int button, ClickType clickType, LockedChestMenu menu) {
    }

    private static final ConcurrentHashMap<UUID, Long> LAST_CLICK_MS = new ConcurrentHashMap<>();

    private final int rows;
    private final int topSize;
    private final Container topContainer;
    private final Set<Integer> writableSlots;
    private final Map<Integer, Consumer<ClickContext>> clickHandlers;
    private final Consumer<LockedChestMenu> closeHandler;
    private final boolean readOnlyAll;
    private boolean closedHandled = false;

    public LockedChestMenu(
            int containerId,
            Inventory playerInventory,
            int rows,
            Container topContainer,
            Set<Integer> writableSlots,
            Map<Integer, Consumer<ClickContext>> clickHandlers,
            Consumer<LockedChestMenu> closeHandler
    ) {
        super(SlotRangeParser.menuTypeForRows(rows), containerId);
        this.rows = SlotRangeParser.clampRows(rows);
        this.topSize = this.rows * 9;
        this.topContainer = topContainer;
        this.writableSlots = writableSlots != null ? new HashSet<>(writableSlots) : Set.of();
        this.clickHandlers = clickHandlers != null ? new HashMap<>(clickHandlers) : Map.of();
        this.closeHandler = closeHandler;
        this.readOnlyAll = this.writableSlots.isEmpty();

        int yOffset = (this.rows - 4) * 18;
        for (int r = 0; r < this.rows; r++) {
            for (int c = 0; c < 9; c++) {
                int idx = c + r * 9;
                int x = 8 + c * 18;
                int y = 18 + r * 18;
                if (this.writableSlots.contains(idx)) {
                    this.addSlot(new Slot(topContainer, idx, x, y));
                } else {
                    this.addSlot(new ReadOnlySlot(topContainer, idx, x, y));
                }
            }
        }

        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 9; c++) {
                this.addSlot(new Slot(playerInventory, c + r * 9 + 9, 8 + c * 18, 103 + r * 18 + yOffset));
            }
        }
        for (int c = 0; c < 9; c++) {
            this.addSlot(new Slot(playerInventory, c, 8 + c * 18, 161 + yOffset));
        }
    }

    public static void openReadOnly(
            ServerPlayer player,
            Component title,
            int rows,
            SimpleContainer backing,
            Map<Integer, Consumer<ClickContext>> handlers
    ) {
        open(player, title, rows, backing, Set.of(), handlers, null);
    }

    public static void open(
            ServerPlayer player,
            Component title,
            int rows,
            SimpleContainer backing,
            Set<Integer> writableSlots,
            Map<Integer, Consumer<ClickContext>> handlers,
            Consumer<LockedChestMenu> closeHandler
    ) {
        if (player == null) {
            return;
        }
        int safeRows = SlotRangeParser.clampRows(rows);
        int topSize = safeRows * 9;
        for (int i = 0; i < topSize; i++) {
            if (writableSlots != null && writableSlots.contains(i)) {
                continue;
            }
            ItemStack current = backing.getItem(i);
            if (!current.isEmpty() && !GuiSecurityUtil.isLocked(current)) {
                backing.setItem(i, GuiSecurityUtil.stampLocked(current));
            }
        }
        player.openMenu(new SimpleMenuProvider(
                (containerId, inv, p) -> new LockedChestMenu(
                        containerId, inv, safeRows, backing, writableSlots, handlers, closeHandler
                ),
                title
        ));
    }

    public static void setLockedItem(SimpleContainer container, int slot, ItemStack stack) {
        if (container == null || slot < 0 || slot >= container.getContainerSize()) {
            return;
        }
        container.setItem(slot, GuiSecurityUtil.stampLocked(stack));
    }

    public Container getTopContainer() {
        return topContainer;
    }

    public int getRows() {
        return rows;
    }

    public int getTopSize() {
        return topSize;
    }

    public Set<Integer> getWritableSlots() {
        return Collections.unmodifiableSet(writableSlots);
    }

    public static void runDeferred(ServerPlayer player, Runnable action) {
        if (action == null) {
            return;
        }
        if (player != null && player.getServer() != null) {
            player.getServer().execute(action);
        } else {
            action.run();
        }
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (GuiSecurityUtil.isLocked(getCarried())) {
            setCarried(ItemStack.EMPTY);
        }

        boolean isTopSlot = slotId >= 0 && slotId < topSize;
        boolean isLockedTopSlot = isTopSlot && !writableSlots.contains(slotId);

        if (isLockedTopSlot) {
            if (player instanceof ServerPlayer serverPlayer
                    && clickType == ClickType.PICKUP
                    && (button == 0 || button == 1)) {
                Consumer<ClickContext> handler = clickHandlers.get(slotId);
                if (handler != null && GuiSecurityUtil.tryConsumeClick(
                        LAST_CLICK_MS, serverPlayer.getUUID(), System.currentTimeMillis(), GuiSecurityUtil.CLICK_DEBOUNCE_MS)) {
                    ClickContext ctx = new ClickContext(serverPlayer, slotId, button, clickType, this);
                    runDeferred(serverPlayer, () -> handler.accept(ctx));
                }
            }
            if (GuiSecurityUtil.isLocked(getCarried())) {
                setCarried(ItemStack.EMPTY);
            }
            broadcastFullState();
            return;
        }

        if (readOnlyAll) {
            if (clickType == ClickType.QUICK_MOVE
                    || clickType == ClickType.SWAP
                    || clickType == ClickType.CLONE
                    || clickType == ClickType.THROW
                    || clickType == ClickType.QUICK_CRAFT
                    || clickType == ClickType.PICKUP_ALL
                    || isTopSlot) {
                if (GuiSecurityUtil.isLocked(getCarried())) {
                    setCarried(ItemStack.EMPTY);
                }
                broadcastFullState();
                return;
            }
            broadcastFullState();
            return;
        }

        if (clickType == ClickType.PICKUP_ALL && isTopSlot && !writableSlots.contains(slotId)) {
            broadcastFullState();
            return;
        }

        super.clicked(slotId, button, clickType, player);
        if (GuiSecurityUtil.isLocked(getCarried())) {
            setCarried(ItemStack.EMPTY);
            broadcastFullState();
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (readOnlyAll) {
            return ItemStack.EMPTY;
        }
        if (index < 0 || index >= this.slots.size()) {
            return ItemStack.EMPTY;
        }
        if (index < topSize && !writableSlots.contains(index)) {
            return ItemStack.EMPTY;
        }
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack sourceStack = slot.getItem();
        if (GuiSecurityUtil.isLocked(sourceStack)) {
            slot.set(ItemStack.EMPTY);
            return ItemStack.EMPTY;
        }
        ItemStack original = sourceStack.copy();
        if (index < topSize) {
            if (!this.moveItemStackTo(sourceStack, topSize, this.slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else {
            int maxWritableExclusive = findContiguousWritableEnd();
            if (maxWritableExclusive <= 0 || !this.moveItemStackTo(sourceStack, 0, maxWritableExclusive, false)) {
                return ItemStack.EMPTY;
            }
        }
        if (sourceStack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return original;
    }

    private int findContiguousWritableEnd() {
        int end = 0;
        while (end < topSize && writableSlots.contains(end)) {
            end++;
        }
        return end;
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        if (readOnlyAll || slot == null) {
            return false;
        }
        if (slot.index < topSize && !writableSlots.contains(slot.index)) {
            return false;
        }
        return super.canTakeItemForPickAll(stack, slot);
    }

    @Override
    public boolean canDragTo(Slot slot) {
        if (readOnlyAll || slot == null) {
            return false;
        }
        if (slot.index < topSize && !writableSlots.contains(slot.index)) {
            return false;
        }
        return super.canDragTo(slot);
    }

    @Override
    public boolean stillValid(Player player) {
        return player != null && !player.isRemoved();
    }

    @Override
    public void removed(Player player) {
        if (!closedHandled) {
            closedHandled = true;
            if (closeHandler != null) {
                closeHandler.accept(this);
            }
        }
        setCarried(ItemStack.EMPTY);
        super.removed(player);
        if (player instanceof ServerPlayer serverPlayer) {
            if (serverPlayer.containerMenu != null) {
                serverPlayer.containerMenu.setCarried(ItemStack.EMPTY);
            }
            GuiSecurityUtil.sweepPlayer(serverPlayer, "menu_removed");
            serverPlayer.inventoryMenu.broadcastFullState();
            GuiSecurityUtil.registerPostCloseWatch(serverPlayer.getUUID());
        }
    }

    public static void clearPlayerDebounce(UUID uuid) {
        if (uuid != null) {
            LAST_CLICK_MS.remove(uuid);
        }
    }

    private static final class ReadOnlySlot extends Slot {
        ReadOnlySlot(Container container, int slot, int x, int y) {
            super(container, slot, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }

        @Override
        public boolean mayPickup(Player player) {
            return false;
        }
    }
}
