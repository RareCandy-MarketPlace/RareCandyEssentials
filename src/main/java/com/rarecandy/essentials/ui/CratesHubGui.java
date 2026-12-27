package com.rarecandy.essentials.ui;

import com.rarecandy.essentials.crates.CrateDefinition;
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

public final class CratesHubGui {

    private CratesHubGui() {
    }

    public static void open(ServerPlayer player) {
        if (player == null) {
            return;
        }
        List<CrateDefinition> crates = CrateService.getAllCrates();
        PageableGui<CrateDefinition> gui = PageableGui.create(6, "<#FFAA00>Server Crates");
        gui.setElements(crates);
        gui.setTitleFunction((page, total) -> ColorUtils.format(
                "<#FFAA00>Server Crates &7(" + page + "/" + total + ")"));
        gui.setPreviousButton(45, GuiItem.of(ItemBuilder.of(Items.ARROW).name("&ePrevious Page").build()));
        gui.setNextButton(53, GuiItem.of(ItemBuilder.of(Items.ARROW).name("&eNext Page").build()));

        gui.setItem(49, GuiItem.of(ItemBuilder.of(Items.TRIPWIRE_HOOK)
                .name("&e&lYour Total Keys")
                .lore(
                        "&7Virtual Keys: &a" + CrateService.getTotalVirtualKeys(player.getUUID()),
                        "&7Total Opened: &f" + CrateService.getTotalOpens(player.getUUID()),
                        "",
                        "&7Left-click a crate to open.",
                        "&7Right-click a crate to preview."
                )
                .build()));

        gui.setItemMapper((crate, idx) -> {
            int virt = CrateService.getVirtualKeys(player.getUUID(), crate.id());
            int phys = CrateService.countPhysicalKeys(player, crate.id());
            int pity = CrateService.getPityCounter(player.getUUID(), crate.id());
            net.minecraft.world.item.ItemStack iconStack = KitItemSerializer.resolveIconStack(
                    crate.keyMaterial(), crate.keySnbt(), crate.keyComponents(),
                    crate.keyCustomModelData() > 0 ? crate.keyCustomModelData() : null,
                    crate.keyGlint(), player.registryAccess(), Items.TRIPWIRE_HOOK);
            List<String> lore = new ArrayList<>();
            lore.add("&7Status: " + (crate.enabled() ? "&aEnabled" : "&cDisabled"));
            lore.add("&7Animation: &b" + crate.animationType().name());
            lore.add("&7Key Mode: &e" + crate.keyMode().name());
            lore.add("&7Virtual Keys: &a" + virt + " &8| &7Physical Keys: &e" + phys);
            if (crate.pityThreshold() > 0) {
                lore.add("&7Pity Progress: &d" + pity + "/" + crate.pityThreshold());
            }
            lore.add("&7Rewards: &f" + crate.rewards().size());
            lore.add("");
            lore.add("&aLeft-Click: &7Open crate");
            lore.add("&eRight-Click: &7Preview rewards");
            return GuiItem.of(
                    ItemBuilder.of(iconStack)
                            .name(crate.displayName())
                            .lore(lore)
                            .glint(virt + phys > 0)
                            .build(),
                    ctx -> com.rarecandy.essentials.ui.gui.LockedChestMenu.runDeferred(player, () -> {
                        if (ctx.getButton() == 1) {
                            CratePreviewGui.open(player, crate);
                        } else {
                            ctx.close();
                            CrateService.openCrate(player, crate, 1, false, null, false);
                        }
                    })
            );
        });
        gui.open(player);
    }
}
