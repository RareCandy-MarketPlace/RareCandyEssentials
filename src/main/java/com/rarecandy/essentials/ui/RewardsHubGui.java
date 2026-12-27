package com.rarecandy.essentials.ui;

import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.rewards.RewardConfigStore;
import com.rarecandy.essentials.rewards.RewardPolicy;
import com.rarecandy.essentials.rewards.RewardTrackType;
import com.rarecandy.essentials.service.RewardService;
import com.rarecandy.rarecandyapi.gui.GuiItem;
import com.rarecandy.rarecandyapi.gui.RareCandyGui;
import com.rarecandy.rarecandyapi.item.ItemBuilder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

public final class RewardsHubGui {

    private RewardsHubGui() {
    }

    public static void open(ServerPlayer player) {
        if (player == null) {
            return;
        }
        long now = System.currentTimeMillis();
        RareCandyGui gui = RareCandyGui.of(3, "<#FFAA00>Rewards Hub");
        gui.fillBorder(GuiItem.of(ItemBuilder.of(Items.GRAY_STAINED_GLASS_PANE).name(" ").build()));

        gui.setItem(11, buildTrackCard(player, RewardTrackType.DAILY, Items.CHEST, "&a&lDaily Rewards", now,
                () -> DailyCalendarGui.open(player)));
        gui.setItem(13, buildTrackCard(player, RewardTrackType.WEEKLY, Items.ENDER_CHEST, "&b&lWeekly Rewards", now,
                () -> TrackRewardGui.open(player, RewardTrackType.WEEKLY)));
        gui.setItem(15, buildTrackCard(player, RewardTrackType.MONTHLY, Items.NETHER_STAR, "&d&lMonthly Rewards", now,
                () -> TrackRewardGui.open(player, RewardTrackType.MONTHLY)));

        gui.setItem(21, GuiItem.of(
                ItemBuilder.of(Items.GOLD_INGOT).name("&6&lStreak Leaderboard")
                        .lore("&7View top 10 players by streak.")
                        .build(),
                ctx -> com.rarecandy.essentials.ui.gui.LockedChestMenu.runDeferred(
                        player, () -> RewardLeaderboardGui.open(player))
        ));

        if (EssentialsPermissions.hasBypass(player, EssentialsPermissions.REWARDS_STATS)) {
            gui.setItem(23, GuiItem.of(
                    ItemBuilder.of(Items.BOOK).name("&e&lAdmin Retention Stats")
                            .lore("&7View claim volume and streak metrics.")
                            .build(),
                    ctx -> com.rarecandy.essentials.ui.gui.LockedChestMenu.runDeferred(
                            player, () -> RewardStatsGui.open(player))
            ));
        }

        gui.open(player);
    }

    private static GuiItem buildTrackCard(
            ServerPlayer player,
            RewardTrackType track,
            Item icon,
            String title,
            long now,
            Runnable onClick
    ) {
        RewardConfigStore.TrackSettings ts = RewardService.getSettings().track(track);
        RewardPolicy.ProgressState state = RewardService.getProgress(player.getUUID(), track);
        RewardPolicy.StatusEvaluation eval = RewardService.evaluateForPlayer(player, track, now);

        List<String> lore = new ArrayList<>();
        lore.add("&7Current Streak: &e" + state.currentStreak() + " &8(Best: " + state.bestStreak() + ")");
        lore.add("&7Total Claims: &f" + state.totalClaims());
        lore.add("&7Reset Mode: &f" + ts.resetMode().name().toLowerCase());
        lore.add("");
        switch (eval.status()) {
            case READY -> lore.add("&a&lREADY TO CLAIM! &7Click to open.");
            case ON_COOLDOWN -> lore.add("&eNext claim in &f" + RewardPolicy.formatCountdown(eval.remainingCooldownMs()));
            case PLAYTIME_LOCKED -> lore.add("&cPlay &f" + RewardPolicy.formatCountdown(eval.remainingPlaytimeMs()) + " &cmore to unlock.");
            case PERMISSION_LOCKED -> lore.add("&cLocked: missing tier permission.");
            case TRACK_DISABLED -> lore.add("&8Currently disabled.");
        }

        ItemBuilder builder = ItemBuilder.of(icon).name(title).lore(lore);
        if (eval.isReady()) {
            builder.glint(true);
        }
        return GuiItem.of(builder.build(), ctx -> com.rarecandy.essentials.ui.gui.LockedChestMenu.runDeferred(player, onClick));
    }
}
