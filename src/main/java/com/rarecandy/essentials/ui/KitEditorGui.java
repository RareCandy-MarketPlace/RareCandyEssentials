package com.rarecandy.essentials.ui;

import com.rarecandy.essentials.config.LocaleConfig;
import com.rarecandy.essentials.kits.KitCategory;
import com.rarecandy.essentials.kits.KitDefinition;
import com.rarecandy.essentials.kits.KitItemSerializer;
import com.rarecandy.essentials.listener.KitListener;
import com.rarecandy.essentials.service.KitService;
import com.rarecandy.essentials.ui.gui.GuiSecurityUtil;
import com.rarecandy.essentials.ui.gui.LockedChestMenu;
import com.rarecandy.essentials.ui.gui.SeamlessConfirmGui;
import com.rarecandy.essentials.ui.gui.SeamlessMenuNavigator;
import com.rarecandy.rarecandyapi.command.CommandHelper;
import com.rarecandy.rarecandyapi.item.ItemBuilder;
import com.rarecandy.rarecandyapi.util.ColorUtils;
import com.rarecandy.rarecandyapi.util.TimeUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Unit;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

public final class KitEditorGui {

    private static final int CONTENTS_WRITABLE_SLOTS = 45;

    private KitEditorGui() {
    }

    public static void openManager(ServerPlayer admin) {
        if (admin == null) {
            return;
        }
        List<KitDefinition> kits = KitService.listAllDefinitionsSorted();
        int rows = 6;
        int totalSlots = rows * 9;
        SimpleContainer container = new SimpleContainer(totalSlots);
        Map<Integer, Consumer<LockedChestMenu.ClickContext>> handlers = new HashMap<>();

        ItemStack filler = fillerGlass();
        for (int i = 0; i < totalSlots; i++) {
            LockedChestMenu.setLockedItem(container, i, filler);
        }

        int maxShown = Math.min(kits.size(), 45);
        for (int i = 0; i < maxShown; i++) {
            KitDefinition kit = kits.get(i);
            ItemStack icon = ItemBuilder.of(KitItemSerializer.resolveIconStack(
                            kit.icon(), kit.iconSnbt(), kit.iconComponents(),
                            kit.iconCustomModelData(), kit.iconGlint(), admin.registryAccess(), Items.CHEST))
                    .name(kit.displayName() + " &8(" + kit.id() + ")")
                    .lore(
                            "&7Category: &f" + kit.category(),
                            "&7Items: &f" + kit.itemsRaw().size() + " &7| Commands: &b" + kit.commands().size(),
                            "&7Cooldown: &f" + (kit.cooldownSeconds() > 0L
                                    ? TimeUtil.formatCompact(kit.cooldownSeconds() * 1000L) : "none"),
                            "&7Preview Rows: &f" + (kit.previewRows() != null ? kit.previewRows() : "default"),
                            "",
                            "&eClick to edit this kit."
                    )
                    .build();
            LockedChestMenu.setLockedItem(container, i, icon);
            handlers.put(i, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                    ctx.player(), ctx.menu(), () -> open(admin, kit)));
        }

        LockedChestMenu.setLockedItem(container, 48,
                ItemBuilder.of(Items.EMERALD_BLOCK)
                        .name("&a&l+ Create New Kit")
                        .lore("&7Type a kit ID in chat.", "&7Captures your full current inventory.")
                        .build());
        handlers.put(48, ctx -> {
            KitListener.requestCreateKitPrompt(admin.getUUID());
            admin.closeContainer();
            CommandHelper.sendSuccess(admin.createCommandSourceStack(),
                    LocaleConfig.withPrefix(LocaleConfig.get(),
                            "&eType the new kit ID in chat (1-32 letters/numbers/_/-), or &ccancel&e."));
        });

        LockedChestMenu.setLockedItem(container, 50,
                ItemBuilder.of(Items.BARRIER).name("&cClose").build());
        handlers.put(50, ctx -> admin.closeContainer());

        LockedChestMenu.openOrRefreshReadOnly(
                admin, "kit_editor_manager", ColorUtils.format("<#FFCC00>Kits Admin Manager"), rows, container, handlers);
    }

    public static void open(ServerPlayer admin, KitDefinition kit) {
        if (admin == null || kit == null) {
            return;
        }
        int rows = 4;
        int totalSlots = rows * 9;
        SimpleContainer container = new SimpleContainer(totalSlots);
        Map<Integer, Consumer<LockedChestMenu.ClickContext>> handlers = new HashMap<>();

        ItemStack filler = fillerGlass();
        for (int i = 0; i < totalSlots; i++) {
            LockedChestMenu.setLockedItem(container, i, filler);
        }

        LockedChestMenu.setLockedItem(container, 10,
                ItemBuilder.of(Items.CHEST)
                        .name("&a&lEdit Kit Items")
                        .lore(
                                "&7Opens a 54-slot item editor grid.",
                                "&7Current items: &f" + kit.itemsRaw().size(),
                                "&7Top 45 slots writable; bottom row locked."
                        )
                        .build());
        handlers.put(10, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                ctx.player(), ctx.menu(), () -> openContentsEditor(admin, kit)));

        LockedChestMenu.setLockedItem(container, 11,
                ItemBuilder.of(KitItemSerializer.resolveIconStack(
                                kit.icon(), kit.iconSnbt(), kit.iconComponents(),
                                kit.iconCustomModelData(), kit.iconGlint(), admin.registryAccess(), Items.CHEST))
                        .name("&bSet Display Icon")
                        .lore("&7Current icon: &f" + kit.icon(), "&7Hold an item in main hand and click.")
                        .build());
        handlers.put(11, ctx -> {
            ItemStack held = admin.getMainHandItem();
            LocaleConfig.LocaleSnapshot locale = LocaleConfig.get();
            if (held.isEmpty()) {
                CommandHelper.sendError(admin.createCommandSourceStack(),
                        LocaleConfig.withPrefix(locale, "&cHold an item in your main hand first."));
                return;
            }
            KitItemSerializer.IconCapture capture = KitItemSerializer.captureIconMeta(
                    GuiSecurityUtil.stripLockedTag(held), admin.registryAccess());
            KitDefinition updated = kit.withIconAndMeta(
                    capture.iconId(), capture.snbt(), capture.components(), capture.customModelData(), capture.glint());
            KitService.updateDefinition(updated);
            CommandHelper.sendSuccess(admin.createCommandSourceStack(),
                    LocaleConfig.withPrefix(locale, "&aUpdated icon for '" + kit.id() + "' to &f" + capture.iconId() + "&a."));
            open(admin, updated);
        });

        LockedChestMenu.setLockedItem(container, 12,
                ItemBuilder.of(Items.NAME_TAG)
                        .name("&eCycle Category")
                        .lore("&7Current: &f" + kit.category(), "&7Click to cycle configured categories.")
                        .build());
        handlers.put(12, ctx -> {
            List<KitCategory> cats = KitService.listCategoriesSorted();
            if (cats.isEmpty()) {
                return;
            }
            int idx = 0;
            for (int i = 0; i < cats.size(); i++) {
                if (cats.get(i).id().equals(kit.category())) {
                    idx = (i + 1) % cats.size();
                    break;
                }
            }
            KitDefinition updated = kit.withCategory(cats.get(idx).id());
            KitService.updateDefinition(updated);
            open(admin, updated);
        });

        String rowLabel = kit.previewRows() != null ? String.valueOf(kit.previewRows()) : "default";
        LockedChestMenu.setLockedItem(container, 13,
                ItemBuilder.of(Items.PAINTING)
                        .name("&bCycle Preview Rows: &f" + rowLabel)
                        .lore("&7Cycles: default -> 1 -> 2 -> 3 -> 4 -> 5 -> 6.")
                        .build());
        handlers.put(13, ctx -> {
            Integer next = kit.previewRows() == null ? 1 : (kit.previewRows() >= 6 ? null : kit.previewRows() + 1);
            KitDefinition updated = kit.withPreviewRows(next);
            KitService.updateDefinition(updated);
            open(admin, updated);
        });

        LockedChestMenu.setLockedItem(container, 14,
                ItemBuilder.of(kit.autoArmor() ? Items.DIAMOND_CHESTPLATE : Items.LEATHER_CHESTPLATE)
                        .name("&9Auto-Armor: " + boolBadge(kit.autoArmor()))
                        .lore("&7Equips armor into empty slots.", "&7Chestplate beats Elytra.")
                        .build());
        handlers.put(14, ctx -> {
            KitDefinition updated = kit.withAutoArmor(!kit.autoArmor());
            KitService.updateDefinition(updated);
            open(admin, updated);
        });

        LockedChestMenu.setLockedItem(container, 15,
                ItemBuilder.of(kit.autoOffhand() ? Items.SHIELD : Items.GRAY_DYE)
                        .name("&9Auto-Offhand: " + boolBadge(kit.autoOffhand()))
                        .lore("&7Equips shield or totem into empty offhand.")
                        .build());
        handlers.put(15, ctx -> {
            KitDefinition updated = kit.withAutoOffhand(!kit.autoOffhand());
            KitService.updateDefinition(updated);
            open(admin, updated);
        });

        LockedChestMenu.setLockedItem(container, 16,
                ItemBuilder.of(kit.oneTime() ? Items.LIME_DYE : Items.GRAY_DYE)
                        .name("&dOne-Time: " + boolBadge(kit.oneTime()))
                        .lore("&7Click to toggle lifetime single claim.")
                        .build());
        handlers.put(16, ctx -> {
            KitDefinition updated = kit.withOneTime(!kit.oneTime());
            KitService.updateDefinition(updated);
            open(admin, updated);
        });

        LockedChestMenu.setLockedItem(container, 19,
                ItemBuilder.of(kit.dropOnFullInventory() ? Items.HOPPER : Items.BARRIER)
                        .name("&eDrop on Full Inv: " + boolBadge(kit.dropOnFullInventory()))
                        .lore("&7When ON, drops overflow at player's feet.")
                        .build());
        handlers.put(19, ctx -> {
            KitDefinition updated = kit.withDropOnFullInventory(!kit.dropOnFullInventory());
            KitService.updateDefinition(updated);
            open(admin, updated);
        });

        LockedChestMenu.setLockedItem(container, 20,
                ItemBuilder.of(Items.CLOCK)
                        .name("&eCooldown: &f" + (kit.cooldownSeconds() > 0L
                                ? TimeUtil.formatDuration(kit.cooldownSeconds() * 1000L) : "0s"))
                        .lore("&7Left: +1h | Right: -1h", "&7Shift+Left: +24h | Shift+Right: reset 0")
                        .build());
        handlers.put(20, ctx -> {
            boolean shift = ctx.clickType() == ClickType.QUICK_MOVE;
            long next = kit.cooldownSeconds();
            if (shift && ctx.button() == 1) {
                next = 0L;
            } else if (shift) {
                next += 86400L;
            } else if (ctx.button() == 1) {
                next = Math.max(0L, next - 3600L);
            } else {
                next += 3600L;
            }
            KitDefinition updated = kit.withCooldownSeconds(next);
            KitService.updateDefinition(updated);
            open(admin, updated);
        });

        LockedChestMenu.setLockedItem(container, 21,
                ItemBuilder.of(Items.GOLD_INGOT)
                        .name("&aCost: &f" + kit.cost().stripTrailingZeros().toPlainString() + " " + kit.currency())
                        .lore("&7Left: +100 | Right: -100", "&7Shift+Left: +1000 | Shift+Right: reset 0")
                        .build());
        handlers.put(21, ctx -> {
            boolean shift = ctx.clickType() == ClickType.QUICK_MOVE;
            BigDecimal next = kit.cost();
            if (shift && ctx.button() == 1) {
                next = BigDecimal.ZERO;
            } else if (shift) {
                next = next.add(BigDecimal.valueOf(1000));
            } else if (ctx.button() == 1) {
                next = next.subtract(BigDecimal.valueOf(100));
                if (next.compareTo(BigDecimal.ZERO) < 0) {
                    next = BigDecimal.ZERO;
                }
            } else {
                next = next.add(BigDecimal.valueOf(100));
            }
            KitDefinition updated = kit.withCost(next, kit.currency());
            KitService.updateDefinition(updated);
            open(admin, updated);
        });

        LockedChestMenu.setLockedItem(container, 22,
                ItemBuilder.of(Items.ENDER_EYE)
                        .name("&bPreview Kit")
                        .lore("&7Opens live preview with configured glass & rows.")
                        .build());
        handlers.put(22, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                ctx.player(), ctx.menu(), () -> KitPreviewGui.open(admin, kit, kit.category())));

        LockedChestMenu.setLockedItem(container, 23,
                ItemBuilder.of(Items.LIME_CONCRETE)
                        .name("&a&lSave & Reload")
                        .lore("&7Writes documented kits/" + kit.id() + ".toml", "&7Does not reset player cooldowns.")
                        .build());
        handlers.put(23, ctx -> {
            boolean ok = KitService.updateDefinition(kit);
            LocaleConfig.LocaleSnapshot locale = LocaleConfig.get();
            if (ok) {
                CommandHelper.sendSuccess(admin.createCommandSourceStack(),
                        LocaleConfig.withPrefix(locale, "&aSaved kits/" + kit.id() + ".toml cleanly."));
            } else {
                CommandHelper.sendError(admin.createCommandSourceStack(),
                        LocaleConfig.withPrefix(locale, "&cFailed saving kits/" + kit.id() + ".toml."));
            }
            open(admin, kit);
        });

        LockedChestMenu.setLockedItem(container, 24,
                ItemBuilder.of(Items.TNT)
                        .name("&cDelete Kit")
                        .lore("&7Permanently removes kits/" + kit.id() + ".toml.")
                        .build());
        handlers.put(24, ctx -> {
            ItemStack display = ItemBuilder.of(KitItemSerializer.resolveIconStack(
                            kit.icon(), kit.iconSnbt(), kit.iconComponents(),
                            kit.iconCustomModelData(), kit.iconGlint(), admin.registryAccess(), Items.CHEST))
                    .name(kit.displayName())
                    .build();
            ItemStack confirm = ItemBuilder.of(Items.LIME_WOOL).name("&aConfirm Delete").build();
            ItemStack cancel = ItemBuilder.of(Items.RED_WOOL).name("&cCancel").build();
            SeamlessMenuNavigator.openOrSwapDeferred(
                    ctx.player(),
                    ctx.menu(),
                    () -> SeamlessConfirmGui.open(
                            admin,
                            "&cDelete kit " + kit.id() + "?",
                            display,
                            confirm,
                            cancel,
                            p -> {
                                KitService.deleteKit(kit.id());
                                LocaleConfig.LocaleSnapshot locale = LocaleConfig.get();
                                CommandHelper.sendSuccess(p.createCommandSourceStack(),
                                        LocaleConfig.withPrefix(locale, LocaleConfig.render(locale.kitDeleted(), Map.of("name", kit.id()))));
                                openManager(p);
                            },
                            p -> open(p, kit)
                    )
            );
        });

        LockedChestMenu.setLockedItem(container, 31,
                ItemBuilder.of(Items.OAK_DOOR).name("&eBack to Kits Manager").build());
        handlers.put(31, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                ctx.player(), ctx.menu(), () -> openManager(admin)));

        LockedChestMenu.openOrRefreshReadOnly(
                admin, "kit_editor:" + kit.id(), ColorUtils.format("<#FFCC00>Edit Kit: &f" + kit.id()), rows, container, handlers);
    }

    public static void openContentsEditor(ServerPlayer admin, KitDefinition kit) {
        if (admin == null || kit == null) {
            return;
        }
        int rows = 6;
        int totalSlots = rows * 9;
        SimpleContainer container = new SimpleContainer(totalSlots);
        Set<Integer> writableSlots = new HashSet<>();
        for (int i = 0; i < CONTENTS_WRITABLE_SLOTS; i++) {
            writableSlots.add(i);
        }

        Inventory inv = admin.getInventory();
        List<ItemStack> adminSnapshot = new ArrayList<>(inv.getContainerSize());
        for (int i = 0; i < inv.getContainerSize(); i++) {
            adminSnapshot.add(inv.getItem(i).copy());
        }

        List<ItemStack> decoded = KitService.decodeKitItems(kit, admin.registryAccess());
        int prefill = 0;
        for (ItemStack decodedItem : decoded) {
            if (prefill >= CONTENTS_WRITABLE_SLOTS) {
                break;
            }
            if (!decodedItem.isEmpty() && !GuiSecurityUtil.isLocked(decodedItem)) {
                container.setItem(prefill, decodedItem);
                prefill++;
            }
        }

        ItemStack filler = fillerGlass();
        for (int i = CONTENTS_WRITABLE_SLOTS; i < totalSlots; i++) {
            LockedChestMenu.setLockedItem(container, i, filler);
        }

        Map<Integer, Consumer<LockedChestMenu.ClickContext>> handlers = new HashMap<>();

        LockedChestMenu.setLockedItem(container, 46,
                ItemBuilder.of(Items.ENDER_CHEST)
                        .name("&bImport My Full Inventory")
                        .lore("&7Copies your 36 main + 4 armor + offhand", "&7slots into this grid safely.")
                        .build());
        handlers.put(46, ctx -> {
            for (int i = 0; i < CONTENTS_WRITABLE_SLOTS; i++) {
                container.setItem(i, ItemStack.EMPTY);
            }
            int placed = 0;
            for (int i = 0; i < adminSnapshot.size() && placed < CONTENTS_WRITABLE_SLOTS; i++) {
                ItemStack snap = adminSnapshot.get(i);
                if (!snap.isEmpty() && !GuiSecurityUtil.isLocked(snap)) {
                    container.setItem(placed, snap.copy());
                    placed++;
                }
            }
            CommandHelper.sendSuccess(admin.createCommandSourceStack(),
                    LocaleConfig.withPrefix(LocaleConfig.get(),
                            "&aLoaded &f" + placed + " &aitem(s) into the grid. Click Save Items to persist."));
        });

        LockedChestMenu.setLockedItem(container, 48,
                ItemBuilder.of(Items.BARRIER)
                        .name("&cClear Grid")
                        .lore("&7Empties slots 0-44 in this editor.")
                        .build());
        handlers.put(48, ctx -> {
            for (int i = 0; i < CONTENTS_WRITABLE_SLOTS; i++) {
                container.setItem(i, ItemStack.EMPTY);
            }
        });

        LockedChestMenu.setLockedItem(container, 50,
                ItemBuilder.of(Items.EMERALD_BLOCK)
                        .name("&a&lSave Items")
                        .lore("&7Serializes slots 0-44 via ItemCodecHelper", "&7into kits/" + kit.id() + ".toml.")
                        .build());
        handlers.put(50, ctx -> {
            List<ItemStack> gridItems = new ArrayList<>();
            for (int i = 0; i < CONTENTS_WRITABLE_SLOTS; i++) {
                ItemStack stack = container.getItem(i);
                if (!stack.isEmpty() && !GuiSecurityUtil.isLocked(stack)) {
                    gridItems.add(stack.copy());
                }
            }
            int saved = KitService.setKitItemsFromStacks(kit.id(), gridItems, admin.registryAccess());
            LocaleConfig.LocaleSnapshot locale = LocaleConfig.get();
            if (saved >= 0) {
                CommandHelper.sendSuccess(admin.createCommandSourceStack(),
                        LocaleConfig.withPrefix(locale, "&aSaved &f" + saved + " &aitem(s) into kits/" + kit.id() + ".toml."));
            } else {
                CommandHelper.sendError(admin.createCommandSourceStack(),
                        LocaleConfig.withPrefix(locale, "&cFailed saving items for kit '" + kit.id() + "'."));
            }
        });

        LockedChestMenu.setLockedItem(container, 52,
                ItemBuilder.of(Items.OAK_DOOR)
                        .name("&eBack to Kit Settings")
                        .lore("&7Restores your original inventory safely.")
                        .build());
        handlers.put(52, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                ctx.player(),
                ctx.menu(),
                () -> KitService.getDefinition(kit.id()).ifPresent(updated -> open(admin, updated))
        ));

        LockedChestMenu.openWithOptions(
                admin,
                ColorUtils.format("<#FFCC00>Edit Items: &f" + kit.id()),
                rows,
                container,
                writableSlots,
                handlers,
                menu -> {
                    menu.setCarried(ItemStack.EMPTY);
                    Inventory targetInv = admin.getInventory();
                    for (int i = 0; i < adminSnapshot.size() && i < targetInv.getContainerSize(); i++) {
                        targetInv.setItem(i, adminSnapshot.get(i).copy());
                    }
                    admin.inventoryMenu.broadcastChanges();
                },
                true,
                "kit_editor_contents:" + kit.id()
        );
    }

    private static ItemStack fillerGlass() {
        ItemStack glass = new ItemStack(Items.GRAY_STAINED_GLASS_PANE);
        glass.set(DataComponents.HIDE_TOOLTIP, Unit.INSTANCE);
        glass.set(DataComponents.CUSTOM_NAME, Component.literal(" "));
        return glass;
    }

    private static String boolBadge(boolean val) {
        return val ? "&aON" : "&cOFF";
    }
}
