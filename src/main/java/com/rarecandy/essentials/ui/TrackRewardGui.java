package com.rarecandy.essentials.ui;

import com.rarecandy.essentials.kits.KitItemSerializer;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.rewards.RewardConfigStore;
import com.rarecandy.essentials.rewards.RewardPolicy;
import com.rarecandy.essentials.rewards.RewardTier;
import com.rarecandy.essentials.rewards.RewardTrackType;
import com.rarecandy.essentials.service.RewardService;
import com.rarecandy.essentials.ui.gui.LockedChestMenu;
import com.rarecandy.essentials.ui.gui.SeamlessMenuNavigator;
import com.rarecandy.rarecandyapi.command.CommandHelper;
import com.rarecandy.rarecandyapi.item.ItemBuilder;
import com.rarecandy.rarecandyapi.util.ColorUtils;
import com.rarecandy.rarecandyapi.util.TimeUtil;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public final class TrackRewardGui {

    private TrackRewardGui() {
    }

    public static List<Integer> spacedSlotsForCount(int count) {
        return switch (count) {
            case 1 -> List.of(13);
            case 2 -> List.of(12, 14);
            case 3 -> List.of(11, 13, 15);
            case 4 -> List.of(10, 12, 14, 16);
            default -> DailyCalendarGui.SPACED_CONTENT_SLOTS;
        };
    }

    public static void open(ServerPlayer player, RewardTrackType track) {
        open(player, track, 0);
    }

    public static void open(ServerPlayer player, RewardTrackType track, int requestedPage) {
        if (player == null || player.hasDisconnected() || track == null) {
            return;
        }
        if (track == RewardTrackType.DAILY) {
            DailyCalendarGui.open(player, requestedPage);
            return;
        }
        long now = System.currentTimeMillis();
        RewardConfigStore.TrackSettings ts = RewardService.getSettings().track(track);
        List<RewardTier> tiers = RewardService.getTiers(track);
        RewardPolicy.ProgressState state = RewardService.getProgress(player.getUUID(), track);
        boolean resetBypass = EssentialsPermissions.hasBypass(player, EssentialsPermissions.REWARDS_RESET_BYPASS);
        int nextDay = RewardPolicy.previewNextDay(
                state, tiers.size(), ts.loopAfterFinalDay(), ts.streakResetMs(), resetBypass, now
        );
        RewardPolicy.StatusEvaluation eval = RewardService.evaluateForPlayer(player, track, now);
        long windowPlaytimeMs = RewardService.getEffectivePlaytimeMs(player.getUUID(), track, now);
        String windowLabel = switch (ts.playtimeMode()) {
            case DAY_AFTER_RESET -> "Today (post-reset)";
            case SINCE_RESET_CAPPED -> "Since reset";
            case LIFETIME -> "Total playtime";
        };
        List<String> infoLore = new ArrayList<>();
        infoLore.add("&7Current Streak: &e" + state.currentStreak());
        infoLore.add("&7Best Streak: &6" + state.bestStreak());
        infoLore.add("&7Total Claims: &f" + state.totalClaims());
        infoLore.add("&7" + windowLabel + ": &b" + TimeUtil.formatCompact(windowPlaytimeMs)
                + (ts.minPlaytimeMinutes() > 0 ? " &8/ " + ts.minPlaytimeMinutes() + "m" : ""));
        infoLore.add(eval.isReady()
                ? "&aStatus: Ready to claim!"
                : "&eStatus: " + statusText(eval));
        ItemStack infoClock = ItemBuilder.of(Items.CLOCK).name("&6&lYour Progress").lore(infoLore).build();
        ItemStack backBtn = ItemBuilder.of(Items.OAK_DOOR).name("&eBack to Rewards Hub").build();
        String baseTitle = track == RewardTrackType.WEEKLY ? "<#55FFFF>&lWeekly Rewards" : "<#FF55FF>&lMonthly Rewards";
        ItemStack border = DailyCalendarGui.blankGlass(Items.BLACK_STAINED_GLASS_PANE);
        ItemStack fill = DailyCalendarGui.blankGlass(Items.GRAY_STAINED_GLASS_PANE);

        if (tiers.size() > 4) {
            int rows = 6;
            int totalSlots = rows * 9;
            int pageSize = DailyCalendarGui.SPACED_CONTENT_SLOTS.size();
            int totalPages = Math.max(1, (int) Math.ceil(tiers.size() / (double) pageSize));
            int page = Math.max(0, Math.min(totalPages - 1, requestedPage));
            int startIdx = page * pageSize;

            SimpleContainer container = new SimpleContainer(totalSlots);
            Map<Integer, Consumer<LockedChestMenu.ClickContext>> handlers = new HashMap<>();
            for (int i = 0; i < totalSlots; i++) {
                boolean isBorder = i < 9 || i >= 45 || (i % 9 == 0) || (i % 9 == 8);
                LockedChestMenu.setLockedItem(container, i, isBorder ? border : fill);
            }
            for (int i = 0; i < pageSize; i++) {
                int idx = startIdx + i;
                if (idx >= tiers.size()) {
                    break;
                }
                int slot = DailyCalendarGui.SPACED_CONTENT_SLOTS.get(i);
                placeTierItem(container, handlers, slot, player, track, tiers.get(idx), nextDay, state, ts, resetBypass, eval, now, page);
            }
            if (page > 0) {
                LockedChestMenu.setLockedItem(container, 45, ItemBuilder.of(Items.ARROW).name("&ePrevious Page").build());
                handlers.put(45, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                        ctx.player(), ctx.menu(), () -> open(player, track, page - 1)));
            }
            LockedChestMenu.setLockedItem(container, 48, backBtn);
            handlers.put(48, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                    ctx.player(), ctx.menu(), () -> RewardsHubGui.open(player)));
            LockedChestMenu.setLockedItem(container, 49, infoClock);
            if (page < totalPages - 1) {
                LockedChestMenu.setLockedItem(container, 53, ItemBuilder.of(Items.ARROW).name("&eNext Page").build());
                handlers.put(53, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                        ctx.player(), ctx.menu(), () -> open(player, track, page + 1)));
            }
            LockedChestMenu.openOrRefreshReadOnly(
                    player,
                    "rewards_track:" + track.id() + ":" + page,
                    ColorUtils.format(baseTitle + " &7(" + (page + 1) + "/" + totalPages + ")"),
                    rows,
                    container,
                    handlers
            );
            return;
        }

        int rows = 3;
        SimpleContainer container = new SimpleContainer(27);
        Map<Integer, Consumer<LockedChestMenu.ClickContext>> handlers = new HashMap<>();
        for (int i = 0; i < 27; i++) {
            boolean isBorder = i < 9 || i >= 18 || (i % 9 == 0) || (i % 9 == 8);
            LockedChestMenu.setLockedItem(container, i, isBorder ? border : fill);
        }
        List<Integer> slots = spacedSlotsForCount(tiers.size());
        for (int i = 0; i < tiers.size() && i < slots.size(); i++) {
            placeTierItem(container, handlers, slots.get(i), player, track, tiers.get(i), nextDay, state, ts, resetBypass, eval, now, 0);
        }
        LockedChestMenu.setLockedItem(container, 4, infoClock);
        LockedChestMenu.setLockedItem(container, 22, backBtn);
        handlers.put(22, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                ctx.player(), ctx.menu(), () -> RewardsHubGui.open(player)));
        LockedChestMenu.openOrRefreshReadOnly(
                player,
                "rewards_track:" + track.id() + ":0",
                ColorUtils.format(baseTitle),
                rows,
                container,
                handlers
        );
    }

    private static void placeTierItem(
            SimpleContainer container,
            Map<Integer, Consumer<LockedChestMenu.ClickContext>> handlers,
            int slot,
            ServerPlayer player,
            RewardTrackType track,
            RewardTier tier,
            int nextDay,
            RewardPolicy.ProgressState state,
            RewardConfigStore.TrackSettings ts,
            boolean resetBypass,
            RewardPolicy.StatusEvaluation eval,
            long now,
            int page
    ) {
        boolean isNext = tier.day() == nextDay;
        boolean readyNow = isNext && eval.isReady();
        RewardPolicy.StreakEvaluation se = RewardPolicy.evaluateEffectiveStreak(
                state.currentStreak(), state.lastClaimAt(), ts.streakResetMs(), resetBypass, now
        );
        boolean claimed = state.totalClaims() > 0 && !se.wasReset() && tier.day() < nextDay;

        ItemStack iconStack = claimed
                ? new ItemStack(Items.LIME_STAINED_GLASS_PANE)
                : KitItemSerializer.resolveIconStack(
                        tier.icon(), tier.iconSnbt(), tier.iconComponents(),
                        tier.iconCustomModelData(), tier.iconGlint(), player.registryAccess(), Items.EMERALD);
        List<String> lore = new ArrayList<>();
        if (claimed) {
            lore.add("&a[CLAIMED]");
        } else if (readyNow) {
            lore.add("&a&l[READY TO CLAIM]");
        } else if (isNext && eval.status() == RewardPolicy.ClaimStatus.ON_COOLDOWN) {
            lore.add("&eNext claim in &f" + RewardPolicy.formatCountdown(eval.remainingCooldownMs()));
        } else if (isNext && eval.status() == RewardPolicy.ClaimStatus.PLAYTIME_LOCKED) {
            lore.add("&cNeed &f" + RewardPolicy.formatCountdown(eval.remainingPlaytimeMs()) + " &cmore playtime.");
        } else if (tier.milestone()) {
            lore.add("&6[MILESTONE TIER]");
        } else {
            lore.add("&7[LOCKED]");
        }
        lore.addAll(tier.lore());
        if (tier.economyAmount().compareTo(BigDecimal.ZERO) > 0) {
            lore.add("&7Money: &a+" + tier.economyAmount().stripTrailingZeros().toPlainString() + " " + tier.currency());
        }
        if (!tier.itemsRaw().isEmpty()) {
            lore.add("&7Items: &f" + tier.itemsRaw().size());
        }
        if (!tier.commands().isEmpty()) {
            lore.add("&7Bonus Commands: &b" + tier.commands().size());
        }

        ItemBuilder builder = ItemBuilder.of(iconStack).name(tier.displayName()).lore(lore);
        if (readyNow || (!claimed && tier.milestone())) {
            builder.glint(true);
        }
        LockedChestMenu.setLockedItem(container, slot, builder.build());
        handlers.put(slot, ctx -> {
            if (!readyNow) {
                if (isNext) {
                    CommandHelper.sendError(player.createCommandSourceStack(), "&e" + statusText(eval));
                }
                return;
            }
            RewardService.ClaimResponse res = RewardService.claim(player, track);
            if (res.ok()) {
                CommandHelper.sendSuccess(player.createCommandSourceStack(), "&a" + res.message());
            } else {
                CommandHelper.sendError(player.createCommandSourceStack(), "&c" + res.message());
            }
            open(player, track, page);
        });
    }

    private static String statusText(RewardPolicy.StatusEvaluation eval) {
        return switch (eval.status()) {
            case READY -> "Ready!";
            case ON_COOLDOWN -> "Next claim in " + RewardPolicy.formatCountdown(eval.remainingCooldownMs());
            case PLAYTIME_LOCKED -> "Need " + RewardPolicy.formatCountdown(eval.remainingPlaytimeMs()) + " more playtime";
            case PERMISSION_LOCKED -> "Missing permission";
            case TRACK_DISABLED -> "Track disabled";
        };
    }
}
