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
import com.rarecandy.rarecandyapi.gui.RareCandyGui;
import com.rarecandy.rarecandyapi.item.ItemBuilder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

public final class TrackRewardGui {

    private TrackRewardGui() {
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

        String title = track == RewardTrackType.WEEKLY ? "<#55FFFF>Weekly Rewards" : "<#FF55FF>Monthly Rewards";
        RareCandyGui gui = RareCandyGui.of(3, title);
        gui.fillBorder(GuiItem.of(ItemBuilder.of(Items.GRAY_STAINED_GLASS_PANE).name(" ").build()));

        int startSlot = Math.max(10, 13 - (tiers.size() / 2));
        for (int i = 0; i < tiers.size() && (startSlot + i) <= 16; i++) {
            RewardTier tier = tiers.get(i);
            boolean isNext = tier.day() == nextDay;
            boolean readyNow = isNext && eval.isReady();
            RewardPolicy.StreakEvaluation se = RewardPolicy.evaluateEffectiveStreak(
                    state.currentStreak(), state.lastClaimAt(), ts.streakResetMs(), resetBypass, now
            );
            boolean claimed = state.totalClaims() > 0 && !se.wasReset() && tier.day() < nextDay;

            net.minecraft.world.item.ItemStack iconStack = claimed
                    ? new net.minecraft.world.item.ItemStack(Items.LIME_STAINED_GLASS_PANE)
                    : (readyNow
                            ? new net.minecraft.world.item.ItemStack(Items.EMERALD_BLOCK)
                            : KitItemSerializer.resolveIconStack(
                                    tier.icon(), tier.iconSnbt(), tier.iconComponents(),
                                    tier.iconCustomModelData(), tier.iconGlint(), player.registryAccess(), Items.EMERALD));
            List<String> lore = new ArrayList<>();
            if (claimed) {
                lore.add("&a[CLAIMED]");
            } else if (readyNow) {
                lore.add("&a&l[READY TO CLAIM]");
            } else if (isNext && eval.status() == RewardPolicy.ClaimStatus.ON_COOLDOWN) {
                lore.add("&eNext claim in &f" + RewardPolicy.formatCountdown(eval.remainingCooldownMs()));
            } else if (isNext && eval.status() == RewardPolicy.ClaimStatus.PLAYTIME_LOCKED) {
                lore.add("&cNeed &f" + RewardPolicy.formatCountdown(eval.remainingPlaytimeMs()) + " &cmore playtime.");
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
            if (readyNow) {
                builder.glint(true);
            }
            gui.setItem(startSlot + i, GuiItem.of(builder.build(), ctx -> {
                if (!readyNow) {
                    return;
                }
                RewardService.ClaimResponse res = RewardService.claim(player, track);
                if (res.ok()) {
                    CommandHelper.sendSuccess(player.createCommandSourceStack(), "&a" + res.message());
                } else {
                    CommandHelper.sendError(player.createCommandSourceStack(), "&c" + res.message());
                }
                open(player, track);
            }));
        }

        gui.setItem(22, GuiItem.of(ItemBuilder.of(Items.OAK_DOOR).name("&eBack to Rewards Hub").build(),
                ctx -> com.rarecandy.essentials.ui.gui.LockedChestMenu.runDeferred(
                        player, () -> RewardsHubGui.open(player))));
        gui.open(player);
    }
}
