package com.rarecandy.essentials.listener;

import com.rarecandy.essentials.config.EssentialsConfig;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.rewards.RewardTier;
import com.rarecandy.essentials.rewards.RewardTrackType;
import com.rarecandy.essentials.service.RewardService;
import com.rarecandy.essentials.storage.EssentialsDatabase;
import com.rarecandy.essentials.ui.DailyCalendarGui;
import com.rarecandy.essentials.ui.RewardEditorGui;
import com.rarecandy.essentials.ui.RewardsHubGui;
import com.rarecandy.essentials.ui.TrackRewardGui;
import com.rarecandy.rarecandyapi.command.CommandHelper;
import com.rarecandy.rarecandyapi.scheduler.Scheduler;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public final class RewardListener {

    private int tickCounter = 0;

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onChatPrompt(ServerChatEvent event) {
        ServerPlayer player = event.getPlayer();
        if (player == null) {
            return;
        }
        Optional<RewardService.EditorPrompt> promptOpt = RewardService.consumeEditorPrompt(player.getUUID());
        if (promptOpt.isEmpty()) {
            return;
        }
        event.setCanceled(true);
        RewardService.EditorPrompt prompt = promptOpt.get();
        String msg = event.getRawText() != null ? event.getRawText().trim() : "";
        if ("cancel".equalsIgnoreCase(msg) || msg.isEmpty()) {
            CommandHelper.sendSuccess(player.createCommandSourceStack(), "&eReward edit cancelled.");
            RewardService.getTier(prompt.track(), prompt.day()).ifPresent(tier ->
                    Scheduler.sync(() -> RewardEditorGui.openTier(player, prompt.track(), tier)));
            return;
        }
        if ("command".equals(prompt.field())) {
            String normalized = msg.startsWith("/") ? msg.substring(1).trim() : msg;
            RewardService.getTier(prompt.track(), prompt.day()).ifPresent(tier -> {
                List<String> next = new ArrayList<>(tier.commands());
                next.add(normalized);
                RewardTier updated = tier.withCommands(next);
                RewardService.updateTierAndSave(prompt.track(), updated);
                CommandHelper.sendSuccess(player.createCommandSourceStack(),
                        "&aAdded reward command to " + prompt.track().id() + " #" + prompt.day() + ": &f" + normalized);
                Scheduler.sync(() -> RewardEditorGui.openTier(player, prompt.track(), updated));
            });
        }
    }

    @SubscribeEvent
    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (!EssentialsConfig.get().isModuleEnabled("rewards")) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        ServerLevel level = player.serverLevel();
        BlockPos pos = event.getPos();
        String worldId = level.dimension().location().toString();
        Optional<EssentialsDatabase.RewardChestRow> chestOpt = RewardService.getChest(worldId, pos);
        if (chestOpt.isEmpty()) {
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        String target = chestOpt.get().trackOrHub();
        if ("hub".equalsIgnoreCase(target)) {
            RewardsHubGui.open(player);
            return;
        }
        Optional<RewardTrackType> trackOpt = RewardTrackType.fromString(target);
        if (trackOpt.isEmpty() || trackOpt.get() == RewardTrackType.DAILY) {
            DailyCalendarGui.open(player);
        } else {
            TrackRewardGui.open(player, trackOpt.get());
        }
    }

    @SubscribeEvent
    public void onBreakBlock(BlockEvent.BreakEvent event) {
        if (!EssentialsConfig.get().isModuleEnabled("rewards")) {
            return;
        }
        if (!(event.getPlayer() instanceof ServerPlayer player)) {
            return;
        }
        ServerLevel level = player.serverLevel();
        BlockPos pos = event.getPos();
        String worldId = level.dimension().location().toString();
        if (RewardService.getChest(worldId, pos).isEmpty()) {
            return;
        }
        if (!EssentialsPermissions.hasBypass(player, EssentialsPermissions.REWARDS_CHEST)) {
            event.setCanceled(true);
            CommandHelper.sendError(player.createCommandSourceStack(), "&cYou cannot break a Reward Chest.");
            return;
        }
        RewardService.removeRewardChest(level, pos);
        CommandHelper.sendSuccess(player.createCommandSourceStack(), "&eRemoved bound Reward Chest and hologram.");
    }

    @SubscribeEvent
    public void onServerTick(ServerTickEvent.Post event) {
        tickCounter++;
        if (tickCounter < 20) {
            return;
        }
        tickCounter = 0;
        if (!EssentialsConfig.get().isModuleEnabled("rewards")) {
            return;
        }
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null) {
            RewardService.tickOnlinePlaytime(server, System.currentTimeMillis());
            RewardService.tickChestParticles(server);
        }
    }
}
