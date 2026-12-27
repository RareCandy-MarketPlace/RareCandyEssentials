package com.rarecandy.essentials.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.rewards.RewardTrackType;
import com.rarecandy.essentials.service.RewardService;
import com.rarecandy.essentials.ui.DailyCalendarGui;
import com.rarecandy.essentials.ui.RewardEditorGui;
import com.rarecandy.essentials.ui.RewardLeaderboardGui;
import com.rarecandy.essentials.ui.RewardStatsGui;
import com.rarecandy.essentials.ui.RewardsHubGui;
import com.rarecandy.essentials.ui.TrackRewardGui;
import com.rarecandy.essentials.util.PlayerLookupService;
import com.rarecandy.rarecandyapi.command.CommandHelper;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.loading.FMLPaths;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

public final class RewardCommands {

    private RewardCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("rewards")
                .requires(EssentialsPermissions.require(EssentialsPermissions.REWARDS_USE))
                .executes(ctx -> executeOpenHub(ctx.getSource())));

        dispatcher.register(Commands.literal("weekly")
                .requires(EssentialsPermissions.require(EssentialsPermissions.REWARDS_USE))
                .executes(ctx -> executeOpenTrack(ctx.getSource(), RewardTrackType.WEEKLY)));

        dispatcher.register(Commands.literal("monthly")
                .requires(EssentialsPermissions.require(EssentialsPermissions.REWARDS_USE))
                .executes(ctx -> executeOpenTrack(ctx.getSource(), RewardTrackType.MONTHLY)));

        dispatcher.register(Commands.literal("daily")
                .requires(EssentialsPermissions.require(EssentialsPermissions.REWARDS_USE))
                .executes(ctx -> executeOpenTrack(ctx.getSource(), RewardTrackType.DAILY))
                .then(Commands.literal("claim")
                        .executes(ctx -> executeClaimDaily(ctx.getSource())))
                .then(Commands.literal("top")
                        .requires(EssentialsPermissions.require(EssentialsPermissions.REWARDS_TOP))
                        .executes(ctx -> executeTop(ctx.getSource())))
                .then(Commands.literal("stats")
                        .requires(EssentialsPermissions.require(EssentialsPermissions.REWARDS_STATS))
                        .executes(ctx -> executeStats(ctx.getSource())))
                .then(Commands.literal("edit")
                        .requires(EssentialsPermissions.require(EssentialsPermissions.REWARDS_EDIT))
                        .executes(ctx -> executeEdit(ctx.getSource(), "daily"))
                        .then(Commands.argument("track", StringArgumentType.word())
                                .suggests(CommandHelper.suggest(List.of("daily", "weekly", "monthly")))
                                .executes(ctx -> executeEdit(ctx.getSource(), StringArgumentType.getString(ctx, "track")))))
                .then(Commands.literal("resetstreak")
                        .requires(EssentialsPermissions.require(EssentialsPermissions.REWARDS_ADMIN))
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests(CommandHelper.suggestOnlinePlayers())
                                .executes(ctx -> executeResetStreak(ctx.getSource(), StringArgumentType.getString(ctx, "player"), "daily"))
                                .then(Commands.argument("track", StringArgumentType.word())
                                        .suggests(CommandHelper.suggest(List.of("daily", "weekly", "monthly", "all")))
                                        .executes(ctx -> executeResetStreak(
                                                ctx.getSource(),
                                                StringArgumentType.getString(ctx, "player"),
                                                StringArgumentType.getString(ctx, "track")
                                        )))))
                .then(Commands.literal("reset")
                        .requires(EssentialsPermissions.require(EssentialsPermissions.REWARDS_ADMIN))
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests(CommandHelper.suggestOnlinePlayers())
                                .executes(ctx -> executeResetCooldown(ctx.getSource(), StringArgumentType.getString(ctx, "player"), "all"))
                                .then(Commands.argument("track", StringArgumentType.word())
                                        .suggests(CommandHelper.suggest(List.of("daily", "weekly", "monthly", "all")))
                                        .executes(ctx -> executeResetCooldown(
                                                ctx.getSource(),
                                                StringArgumentType.getString(ctx, "player"),
                                                StringArgumentType.getString(ctx, "track")
                                        )))))
                .then(Commands.literal("set")
                        .requires(EssentialsPermissions.require(EssentialsPermissions.REWARDS_ADMIN))
                        .then(Commands.argument("player", StringArgumentType.word())
                                .suggests(CommandHelper.suggestOnlinePlayers())
                                .then(Commands.argument("track", StringArgumentType.word())
                                        .suggests(CommandHelper.suggest(List.of("daily", "weekly", "monthly")))
                                        .then(Commands.argument("day", IntegerArgumentType.integer(0, 3650))
                                                .executes(ctx -> executeSetDay(
                                                        ctx.getSource(),
                                                        StringArgumentType.getString(ctx, "player"),
                                                        StringArgumentType.getString(ctx, "track"),
                                                        IntegerArgumentType.getInteger(ctx, "day")
                                                ))))))
                .then(Commands.literal("chest")
                        .requires(EssentialsPermissions.require(EssentialsPermissions.REWARDS_CHEST))
                        .then(Commands.literal("set")
                                .executes(ctx -> executeChestSet(ctx.getSource(), "hub"))
                                .then(Commands.argument("target", StringArgumentType.word())
                                        .suggests(CommandHelper.suggest(List.of("hub", "daily", "weekly", "monthly")))
                                        .executes(ctx -> executeChestSet(ctx.getSource(), StringArgumentType.getString(ctx, "target")))))
                        .then(Commands.literal("remove")
                                .executes(ctx -> executeChestRemove(ctx.getSource()))))
                .then(Commands.literal("erasedata")
                        .requires(EssentialsPermissions.require(EssentialsPermissions.REWARDS_ADMIN))
                        .then(Commands.argument("target", StringArgumentType.word())
                                .executes(ctx -> executeEraseData(ctx.getSource(), StringArgumentType.getString(ctx, "target"), ""))
                                .then(Commands.argument("flag", StringArgumentType.word())
                                        .executes(ctx -> executeEraseData(
                                                ctx.getSource(),
                                                StringArgumentType.getString(ctx, "target"),
                                                StringArgumentType.getString(ctx, "flag")
                                        )))))
                .then(Commands.literal("reload")
                        .requires(EssentialsPermissions.require(EssentialsPermissions.REWARDS_ADMIN))
                        .executes(ctx -> executeReload(ctx.getSource()))));
    }

    private static int executeOpenHub(CommandSourceStack source) {
        Optional<ServerPlayer> playerOpt = CommandHelper.requirePlayerOrSendError(source, "&cOnly players can open the rewards menu.");
        if (playerOpt.isEmpty()) {
            return 0;
        }
        RewardsHubGui.open(playerOpt.get());
        return 1;
    }

    private static int executeOpenTrack(CommandSourceStack source, RewardTrackType track) {
        Optional<ServerPlayer> playerOpt = CommandHelper.requirePlayerOrSendError(source, "&cOnly players can open reward menus.");
        if (playerOpt.isEmpty()) {
            return 0;
        }
        if (track == RewardTrackType.DAILY) {
            DailyCalendarGui.open(playerOpt.get());
        } else {
            TrackRewardGui.open(playerOpt.get(), track);
        }
        return 1;
    }

    private static int executeClaimDaily(CommandSourceStack source) {
        Optional<ServerPlayer> playerOpt = CommandHelper.requirePlayerOrSendError(source, "&cOnly players can claim rewards.");
        if (playerOpt.isEmpty()) {
            return 0;
        }
        RewardService.ClaimResponse res = RewardService.claim(playerOpt.get(), RewardTrackType.DAILY);
        if (res.ok()) {
            CommandHelper.sendSuccess(source, "&a" + res.message());
            return 1;
        }
        CommandHelper.sendError(source, "&c" + res.message());
        return 0;
    }

    private static int executeTop(CommandSourceStack source) {
        if (source.getEntity() instanceof ServerPlayer player) {
            RewardLeaderboardGui.open(player);
            return 1;
        }
        RewardService.loadTopFreshAsync(RewardTrackType.DAILY, 10).thenAccept(rows -> {
            CommandHelper.sendSuccess(source, "<#FFCC00>--- Daily Streak Leaderboard ---");
            for (int i = 0; i < rows.size(); i++) {
                var r = rows.get(i);
                CommandHelper.sendSuccess(source, "#" + (i + 1) + " " + r.uuid() + " | streak=" + r.currentStreak() + " best=" + r.bestStreak());
            }
        });
        return 1;
    }

    private static int executeStats(CommandSourceStack source) {
        if (source.getEntity() instanceof ServerPlayer player) {
            RewardStatsGui.open(player);
            return 1;
        }
        RewardService.loadStatsAsync().thenAccept(s -> {
            CommandHelper.sendSuccess(source, "<#FFAA00>--- Reward Retention Stats ---");
            CommandHelper.sendSuccess(source, "Today=" + s.claimsToday() + " Week=" + s.claimsWeek()
                    + " AllTime=" + s.claimsAllTime() + " ActiveStreaks=" + s.activeStreaks()
                    + " AvgStreak=" + String.format(Locale.ROOT, "%.2f", s.averageStreak())
                    + " TopTrack=" + s.topTrack());
        });
        return 1;
    }

    private static int executeEdit(CommandSourceStack source, String rawTrack) {
        Optional<ServerPlayer> playerOpt = CommandHelper.requirePlayerOrSendError(source, "&cOnly players can open the reward editor.");
        if (playerOpt.isEmpty()) {
            return 0;
        }
        Optional<RewardTrackType> trackOpt = RewardTrackType.fromString(rawTrack);
        if (trackOpt.isEmpty()) {
            CommandHelper.sendError(source, "&cUnknown track '" + rawTrack + "'. Use daily, weekly, or monthly.");
            return 0;
        }
        RewardEditorGui.openTrack(playerOpt.get(), trackOpt.get());
        return 1;
    }

    private static int executeResetStreak(CommandSourceStack source, String targetName, String rawTrack) {
        PlayerLookupService.LookupResult lookup = PlayerLookupService.resolve(source.getServer(), targetName);
        if (!lookup.isFound()) {
            CommandHelper.sendError(source, "&cPlayer '" + targetName + "' has never joined this server.");
            return 0;
        }
        RewardTrackType track = null;
        if (!"all".equalsIgnoreCase(rawTrack)) {
            Optional<RewardTrackType> parsed = RewardTrackType.fromString(rawTrack);
            if (parsed.isEmpty()) {
                CommandHelper.sendError(source, "&cUnknown track '" + rawTrack + "'. Use daily, weekly, monthly, or all.");
                return 0;
            }
            track = parsed.get();
        }
        RewardService.resetStreak(lookup.uuid(), track);
        CommandHelper.sendSuccess(source, "&aReset streak for &f" + lookup.name() + " &a(" + (track != null ? track.id() : "all") + ").");
        return 1;
    }

    private static int executeResetCooldown(CommandSourceStack source, String targetName, String rawTrack) {
        PlayerLookupService.LookupResult lookup = PlayerLookupService.resolve(source.getServer(), targetName);
        if (!lookup.isFound()) {
            CommandHelper.sendError(source, "&cPlayer '" + targetName + "' has never joined this server.");
            return 0;
        }
        RewardTrackType track = null;
        if (!"all".equalsIgnoreCase(rawTrack)) {
            Optional<RewardTrackType> parsed = RewardTrackType.fromString(rawTrack);
            if (parsed.isEmpty()) {
                CommandHelper.sendError(source, "&cUnknown track '" + rawTrack + "'. Use daily, weekly, monthly, or all.");
                return 0;
            }
            track = parsed.get();
        }
        RewardService.resetCooldown(lookup.uuid(), track);
        CommandHelper.sendSuccess(source, "&aReset cooldown for &f" + lookup.name() + " &a(" + (track != null ? track.id() : "all") + ").");
        return 1;
    }

    private static int executeSetDay(CommandSourceStack source, String targetName, String rawTrack, int day) {
        PlayerLookupService.LookupResult lookup = PlayerLookupService.resolve(source.getServer(), targetName);
        if (!lookup.isFound()) {
            CommandHelper.sendError(source, "&cPlayer '" + targetName + "' has never joined this server.");
            return 0;
        }
        Optional<RewardTrackType> trackOpt = RewardTrackType.fromString(rawTrack);
        if (trackOpt.isEmpty()) {
            CommandHelper.sendError(source, "&cUnknown track '" + rawTrack + "'. Use daily, weekly, or monthly.");
            return 0;
        }
        RewardService.setDay(lookup.uuid(), trackOpt.get(), day);
        CommandHelper.sendSuccess(source, "&aSet &f" + lookup.name() + "&a's " + trackOpt.get().id() + " progress to day &f" + day + "&a.");
        return 1;
    }

    private static int executeChestSet(CommandSourceStack source, String rawTarget) {
        Optional<ServerPlayer> playerOpt = CommandHelper.requirePlayerOrSendError(source, "&cOnly players can bind a reward chest block.");
        if (playerOpt.isEmpty()) {
            return 0;
        }
        if (!RewardTrackType.isValidChestTarget(rawTarget)) {
            CommandHelper.sendError(source, "&cInvalid chest target '" + rawTarget + "'. Use hub, daily, weekly, or monthly.");
            return 0;
        }
        ServerPlayer player = playerOpt.get();
        BlockPos pos = raycastBlock(player);
        if (pos == null) {
            CommandHelper.sendError(source, "&cLook directly at a block within 8 blocks.");
            return 0;
        }
        RewardService.setRewardChest(player.serverLevel(), pos, rawTarget.trim().toLowerCase(Locale.ROOT));
        CommandHelper.sendSuccess(source, "&aBound reward chest (" + rawTarget.toLowerCase(Locale.ROOT)
                + ") at &f" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + "&a.");
        return 1;
    }

    private static int executeChestRemove(CommandSourceStack source) {
        Optional<ServerPlayer> playerOpt = CommandHelper.requirePlayerOrSendError(source, "&cOnly players can remove a reward chest block.");
        if (playerOpt.isEmpty()) {
            return 0;
        }
        ServerPlayer player = playerOpt.get();
        BlockPos pos = raycastBlock(player);
        if (pos == null) {
            CommandHelper.sendError(source, "&cLook directly at a reward chest block within 8 blocks.");
            return 0;
        }
        boolean removed = RewardService.removeRewardChest(player.serverLevel(), pos);
        if (!removed) {
            CommandHelper.sendError(source, "&eNo reward chest was bound at that block.");
            return 0;
        }
        CommandHelper.sendSuccess(source, "&aRemoved reward chest binding and hologram.");
        return 1;
    }

    private static int executeEraseData(CommandSourceStack source, String rawTarget, String flag) {
        if ("all".equalsIgnoreCase(rawTarget)) {
            if (!"--confirm".equalsIgnoreCase(flag)) {
                CommandHelper.sendError(source, "&cThis erases ALL players' reward data! Re-run: /daily erasedata all --confirm");
                return 0;
            }
            int removed = RewardService.eraseData(null);
            CommandHelper.sendSuccess(source, "&aErased reward data for all players (" + removed + " row(s)).");
            return 1;
        }
        PlayerLookupService.LookupResult lookup = PlayerLookupService.resolve(source.getServer(), rawTarget);
        if (!lookup.isFound()) {
            CommandHelper.sendError(source, "&cPlayer '" + rawTarget + "' has never joined this server.");
            return 0;
        }
        UUID uuid = lookup.uuid();
        int removed = RewardService.eraseData(uuid);
        CommandHelper.sendSuccess(source, "&aErased " + removed + " reward progress row(s) for " + lookup.name() + ".");
        return 1;
    }

    private static int executeReload(CommandSourceStack source) {
        int tiers = RewardService.reload(FMLPaths.CONFIGDIR.get());
        int chests = RewardService.reloadChestsFromDatabase();
        CommandHelper.sendSuccess(source, "&aReloaded rewards configs (" + tiers + " tier(s), " + chests + " chest(s)).");
        return 1;
    }

    private static BlockPos raycastBlock(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        Vec3 start = player.getEyePosition();
        Vec3 end = start.add(player.getLookAngle().scale(8.0));
        BlockHitResult hit = level.clip(new ClipContext(start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        return hit.getBlockPos();
    }
}
