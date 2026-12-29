package com.rarecandy.essentials.ui;

import com.rarecandy.essentials.service.RewardService;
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
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

public final class RewardStatsGui {

    private RewardStatsGui() {
    }

    public static void open(ServerPlayer viewer) {
        if (viewer == null || viewer.hasDisconnected()) {
            return;
        }
        RewardService.loadStatsAsync().thenAccept(stats -> Scheduler.sync(() -> {
            if (viewer.hasDisconnected()) {
                return;
            }
            SimpleContainer container = new SimpleContainer(27);
            Map<Integer, Consumer<LockedChestMenu.ClickContext>> handlers = new HashMap<>();
            ItemStack border = DailyCalendarGui.blankGlass(Items.GRAY_STAINED_GLASS_PANE);
            for (int i = 0; i < 27; i++) {
                if (i < 9 || i >= 18 || (i % 9 == 0) || (i % 9 == 8)) {
                    LockedChestMenu.setLockedItem(container, i, border);
                }
            }

            LockedChestMenu.setLockedItem(container, 10,
                    ItemBuilder.of(Items.SUNFLOWER).name("&eClaims Today")
                            .lore("&f" + stats.claimsToday())
                            .build());
            LockedChestMenu.setLockedItem(container, 11,
                    ItemBuilder.of(Items.CLOCK).name("&bClaims This Week")
                            .lore("&f" + stats.claimsWeek())
                            .build());
            LockedChestMenu.setLockedItem(container, 12,
                    ItemBuilder.of(Items.EMERALD_BLOCK).name("&aAll-Time Claims")
                            .lore("&f" + stats.claimsAllTime())
                            .build());
            LockedChestMenu.setLockedItem(container, 14,
                    ItemBuilder.of(Items.BLAZE_POWDER).name("&6Active Daily Streaks")
                            .lore("&f" + stats.activeStreaks())
                            .build());
            LockedChestMenu.setLockedItem(container, 15,
                    ItemBuilder.of(Items.EXPERIENCE_BOTTLE).name("&dAverage Daily Streak")
                            .lore("&f" + String.format(Locale.ROOT, "%.2f", stats.averageStreak()) + " days")
                            .build());
            LockedChestMenu.setLockedItem(container, 16,
                    ItemBuilder.of(Items.NETHER_STAR).name("&6Top Claimed Track")
                            .lore("&f" + stats.topTrack())
                            .build());
            LockedChestMenu.setLockedItem(container, 22,
                    ItemBuilder.of(Items.OAK_DOOR).name("&eBack to Rewards Hub").build());
            handlers.put(22, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                    ctx.player(), ctx.menu(), () -> RewardsHubGui.open(viewer)));

            LockedChestMenu.openOrRefreshReadOnly(
                    viewer,
                    "rewards_stats",
                    ColorUtils.format("<#FFAA00>Reward Retention Stats"),
                    3,
                    container,
                    handlers
            );
        }));
    }
}
