package com.rarecandy.essentials.ui;

import com.rarecandy.essentials.service.AfkService;
import com.rarecandy.essentials.service.InventoryInspectionService;
import com.rarecandy.essentials.service.JailService;
import com.rarecandy.essentials.service.PunishmentService;
import com.rarecandy.essentials.service.TeleportService;
import com.rarecandy.essentials.service.VanishService;
import com.rarecandy.essentials.ui.gui.LockedChestMenu;
import com.rarecandy.essentials.ui.gui.SeamlessMenuNavigator;
import com.rarecandy.rarecandyapi.command.CommandHelper;
import com.rarecandy.rarecandyapi.item.ItemBuilder;
import com.rarecandy.rarecandyapi.util.ColorUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public final class StaffPlayerBrowserGui {

    private static final int PAGE_SIZE = 45;

    private StaffPlayerBrowserGui() {
    }

    public static void open(ServerPlayer viewer) {
        open(viewer, 0);
    }

    public static void open(ServerPlayer viewer, int requestedPage) {
        if (viewer == null || viewer.hasDisconnected() || viewer.getServer() == null) {
            return;
        }
        MinecraftServer server = viewer.getServer();
        List<ServerPlayer> players = new ArrayList<>(server.getPlayerList().getPlayers());
        players.sort(Comparator.comparing(p -> p.getGameProfile().getName().toLowerCase()));
        long now = System.currentTimeMillis();

        int totalPages = Math.max(1, (int) Math.ceil(players.size() / (double) PAGE_SIZE));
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
            if (idx >= players.size()) {
                break;
            }
            ServerPlayer target = players.get(idx);
            String name = target.getGameProfile().getName();
            boolean afk = AfkService.isAfk(target.getUUID());
            boolean vanished = VanishService.isVanished(target.getUUID());
            boolean muted = PunishmentService.getActiveMute(target.getUUID(), now).isPresent();
            boolean jailed = JailService.isJailed(target.getUUID());
            StringBuilder tags = new StringBuilder();
            if (afk) {
                tags.append("[AFK] ");
            }
            if (vanished) {
                tags.append("[VANISH] ");
            }
            if (muted) {
                tags.append("[MUTED] ");
            }
            if (jailed) {
                tags.append("[JAILED]");
            }
            String tagLine = tags.isEmpty() ? "Normal" : tags.toString().trim();
            ItemStack head = ItemBuilder.of(Items.PLAYER_HEAD)
                    .name("&e" + name)
                    .lore(
                            "&7Status: &f" + tagLine,
                            "&7World: &f" + target.serverLevel().dimension().location().getPath(),
                            "&7Left-click: &ateleport",
                            "&7Right-click: &binvsee",
                            "&7Shift-click: &ewhois"
                    )
                    .build();
            LockedChestMenu.setLockedItem(container, i, head);
            handlers.put(i, ctx -> {
                if (target.hasDisconnected()) {
                    CommandHelper.sendError(viewer.createCommandSourceStack(), "&cPlayer is no longer online.");
                    viewer.closeContainer();
                    return;
                }
                if (ctx.clickType() == ClickType.QUICK_MOVE) {
                    viewer.closeContainer();
                    CommandHelper.sendSuccess(viewer.createCommandSourceStack(),
                            "&b[Whois] &f" + name + " &7| World: &f" + target.serverLevel().dimension().location()
                                    + " &7| Status: &f" + tagLine + " &7| Ping: &f" + target.connection.latency() + "ms");
                    return;
                }
                if (ctx.button() == 1) {
                    SeamlessMenuNavigator.openOrSwapDeferred(
                            ctx.player(), ctx.menu(), () -> InventoryInspectionService.tryOpenInvsee(viewer, name));
                    return;
                }
                viewer.closeContainer();
                TeleportService.executeTeleportNow(viewer, TeleportService.captureLocation(target), true, true, () ->
                        CommandHelper.sendSuccess(viewer.createCommandSourceStack(), "&aTeleported to &f" + name + "&a."));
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
                "staff_browser:" + page,
                ColorUtils.format("<#33CCFF>Staff GUI &7(" + (page + 1) + "/" + totalPages + ")"),
                6,
                container,
                handlers
        );
    }
}
