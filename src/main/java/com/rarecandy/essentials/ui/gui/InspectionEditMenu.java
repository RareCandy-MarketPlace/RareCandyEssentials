package com.rarecandy.essentials.ui.gui;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

public final class InspectionEditMenu extends AbstractContainerMenu {

    private final int rows;
    private final int topSize;
    private final Container topContainer;
    private final Set<Integer> lockedSlots;
    private final Predicate<Player> validCheck;
    private final Consumer<InspectionEditMenu> closeHandler;
    private boolean closedHandled = false;

    public InspectionEditMenu(
            int containerId,
            Inventory viewerInventory,
            int rows,
            Container topContainer,
            Set<Integer> lockedSlots,
            Predicate<Player> validCheck,
            Consumer<InspectionEditMenu> closeHandler
    ) {
        super(SlotRangeParser.menuTypeForRows(rows), containerId);
        this.rows = SlotRangeParser.clampRows(rows);
        this.topSize = this.rows * 9;
        this.topContainer = topContainer;
        this.lockedSlots = lockedSlots != null ? new HashSet<>(lockedSlots) : Set.of();
        this.validCheck = validCheck != null ? validCheck : (player -> player != null && !player.isRemoved());
        this.closeHandler = closeHandler;

        int yOffset = (this.rows - 4) * 18;
        for (int r = 0; r < this.rows; r++) {
            for (int c = 0; c < 9; c++) {
                int idx = c + r * 9;
                int x = 8 + c * 18;
                int y = 18 + r * 18;
                if (this.lockedSlots.contains(idx)) {
                    this.addSlot(new LockedReadOnlySlot(topContainer, idx, x, y));
                } else {
                    this.addSlot(new Slot(topContainer, idx, x, y));
                }
            }
        }

        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 9; c++) {
                this.addSlot(new Slot(viewerInventory, c + r * 9 + 9, 8 + c * 18, 103 + r * 18 + yOffset));
            }
        }
        for (int c = 0; c < 9; c++) {
            this.addSlot(new Slot(viewerInventory, c, 8 + c * 18, 161 + yOffset));
        }
    }

    public static void open(
            ServerPlayer viewer,
            Component title,
            int rows,
            Container backing,
            Set<Integer> lockedSlots,
            Predicate<Player> validCheck,
            Consumer<InspectionEditMenu> closeHandler
    ) {
        if (viewer == null || backing == null) {
            return;
        }
        int safeRows = SlotRangeParser.clampRows(rows);
        SeamlessMenuNavigator.openOrSwap(
                viewer,
                SlotRangeParser.menuTypeForRows(safeRows),
                title,
                containerId -> new InspectionEditMenu(
                        containerId, viewer.getInventory(), safeRows, backing, lockedSlots, validCheck, closeHandler
                )
        );
    }

    public Container getTopContainer() {
        return topContainer;
    }

    public Set<Integer> getLockedSlots() {
        return Collections.unmodifiableSet(lockedSlots);
    }

    @Override
    public void clicked(int slotId, int button, ClickType clickType, Player player) {
        if (GuiSecurityUtil.isLocked(getCarried())) {
            setCarried(ItemStack.EMPTY);
        }
        if (slotId >= 0 && slotId < topSize && lockedSlots.contains(slotId)) {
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
        if (index < 0 || index >= this.slots.size()) {
            return ItemStack.EMPTY;
        }
        if (index < topSize && lockedSlots.contains(index)) {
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
            boolean moved = false;
            int segStart = 0;
            while (segStart < topSize) {
                while (segStart < topSize && lockedSlots.contains(segStart)) {
                    segStart++;
                }
                if (segStart >= topSize) {
                    break;
                }
                int segEnd = segStart;
                while (segEnd < topSize && !lockedSlots.contains(segEnd)) {
                    segEnd++;
                }
                if (this.moveItemStackTo(sourceStack, segStart, segEnd, false)) {
                    moved = true;
                }
                if (sourceStack.isEmpty()) {
                    break;
                }
                segStart = segEnd;
            }
            if (!moved) {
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

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        if (slot == null || (slot.index < topSize && lockedSlots.contains(slot.index))) {
            return false;
        }
        return super.canTakeItemForPickAll(stack, slot);
    }

    @Override
    public boolean canDragTo(Slot slot) {
        if (slot == null || (slot.index < topSize && lockedSlots.contains(slot.index))) {
            return false;
        }
        return super.canDragTo(slot);
    }

    @Override
    public boolean stillValid(Player player) {
        return validCheck.test(player);
    }

    @Override
    public void removed(Player player) {
        if (!closedHandled) {
            closedHandled = true;
            if (closeHandler != null) {
                closeHandler.accept(this);
            }
        }
        if (GuiSecurityUtil.isLocked(getCarried())) {
            setCarried(ItemStack.EMPTY);
        }
        super.removed(player);
        if (player instanceof ServerPlayer serverPlayer) {
            GuiSecurityUtil.sweepPlayer(serverPlayer, "inspection_edit_closed");
            serverPlayer.inventoryMenu.broadcastChanges();
        }
    }

    private static final class LockedReadOnlySlot extends Slot {
        LockedReadOnlySlot(Container container, int slot, int x, int y) {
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
