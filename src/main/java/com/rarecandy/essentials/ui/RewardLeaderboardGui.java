package com.rarecandy.essentials.ui;

import com.rarecandy.essentials.rewards.RewardTrackType;
import com.rarecandy.essentials.service.RewardService;
import com.rarecandy.essentials.storage.EssentialsDatabase;
import com.rarecandy.essentials.ui.gui.LockedChestMenu;
import com.rarecandy.essentials.ui.gui.SeamlessMenuNavigator;
import com.rarecandy.rarecandyapi.item.ItemBuilder;
import com.rarecandy.rarecandyapi.scheduler.Scheduler;
import com.rarecandy.rarecandyapi.util.ColorUtils;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

public final class RewardLeaderboardGui {

    private static final int[] SLOTS = {10, 11, 12, 13, 14, 15, 16, 20, 21, 22};

    private RewardLeaderboardGui() {
    }

    public static void open(ServerPlayer viewer) {
        if (viewer == null || viewer.hasDisconnected()) {
            return;
        }
        RewardService.loadTopFreshAsync(RewardTrackType.DAILY, 10).thenAccept(rows -> Scheduler.sync(() -> {
            if (viewer.hasDisconnected()) {
                return;
            }
            SimpleContainer container = new SimpleContainer(36);
            Map<Integer, Consumer<LockedChestMenu.ClickContext>> handlers = new HashMap<>();
            ItemStack border = DailyCalendarGui.blankGlass(Items.GRAY_STAINED_GLASS_PANE);
            for (int i = 0; i < 36; i++) {
                if (i < 9 || i >= 27 || (i % 9 == 0) || (i % 9 == 8)) {
                    LockedChestMenu.setLockedItem(container, i, border);
                }
            }

            if (rows.isEmpty()) {
                LockedChestMenu.setLockedItem(container, 13,
                        ItemBuilder.of(Items.PAPER).name("&7No streak records yet.")
                                .lore("&7Claim /daily to appear here!")
                                .build());
            } else {
                for (int i = 0; i < rows.size() && i < SLOTS.length; i++) {
                    EssentialsDatabase.RewardProgressRow row = rows.get(i);
                    String name = resolveName(viewer, row.uuid());
                    LockedChestMenu.setLockedItem(container, SLOTS[i],
                            ItemBuilder.playerHead(row.uuid(), name)
                                    .name("&6#" + (i + 1) + " &f" + name)
                                    .lore(
                                            "&7Current Streak: &a" + row.currentStreak(),
                                            "&7Best Streak: &e" + row.bestStreak(),
                                            "&7Total Claims: &f" + row.totalClaims()
                                    )
                                    .build());
                }
            }

            LockedChestMenu.setLockedItem(container, 31,
                    ItemBuilder.of(Items.OAK_DOOR).name("&eBack to Rewards Hub").build());
            handlers.put(31, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                    ctx.player(), ctx.menu(), () -> RewardsHubGui.open(viewer)));

            LockedChestMenu.openOrRefreshReadOnly(
                    viewer,
                    "rewards_leaderboard",
                    ColorUtils.format("<#FFCC00>Daily Streak Leaderboard"),
                    4,
                    container,
                    handlers
            );
        }));
    }

    private static String resolveName(ServerPlayer viewer, UUID uuid) {
        if (viewer.getServer() != null) {
            ServerPlayer online = viewer.getServer().getPlayerList().getPlayer(uuid);
            if (online != null) {
                return online.getGameProfile().getName();
            }
            if (viewer.getServer().getProfileCache() != null) {
                var cached = viewer.getServer().getProfileCache().get(uuid);
                if (cached.isPresent() && cached.get().getName() != null) {
                    return cached.get().getName();
                }
            }
        }
        return uuid.toString().substring(0, 8);
    }
}
