package com.rarecandy.essentials.ui;

import com.rarecandy.essentials.kits.KitItemSerializer;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.rewards.RewardConfigStore;
import com.rarecandy.essentials.rewards.RewardPolicy;
import com.rarecandy.essentials.rewards.RewardTier;
import com.rarecandy.essentials.rewards.RewardTrackType;
import com.rarecandy.essentials.service.RewardService;
import com.rarecandy.rarecandyapi.command.CommandHelper;
import com.rarecandy.rarecandyapi.gui.GuiItem;
import com.rarecandy.rarecandyapi.gui.PageableGui;
import com.rarecandy.rarecandyapi.gui.RareCandyGui;
import com.rarecandy.rarecandyapi.item.ItemBuilder;
import com.rarecandy.rarecandyapi.util.ColorUtils;
import com.rarecandy.rarecandyapi.util.TimeUtil;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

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
        if (player == null || track == null) {
            return;
        }
        if (track == RewardTrackType.DAILY) {
            DailyCalendarGui.open(player);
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
        GuiItem infoClock = GuiItem.of(ItemBuilder.of(Items.CLOCK).name("&6&lYour Progress").lore(infoLore).build());
        GuiItem backBtn = GuiItem.of(ItemBuilder.of(Items.OAK_DOOR).name("&eBack to Rewards Hub").build(),
                ctx -> com.rarecandy.essentials.ui.gui.LockedChestMenu.runDeferred(
                        player, () -> RewardsHubGui.open(player)));

        String baseTitle = track == RewardTrackType.WEEKLY ? "<#55FFFF>&lWeekly Rewards" : "<#FF55FF>&lMonthly Rewards";
        if (tiers.size() > 4) {
            PageableGui<RewardTier> gui = PageableGui.create(6, baseTitle);
            gui.fillBorder(GuiItem.of(DailyCalendarGui.blankGlass(Items.BLACK_STAINED_GLASS_PANE)));
            gui.fill(GuiItem.of(DailyCalendarGui.blankGlass(Items.GRAY_STAINED_GLASS_PANE)));
            gui.setContentSlots(DailyCalendarGui.SPACED_CONTENT_SLOTS);
            gui.setElements(tiers);
            gui.setTitleFunction((page, total) -> ColorUtils.format(baseTitle + " &7(" + page + "/" + total + ")"));
            gui.setPreviousButton(45, GuiItem.of(ItemBuilder.of(Items.ARROW).name("&ePrevious Page").build()));
            gui.setNextButton(53, GuiItem.of(ItemBuilder.of(Items.ARROW).name("&eNext Page").build()));
            gui.setItem(48, backBtn);
            gui.setItem(49, infoClock);
            gui.setItemMapper((tier, idx) -> buildTierItem(player, track, tier, nextDay, state, ts, resetBypass, eval, now));
            gui.open(player);
            return;
        }

        RareCandyGui gui = RareCandyGui.of(3, baseTitle);
        gui.fillBorder(GuiItem.of(DailyCalendarGui.blankGlass(Items.BLACK_STAINED_GLASS_PANE)));
        gui.fill(GuiItem.of(DailyCalendarGui.blankGlass(Items.GRAY_STAINED_GLASS_PANE)));
        gui.setItem(4, infoClock);
        List<Integer> slots = spacedSlotsForCount(tiers.size());
        for (int i = 0; i < tiers.size() && i < slots.size(); i++) {
            gui.setItem(slots.get(i), buildTierItem(player, track, tiers.get(i), nextDay, state, ts, resetBypass, eval, now));
        }
        gui.setItem(22, backBtn);
        gui.open(player);
    }

    private static GuiItem buildTierItem(
            ServerPlayer player,
            RewardTrackType track,
            RewardTier tier,
            int nextDay,
            RewardPolicy.ProgressState state,
            RewardConfigStore.TrackSettings ts,
            boolean resetBypass,
            RewardPolicy.StatusEvaluation eval,
            long now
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
        return GuiItem.of(builder.build(), ctx -> {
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
            open(player, track);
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
