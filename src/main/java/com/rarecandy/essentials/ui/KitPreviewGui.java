package com.rarecandy.essentials.ui;

import com.rarecandy.essentials.config.LocaleConfig;
import com.rarecandy.essentials.kits.KitClaimState;
import com.rarecandy.essentials.kits.KitDefinition;
import com.rarecandy.essentials.kits.KitMenuConfig;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.service.KitService;
import com.rarecandy.essentials.storage.EssentialsDatabase;
import com.rarecandy.essentials.ui.gui.LockedChestMenu;
import com.rarecandy.essentials.ui.gui.SeamlessMenuNavigator;
import com.rarecandy.essentials.ui.gui.SlotRangeParser;
import com.rarecandy.essentials.service.EconomyService;
import com.rarecandy.rarecandyapi.util.ColorUtils;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.math.BigDecimal;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public final class KitPreviewGui {

    private KitPreviewGui() {
    }

    public static void open(ServerPlayer viewer, EssentialsDatabase.KitRow kit) {
        if (viewer == null || kit == null) {
            return;
        }
        KitDefinition def = KitService.getDefinition(kit.name()).orElse(null);
        if (def != null) {
            open(viewer, def, def.category());
            return;
        }
        List<ItemStack> items = KitService.decodeKitItems(kit, viewer.registryAccess());
        int rows = SlotRangeParser.clampRows((int) Math.ceil(Math.max(1, items.size()) / 9.0) + 1);
        SimpleContainer container = new SimpleContainer(rows * 9);
        int limit = Math.min(items.size(), (rows - 1) * 9);
        for (int i = 0; i < limit; i++) {
            LockedChestMenu.setLockedItem(container, i, items.get(i));
        }
        LockedChestMenu.openReadOnly(viewer, ColorUtils.format("<#33CCFF>Kit Preview: &f" + kit.name()), rows, container, Map.of());
    }

    public static void open(ServerPlayer viewer, KitDefinition kit, String returnCategory) {
        if (viewer == null || kit == null) {
            return;
        }
        KitMenuConfig.MenuLayout globalPreview = KitService.getGuiLayouts().preview();
        boolean hasRowOverride = kit.previewRows() != null && kit.previewRows() >= 1 && kit.previewRows() <= 6;
        int rows = hasRowOverride ? SlotRangeParser.clampRows(kit.previewRows()) : SlotRangeParser.clampRows(globalPreview.rows());
        int totalSlots = rows * 9;

        List<Integer> itemSlots = hasRowOverride
                ? SlotRangeParser.defaultPreviewItemSlots(rows)
                : globalPreview.resolvePreviewItemSlots("gui.preview.item_slots");

        int backSlot = KitMenuConfig.resolveFooterSlot(globalPreview.backButtonSlot(), rows, 0, hasRowOverride);
        int cmdInfoSlot = KitMenuConfig.resolveFooterSlot(globalPreview.commandInfoSlot(), rows, 4, hasRowOverride);
        int claimSlot = KitMenuConfig.resolveFooterSlot(globalPreview.claimButtonSlot(), rows, 8, hasRowOverride);

        SimpleContainer container = new SimpleContainer(totalSlots);
        Map<Integer, Consumer<LockedChestMenu.ClickContext>> handlers = new HashMap<>();

        KitCategoryGui.applyFiller(container, globalPreview, rows, viewer);
        List<KitMenuConfig.DecorationSpec> decorations = !kit.previewDecorations().isEmpty()
                ? kit.previewDecorations()
                : globalPreview.decorations();
        KitCategoryGui.applyDecorationList(container, decorations, rows, viewer, "gui.preview.decorations");

        List<ItemStack> items = KitService.decodeKitItems(kit, viewer.registryAccess());
        int limit = Math.min(items.size(), itemSlots.size());
        for (int i = 0; i < limit; i++) {
            int slot = itemSlots.get(i);
            if (slot >= 0 && slot < totalSlots) {
                LockedChestMenu.setLockedItem(container, slot, items.get(i));
            }
        }

        if (backSlot >= 0 && backSlot < totalSlots) {
            LockedChestMenu.setLockedItem(container, backSlot,
                    KitMenuConfig.buildButtonStack(globalPreview.backButtonMaterial(), "&eBack", List.of(),
                            viewer.registryAccess(), Items.OAK_DOOR));
            handlers.put(backSlot, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(ctx.player(), ctx.menu(), () -> {
                if (returnCategory != null && !returnCategory.isBlank()) {
                    KitListGui.open(viewer, returnCategory);
                } else {
                    KitCategoryGui.open(viewer);
                }
            }));
        }

        if (!kit.commands().isEmpty() && cmdInfoSlot >= 0 && cmdInfoSlot < totalSlots) {
            List<String> lore = new ArrayList<>();
            if (!kit.commandDescriptions().isEmpty()) {
                lore.addAll(kit.commandDescriptions());
            } else {
                lore.add("&7Includes &f" + kit.commands().size() + " &7bonus command reward(s).");
            }
            LockedChestMenu.setLockedItem(container, cmdInfoSlot,
                    KitMenuConfig.buildButtonStack(globalPreview.commandInfoMaterial(), "&bCommand Rewards", lore,
                            viewer.registryAccess(), Items.PAPER));
        }

        if (claimSlot >= 0 && claimSlot < totalSlots) {
            boolean bypassOneTime = EssentialsPermissions.hasBypass(viewer, EssentialsPermissions.KIT_BYPASS);
            boolean bypassCooldown = EssentialsPermissions.hasKitCooldownBypass(viewer);
            boolean bypassCost = EssentialsPermissions.hasKitCostBypass(viewer);
            EssentialsDatabase.KitClaimRow claim = KitService.getClaim(viewer.getUUID(), kit.id()).orElse(null);
            boolean hasPerm = KitService.hasAccess(viewer, kit);
            BigDecimal balance = BigDecimal.ZERO;
            if (kit.hasCost() && !bypassCost) {
                try {
                    BigDecimal fetched = EconomyService.getBalance(viewer.getUUID(), kit.currency());
                    balance = fetched != null ? fetched : BigDecimal.ZERO;
                } catch (RuntimeException ex) {
                    balance = BigDecimal.ZERO;
                }
            }
            KitClaimState.Evaluation eval = KitService.evaluateClaimState(
                    kit, claim, System.currentTimeMillis(), hasPerm, bypassOneTime, bypassCooldown, bypassCost, balance
            );
            List<String> claimLore = List.of(KitListGui.formatStatusBadge(eval));
            LockedChestMenu.setLockedItem(container, claimSlot,
                    KitMenuConfig.buildButtonStack(globalPreview.claimButtonMaterial(),
                            eval.isAvailable() ? "&aClaim Kit" : "&eClaim Kit", claimLore,
                            viewer.registryAccess(), Items.LIME_WOOL));
            handlers.put(claimSlot, ctx -> {
                KitService.ClaimResult result = KitService.claimKit(viewer, kit, false, bypassOneTime, bypassCooldown, bypassCost);
                KitListGui.sendClaimResultMessage(viewer, kit, result, LocaleConfig.get());
                open(viewer, kit, returnCategory);
            });
        }

        String titleTemplate = globalPreview.title().isBlank() ? "<#33CCFF>Preview: &f{kit_name}" : globalPreview.title();
        String title = KitMenuConfig.normalizeTitle(titleTemplate, Map.of(
                "kit_name", kit.displayName(),
                "kit_id", kit.id()
        ));
        LockedChestMenu.openOrRefreshReadOnly(
                viewer, "kit_preview:" + kit.id(), ColorUtils.format(title), rows, container, handlers);
    }
}
