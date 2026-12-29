package com.rarecandy.essentials.ui;

import com.rarecandy.essentials.kits.KitItemSerializer;
import com.rarecandy.essentials.rewards.RewardTier;
import com.rarecandy.essentials.rewards.RewardTrackType;
import com.rarecandy.essentials.service.RewardService;
import com.rarecandy.essentials.ui.gui.GuiSecurityUtil;
import com.rarecandy.essentials.ui.gui.LockedChestMenu;
import com.rarecandy.essentials.ui.gui.SeamlessMenuNavigator;
import com.rarecandy.rarecandyapi.command.CommandHelper;
import com.rarecandy.rarecandyapi.item.ItemBuilder;
import com.rarecandy.rarecandyapi.util.ColorUtils;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public final class RewardEditorGui {

    private static final int PAGE_SIZE = 45;

    private RewardEditorGui() {
    }

    public static void openTrack(ServerPlayer admin, RewardTrackType track) {
        openTrack(admin, track, 0);
    }

    public static void openTrack(ServerPlayer admin, RewardTrackType track, int requestedPage) {
        if (admin == null || admin.hasDisconnected() || track == null) {
            return;
        }
        List<RewardTier> tiers = RewardService.getTiers(track);
        int rows = 6;
        int totalSlots = rows * 9;
        int totalPages = Math.max(1, (int) Math.ceil(tiers.size() / (double) PAGE_SIZE));
        int page = Math.max(0, Math.min(totalPages - 1, requestedPage));
        int startIdx = page * PAGE_SIZE;

        SimpleContainer container = new SimpleContainer(totalSlots);
        Map<Integer, Consumer<LockedChestMenu.ClickContext>> handlers = new HashMap<>();
        ItemStack footerFill = DailyCalendarGui.blankGlass(Items.GRAY_STAINED_GLASS_PANE);
        for (int i = PAGE_SIZE; i < totalSlots; i++) {
            LockedChestMenu.setLockedItem(container, i, footerFill);
        }

        for (int i = 0; i < PAGE_SIZE; i++) {
            int idx = startIdx + i;
            if (idx >= tiers.size()) {
                break;
            }
            RewardTier tier = tiers.get(idx);
            ItemStack icon = ItemBuilder.of(KitItemSerializer.resolveIconStack(
                            tier.icon(), tier.iconSnbt(), tier.iconComponents(),
                            tier.iconCustomModelData(), tier.iconGlint(), admin.registryAccess(), Items.EMERALD))
                    .name(tier.displayName() + " &8(#" + tier.day() + ")")
                    .lore(
                            "&7Items: &f" + tier.itemsRaw().size(),
                            "&7Money: &a" + tier.economyAmount().stripTrailingZeros().toPlainString() + " " + tier.currency(),
                            "&7Commands: &b" + tier.commands().size(),
                            "&7Milestone: &e" + tier.milestone(),
                            "",
                            "&eClick to edit this tier."
                    )
                    .glint(tier.milestone())
                    .build();
            LockedChestMenu.setLockedItem(container, i, icon);
            handlers.put(i, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                    ctx.player(), ctx.menu(), () -> openTier(admin, track, tier)));
        }

        if (page > 0) {
            LockedChestMenu.setLockedItem(container, 45, ItemBuilder.of(Items.ARROW).name("&ePrevious Page").build());
            handlers.put(45, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                    ctx.player(), ctx.menu(), () -> openTrack(admin, track, page - 1)));
        }
        LockedChestMenu.setLockedItem(container, 49, ItemBuilder.of(Items.EMERALD).name("&aAdd New Day/Tier")
                .lore("&7Appends day #" + (tiers.size() + 1) + " to rewards/" + track.id() + ".toml.")
                .build());
        handlers.put(49, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(ctx.player(), ctx.menu(), () -> {
            int nextDay = tiers.isEmpty() ? 1 : tiers.get(tiers.size() - 1).day() + 1;
            RewardTier created = new RewardTier(
                    nextDay,
                    "&a" + track.displayName() + " #" + nextDay,
                    "minecraft:emerald",
                    List.of("&7New reward tier!"),
                    false,
                    "",
                    RewardService.getSettings().defaultCurrency(),
                    BigDecimal.ZERO,
                    List.of(),
                    List.of(),
                    "",
                    "",
                    "",
                    "",
                    false
            );
            RewardService.updateTierAndSave(track, created);
            CommandHelper.sendSuccess(admin.createCommandSourceStack(),
                    "&aAdded " + track.id() + " tier #" + nextDay + ".");
            openTier(admin, track, created);
        }));
        if (page < totalPages - 1) {
            LockedChestMenu.setLockedItem(container, 53, ItemBuilder.of(Items.ARROW).name("&eNext Page").build());
            handlers.put(53, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                    ctx.player(), ctx.menu(), () -> openTrack(admin, track, page + 1)));
        }

        LockedChestMenu.openOrRefreshReadOnly(
                admin,
                "rewards_editor_track:" + track.id() + ":" + page,
                ColorUtils.format("<#FFCC00>Edit " + track.displayName() + " &7(" + (page + 1) + "/" + totalPages + ")"),
                rows,
                container,
                handlers
        );
    }

    public static void openTier(ServerPlayer admin, RewardTrackType track, RewardTier tier) {
        if (admin == null || admin.hasDisconnected() || track == null || tier == null) {
            return;
        }
        int rows = 4;
        SimpleContainer container = new SimpleContainer(36);
        Map<Integer, Consumer<LockedChestMenu.ClickContext>> handlers = new HashMap<>();
        ItemStack border = DailyCalendarGui.blankGlass(Items.GRAY_STAINED_GLASS_PANE);
        for (int i = 0; i < 36; i++) {
            if (i < 9 || i >= 27 || (i % 9 == 0) || (i % 9 == 8)) {
                LockedChestMenu.setLockedItem(container, i, border);
            }
        }

        LockedChestMenu.setLockedItem(container, 10,
                ItemBuilder.of(Items.CHEST).name("&aAdd Held Item")
                        .lore("&7Saves main-hand item (lossless 1.21.1 SNBT).", "&7Current items: &f" + tier.itemsRaw().size())
                        .build());
        handlers.put(10, ctx -> {
            ItemStack held = admin.getMainHandItem();
            if (held.isEmpty() || GuiSecurityUtil.isLocked(held)) {
                CommandHelper.sendError(admin.createCommandSourceStack(), "&cHold a valid item in your main hand first.");
                return;
            }
            KitItemSerializer.serializeItemStack(held.copy(), admin.registryAccess()).ifPresent(snbt -> {
                List<String> next = new ArrayList<>(tier.itemsRaw());
                next.add(snbt);
                RewardTier updated = tier.withItems(next);
                RewardService.updateTierAndSave(track, updated);
                CommandHelper.sendSuccess(admin.createCommandSourceStack(), "&aAdded held item to " + track.id() + " #" + tier.day() + ".");
                openTier(admin, track, updated);
            });
        });

        LockedChestMenu.setLockedItem(container, 11,
                ItemBuilder.of(Items.ENDER_CHEST).name("&bReplace Items With Inventory")
                        .lore("&7Snapshots your entire inventory as SNBT.")
                        .build());
        handlers.put(11, ctx -> {
            List<String> items = KitItemSerializer.serializeInventory(admin);
            RewardTier updated = tier.withItems(items);
            RewardService.updateTierAndSave(track, updated);
            CommandHelper.sendSuccess(admin.createCommandSourceStack(),
                    "&aSaved " + items.size() + " item(s) to " + track.id() + " #" + tier.day() + ".");
            openTier(admin, track, updated);
        });

        LockedChestMenu.setLockedItem(container, 12,
                ItemBuilder.of(Items.BARRIER).name("&cClear All Items")
                        .lore("&7Removes all items from this tier.")
                        .build());
        handlers.put(12, ctx -> {
            RewardTier updated = tier.withItems(List.of());
            RewardService.updateTierAndSave(track, updated);
            CommandHelper.sendSuccess(admin.createCommandSourceStack(), "&eCleared items for " + track.id() + " #" + tier.day() + ".");
            openTier(admin, track, updated);
        });

        LockedChestMenu.setLockedItem(container, 13,
                ItemBuilder.of(KitItemSerializer.resolveIconStack(
                                tier.icon(), tier.iconSnbt(), tier.iconComponents(),
                                tier.iconCustomModelData(), tier.iconGlint(), admin.registryAccess(), Items.EMERALD))
                        .name("&bSet Icon From Hand")
                        .lore("&7Current: &f" + tier.icon())
                        .build());
        handlers.put(13, ctx -> {
            ItemStack held = admin.getMainHandItem();
            if (held.isEmpty() || GuiSecurityUtil.isLocked(held)) {
                CommandHelper.sendError(admin.createCommandSourceStack(), "&cHold a valid item in your main hand first.");
                return;
            }
            KitItemSerializer.IconCapture capture = KitItemSerializer.captureIconMeta(
                    GuiSecurityUtil.stripLockedTag(held), admin.registryAccess());
            RewardTier updated = tier.withIconAndMeta(
                    capture.iconId(), capture.snbt(), capture.components(), capture.customModelData(), capture.glint());
            RewardService.updateTierAndSave(track, updated);
            CommandHelper.sendSuccess(admin.createCommandSourceStack(), "&aUpdated icon to " + capture.iconId() + ".");
            openTier(admin, track, updated);
        });

        LockedChestMenu.setLockedItem(container, 14,
                ItemBuilder.of(tier.milestone() ? Items.NETHER_STAR : Items.GRAY_DYE).name("&6Toggle Milestone")
                        .lore("&7Current: &f" + tier.milestone())
                        .build());
        handlers.put(14, ctx -> {
            RewardTier updated = tier.withMilestone(!tier.milestone());
            RewardService.updateTierAndSave(track, updated);
            CommandHelper.sendSuccess(admin.createCommandSourceStack(), "&aSet milestone=" + updated.milestone() + ".");
            openTier(admin, track, updated);
        });

        LockedChestMenu.setLockedItem(container, 15,
                ItemBuilder.of(Items.GOLD_INGOT).name("&aMoney: +" + tier.economyAmount().stripTrailingZeros().toPlainString())
                        .lore("&7Left-click: &a+500", "&7Right-click: &c-500", "&7Shift-click: &a+5000")
                        .build());
        handlers.put(15, ctx -> {
            BigDecimal delta = ctx.clickType() == ClickType.QUICK_MOVE
                    ? BigDecimal.valueOf(5000)
                    : (ctx.button() == 1 ? BigDecimal.valueOf(-500) : BigDecimal.valueOf(500));
            BigDecimal next = tier.economyAmount().add(delta);
            if (next.compareTo(BigDecimal.ZERO) < 0) {
                next = BigDecimal.ZERO;
            }
            RewardTier updated = tier.withEconomyAmount(next);
            RewardService.updateTierAndSave(track, updated);
            openTier(admin, track, updated);
        });

        LockedChestMenu.setLockedItem(container, 16,
                ItemBuilder.of(Items.COMMAND_BLOCK).name("&dConsole Commands (" + tier.commands().size() + ")")
                        .lore("&7Left-click: add command via chat.", "&7Right-click: remove last command.")
                        .build());
        handlers.put(16, ctx -> {
            if (ctx.button() == 1) {
                if (tier.commands().isEmpty()) {
                    CommandHelper.sendError(admin.createCommandSourceStack(), "&eNo commands to remove.");
                    return;
                }
                List<String> next = new ArrayList<>(tier.commands());
                String removed = next.remove(next.size() - 1);
                RewardTier updated = tier.withCommands(next);
                RewardService.updateTierAndSave(track, updated);
                CommandHelper.sendSuccess(admin.createCommandSourceStack(), "&eRemoved command: &f" + removed);
                openTier(admin, track, updated);
                return;
            }
            RewardService.setEditorPrompt(admin.getUUID(), new RewardService.EditorPrompt(track, tier.day(), "command"));
            admin.closeContainer();
            CommandHelper.sendSuccess(admin.createCommandSourceStack(),
                    "&eType the console command in chat (supports {player}, {uuid}, {day}, {streak}, {track}). Type 'cancel' to abort.");
        });

        LockedChestMenu.setLockedItem(container, 31,
                ItemBuilder.of(Items.OAK_DOOR).name("&eBack to " + track.displayName() + " List").build());
        handlers.put(31, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                ctx.player(), ctx.menu(), () -> openTrack(admin, track)));

        LockedChestMenu.openOrRefreshReadOnly(
                admin,
                "rewards_editor_tier:" + track.id() + ":" + tier.day(),
                ColorUtils.format("<#FFCC00>Edit " + track.id() + " #" + tier.day()),
                rows,
                container,
                handlers
        );
    }
}
