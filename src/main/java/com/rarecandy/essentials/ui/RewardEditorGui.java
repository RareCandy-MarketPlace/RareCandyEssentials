package com.rarecandy.essentials.ui;

import com.rarecandy.essentials.kits.KitItemSerializer;
import com.rarecandy.essentials.rewards.RewardTier;
import com.rarecandy.essentials.rewards.RewardTrackType;
import com.rarecandy.essentials.service.RewardService;
import com.rarecandy.rarecandyapi.command.CommandHelper;
import com.rarecandy.rarecandyapi.gui.GuiItem;
import com.rarecandy.rarecandyapi.gui.PageableGui;
import com.rarecandy.rarecandyapi.gui.RareCandyGui;
import com.rarecandy.rarecandyapi.item.ItemBuilder;
import com.rarecandy.rarecandyapi.util.ColorUtils;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

public final class RewardEditorGui {

    private RewardEditorGui() {
    }

    public static void openTrack(ServerPlayer admin, RewardTrackType track) {
        if (admin == null || track == null) {
            return;
        }
        List<RewardTier> tiers = RewardService.getTiers(track);
        PageableGui<RewardTier> gui = PageableGui.create(6, "<#FFCC00>Edit " + track.displayName() + " Rewards");
        gui.setElements(tiers);
        gui.setTitleFunction((page, total) -> ColorUtils.format(
                "<#FFCC00>Edit " + track.displayName() + " &7(" + page + "/" + total + ")"));
        gui.setPreviousButton(45, GuiItem.of(ItemBuilder.of(Items.ARROW).name("&ePrevious Page").build()));
        gui.setNextButton(53, GuiItem.of(ItemBuilder.of(Items.ARROW).name("&eNext Page").build()));
        gui.setItem(49, GuiItem.of(ItemBuilder.of(Items.EMERALD).name("&aAdd New Day/Tier")
                        .lore("&7Appends day #" + (tiers.size() + 1) + " to rewards/" + track.id() + ".toml.")
                        .build(),
                ctx -> {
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

        gui.setItemMapper((tier, idx) -> GuiItem.of(
                ItemBuilder.of(KitItemSerializer.resolveIconStack(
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
                        .build(),
                ctx -> openTier(admin, track, tier)
        ));
        gui.open(admin);
    }

    public static void openTier(ServerPlayer admin, RewardTrackType track, RewardTier tier) {
        if (admin == null || track == null || tier == null) {
            return;
        }
        RareCandyGui gui = RareCandyGui.of(4, "<#FFCC00>Edit " + track.id() + " #" + tier.day());
        gui.fillBorder(GuiItem.of(ItemBuilder.of(Items.GRAY_STAINED_GLASS_PANE).name(" ").build()));

        gui.setItem(10, GuiItem.of(
                ItemBuilder.of(Items.CHEST).name("&aAdd Held Item")
                        .lore("&7Saves main-hand item (lossless 1.21.1 SNBT).", "&7Current items: &f" + tier.itemsRaw().size())
                        .build(),
                ctx -> {
                    ItemStack held = admin.getMainHandItem();
                    if (held.isEmpty()) {
                        CommandHelper.sendError(admin.createCommandSourceStack(), "&cHold an item in your main hand first.");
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
                }));

        gui.setItem(11, GuiItem.of(
                ItemBuilder.of(Items.ENDER_CHEST).name("&bReplace Items With Inventory")
                        .lore("&7Snapshots your entire inventory as SNBT.")
                        .build(),
                ctx -> {
                    List<String> items = KitItemSerializer.serializeInventory(admin);
                    RewardTier updated = tier.withItems(items);
                    RewardService.updateTierAndSave(track, updated);
                    CommandHelper.sendSuccess(admin.createCommandSourceStack(),
                            "&aSaved " + items.size() + " item(s) to " + track.id() + " #" + tier.day() + ".");
                    openTier(admin, track, updated);
                }));

        gui.setItem(12, GuiItem.of(
                ItemBuilder.of(Items.BARRIER).name("&cClear All Items")
                        .lore("&7Removes all items from this tier.")
                        .build(),
                ctx -> {
                    RewardTier updated = tier.withItems(List.of());
                    RewardService.updateTierAndSave(track, updated);
                    CommandHelper.sendSuccess(admin.createCommandSourceStack(), "&eCleared items for " + track.id() + " #" + tier.day() + ".");
                    openTier(admin, track, updated);
                }));

        gui.setItem(13, GuiItem.of(
                ItemBuilder.of(KitItemSerializer.resolveIconStack(
                                tier.icon(), tier.iconSnbt(), tier.iconComponents(),
                                tier.iconCustomModelData(), tier.iconGlint(), admin.registryAccess(), Items.EMERALD))
                        .name("&bSet Icon From Hand")
                        .lore("&7Current: &f" + tier.icon())
                        .build(),
                ctx -> {
                    ItemStack held = admin.getMainHandItem();
                    if (held.isEmpty()) {
                        CommandHelper.sendError(admin.createCommandSourceStack(), "&cHold an item in your main hand first.");
                        return;
                    }
                    KitItemSerializer.IconCapture capture = KitItemSerializer.captureIconMeta(held, admin.registryAccess());
                    RewardTier updated = tier.withIconAndMeta(
                            capture.iconId(), capture.snbt(), capture.components(), capture.customModelData(), capture.glint());
                    RewardService.updateTierAndSave(track, updated);
                    CommandHelper.sendSuccess(admin.createCommandSourceStack(), "&aUpdated icon to " + capture.iconId() + ".");
                    openTier(admin, track, updated);
                }));

        gui.setItem(14, GuiItem.of(
                ItemBuilder.of(tier.milestone() ? Items.NETHER_STAR : Items.GRAY_DYE).name("&6Toggle Milestone")
                        .lore("&7Current: &f" + tier.milestone())
                        .build(),
                ctx -> {
                    RewardTier updated = tier.withMilestone(!tier.milestone());
                    RewardService.updateTierAndSave(track, updated);
                    CommandHelper.sendSuccess(admin.createCommandSourceStack(), "&aSet milestone=" + updated.milestone() + ".");
                    openTier(admin, track, updated);
                }));

        gui.setItem(15, GuiItem.of(
                ItemBuilder.of(Items.GOLD_INGOT).name("&aMoney: +" + tier.economyAmount().stripTrailingZeros().toPlainString())
                        .lore("&7Left-click: &a+500", "&7Right-click: &c-500", "&7Shift-click: &a+5000")
                        .build(),
                ctx -> {
                    BigDecimal delta = ctx.getClickType() == ClickType.QUICK_MOVE
                            ? BigDecimal.valueOf(5000)
                            : (ctx.getButton() == 1 ? BigDecimal.valueOf(-500) : BigDecimal.valueOf(500));
                    BigDecimal next = tier.economyAmount().add(delta);
                    if (next.compareTo(BigDecimal.ZERO) < 0) {
                        next = BigDecimal.ZERO;
                    }
                    RewardTier updated = tier.withEconomyAmount(next);
                    RewardService.updateTierAndSave(track, updated);
                    openTier(admin, track, updated);
                }));

        gui.setItem(16, GuiItem.of(
                ItemBuilder.of(Items.COMMAND_BLOCK).name("&dConsole Commands (" + tier.commands().size() + ")")
                        .lore("&7Left-click: add command via chat.", "&7Right-click: remove last command.")
                        .build(),
                ctx -> {
                    if (ctx.getButton() == 1) {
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
                }));

        gui.setItem(31, GuiItem.of(ItemBuilder.of(Items.OAK_DOOR).name("&eBack to " + track.displayName() + " List").build(),
                ctx -> openTrack(admin, track)));

        gui.open(admin);
    }
}
