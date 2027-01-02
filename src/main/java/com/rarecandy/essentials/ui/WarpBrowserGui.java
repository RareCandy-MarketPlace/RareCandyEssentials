package com.rarecandy.essentials.ui;

import com.rarecandy.essentials.config.LocaleConfig;
import com.rarecandy.essentials.service.TeleportService;
import com.rarecandy.essentials.service.WarpService;
import com.rarecandy.essentials.storage.StoredLocation;
import com.rarecandy.essentials.ui.gui.LockedChestMenu;
import com.rarecandy.essentials.ui.gui.SeamlessMenuNavigator;
import com.rarecandy.essentials.command.CommandHelper;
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
import java.util.Optional;
import java.util.function.Consumer;

public final class WarpBrowserGui {

    private static final int PAGE_SIZE = 45;

    public record WarpEntry(String name, StoredLocation location) {
    }

    private WarpBrowserGui() {
    }

    public static void open(ServerPlayer viewer) {
        open(viewer, 0);
    }

    public static void open(ServerPlayer viewer, int requestedPage) {
        if (viewer == null || viewer.hasDisconnected()) {
            return;
        }
        List<String> names = WarpService.listAccessibleWarpNames(viewer);
        List<WarpEntry> entries = new ArrayList<>();
        for (String name : names) {
            Optional<StoredLocation> locOpt = WarpService.getWarp(name);
            locOpt.ifPresent(loc -> entries.add(new WarpEntry(name, loc)));
        }

        int totalPages = Math.max(1, (int) Math.ceil(entries.size() / (double) PAGE_SIZE));
        int page = Math.max(0, Math.min(totalPages - 1, requestedPage));
        int startIdx = page * PAGE_SIZE;

        SimpleContainer container = new SimpleContainer(54);
        Map<Integer, Consumer<LockedChestMenu.ClickContext>> handlers = new HashMap<>();
        ItemStack footerFill = DailyCalendarGui.blankGlass(Items.GRAY_STAINED_GLASS_PANE);
        for (int i = PAGE_SIZE; i < 54; i++) {
            LockedChestMenu.setLockedItem(container, i, footerFill);
        }

        if (entries.isEmpty()) {
            ItemStack empty = ItemBuilder.of(Items.COMPASS)
                    .name("&cNo Warps Available")
                    .lore("&7Ask an admin to run &f/setwarp <name>&7.")
                    .build();
            LockedChestMenu.setLockedItem(container, 22, empty);
        }

        for (int i = 0; i < PAGE_SIZE; i++) {
            int idx = startIdx + i;
            if (idx >= entries.size()) {
                break;
            }
            WarpEntry entry = entries.get(idx);
            StoredLocation loc = entry.location();
            ItemStack item = ItemBuilder.of(HomeBrowserGui.iconForWorld(loc.worldId()))
                    .name("&e" + entry.name())
                    .lore(
                            "&7World: &f" + loc.worldId(),
                            "&7Coords: &f" + loc.formatX() + ", " + loc.formatY() + ", " + loc.formatZ(),
                            "&7Click: &ateleport"
                    )
                    .build();
            LockedChestMenu.setLockedItem(container, i, item);
            handlers.put(i, ctx -> {
                viewer.closeContainer();
                TeleportService.requestTeleport(viewer, loc, false, true, () -> {
                    LocaleConfig.LocaleSnapshot locale = LocaleConfig.get();
                    CommandHelper.sendSuccess(viewer.createCommandSourceStack(),
                            LocaleConfig.withPrefix(locale, LocaleConfig.render(locale.warpTeleportSelf(), Map.of("name", entry.name()))));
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
                "warps_browser:" + page,
                ColorUtils.format("<#33CCFF>Warps &7(" + (page + 1) + "/" + totalPages + ")"),
                6,
                container,
                handlers
        );
    }
}
