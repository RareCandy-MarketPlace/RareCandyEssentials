package com.rarecandy.essentials.ui;

import com.rarecandy.essentials.kits.KitItemSerializer;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.rewards.RewardConfigStore;
import com.rarecandy.essentials.rewards.RewardPolicy;
import com.rarecandy.essentials.rewards.RewardTier;
import com.rarecandy.essentials.rewards.RewardTrackType;
import com.rarecandy.essentials.service.RewardService;
import com.rarecandy.essentials.storage.UserRepository;
import com.rarecandy.rarecandyapi.command.CommandHelper;
import com.rarecandy.rarecandyapi.gui.GuiItem;
import com.rarecandy.rarecandyapi.gui.PageableGui;
import com.rarecandy.rarecandyapi.item.ItemBuilder;
import com.rarecandy.rarecandyapi.util.ColorUtils;
import com.rarecandy.rarecandyapi.util.TimeUtil;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

public final class DailyCalendarGui {

    private DailyCalendarGui() {
    }

    public static void open(ServerPlayer player) {
        if (player == null) {
            return;
        }
        long now = System.currentTimeMillis();
        RewardConfigStore.RewardsSettings cfg = RewardService.getSettings();
        RewardConfigStore.TrackSettings ts = cfg.track(RewardTrackType.DAILY);
        List<RewardTier> tiers = RewardService.getTiers(RewardTrackType.DAILY);
        RewardPolicy.ProgressState state = RewardService.getProgress(player.getUUID(), RewardTrackType.DAILY);
        boolean resetBypass = EssentialsPermissions.hasBypass(player, EssentialsPermissions.REWARDS_RESET_BYPASS);
        int nextDay = RewardPolicy.previewNextDay(
                state, tiers.size(), ts.loopAfterFinalDay(), ts.streakResetMs(), resetBypass, now
        );
        RewardPolicy.StatusEvaluation eval = RewardService.evaluateForPlayer(player, RewardTrackType.DAILY, now);
        long playtimeMs = UserRepository.getCached(player.getUUID())
                .map(u -> u.computeTotalPlaytimeMs(now))
                .orElse(0L);

        PageableGui<RewardTier> gui = PageableGui.create(6, "<#55FF55>Daily Streak Calendar");
        gui.setElements(tiers);
        gui.setTitleFunction((page, total) -> ColorUtils.format("<#55FF55>Daily Calendar &7(" + page + "/" + total + ")"));
        gui.setPreviousButton(45, GuiItem.of(ItemBuilder.of(Items.ARROW).name("&ePrevious Page").build()));
        gui.setNextButton(53, GuiItem.of(ItemBuilder.of(Items.ARROW).name("&eNext Page").build()));
        gui.setItem(48, GuiItem.of(ItemBuilder.of(Items.OAK_DOOR).name("&eBack to Rewards Hub").build(),
                ctx -> com.rarecandy.essentials.ui.gui.LockedChestMenu.runDeferred(
                        player, () -> RewardsHubGui.open(player))));

        List<String> infoLore = new ArrayList<>();
        infoLore.add("&7Current Streak: &e" + state.currentStreak());
        infoLore.add("&7Best Streak: &6" + state.bestStreak());
        infoLore.add("&7Total Claims: &f" + state.totalClaims());
        infoLore.add("&7Playtime: &b" + TimeUtil.formatCompact(playtimeMs)
                + (cfg.minPlaytimeMinutes() > 0 ? " &8(Min: " + cfg.minPlaytimeMinutes() + "m)" : ""));
        infoLore.add(eval.isReady()
                ? "&aStatus: Ready to claim Day " + nextDay + "!"
                : "&eStatus: " + statusText(eval));
        gui.setItem(49, GuiItem.of(ItemBuilder.of(Items.CLOCK).name("&6&lYour Progress").lore(infoLore).build()));

        gui.setItemMapper((tier, idx) -> {
            RewardPolicy.StreakEvaluation streakEval = RewardPolicy.evaluateEffectiveStreak(
                    state.currentStreak(), state.lastClaimAt(), ts.streakResetMs(), resetBypass, now
            );
            boolean claimed = state.totalClaims() > 0 && !streakEval.wasReset() && tier.day() < nextDay;
            boolean isNext = tier.day() == nextDay;
            boolean readyNow = isNext && eval.isReady();

            net.minecraft.world.item.ItemStack iconStack;
            if (claimed) {
                iconStack = new net.minecraft.world.item.ItemStack(Items.LIME_STAINED_GLASS_PANE);
            } else if (readyNow) {
                iconStack = new net.minecraft.world.item.ItemStack(tier.milestone() ? Items.NETHER_STAR : Items.EMERALD);
            } else if (tier.milestone()) {
                iconStack = new net.minecraft.world.item.ItemStack(Items.GOLD_BLOCK);
            } else {
                iconStack = KitItemSerializer.resolveIconStack(
                        tier.icon(), tier.iconSnbt(), tier.iconComponents(),
                        tier.iconCustomModelData(), tier.iconGlint(), player.registryAccess(), Items.EMERALD);
            }

            List<String> lore = new ArrayList<>();
            if (claimed) {
                lore.add("&a[CLAIMED]");
            } else if (readyNow) {
                lore.add("&a&l[READY TO CLAIM]");
            } else if (isNext) {
                lore.add("&e[" + statusText(eval) + "]");
            } else if (tier.milestone()) {
                lore.add("&6[MILESTONE DAY]");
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
            if (!tier.permission().isBlank()) {
                lore.add("&7Requires: &d" + tier.permission());
            }

            ItemBuilder builder = ItemBuilder.of(iconStack).name(tier.displayName()).lore(lore);
            if (readyNow) {
                builder.glint(true);
            }
            return GuiItem.of(builder.build(), ctx -> {
                if (!readyNow) {
                    if (isNext) {
                        CommandHelper.sendError(player.createCommandSourceStack(), "&e" + statusText(eval));
                    }
                    return;
                }
                RewardService.ClaimResponse res = RewardService.claim(player, RewardTrackType.DAILY);
                if (res.ok()) {
                    CommandHelper.sendSuccess(player.createCommandSourceStack(), "&a" + res.message());
                } else {
                    CommandHelper.sendError(player.createCommandSourceStack(), "&c" + res.message());
                }
                open(player);
            });
        });

        gui.open(player);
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
