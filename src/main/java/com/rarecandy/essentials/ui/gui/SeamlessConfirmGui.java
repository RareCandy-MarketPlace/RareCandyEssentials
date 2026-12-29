package com.rarecandy.essentials.ui.gui;

import com.rarecandy.rarecandyapi.util.ColorUtils;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Unit;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

public final class SeamlessConfirmGui {

    private SeamlessConfirmGui() {
    }

    public static void open(
            ServerPlayer player,
            String title,
            ItemStack displayItem,
            ItemStack confirmItem,
            ItemStack cancelItem,
            Consumer<ServerPlayer> onConfirm,
            Consumer<ServerPlayer> onCancel
    ) {
        if (player == null || player.hasDisconnected()) {
            return;
        }
        int rows = 3;
        SimpleContainer container = new SimpleContainer(27);
        ItemStack border = blankPane(Items.TINTED_GLASS);
        ItemStack fill = blankPane(Items.BLACK_STAINED_GLASS_PANE);
        for (int i = 0; i < 27; i++) {
            boolean isBorder = i < 9 || i >= 18 || (i % 9 == 0) || (i % 9 == 8);
            LockedChestMenu.setLockedItem(container, i, isBorder ? border : fill);
        }
        if (displayItem != null && !displayItem.isEmpty()) {
            LockedChestMenu.setLockedItem(container, 13, displayItem);
        }
        Map<Integer, Consumer<LockedChestMenu.ClickContext>> handlers = new HashMap<>();
        ItemStack safeConfirm = (confirmItem != null && !confirmItem.isEmpty()) ? confirmItem : new ItemStack(Items.LIME_WOOL);
        ItemStack safeCancel = (cancelItem != null && !cancelItem.isEmpty()) ? cancelItem : new ItemStack(Items.RED_WOOL);
        LockedChestMenu.setLockedItem(container, 11, safeConfirm);
        LockedChestMenu.setLockedItem(container, 15, safeCancel);

        handlers.put(11, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                ctx.player(),
                ctx.menu(),
                () -> {
                    if (onConfirm != null) {
                        onConfirm.accept(ctx.player());
                    }
                }
        ));
        handlers.put(15, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                ctx.player(),
                ctx.menu(),
                () -> {
                    if (onCancel != null) {
                        onCancel.accept(ctx.player());
                    }
                }
        ));

        LockedChestMenu.openReadOnly(player, ColorUtils.format(title != null ? title : "&eConfirm Action"), rows, container, handlers);
    }

    private static ItemStack blankPane(net.minecraft.world.item.Item item) {
        ItemStack stack = new ItemStack(item);
        stack.set(DataComponents.HIDE_TOOLTIP, Unit.INSTANCE);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(" "));
        return stack;
    }
}
