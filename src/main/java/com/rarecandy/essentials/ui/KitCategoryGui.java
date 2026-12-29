package com.rarecandy.essentials.ui;

import com.rarecandy.essentials.kits.KitCategory;
import com.rarecandy.essentials.kits.KitItemSerializer;
import com.rarecandy.essentials.kits.KitMenuConfig;
import com.rarecandy.essentials.service.KitService;
import com.rarecandy.essentials.ui.gui.LockedChestMenu;
import com.rarecandy.essentials.ui.gui.SeamlessMenuNavigator;
import com.rarecandy.essentials.ui.gui.SlotRangeParser;
import com.rarecandy.rarecandyapi.item.ItemBuilder;
import com.rarecandy.rarecandyapi.util.ColorUtils;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public final class KitCategoryGui {

    private KitCategoryGui() {
    }

    public static void open(ServerPlayer viewer) {
        if (viewer == null) {
            return;
        }
        List<KitCategory> categories = KitService.listAccessibleCategories(viewer);
        if (KitService.getSettings().skipCategoryMenuWhenSingle() && categories.size() == 1) {
            KitListGui.open(viewer, categories.get(0).id());
            return;
        }
        KitMenuConfig.MenuLayout layout = KitService.getGuiLayouts().hub();
        int rows = SlotRangeParser.clampRows(layout.rows());
        int totalSlots = rows * 9;
        SimpleContainer container = new SimpleContainer(totalSlots);
        Map<Integer, Consumer<LockedChestMenu.ClickContext>> handlers = new HashMap<>();

        applyFiller(container, layout, rows, viewer);
        applyDecorationList(container, layout.decorations(), rows, viewer, "gui.hub.decorations");

        List<Integer> contentSlots = layout.resolveContentSlots("gui.hub.content_slots");
        int count = Math.min(categories.size(), contentSlots.size());
        for (int i = 0; i < count; i++) {
            KitCategory cat = categories.get(i);
            int slot = contentSlots.get(i);
            if (slot < 0 || slot >= totalSlots) {
                continue;
            }
            int totalKits = KitService.listDefinitionsInCategory(cat.id(), viewer).size();
            int claimable = KitService.countClaimableInCategory(viewer, cat.id());
            List<String> lore = new ArrayList<>(cat.description());
            lore.add("");
            lore.add("&7Claimable now: &a" + claimable + "&7/&f" + totalKits);
            ItemStack iconStack = ItemBuilder.of(KitItemSerializer.resolveIconStack(
                            cat.icon(), cat.iconSnbt(), cat.iconComponents(),
                            cat.iconCustomModelData(), cat.iconGlint(), viewer.registryAccess(), Items.CHEST))
                    .name(cat.displayName())
                    .lore(lore)
                    .build();
            LockedChestMenu.setLockedItem(container, slot, iconStack);
            handlers.put(slot, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                    ctx.player(), ctx.menu(), () -> KitListGui.open(viewer, cat.id())));
        }

        int closeSlot = layout.closeButtonSlot();
        if (closeSlot >= 0 && closeSlot < totalSlots) {
            LockedChestMenu.setLockedItem(container, closeSlot,
                    KitMenuConfig.buildButtonStack(layout.closeButtonMaterial(), "&cClose", List.of(),
                            viewer.registryAccess(), Items.BARRIER));
            handlers.put(closeSlot, ctx -> LockedChestMenu.runDeferred(viewer, viewer::closeContainer));
        }

        String title = layout.title().isBlank() ? "<#33CCFF>Kit Categories" : layout.title();
        LockedChestMenu.openOrRefreshReadOnly(viewer, "kit_categories", ColorUtils.format(title), rows, container, handlers);
    }

    public static void applyFiller(
            SimpleContainer container,
            KitMenuConfig.MenuLayout layout,
            int rows,
            ServerPlayer viewer
    ) {
        if (!layout.fillEmpty()) {
            return;
        }
        int totalSlots = SlotRangeParser.clampRows(rows) * 9;
        ItemStack filler = KitMenuConfig.buildFillerStack(layout, viewer.registryAccess());
        for (int i = 0; i < totalSlots; i++) {
            LockedChestMenu.setLockedItem(container, i, filler);
        }
    }

    public static void applyDecorationList(
            SimpleContainer container,
            List<KitMenuConfig.DecorationSpec> decorations,
            int rows,
            ServerPlayer viewer,
            String contextLabel
    ) {
        if (decorations == null || decorations.isEmpty()) {
            return;
        }
        int totalSlots = SlotRangeParser.clampRows(rows) * 9;
        for (int idx = 0; idx < decorations.size(); idx++) {
            KitMenuConfig.DecorationSpec spec = decorations.get(idx);
            List<Integer> slots = SlotRangeParser.parseSlotTokens(
                    spec.slotTokens(), rows, contextLabel + "[" + idx + "]");
            if (slots.isEmpty()) {
                continue;
            }
            ItemStack decorStack = KitMenuConfig.buildDecorationStack(spec, viewer.registryAccess());
            for (int slot : slots) {
                if (slot >= 0 && slot < totalSlots) {
                    LockedChestMenu.setLockedItem(container, slot, decorStack);
                }
            }
        }
    }
}
