package com.rarecandy.essentials.ui;

import com.rarecandy.essentials.service.RewardService;
import com.rarecandy.rarecandyapi.gui.GuiItem;
import com.rarecandy.rarecandyapi.gui.RareCandyGui;
import com.rarecandy.rarecandyapi.item.ItemBuilder;
import com.rarecandy.rarecandyapi.scheduler.Scheduler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import java.util.Locale;

public final class RewardStatsGui {

    private RewardStatsGui() {
    }

    public static void open(ServerPlayer viewer) {
        if (viewer == null) {
            return;
        }
        RewardService.loadStatsAsync().thenAccept(stats -> Scheduler.sync(() -> {
            if (viewer.hasDisconnected()) {
                return;
            }
            RareCandyGui gui = RareCandyGui.of(3, "<#FFAA00>Reward Retention Stats");
            gui.fillBorder(GuiItem.of(ItemBuilder.of(Items.GRAY_STAINED_GLASS_PANE).name(" ").build()));

            gui.setItem(10, GuiItem.of(
                    ItemBuilder.of(Items.SUNFLOWER).name("&eClaims Today")
                            .lore("&f" + stats.claimsToday())
                            .build()
            ));
            gui.setItem(11, GuiItem.of(
                    ItemBuilder.of(Items.CLOCK).name("&bClaims This Week")
                            .lore("&f" + stats.claimsWeek())
                            .build()
            ));
            gui.setItem(12, GuiItem.of(
                    ItemBuilder.of(Items.EMERALD_BLOCK).name("&aAll-Time Claims")
                            .lore("&f" + stats.claimsAllTime())
                            .build()
            ));
            gui.setItem(14, GuiItem.of(
                    ItemBuilder.of(Items.BLAZE_POWDER).name("&6Active Daily Streaks")
                            .lore("&f" + stats.activeStreaks())
                            .build()
            ));
            gui.setItem(15, GuiItem.of(
                    ItemBuilder.of(Items.EXPERIENCE_BOTTLE).name("&dAverage Daily Streak")
                            .lore("&f" + String.format(Locale.ROOT, "%.2f", stats.averageStreak()) + " days")
                            .build()
            ));
            gui.setItem(16, GuiItem.of(
                    ItemBuilder.of(Items.NETHER_STAR).name("&6Top Claimed Track")
                            .lore("&f" + stats.topTrack())
                            .build()
            ));
            gui.setItem(22, GuiItem.of(ItemBuilder.of(Items.OAK_DOOR).name("&eBack to Rewards Hub").build(),
                    ctx -> RewardsHubGui.open(viewer)));

            gui.open(viewer);
        }));
    }
}
