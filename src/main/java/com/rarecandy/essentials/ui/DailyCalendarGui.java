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
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Unit;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public final class DailyCalendarGui {

    public static final List<Integer> SPACED_CONTENT_SLOTS = List.of(10, 12, 14, 16, 28, 30, 32, 34);

    private DailyCalendarGui() {
    }

    public static ItemStack blankGlass(Item glassItem) {
        ItemStack stack = new ItemStack(glassItem);
        stack.set(DataComponents.HIDE_TOOLTIP, Unit.INSTANCE);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(" "));
        return stack;
    }

    public static void open(ServerPlayer player) {
        open(player, 0);
    }

    public static void open(ServerPlayer player, int requestedPage) {
        if (player == null || player.hasDisconnected()) {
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
        long windowPlaytimeMs = RewardService.getEffectivePlaytimeMs(player.getUUID(), RewardTrackType.DAILY, now);
        String windowLabel = switch (ts.playtimeMode()) {
            case DAY_AFTER_RESET -> "Today (post-reset)";
            case SINCE_RESET_CAPPED -> "Since reset";
            case LIFETIME -> "Total playtime";
        };

        int rows = 6;
        int totalSlots = rows * 9;
        int pageSize = SPACED_CONTENT_SLOTS.size();
        int totalPages = Math.max(1, (int) Math.ceil(tiers.size() / (double) pageSize));
        int page = Math.max(0, Math.min(totalPages - 1, requestedPage));
        int startIdx = page * pageSize;

        SimpleContainer container = new SimpleContainer(totalSlots);
        Map<Integer, Consumer<LockedChestMenu.ClickContext>> handlers = new HashMap<>();

        ItemStack border = blankGlass(Items.BLACK_STAINED_GLASS_PANE);
        ItemStack fill = blankGlass(Items.GRAY_STAINED_GLASS_PANE);
        for (int i = 0; i < totalSlots; i++) {
            boolean isBorder = i < 9 || i >= 45 || (i % 9 == 0) || (i % 9 == 8);
            LockedChestMenu.setLockedItem(container, i, isBorder ? border : fill);
        }

        RewardPolicy.StreakEvaluation streakEval = RewardPolicy.evaluateEffectiveStreak(
                state.currentStreak(), state.lastClaimAt(), ts.streakResetMs(), resetBypass, now
        );

        for (int i = 0; i < pageSize; i++) {
            int tierIdx = startIdx + i;
            if (tierIdx >= tiers.size()) {
                break;
            }
            int slot = SPACED_CONTENT_SLOTS.get(i);
            RewardTier tier = tiers.get(tierIdx);
            boolean claimed = state.totalClaims() > 0 && !streakEval.wasReset() && tier.day() < nextDay;
            boolean isNext = tier.day() == nextDay;
            boolean readyNow = isNext && eval.isReady();

            ItemStack iconStack = claimed
                    ? new ItemStack(Items.LIME_STAINED_GLASS_PANE)
                    : KitItemSerializer.resolveIconStack(
                            tier.icon(), tier.iconSnbt(), tier.iconComponents(),
                            tier.iconCustomModelData(), tier.iconGlint(), player.registryAccess(),
                            tier.milestone() ? Items.NETHER_STAR : Items.EMERALD);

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
                RewardService.ClaimResponse res = RewardService.claim(player, RewardTrackType.DAILY);
                if (res.ok()) {
                    CommandHelper.sendSuccess(player.createCommandSourceStack(), "&a" + res.message());
                } else {
                    CommandHelper.sendError(player.createCommandSourceStack(), "&c" + res.message());
                }
                open(player, page);
            });
        }

        if (page > 0) {
            LockedChestMenu.setLockedItem(container, 45, ItemBuilder.of(Items.ARROW).name("&ePrevious Page").build());
            handlers.put(45, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                    ctx.player(), ctx.menu(), () -> open(player, page - 1)));
        }
        LockedChestMenu.setLockedItem(container, 48, ItemBuilder.of(Items.OAK_DOOR).name("&eBack to Rewards Hub").build());
        handlers.put(48, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                ctx.player(), ctx.menu(), () -> RewardsHubGui.open(player)));

        List<String> infoLore = new ArrayList<>();
        infoLore.add("&7Current Streak: &e" + state.currentStreak());
        infoLore.add("&7Best Streak: &6" + state.bestStreak());
        infoLore.add("&7Total Claims: &f" + state.totalClaims());
        infoLore.add("&7" + windowLabel + ": &b" + TimeUtil.formatCompact(windowPlaytimeMs)
                + (ts.minPlaytimeMinutes() > 0 ? " &8/ " + ts.minPlaytimeMinutes() + "m" : ""));
        infoLore.add(eval.isReady()
                ? "&aStatus: Ready to claim Day " + nextDay + "!"
                : "&eStatus: " + statusText(eval));
        LockedChestMenu.setLockedItem(container, 49, ItemBuilder.of(Items.CLOCK).name("&6&lYour Progress").lore(infoLore).build());

        if (page < totalPages - 1) {
            LockedChestMenu.setLockedItem(container, 53, ItemBuilder.of(Items.ARROW).name("&eNext Page").build());
            handlers.put(53, ctx -> SeamlessMenuNavigator.openOrSwapDeferred(
                    ctx.player(), ctx.menu(), () -> open(player, page + 1)));
        }

        String title = "<#55FF55>Daily Calendar &7(" + (page + 1) + "/" + totalPages + ")";
        LockedChestMenu.openOrRefreshReadOnly(
                player,
                "rewards_daily:" + page,
                ColorUtils.format(title),
                rows,
                container,
                handlers
        );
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
