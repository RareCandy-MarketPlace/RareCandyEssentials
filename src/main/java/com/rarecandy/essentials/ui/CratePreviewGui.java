package com.rarecandy.essentials.ui;

import com.rarecandy.essentials.crates.CrateDefinition;
import com.rarecandy.essentials.crates.CrateReward;
import com.rarecandy.essentials.crates.CrateRollEngine;
import com.rarecandy.essentials.kits.KitItemSerializer;
import com.rarecandy.essentials.service.CrateService;
import com.rarecandy.rarecandyapi.gui.GuiItem;
import com.rarecandy.rarecandyapi.gui.PageableGui;
import com.rarecandy.rarecandyapi.item.ItemBuilder;
import com.rarecandy.rarecandyapi.util.ColorUtils;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class CratePreviewGui {

    private CratePreviewGui() {
    }

    public static void open(ServerPlayer player, CrateDefinition crate) {
        if (player == null || crate == null) {
            return;
        }
        int rows = Math.max(3, Math.min(6, crate.previewRows()));
        Map<String, Double> pcts = CrateRollEngine.computePercentages(crate.rewards());
        Map<String, Integer> wins = CrateService.getCachedWinCounts(player.getUUID(), crate.id());
        int virt = CrateService.getVirtualKeys(player.getUUID(), crate.id());
        int phys = CrateService.countPhysicalKeys(player, crate.id());
        int pity = CrateService.getPityCounter(player.getUUID(), crate.id());

        PageableGui<CrateReward> gui = PageableGui.create(rows, crate.displayName() + " &8Preview");
        gui.setElements(crate.rewards());
        gui.setTitleFunction((page, total) -> ColorUtils.format(
                crate.displayName() + " &8(" + page + "/" + total + ")"));

        int bottomStart = (rows - 1) * 9;
        gui.setPreviousButton(bottomStart, GuiItem.of(ItemBuilder.of(Items.ARROW).name("&ePrevious Page").build()));
        gui.setNextButton(bottomStart + 8, GuiItem.of(ItemBuilder.of(Items.ARROW).name("&eNext Page").build()));

        gui.setItem(bottomStart + 2, GuiItem.of(ItemBuilder.of(Items.OAK_DOOR)
                .name("&eBack to Crates Hub")
                .build(), ctx -> com.rarecandy.essentials.ui.gui.LockedChestMenu.runDeferred(
                        player, () -> CratesHubGui.open(player))));

        List<String> infoLore = new ArrayList<>();
        infoLore.add("&7Virtual Keys: &a" + virt);
        infoLore.add("&7Physical Keys: &e" + phys);
        infoLore.add("&7Animation: &b" + crate.animationType().name());
        infoLore.add(crate.pityThreshold() > 0
                ? "&7Pity Counter: &d" + pity + "/" + crate.pityThreshold()
                : "&7Pity Counter: &8Disabled");
        if (!crate.milestones().isEmpty()) {
            infoLore.add("&7Milestones:");
            for (com.rarecandy.essentials.crates.CrateMilestone ms : crate.milestones()) {
                infoLore.add("&8 - &e" + ms.opensRequired() + " opens" + (ms.repeatable() ? " (repeat)" : "") + ": &f" + ms.displayName());
            }
        }
        gui.setItem(bottomStart + 4, GuiItem.of(ItemBuilder.of(Items.BOOK)
                .name("&eCrate Info")
                .lore(infoLore)
                .build()));

        gui.setItem(bottomStart + 6, GuiItem.of(ItemBuilder.of(Items.EMERALD)
                .name("&a&lOpen Crate")
                .lore("&7Keys available: &e" + (virt + phys), "&aClick to spin!")
                .glint(virt + phys > 0)
                .build(), ctx -> com.rarecandy.essentials.ui.gui.LockedChestMenu.runDeferred(player, () -> {
                    ctx.close();
                    CrateService.openCrate(player, crate, 1, false, null, false);
                })));

        gui.setItemMapper((reward, idx) -> {
            double pct = pcts.getOrDefault(reward.id(), 0.0);
            String pctText = String.format(Locale.ROOT, "%.2f%%", pct);
            net.minecraft.world.item.ItemStack iconStack = KitItemSerializer.resolveIconStack(
                    reward.icon(), reward.iconSnbt(), reward.iconComponents(),
                    reward.iconCustomModelData(), reward.iconGlint(), player.registryAccess(), Items.CHEST);
            List<String> lore = new ArrayList<>();
            lore.add("&7Tier: " + reward.rarity().colorCode() + reward.rarity().name());
            lore.add("&7Chance: &e" + pctText + " &8(weight " + reward.weight() + ")");
            if (reward.maxWinsPerPlayer() > 0) {
                int won = wins.getOrDefault(reward.id(), 0);
                lore.add("&7Win Limit: &f" + won + "/" + reward.maxWinsPerPlayer());
            }
            if (reward.broadcast()) {
                lore.add("&6Broadcasts to server on win!");
            }
            if (!reward.lore().isEmpty()) {
                lore.add("");
                lore.addAll(reward.lore());
            }
            return GuiItem.of(ItemBuilder.of(iconStack)
                    .name(reward.displayName())
                    .lore(lore)
                    .glint(reward.rarity().isEpicOrAbove() || Boolean.TRUE.equals(reward.iconGlint()))
                    .build());
        });
        gui.open(player);
    }
}
