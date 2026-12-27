package com.rarecandy.essentials.ui;

import com.rarecandy.essentials.crates.CrateDefinition;
import com.rarecandy.essentials.crates.CrateRarity;
import com.rarecandy.essentials.crates.CrateReward;
import com.rarecandy.essentials.crates.CrateRollEngine;
import com.rarecandy.essentials.kits.KitItemSerializer;
import com.rarecandy.essentials.service.CrateService;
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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class CrateEditorGui {

    private CrateEditorGui() {
    }

    public static void openSettings(ServerPlayer admin, CrateDefinition crate) {
        if (admin == null || crate == null) {
            return;
        }
        RareCandyGui gui = RareCandyGui.of(4, "<#FFAA00>Edit Crate: " + crate.id());
        gui.fillBorder(GuiItem.of(ItemBuilder.of(Items.GRAY_STAINED_GLASS_PANE).name(" ").build()));

        gui.setItem(10, GuiItem.of(
                ItemBuilder.of(crate.enabled() ? Items.LIME_DYE : Items.RED_DYE)
                        .name("&eEnabled: " + (crate.enabled() ? "&aTRUE" : "&cFALSE"))
                        .lore("&7Click to toggle crate availability.")
                        .build(),
                ctx -> {
                    CrateDefinition updated = crate.withEnabled(!crate.enabled());
                    CrateService.updateCrateAndSave(updated);
                    openSettings(admin, updated);
                }
        ));

        gui.setItem(11, GuiItem.of(
                ItemBuilder.of(Items.CLOCK)
                        .name("&bAnimation: &f" + crate.animationType().name())
                        .lore("&7Click to cycle all 7 modes.")
                        .build(),
                ctx -> {
                    CrateDefinition updated = crate.withAnimation(crate.animationType().cycleNext());
                    CrateService.updateCrateAndSave(updated);
                    openSettings(admin, updated);
                }
        ));

        gui.setItem(12, GuiItem.of(
                ItemBuilder.of(Items.TRIPWIRE_HOOK)
                        .name("&eKey Mode: &f" + crate.keyMode().name())
                        .lore("&7Click to cycle BOTH / VIRTUAL / PHYSICAL.")
                        .build(),
                ctx -> {
                    CrateDefinition updated = crate.withKeyMode(crate.keyMode().cycleNext());
                    CrateService.updateCrateAndSave(updated);
                    openSettings(admin, updated);
                }
        ));

        gui.setItem(13, GuiItem.of(
                ItemBuilder.of(KitItemSerializer.resolveIconStack(
                                crate.keyMaterial(), crate.keySnbt(), crate.keyComponents(),
                                crate.keyCustomModelData() > 0 ? crate.keyCustomModelData() : null,
                                crate.keyGlint(), admin.registryAccess(), Items.TRIPWIRE_HOOK))
                        .name("&6Set Key Item From Hand")
                        .lore("&7Current: &f" + crate.keyMaterial(),
                                "&7CustomModelData: &f" + crate.keyCustomModelData(),
                                "&eClick while holding the key item.")
                        .build(),
                ctx -> {
                    ItemStack held = admin.getMainHandItem();
                    if (held.isEmpty()) {
                        CommandHelper.sendError(admin.createCommandSourceStack(), "&cHold an item in your main hand first.");
                        return;
                    }
                    KitItemSerializer.IconCapture capture = KitItemSerializer.captureIconMeta(held, admin.registryAccess());
                    int cmdVal = capture.customModelData() != null ? capture.customModelData() : 0;
                    CrateDefinition updated = crate.withKeyMaterialAndMeta(
                            capture.iconId(), cmdVal, capture.snbt(), capture.components());
                    CrateService.updateCrateAndSave(updated);
                    CommandHelper.sendSuccess(admin.createCommandSourceStack(),
                            "&aUpdated key material to &f" + capture.iconId() + " &7(CMD=" + cmdVal + ").");
                    openSettings(admin, updated);
                }
        ));

        gui.setItem(14, GuiItem.of(
                ItemBuilder.of(Items.NETHER_STAR)
                        .name("&dPity Threshold: &f" + crate.pityThreshold())
                        .lore("&7Left: +1 | Right: -1", "&7Shift+Left: +5 | Shift+Right: -5", "&80 disables pity.")
                        .build(),
                ctx -> {
                    boolean shift = ctx.getClickType() == ClickType.QUICK_MOVE;
                    int delta = (ctx.getButton() == 1 ? -1 : 1) * (shift ? 5 : 1);
                    CrateDefinition updated = crate.withPityThreshold(Math.max(0, crate.pityThreshold() + delta));
                    CrateService.updateCrateAndSave(updated);
                    openSettings(admin, updated);
                }
        ));

        gui.setItem(15, GuiItem.of(
                ItemBuilder.of(Items.COMPASS)
                        .name("&eCooldown: &f" + crate.cooldownSeconds() + "s")
                        .lore("&7Left: +5s | Right: -5s", "&7Shift+Left: +30s | Shift+Right: -30s")
                        .build(),
                ctx -> {
                    boolean shift = ctx.getClickType() == ClickType.QUICK_MOVE;
                    int delta = (ctx.getButton() == 1 ? -5 : 5) * (shift ? 6 : 1);
                    CrateDefinition updated = crate.withCooldownSeconds(Math.max(0, crate.cooldownSeconds() + delta));
                    CrateService.updateCrateAndSave(updated);
                    openSettings(admin, updated);
                }
        ));

        gui.setItem(16, GuiItem.of(
                ItemBuilder.of(crate.hologramEnabled() ? Items.NAME_TAG : Items.BARRIER)
                        .name("&bHologram: " + (crate.hologramEnabled() ? "&aON" : "&cOFF"))
                        .lore("&7Click to toggle floating TextDisplay holograms.")
                        .build(),
                ctx -> {
                    CrateDefinition updated = crate.withHologramEnabled(!crate.hologramEnabled());
                    CrateService.updateCrateAndSave(updated);
                    openSettings(admin, updated);
                }
        ));

        gui.setItem(20, GuiItem.of(
                ItemBuilder.of(Items.CHEST)
                        .name("&a&lManage Rewards &7(" + crate.rewards().size() + ")")
                        .lore("&7Add, edit weights, rarities, items, and commands.")
                        .build(),
                ctx -> openRewards(admin, crate)
        ));

        gui.setItem(22, GuiItem.of(
                ItemBuilder.of(Items.ENDER_EYE)
                        .name("&d&lTest Spin (Free)")
                        .lore("&7Previews animation with zero key/reward cost.")
                        .build(),
                ctx -> {
                    ctx.close();
                    CrateService.openCrate(admin, crate, 1, false, null, true);
                }
        ));

        gui.setItem(24, GuiItem.of(
                ItemBuilder.of(Items.GOLDEN_APPLE)
                        .name("&eGive Self 1 Physical Key")
                        .lore("&7Quickly test crate opening in-game.")
                        .build(),
                ctx -> {
                    CrateService.givePhysicalKeys(admin, crate, 1);
                    CommandHelper.sendSuccess(admin.createCommandSourceStack(),
                            "&aGave yourself 1 physical key for &f" + crate.id() + "&a.");
                }
        ));

        gui.open(admin);
    }

    public static void openRewards(ServerPlayer admin, CrateDefinition crate) {
        if (admin == null || crate == null) {
            return;
        }
        Map<String, Double> pcts = CrateRollEngine.computePercentages(crate.rewards());
        PageableGui<CrateReward> gui = PageableGui.create(6, "<#FFAA00>Rewards: " + crate.id());
        gui.setElements(crate.rewards());
        gui.setTitleFunction((page, total) -> ColorUtils.format(
                "<#FFAA00>Rewards: " + crate.id() + " &7(" + page + "/" + total + ")"));
        gui.setPreviousButton(45, GuiItem.of(ItemBuilder.of(Items.ARROW).name("&ePrevious Page").build()));
        gui.setNextButton(53, GuiItem.of(ItemBuilder.of(Items.ARROW).name("&eNext Page").build()));

        gui.setItem(47, GuiItem.of(ItemBuilder.of(Items.BARRIER)
                .name("&cBack to Settings")
                .build(), ctx -> openSettings(admin, crate)));

        gui.setItem(49, GuiItem.of(ItemBuilder.of(Items.EMERALD)
                .name("&aAdd Held Item as Reward")
                .lore("&7Serializes main hand via lossless 1.21.1 SNBT.")
                .build(), ctx -> {
            ItemStack held = admin.getMainHandItem();
            if (held.isEmpty()) {
                CommandHelper.sendError(admin.createCommandSourceStack(), "&cHold an item in your main hand first.");
                return;
            }
            KitItemSerializer.serializeItemStack(held.copy(), admin.registryAccess()).ifPresent(snbt -> {
                String newId = nextRewardId(crate);
                String icon = KitItemSerializer.describeItemId(held);
                String label = ColorUtils.stripColors(held.getHoverName().getString());
                CrateReward reward = new CrateReward(
                        newId, "&f" + held.getCount() + "x " + label, CrateRarity.COMMON, 10.0,
                        false, false, icon, List.of(), List.of(snbt), List.of(), 0, List.of()
                );
                List<CrateReward> next = new ArrayList<>(crate.rewards());
                next.add(reward);
                CrateDefinition updated = crate.withRewards(next);
                CrateService.updateCrateAndSave(updated);
                CommandHelper.sendSuccess(admin.createCommandSourceStack(), "&aAdded reward &f" + newId + "&a.");
                openRewardDetail(admin, updated, reward);
            });
        }));

        gui.setItem(51, GuiItem.of(ItemBuilder.of(Items.PAPER)
                .name("&bAdd Empty Reward Slot")
                .lore("&7Creates a blank reward for command prizes.")
                .build(), ctx -> {
            String newId = nextRewardId(crate);
            CrateReward reward = new CrateReward(
                    newId, "&f" + newId, CrateRarity.COMMON, 10.0,
                    false, false, "minecraft:paper", List.of(), List.of(), List.of(), 0, List.of()
            );
            List<CrateReward> next = new ArrayList<>(crate.rewards());
            next.add(reward);
            CrateDefinition updated = crate.withRewards(next);
            CrateService.updateCrateAndSave(updated);
            openRewardDetail(admin, updated, reward);
        }));

        gui.setItemMapper((reward, idx) -> {
            double pct = pcts.getOrDefault(reward.id(), 0.0);
            return GuiItem.of(
                    ItemBuilder.of(KitItemSerializer.resolveIconStack(
                                    reward.icon(), reward.iconSnbt(), reward.iconComponents(),
                                    reward.iconCustomModelData(), reward.iconGlint(), admin.registryAccess(), Items.CHEST))
                            .name(reward.displayName() + " &8(" + reward.id() + ")")
                            .lore(
                                    "&7Tier: " + reward.rarity().colorCode() + reward.rarity().name(),
                                    "&7Weight: &f" + reward.weight() + " &8(" + String.format(Locale.ROOT, "%.2f%%", pct) + ")",
                                    "&7Items: &f" + reward.itemsRaw().size() + " &8| &7Commands: &b" + reward.commands().size(),
                                    "&7Broadcast: &e" + reward.broadcast(),
                                    "",
                                    "&eClick to edit reward."
                            )
                            .glint(reward.rarity().isEpicOrAbove())
                            .build(),
                    ctx -> openRewardDetail(admin, crate, reward)
            );
        });
        gui.open(admin);
    }

    public static void openRewardDetail(ServerPlayer admin, CrateDefinition crate, CrateReward reward) {
        if (admin == null || crate == null || reward == null) {
            return;
        }
        RareCandyGui gui = RareCandyGui.of(4, "<#FFAA00>Reward: " + reward.id());
        gui.fillBorder(GuiItem.of(ItemBuilder.of(Items.GRAY_STAINED_GLASS_PANE).name(" ").build()));

        gui.setItem(10, weightBtn(admin, crate, reward, -10, Items.RED_CONCRETE, "&cWeight -10"));
        gui.setItem(11, weightBtn(admin, crate, reward, -1, Items.ORANGE_CONCRETE, "&6Weight -1"));
        gui.setItem(12, GuiItem.of(ItemBuilder.of(Items.GOLD_NUGGET)
                .name("&eWeight: &f" + reward.weight())
                .lore("&7Use surrounding buttons to adjust.")
                .build()));
        gui.setItem(13, weightBtn(admin, crate, reward, 1, Items.LIME_CONCRETE, "&aWeight +1"));
        gui.setItem(14, weightBtn(admin, crate, reward, 10, Items.GREEN_CONCRETE, "&2Weight +10"));

        gui.setItem(15, GuiItem.of(ItemBuilder.of(Items.DIAMOND)
                .name("&bRarity: " + reward.rarity().colorCode() + reward.rarity().name())
                .lore("&7Click to cycle COMMON -> LEGENDARY.")
                .build(), ctx -> replaceAndOpen(admin, crate, reward.withRarity(reward.rarity().cycleNext()))));

        gui.setItem(16, GuiItem.of(ItemBuilder.of(reward.broadcast() ? Items.BELL : Items.GRAY_DYE)
                .name("&6Broadcast: " + (reward.broadcast() ? "&aON" : "&cOFF"))
                .lore("&7Click to toggle server-wide win alert.")
                .build(), ctx -> replaceAndOpen(admin, crate, reward.withBroadcast(!reward.broadcast()))));

        gui.setItem(19, GuiItem.of(ItemBuilder.of(Items.CHEST)
                .name("&aAdd Held Item")
                .lore("&7Current items: &f" + reward.itemsRaw().size())
                .build(), ctx -> {
            ItemStack held = admin.getMainHandItem();
            if (held.isEmpty()) {
                CommandHelper.sendError(admin.createCommandSourceStack(), "&cHold an item first.");
                return;
            }
            KitItemSerializer.serializeItemStack(held.copy(), admin.registryAccess()).ifPresent(snbt -> {
                List<String> next = new ArrayList<>(reward.itemsRaw());
                next.add(snbt);
                replaceAndOpen(admin, crate, reward.withItems(next));
            });
        }));

        gui.setItem(20, GuiItem.of(ItemBuilder.of(Items.ENDER_CHEST)
                .name("&bReplace Items With Inventory")
                .lore("&7Snapshots your entire inventory as SNBT.")
                .build(), ctx -> {
            List<String> inv = KitItemSerializer.serializeInventory(admin);
            replaceAndOpen(admin, crate, reward.withItems(inv));
        }));

        gui.setItem(21, GuiItem.of(ItemBuilder.of(KitItemSerializer.resolveIconStack(
                        reward.icon(), reward.iconSnbt(), reward.iconComponents(),
                        reward.iconCustomModelData(), reward.iconGlint(), admin.registryAccess(), Items.CHEST))
                .name("&eSet Icon From Held Item")
                .lore("&7Current icon: &f" + reward.icon())
                .build(), ctx -> {
            ItemStack held = admin.getMainHandItem();
            if (held.isEmpty()) {
                CommandHelper.sendError(admin.createCommandSourceStack(), "&cHold an item first.");
                return;
            }
            KitItemSerializer.IconCapture capture = KitItemSerializer.captureIconMeta(held, admin.registryAccess());
            replaceAndOpen(admin, crate, reward.withIconAndMeta(
                    capture.iconId(), capture.snbt(), capture.components(), capture.customModelData(), capture.glint()));
        }));

        gui.setItem(22, GuiItem.of(ItemBuilder.of(Items.COMMAND_BLOCK)
                .name("&dAdd Command (Chat Prompt)")
                .lore("&7Current commands: &f" + reward.commands().size(),
                        "&7Click, then type command in chat.",
                        "&7Supports {player}, {uuid}, {crate}, {reward}, {tier}.")
                .build(), ctx -> {
            CrateService.putEditorPrompt(admin.getUUID(), crate.id(), reward.id(), "command");
            ctx.close();
            CommandHelper.sendSuccess(admin.createCommandSourceStack(),
                    "&eType the reward command in chat (or &ccancel&e). Placeholders: {player}, {uuid}, {crate}, {reward}, {tier}");
        }));

        gui.setItem(23, GuiItem.of(ItemBuilder.of(Items.TNT)
                .name("&cClear Commands")
                .lore("&7Removes all " + reward.commands().size() + " command(s).")
                .build(), ctx -> replaceAndOpen(admin, crate, reward.withCommands(List.of()))));

        gui.setItem(24, GuiItem.of(ItemBuilder.of(Items.BARRIER)
                .name("&c&lDelete Reward")
                .lore("&7Permanently removes this reward.")
                .build(), ctx -> {
            List<CrateReward> next = new ArrayList<>(crate.rewards());
            next.removeIf(r -> r.id().equals(reward.id()));
            CrateDefinition updated = crate.withRewards(next);
            CrateService.updateCrateAndSave(updated);
            CommandHelper.sendSuccess(admin.createCommandSourceStack(), "&eDeleted reward &f" + reward.id() + "&e.");
            openRewards(admin, updated);
        }));

        gui.setItem(25, GuiItem.of(ItemBuilder.of(Items.ARROW)
                .name("&eBack to Rewards")
                .build(), ctx -> openRewards(admin, crate)));

        gui.open(admin);
    }

    private static GuiItem weightBtn(ServerPlayer admin, CrateDefinition crate, CrateReward reward, double delta,
                                     net.minecraft.world.item.Item icon, String name) {
        return GuiItem.of(ItemBuilder.of(icon).name(name).lore("&7Current: &f" + reward.weight()).build(),
                ctx -> replaceAndOpen(admin, crate, reward.withWeight(Math.max(0.1, reward.weight() + delta))));
    }

    private static void replaceAndOpen(ServerPlayer admin, CrateDefinition crate, CrateReward updatedReward) {
        List<CrateReward> next = new ArrayList<>();
        for (CrateReward existing : crate.rewards()) {
            next.add(existing.id().equals(updatedReward.id()) ? updatedReward : existing);
        }
        CrateDefinition updatedCrate = crate.withRewards(next);
        CrateService.updateCrateAndSave(updatedCrate);
        openRewardDetail(admin, updatedCrate, updatedReward);
    }

    private static String nextRewardId(CrateDefinition crate) {
        int i = crate.rewards().size() + 1;
        while (crate.findReward("reward_" + i) != null) {
            i++;
        }
        return "reward_" + i;
    }
}
