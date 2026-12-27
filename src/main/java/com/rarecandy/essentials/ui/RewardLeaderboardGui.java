package com.rarecandy.essentials.ui;

import com.rarecandy.essentials.rewards.RewardTrackType;
import com.rarecandy.essentials.service.RewardService;
import com.rarecandy.essentials.storage.EssentialsDatabase;
import com.rarecandy.rarecandyapi.gui.GuiItem;
import com.rarecandy.rarecandyapi.gui.RareCandyGui;
import com.rarecandy.rarecandyapi.item.ItemBuilder;
import com.rarecandy.rarecandyapi.scheduler.Scheduler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import java.util.List;
import java.util.UUID;

public final class RewardLeaderboardGui {

    private static final int[] SLOTS = {10, 11, 12, 13, 14, 15, 16, 20, 21, 22};

    private RewardLeaderboardGui() {
    }

    public static void open(ServerPlayer viewer) {
        if (viewer == null) {
            return;
        }
        RewardService.loadTopFreshAsync(RewardTrackType.DAILY, 10).thenAccept(rows -> Scheduler.sync(() -> {
            if (viewer.hasDisconnected()) {
                return;
            }
            RareCandyGui gui = RareCandyGui.of(4, "<#FFCC00>Daily Streak Leaderboard");
            gui.fillBorder(GuiItem.of(ItemBuilder.of(Items.GRAY_STAINED_GLASS_PANE).name(" ").build()));

            if (rows.isEmpty()) {
                gui.setItem(13, GuiItem.of(
                        ItemBuilder.of(Items.PAPER).name("&7No streak records yet.")
                                .lore("&7Claim /daily to appear here!")
                                .build()
                ));
            } else {
                for (int i = 0; i < rows.size() && i < SLOTS.length; i++) {
                    EssentialsDatabase.RewardProgressRow row = rows.get(i);
                    String name = resolveName(viewer, row.uuid());
                    gui.setItem(SLOTS[i], GuiItem.of(
                            ItemBuilder.playerHead(row.uuid(), name)
                                    .name("&6#" + (i + 1) + " &f" + name)
                                    .lore(
                                            "&7Current Streak: &a" + row.currentStreak(),
                                            "&7Best Streak: &e" + row.bestStreak(),
                                            "&7Total Claims: &f" + row.totalClaims()
                                    )
                                    .build()
                    ));
                }
            }

            gui.setItem(31, GuiItem.of(ItemBuilder.of(Items.OAK_DOOR).name("&eBack to Rewards Hub").build(),
                    ctx -> RewardsHubGui.open(viewer)));
            gui.open(viewer);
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
