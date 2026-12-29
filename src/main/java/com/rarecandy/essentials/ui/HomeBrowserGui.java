package com.rarecandy.essentials.ui;

import com.rarecandy.essentials.config.LocaleConfig;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.service.HomeService;
import com.rarecandy.essentials.service.TeleportService;
import com.rarecandy.essentials.storage.StoredLocation;
import com.rarecandy.essentials.ui.gui.LockedChestMenu;
import com.rarecandy.essentials.ui.gui.SeamlessConfirmGui;
import com.rarecandy.essentials.ui.gui.SeamlessMenuNavigator;
import com.rarecandy.rarecandyapi.command.CommandHelper;
import com.rarecandy.rarecandyapi.item.ItemBuilder;
import com.rarecandy.rarecandyapi.util.ColorUtils;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public final class HomeBrowserGui {

    private static final int PAGE_SIZE = 45;

    public record HomeEntry(String name, StoredLocation location) {
    }

    private HomeBrowserGui() {
    }

    public static Item iconForWorld(String worldId) {
        if (worldId == null) {
            return Items.GRASS_BLOCK;
        }
        String lower = worldId.toLowerCase();
        if (lower.contains("nether")) {
            return Items.NETHERRACK;
        }
        if (lower.contains("the_end") || lower.endsWith(":end")) {
            return Items.END_STONE;
        }
        if (lower.contains("ultra")) {
            return Items.PURPUR_BLOCK;
        }
        return Items.GRASS_BLOCK;
    }

    public static void open(ServerPlayer viewer) {
        open(viewer, 0);
    }

    public static void open(ServerPlayer viewer, int requestedPage) {
        if (viewer == null || viewer.hasDisconnected()) {
            return;
        }
        boolean canUseBed = EssentialsPermissions.has(viewer, EssentialsPermissions.CMD_HOME_BED);
        Map<String, StoredLocation> homes = HomeService.filterVisibleHomes(HomeService.getHomes(viewer.getUUID()), canUseBed);
        List<HomeEntry> entries = new ArrayList<>();
        for (Map.Entry<String, StoredLocation> e : homes.entrySet()) {
            entries.add(new HomeEntry(e.getKey(), e.getValue()));
        }
        entries.sort(Comparator.comparing(HomeEntry::name));

        int totalPages = Math.max(1, (int) Math.ceil(entries.size() / (double) PAGE_SIZE));
        int page = Math.max(0, Math.min(totalPages - 1, requestedPage));
        int startIdx = page * PAGE_SIZE;

        SimpleContainer container = new SimpleContainer(54);
        Map<Integer, Consumer<LockedChestMenu.ClickContext>> handlers = new HashMap<>();
        ItemStack footerFill = DailyCalendarGui.blankGlass(Items.GRAY_STAINED_GLASS_PANE);
        for (int i = PAGE_SIZE; i < 54; i++) {
            LockedChestMenu.setLockedItem(container, i, footerFill);
        }

        for (int i = 0; i < PAGE_SIZE; i++) {
            int idx = startIdx + i;
            if (idx >= entries.size()) {
                break;
            }
            HomeEntry entry = entries.get(idx);
            StoredLocation loc = entry.location();
            ItemStack item = ItemBuilder.of(iconForWorld(loc.worldId()))
                    .name("&e" + entry.name())
                    .lore(
                            "&7World: &f" + loc.worldId(),
                            "&7Coords: &f" + loc.formatX() + ", " + loc.formatY() + ", " + loc.formatZ(),
                            "&7Left-click: &ateleport",
                            "&7Right-click: &cdelete"
                    )
                    .build();
            LockedChestMenu.setLockedItem(container, i, item);
            handlers.put(i, ctx -> {
                if (ctx.button() == 1) {
                    ItemStack display = ItemBuilder.of(iconForWorld(loc.worldId())).name("&e" + entry.name()).build();
                    ItemStack confirm = ItemBuilder.of(Items.LIME_WOOL).name("&aConfirm Delete").build();
                    ItemStack cancel = ItemBuilder.of(Items.RED_WOOL).name("&cCancel").build();
                    SeamlessMenuNavigator.openOrSwapDeferred(
                            ctx.player(),
                            ctx.menu(),
                            () -> SeamlessConfirmGui.open(
                                    viewer,
                                    "&cDelete home " + entry.name() + "?",
                                    display,
                                    confirm,
                                    cancel,
                                    p -> {
                                        LocaleConfig.LocaleSnapshot locale = LocaleConfig.get();
                                        if (HomeService.deleteHome(p.getUUID(), entry.name())) {
                                            CommandHelper.sendSuccess(p.createCommandSourceStack(),
                                                    LocaleConfig.withPrefix(locale, LocaleConfig.render(locale.homeDeleted(), Map.of("name", entry.name()))));
                                        }
                                        open(p, page);
                                    },
                                    p -> open(p, page)
                            )
                    );
                    return;
                }
                viewer.closeContainer();
                TeleportService.requestTeleport(viewer, loc, false, true, () -> {
                    LocaleConfig.LocaleSnapshot locale = LocaleConfig.get();
                    CommandHelper.sendSuccess(viewer.createCommandSourceStack(),
                            LocaleConfig.withPrefix(locale, LocaleConfig.render(locale.homeTeleport(), Map.of("name", entry.name()))));
                });
            });
        }

        if (page > 0) {
            LockedChestMenu.setLockedItem(container, 45, ItemBuilder.of(Items.ARROW).name("&ePrevious Page").build());
            handlers.put(45, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                    ctx.player(), ctx.menu(), () -> open(viewer, page - 1)));
        }
        LockedChestMenu.setLockedItem(container, 49, ItemBuilder.of(Items.BOOK).name("&bPage " + (page + 1) + "/" + totalPages).build());
        if (page < totalPages - 1) {
            LockedChestMenu.setLockedItem(container, 53, ItemBuilder.of(Items.ARROW).name("&eNext Page").build());
            handlers.put(53, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                    ctx.player(), ctx.menu(), () -> open(viewer, page + 1)));
        }

        LockedChestMenu.openOrRefreshReadOnly(
                viewer,
                "homes_browser:" + page,
                ColorUtils.format("<#33CCFF>Homes &7(" + (page + 1) + "/" + totalPages + ")"),
                6,
                container,
                handlers
        );
    }
}
