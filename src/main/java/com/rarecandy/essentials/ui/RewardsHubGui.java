package com.rarecandy.essentials.ui;

import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.rewards.RewardConfigStore;
import com.rarecandy.essentials.rewards.RewardPolicy;
import com.rarecandy.essentials.rewards.RewardTrackType;
import com.rarecandy.essentials.service.RewardService;
import com.rarecandy.essentials.ui.gui.LockedChestMenu;
import com.rarecandy.essentials.ui.gui.SeamlessMenuNavigator;
import com.rarecandy.rarecandyapi.item.ItemBuilder;
import com.rarecandy.rarecandyapi.util.ColorUtils;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public final class RewardsHubGui {

    private static final String MENU_TAG = "rewards_hub";

    private RewardsHubGui() {
    }

    public static void open(ServerPlayer player) {
        if (player == null || player.hasDisconnected()) {
            return;
        }
        long now = System.currentTimeMillis();
        int rows = 3;
        SimpleContainer container = new SimpleContainer(27);
        Map<Integer, Consumer<LockedChestMenu.ClickContext>> handlers = new HashMap<>();

        ItemStack border = DailyCalendarGui.blankGlass(Items.GRAY_STAINED_GLASS_PANE);
        for (int i = 0; i < 27; i++) {
            if (i < 9 || i >= 18 || (i % 9 == 0) || (i % 9 == 8)) {
                LockedChestMenu.setLockedItem(container, i, border);
            }
        }

        placeTrackCard(container, handlers, 11, player, RewardTrackType.DAILY, Items.CHEST, "&a&lDaily Rewards", now,
                () -> DailyCalendarGui.open(player));
        placeTrackCard(container, handlers, 13, player, RewardTrackType.WEEKLY, Items.ENDER_CHEST, "&b&lWeekly Rewards", now,
                () -> TrackRewardGui.open(player, RewardTrackType.WEEKLY));
        placeTrackCard(container, handlers, 15, player, RewardTrackType.MONTHLY, Items.NETHER_STAR, "&d&lMonthly Rewards", now,
                () -> TrackRewardGui.open(player, RewardTrackType.MONTHLY));

        LockedChestMenu.setLockedItem(container, 21,
                ItemBuilder.of(Items.GOLD_INGOT).name("&6&lStreak Leaderboard")
                        .lore("&7View top 10 players by streak.")
                        .build());
        handlers.put(21, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                ctx.player(), ctx.menu(), () -> RewardLeaderboardGui.open(player)));

        if (EssentialsPermissions.hasBypass(player, EssentialsPermissions.REWARDS_STATS)) {
            LockedChestMenu.setLockedItem(container, 23,
                    ItemBuilder.of(Items.BOOK).name("&e&lAdmin Retention Stats")
                            .lore("&7View claim volume and streak metrics.")
                            .build());
            handlers.put(23, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                    ctx.player(), ctx.menu(), () -> RewardStatsGui.open(player)));
        }

        LockedChestMenu.openOrRefreshReadOnly(
                player,
                MENU_TAG,
                ColorUtils.format("<#FFAA00>Rewards Hub"),
                rows,
                container,
                handlers
        );
    }

    private static void placeTrackCard(
            SimpleContainer container,
            Map<Integer, Consumer<LockedChestMenu.ClickContext>> handlers,
            int slot,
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
        LockedChestMenu.setLockedItem(container, slot, builder.build());
        handlers.put(slot, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(ctx.player(), ctx.menu(), onClick));
    }
}
