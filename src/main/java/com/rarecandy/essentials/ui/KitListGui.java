package com.rarecandy.essentials.ui;

import com.rarecandy.essentials.config.LocaleConfig;
import com.rarecandy.essentials.kits.KitCategory;
import com.rarecandy.essentials.kits.KitClaimState;
import com.rarecandy.essentials.kits.KitDefinition;
import com.rarecandy.essentials.kits.KitItemSerializer;
import com.rarecandy.essentials.kits.KitMenuConfig;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.service.KitService;
import com.rarecandy.essentials.storage.EssentialsDatabase;
import com.rarecandy.essentials.ui.gui.LockedChestMenu;
import com.rarecandy.essentials.ui.gui.SeamlessConfirmGui;
import com.rarecandy.essentials.ui.gui.SeamlessMenuNavigator;
import com.rarecandy.essentials.ui.gui.SlotRangeParser;
import com.rarecandy.rarecandyapi.command.CommandHelper;
import com.rarecandy.rarecandyapi.economy.EconomyHelper;
import com.rarecandy.rarecandyapi.item.ItemBuilder;
import com.rarecandy.rarecandyapi.util.ColorUtils;
import com.rarecandy.rarecandyapi.util.TimeUtil;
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

public final class KitListGui {

    private KitListGui() {
    }

    public static void open(ServerPlayer viewer) {
        KitCategoryGui.open(viewer);
    }

    public static void open(ServerPlayer viewer, String categoryId) {
        open(viewer, categoryId, 0);
    }

    public static void open(ServerPlayer viewer, String categoryId, int requestedPage) {
        if (viewer == null) {
            return;
        }
        String normCat = KitCategory.normalizeId(categoryId);
        KitCategory cat = KitService.getCategory(normCat).orElse(null);
        String catTitle = cat != null ? cat.displayName() : normCat;
        KitMenuConfig.MenuLayout layout = KitService.getGuiLayouts().resolveCategoryLayout(normCat);
        int rows = SlotRangeParser.clampRows(layout.rows());
        int totalSlots = rows * 9;
        List<Integer> contentSlots = layout.resolveContentSlots("gui.categories." + normCat + ".content_slots");
        int pageSize = Math.max(1, contentSlots.size());

        List<KitDefinition> kits = KitService.listDefinitionsInCategory(normCat, viewer);
        int totalPages = Math.max(1, (int) Math.ceil(kits.size() / (double) pageSize));
        int page = Math.max(0, Math.min(totalPages - 1, requestedPage));
        int startIdx = page * pageSize;

        SimpleContainer container = new SimpleContainer(totalSlots);
        Map<Integer, Consumer<LockedChestMenu.ClickContext>> handlers = new HashMap<>();

        KitCategoryGui.applyFiller(container, layout, rows, viewer);
        KitCategoryGui.applyDecorationList(container, layout.decorations(), rows, viewer, "gui.categories." + normCat + ".decorations");

        long now = System.currentTimeMillis();
        boolean bypassOneTime = EssentialsPermissions.hasBypass(viewer, EssentialsPermissions.KIT_BYPASS);
        boolean bypassCooldown = EssentialsPermissions.hasKitCooldownBypass(viewer);
        boolean bypassCost = EssentialsPermissions.hasKitCostBypass(viewer);

        for (int i = 0; i < contentSlots.size(); i++) {
            int kitIdx = startIdx + i;
            if (kitIdx >= kits.size()) {
                break;
            }
            int slot = contentSlots.get(i);
            if (slot < 0 || slot >= totalSlots) {
                continue;
            }
            KitDefinition kit = kits.get(kitIdx);
            EssentialsDatabase.KitClaimRow claim = KitService.getClaim(viewer.getUUID(), kit.id()).orElse(null);
            boolean hasPerm = KitService.hasAccess(viewer, kit);
            BigDecimal balance = (kit.hasCost() && !bypassCost)
                    ? safeBalance(viewer, kit.currency())
                    : BigDecimal.ZERO;
            KitClaimState.Evaluation eval = KitService.evaluateClaimState(
                    kit, claim, now, hasPerm, bypassOneTime, bypassCooldown, bypassCost, balance
            );
            String badge = formatStatusBadge(eval);
            List<String> lore = new ArrayList<>();
            lore.add(badge);
            if (!kit.description().isEmpty()) {
                lore.addAll(kit.description());
            }
            lore.add("&7Items: &f" + kit.itemsRaw().size()
                    + (kit.commands().isEmpty() ? "" : " &7| Rewards: &b" + kit.commands().size()));
            lore.add("&7Cooldown: &f" + (kit.cooldownSeconds() > 0L
                    ? TimeUtil.formatDuration(kit.cooldownSeconds() * 1000L)
                    : (kit.oneTime() ? "one-time" : "none")));
            if (kit.hasCost()) {
                lore.add("&7Cost: &e" + formatMoney(kit.currency(), kit.cost()));
            }
            lore.add("");
            lore.add("&7Left-click: &aclaim");
            lore.add("&7Right-click: &bpreview");

            String stateIconKey = switch (eval.state()) {
                case AVAILABLE -> "available";
                case LOCKED_PERMISSION -> "no_permission";
                case ON_COOLDOWN -> "on_cooldown";
                case ONE_TIME_CLAIMED -> "one_time_claimed";
                case REQUIREMENTS_NOT_MET, INSUFFICIENT_FUNDS -> "requirements_not_met";
            };
            ItemStack iconStack = ItemBuilder.of(KitMenuConfig.resolveStateIconStack(
                            kit, stateIconKey, viewer.registryAccess(), Items.CHEST))
                    .name(kit.displayName())
                    .lore(lore)
                    .build();
            LockedChestMenu.setLockedItem(container, slot, iconStack);
            handlers.put(slot, ctx -> {
                if (ctx.button() == 1) {
                    SeamlessMenuNavigator.openOrSwapDeferred(
                            ctx.player(), ctx.menu(), () -> KitPreviewGui.open(viewer, kit, normCat));
                    return;
                }
                if (kit.hasCost() && !bypassCost && eval.isAvailable()) {
                    String priceLabel = formatMoney(kit.currency(), kit.cost());
                    ItemStack display = ItemBuilder.of(KitItemSerializer.resolveIconStack(
                                    kit.icon(), kit.iconSnbt(), kit.iconComponents(),
                                    kit.iconCustomModelData(), kit.iconGlint(), viewer.registryAccess(), Items.CHEST))
                            .name(kit.displayName())
                            .lore("&7Cost: &e" + priceLabel)
                            .build();
                    ItemStack confirm = ItemBuilder.of(Items.LIME_WOOL).name("&aConfirm Claim").build();
                    ItemStack cancel = ItemBuilder.of(Items.RED_WOOL).name("&cCancel").build();
                    SeamlessMenuNavigator.openOrSwapDeferred(
                            ctx.player(),
                            ctx.menu(),
                            () -> SeamlessConfirmGui.open(
                                    viewer,
                                    "&ePurchase " + kit.id() + "?",
                                    display,
                                    confirm,
                                    cancel,
                                    p -> {
                                        executeClaimFromGui(p, kit, bypassOneTime, bypassCooldown, bypassCost);
                                        open(p, normCat, page);
                                    },
                                    p -> open(p, normCat, page)
                            )
                    );
                    return;
                }
                executeClaimFromGui(viewer, kit, bypassOneTime, bypassCooldown, bypassCost);
                open(viewer, normCat, page);
            });
        }

        int prevSlot = layout.prevPageSlot();
        if (prevSlot >= 0 && prevSlot < totalSlots && page > 0) {
            LockedChestMenu.setLockedItem(container, prevSlot,
                    KitMenuConfig.buildButtonStack(layout.prevPageMaterial(), "&ePrevious Page", List.of(),
                            viewer.registryAccess(), Items.ARROW));
            handlers.put(prevSlot, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                    ctx.player(), ctx.menu(), () -> open(viewer, normCat, page - 1)));
        }

        int nextSlot = layout.nextPageSlot();
        if (nextSlot >= 0 && nextSlot < totalSlots && page < totalPages - 1) {
            LockedChestMenu.setLockedItem(container, nextSlot,
                    KitMenuConfig.buildButtonStack(layout.nextPageMaterial(), "&eNext Page", List.of(),
                            viewer.registryAccess(), Items.ARROW));
            handlers.put(nextSlot, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                    ctx.player(), ctx.menu(), () -> open(viewer, normCat, page + 1)));
        }

        int pageInfoSlot = layout.pageInfoSlot();
        if (pageInfoSlot >= 0 && pageInfoSlot < totalSlots) {
            LockedChestMenu.setLockedItem(container, pageInfoSlot,
                    KitMenuConfig.buildButtonStack(layout.pageInfoMaterial(), "&bPage " + (page + 1) + "/" + totalPages, List.of(),
                            viewer.registryAccess(), Items.BOOK));
        }

        int backSlot = layout.backButtonSlot();
        if (backSlot >= 0 && backSlot < totalSlots) {
            LockedChestMenu.setLockedItem(container, backSlot,
                    KitMenuConfig.buildButtonStack(layout.backButtonMaterial(), "&eBack to Categories", List.of(),
                            viewer.registryAccess(), Items.OAK_DOOR));
            handlers.put(backSlot, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                    ctx.player(), ctx.menu(), () -> KitCategoryGui.open(viewer)));
        }

        String titleTemplate = layout.title().isBlank() ? "{category_name} &7({page}/{pages})" : layout.title();
        String title = KitMenuConfig.normalizeTitle(titleTemplate, Map.of(
                "category_name", catTitle,
                "category", normCat,
                "page", String.valueOf(page + 1),
                "pages", String.valueOf(totalPages)
        ));
        LockedChestMenu.openOrRefreshReadOnly(
                viewer, "kit_list:" + normCat + ":" + page, ColorUtils.format(title), rows, container, handlers);
    }

    public static String formatStatusBadge(KitClaimState.Evaluation eval) {
        if (eval == null) {
            return "&c[LOCKED]";
        }
        return switch (eval.state()) {
            case AVAILABLE -> eval.cost().compareTo(BigDecimal.ZERO) > 0
                    ? "&e[COST: " + formatMoney(eval.currency(), eval.cost()) + "]"
                    : "&a[AVAILABLE]";
            case ON_COOLDOWN -> "&e[COOLDOWN: " + TimeUtil.formatCompact(eval.remainingSeconds() * 1000L) + "]";
            case ONE_TIME_CLAIMED -> "&c[CLAIMED]";
            case LOCKED_PERMISSION -> "&c[LOCKED]";
            case INSUFFICIENT_FUNDS -> "&c[COST: " + formatMoney(eval.currency(), eval.cost()) + "]";
            case REQUIREMENTS_NOT_MET -> "&c[REQUIREMENTS]";
        };
    }

    private static void executeClaimFromGui(
            ServerPlayer viewer,
            KitDefinition kit,
            boolean bypassOneTime,
            boolean bypassCooldown,
            boolean bypassCost
    ) {
        LocaleConfig.LocaleSnapshot locale = LocaleConfig.get();
        KitService.ClaimResult result = KitService.claimKit(viewer, kit, false, bypassOneTime, bypassCooldown, bypassCost);
        sendClaimResultMessage(viewer, kit, result, locale);
    }

    public static void sendClaimResultMessage(
            ServerPlayer player,
            KitDefinition kit,
            KitService.ClaimResult result,
            LocaleConfig.LocaleSnapshot locale
    ) {
        switch (result.outcome()) {
            case SUCCESS -> CommandHelper.sendSuccess(player.createCommandSourceStack(),
                    LocaleConfig.withPrefix(locale, LocaleConfig.render(locale.kitGivenSelf(), Map.of("name", kit.id()))));
            case DISABLED -> CommandHelper.sendError(player.createCommandSourceStack(),
                    LocaleConfig.withPrefix(locale, "&cKits are currently disabled."));
            case LOCKED_PERMISSION -> CommandHelper.sendError(player.createCommandSourceStack(),
                    LocaleConfig.withPrefix(locale, LocaleConfig.render(locale.kitNoPermission(), Map.of("name", kit.id()))));
            case ONE_TIME_CLAIMED -> CommandHelper.sendError(player.createCommandSourceStack(),
                    LocaleConfig.withPrefix(locale, LocaleConfig.render(locale.kitAlreadyClaimed(), Map.of("name", kit.id()))));
            case ON_COOLDOWN -> CommandHelper.sendError(player.createCommandSourceStack(),
                    LocaleConfig.withPrefix(locale, LocaleConfig.render(locale.kitCooldown(), Map.of(
                            "name", kit.id(),
                            "remaining", TimeUtil.formatDuration(result.remainingSeconds() * 1000L)
                    ))));
            case NO_INVENTORY_SPACE -> CommandHelper.sendError(player.createCommandSourceStack(),
                    LocaleConfig.withPrefix(locale, LocaleConfig.render(locale.kitNoSpace(), Map.of("name", kit.id()))));
            case INSUFFICIENT_FUNDS -> CommandHelper.sendError(player.createCommandSourceStack(),
                    LocaleConfig.withPrefix(locale, LocaleConfig.render(locale.kitInsufficientFunds(), Map.of(
                            "name", kit.id(),
                            "cost", formatMoney(result.currency(), result.cost())
                    ))));
            case REQUIREMENTS_NOT_MET -> CommandHelper.sendError(player.createCommandSourceStack(),
                    LocaleConfig.withPrefix(locale, "&cYou do not meet the requirements for kit '" + kit.id() + "'."));
            case PAYMENT_FAILED, DELIVERY_FAILED -> CommandHelper.sendError(player.createCommandSourceStack(),
                    LocaleConfig.withPrefix(locale, "&cFailed to deliver kit '" + kit.id() + "'. Any charge was refunded."));
        }
    }

    private static BigDecimal safeBalance(ServerPlayer player, String currency) {
        try {
            BigDecimal bal = EconomyHelper.getBalance(player.getUUID(), currency);
            return bal != null ? bal : BigDecimal.ZERO;
        } catch (Exception ex) {
            return BigDecimal.ZERO;
        }
    }

    private static String formatMoney(String currency, BigDecimal amount) {
        try {
            String formatted = EconomyHelper.format(currency, amount);
            if (formatted != null && !formatted.isBlank()) {
                return formatted;
            }
        } catch (Exception ex) {
            return amount.stripTrailingZeros().toPlainString() + " " + currency;
        }
        return amount.stripTrailingZeros().toPlainString() + " " + currency;
    }
}
