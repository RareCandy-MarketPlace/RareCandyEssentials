package com.rarecandy.essentials.listener;

import com.rarecandy.essentials.config.EssentialsExtraConfig;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.service.FreezeService;
import com.rarecandy.essentials.service.TeleportService;
import com.rarecandy.essentials.storage.StoredLocation;
import com.rarecandy.essentials.command.CommandHelper;
import com.rarecandy.rarecandyapi.text.MessageUtil;
import com.rarecandy.rarecandyapi.world.WorldUtil;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.CommandEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class EssentialsExtraListener {

    private int freezeTickCounter = 0;

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void onCommand(CommandEvent event) {
        CommandSourceStack source = event.getParseResults().getContext().getSource();
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (FreezeService.isFrozen(player.getUUID())) {
            String raw = event.getParseResults().getReader().getString();
            if (!FreezeService.isCommandAllowedWhileFrozen(raw)) {
                event.setCanceled(true);
                CommandHelper.sendError(source, "&cYou are frozen and cannot run commands right now.");
            }
        }
    }

    @SubscribeEvent
    public void onBlockBreak(BlockEvent.BreakEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player)) {
            return;
        }
        if (FreezeService.isFrozen(player.getUUID())) {
            event.setCanceled(true);
            CommandHelper.sendError(player.createCommandSourceStack(), "&cYou are frozen.");
            return;
        }
        EssentialsExtraConfig.Snapshot cfg = EssentialsExtraConfig.get();
        if (!cfg.antiBuildEnabled() || EssentialsPermissions.hasBypass(player, EssentialsPermissions.ANTIBUILD_BYPASS_BREAK)) {
            return;
        }
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(event.getState().getBlock());
        if (id != null && cfg.isBreakBlocked(id.toString())) {
            event.setCanceled(true);
            CommandHelper.sendError(player.createCommandSourceStack(), "&cBreaking &f" + id + "&c is restricted.");
        }
    }

    @SubscribeEvent
    public void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (FreezeService.isFrozen(player.getUUID())) {
            event.setCanceled(true);
            CommandHelper.sendError(player.createCommandSourceStack(), "&cYou are frozen.");
            return;
        }
        EssentialsExtraConfig.Snapshot cfg = EssentialsExtraConfig.get();
        if (!cfg.antiBuildEnabled() || EssentialsPermissions.hasBypass(player, EssentialsPermissions.ANTIBUILD_BYPASS_PLACE)) {
            return;
        }
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(event.getPlacedBlock().getBlock());
        if (id != null && cfg.isPlaceBlocked(id.toString())) {
            event.setCanceled(true);
            CommandHelper.sendError(player.createCommandSourceStack(), "&cPlacing &f" + id + "&c is restricted.");
        }
    }

    @SubscribeEvent
    public void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        EssentialsExtraConfig.Snapshot cfg = EssentialsExtraConfig.get();
        if (!cfg.antiBuildEnabled() || EssentialsPermissions.hasBypass(player, EssentialsPermissions.ANTIBUILD_BYPASS_USE)) {
            return;
        }
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(event.getItemStack().getItem());
        if (id != null && cfg.isUseBlocked(id.toString())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
            CommandHelper.sendError(player.createCommandSourceStack(), "&cUsing &f" + id + "&c is restricted.");
        }
    }

    @SubscribeEvent
    public void onAttackEntity(AttackEntityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer attacker)) {
            return;
        }
        if (FreezeService.isFrozen(attacker.getUUID())) {
            event.setCanceled(true);
            return;
        }
        if (event.getTarget() instanceof ServerPlayer) {
            EssentialsExtraConfig.Snapshot cfg = EssentialsExtraConfig.get();
            if (cfg.antiBuildEnabled() && cfg.blockPvp()
                    && !EssentialsPermissions.hasBypass(attacker, EssentialsPermissions.ANTIBUILD_BYPASS_PVP)) {
                event.setCanceled(true);
                CommandHelper.sendError(attacker.createCommandSourceStack(), "&cPvP is disabled here.");
            }
        }
    }

    @SubscribeEvent
    public void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && FreezeService.isFrozen(player.getUUID())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (FreezeService.isFrozen(player.getUUID()) && player.getServer() != null) {
            String alert = "&c[Freeze] &f" + player.getGameProfile().getName() + " &7logged out while frozen!";
            for (ServerPlayer staff : player.getServer().getPlayerList().getPlayers()) {
                if (EssentialsPermissions.hasBypass(staff, EssentialsPermissions.CMD_FREEZE)) {
                    MessageUtil.send(staff, alert);
                }
            }
        }
    }

    @SubscribeEvent
    public void onServerTick(ServerTickEvent.Post event) {
        freezeTickCounter++;
        if (freezeTickCounter < 5) {
            return;
        }
        freezeTickCounter = 0;
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return;
        }
        for (Map.Entry<UUID, StoredLocation> entry : FreezeService.snapshot().entrySet()) {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || player.hasDisconnected()) {
                continue;
            }
            StoredLocation anchor = entry.getValue();
            StoredLocation current = TeleportService.captureLocation(player);
            if (FreezeService.hasMovedFromAnchor(anchor, current, 0.25)) {
                Optional<ServerLevel> levelOpt = WorldUtil.getLevelById(server, anchor.worldId());
                if (levelOpt.isPresent()) {
                    player.teleportTo(levelOpt.get(), anchor.x(), anchor.y(), anchor.z(), anchor.yaw(), anchor.pitch());
                }
            }
        }
    }
}
