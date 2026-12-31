package com.rarecandy.essentials.listener;

import com.rarecandy.essentials.config.EssentialsConfig;
import com.rarecandy.essentials.config.LiteBansExtraConfig;
import com.rarecandy.essentials.config.LocaleConfig;
import com.rarecandy.essentials.config.ModerationConfig;
import com.rarecandy.essentials.config.VanishConfig;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.service.ChatFilterService;
import com.rarecandy.essentials.service.JailService;
import com.rarecandy.essentials.service.PunishmentService;
import com.rarecandy.essentials.service.StaffNotesAndExtrasService;
import com.rarecandy.essentials.service.VanishService;
import com.rarecandy.essentials.command.CommandHelper;
import com.rarecandy.rarecandyapi.database.DatabaseManager;
import com.rarecandy.rarecandyapi.text.MessageUtil;
import com.rarecandy.essentials.moderation.PunishmentDurationParser;
import com.rarecandy.rarecandyapi.scheduler.Scheduler;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.CommandEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.player.PlayerXpEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.Map;
import java.util.Optional;

public final class ModerationListener {

    private int tickCounter = 0;
    private int actionBarTickCounter = 0;
    private int syncTickCounter = 0;

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onServerChat(ServerChatEvent event) {
        if (!EssentialsConfig.get().isModuleEnabled("moderation")) {
            return;
        }
        ServerPlayer player = event.getPlayer();
        if (player == null) {
            return;
        }
        if (PunishmentService.isChatMuted()
                && !EssentialsPermissions.hasBypass(player, EssentialsPermissions.MOD_MUTECHAT_BYPASS)) {
            event.setCanceled(true);
            CommandHelper.sendError(player.createCommandSourceStack(),
                    "&cChat is currently muted: &f" + PunishmentService.getChatMuteReason());
            return;
        }
        long now = System.currentTimeMillis();
        Optional<PunishmentService.ActiveMute> muteOpt =
                PunishmentService.getActiveMute(player.getUUID(), player.getIpAddress(), now);
        if (muteOpt.isPresent()) {
            event.setCanceled(true);
            PunishmentService.ActiveMute mute = muteOpt.get();
            String remaining = mute.expiresAtMs() > 0L
                    ? PunishmentDurationParser.formatRemaining(mute.expiresAtMs(), now)
                    : "permanent";
            LocaleConfig.LocaleSnapshot locale = LocaleConfig.get();
            CommandHelper.sendError(player.createCommandSourceStack(), LocaleConfig.withPrefix(locale,
                    LocaleConfig.render(locale.muteBlockedChat(), Map.of("remaining", remaining))));
            return;
        }

        LiteBansExtraConfig.Snapshot extraCfg = LiteBansExtraConfig.get();
        if (extraCfg.chatFilterEnabled()
                && !EssentialsPermissions.hasBypass(player, EssentialsPermissions.MOD_CHATFILTER_BYPASS)) {
            ChatFilterService.FilterResult filterResult = ChatFilterService.checkAndRecord(
                    player.getUUID(), event.getRawText(), now, extraCfg);
            if (filterResult.blocked()) {
                event.setCanceled(true);
                CommandHelper.sendError(player.createCommandSourceStack(), "&c" + filterResult.reason());
                return;
            }
        }

        if (StaffNotesAndExtrasService.getActiveShadowMute(player.getUUID(), now).isPresent()) {
            event.setCanceled(true);
            String senderName = player.getGameProfile().getName();
            String rawMsg = event.getRawText();
            MessageUtil.send(player, "<" + senderName + "> " + rawMsg);
            MinecraftServer server = player.getServer();
            if (server != null) {
                for (ServerPlayer staff : server.getPlayerList().getPlayers()) {
                    if (!staff.getUUID().equals(player.getUUID())
                            && EssentialsPermissions.hasBypass(staff, EssentialsPermissions.MOD_NOTIFY_SILENT)) {
                        MessageUtil.send(staff, "&8[ShadowMute] &7<" + senderName + "> " + rawMsg);
                    }
                }
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onCommand(CommandEvent event) {
        EssentialsConfig.ConfigSnapshot config = EssentialsConfig.get();
        if (!config.isModuleEnabled("moderation")) {
            return;
        }
        CommandSourceStack source = event.getParseResults().getContext().getSource();
        if (!(source.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        String raw = event.getParseResults().getReader().getString();
        long now = System.currentTimeMillis();
        LocaleConfig.LocaleSnapshot locale = LocaleConfig.get();

        if (JailService.isJailed(player.getUUID()) && !JailService.isCommandAllowedInJail(raw, config.jailAllowedCommands())) {
            event.setCanceled(true);
            CommandHelper.sendError(source, LocaleConfig.withPrefix(locale, locale.jailBlockedAction()));
            return;
        }

        if (PunishmentService.isChatMuted()
                && !EssentialsPermissions.hasBypass(player, EssentialsPermissions.MOD_MUTECHAT_BYPASS)
                && PunishmentService.isCommandBlockedWhileMuted(raw, ModerationConfig.get().muteBlockedCommands())) {
            event.setCanceled(true);
            CommandHelper.sendError(source, "&cChat is currently muted: &f" + PunishmentService.getChatMuteReason());
            return;
        }

        if (PunishmentService.getActiveMute(player.getUUID(), player.getIpAddress(), now).isPresent()
                && PunishmentService.isCommandBlockedWhileMuted(raw, ModerationConfig.get().muteBlockedCommands())) {
            event.setCanceled(true);
            CommandHelper.sendError(source, LocaleConfig.withPrefix(locale, locale.muteBlockedCmd()));
        }
    }

    @SubscribeEvent
    public void onBlockBreak(BlockEvent.BreakEvent event) {
        if (!EssentialsConfig.get().isModuleEnabled("moderation")) {
            return;
        }
        if (event.getPlayer() instanceof ServerPlayer player) {
            if (VanishService.shouldBlockWorldAction(player.getUUID())) {
                event.setCanceled(true);
                return;
            }
            if (JailService.isJailed(player.getUUID())) {
                event.setCanceled(true);
                LocaleConfig.LocaleSnapshot locale = LocaleConfig.get();
                CommandHelper.sendError(player.createCommandSourceStack(), LocaleConfig.withPrefix(locale, locale.jailBlockedAction()));
            }
        }
    }

    @SubscribeEvent
    public void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        if (!EssentialsConfig.get().isModuleEnabled("moderation")) {
            return;
        }
        if (event.getEntity() instanceof ServerPlayer player) {
            if (VanishService.shouldBlockWorldAction(player.getUUID())) {
                event.setCanceled(true);
                return;
            }
            if (JailService.isJailed(player.getUUID())) {
                event.setCanceled(true);
                LocaleConfig.LocaleSnapshot locale = LocaleConfig.get();
                CommandHelper.sendError(player.createCommandSourceStack(), LocaleConfig.withPrefix(locale, locale.jailBlockedAction()));
            }
        }
    }

    @SubscribeEvent
    public void onAttackEntity(AttackEntityEvent event) {
        if (!EssentialsConfig.get().isModuleEnabled("moderation")) {
            return;
        }
        if (event.getEntity() instanceof ServerPlayer player
                && VanishService.shouldBlockWorldAction(player.getUUID())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onLivingDamage(LivingIncomingDamageEvent event) {
        EssentialsConfig.ConfigSnapshot config = EssentialsConfig.get();
        if (!config.isModuleEnabled("moderation")) {
            return;
        }
        if (event.getEntity() instanceof ServerPlayer player) {
            if (VanishService.shouldBlockWorldAction(player.getUUID())) {
                event.setCanceled(true);
                return;
            }
            if (config.jailInvulnerable() && JailService.isJailed(player.getUUID())) {
                event.setCanceled(true);
            }
        }
    }

    @SubscribeEvent
    public void onLivingChangeTarget(LivingChangeTargetEvent event) {
        EssentialsConfig.ConfigSnapshot config = EssentialsConfig.get();
        if (!config.isModuleEnabled("moderation") || !config.vanishPreventMobAggro()) {
            return;
        }
        if (event.getNewAboutToBeSetTarget() instanceof ServerPlayer player
                && VanishService.isVanished(player.getUUID())) {
            event.setNewAboutToBeSetTarget(null);
        }
    }

    @SubscribeEvent
    public void onItemPickup(ItemEntityPickupEvent.Pre event) {
        EssentialsConfig.ConfigSnapshot config = EssentialsConfig.get();
        if (!config.isModuleEnabled("moderation") || !config.vanishPreventPickup()) {
            return;
        }
        if (event.getPlayer() instanceof ServerPlayer player
                && VanishService.isVanished(player.getUUID())) {
            event.setCanPickup(TriState.FALSE);
        }
    }

    @SubscribeEvent
    public void onXpPickup(PlayerXpEvent.PickupXp event) {
        if (!EssentialsConfig.get().isModuleEnabled("moderation") || !VanishConfig.get().blockXpPickup()) {
            return;
        }
        if (event.getEntity() instanceof ServerPlayer player
                && VanishService.isVanished(player.getUUID())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onFarmlandTrample(BlockEvent.FarmlandTrampleEvent event) {
        if (!EssentialsConfig.get().isModuleEnabled("moderation") || !VanishConfig.get().blockFarmlandTrample()) {
            return;
        }
        if (event.getEntity() instanceof ServerPlayer player
                && VanishService.isVanished(player.getUUID())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onVanillaGameEvent(VanillaGameEvent event) {
        if (!EssentialsConfig.get().isModuleEnabled("moderation") || !VanishConfig.get().blockGameEvents()) {
            return;
        }
        if (event.getCause() instanceof ServerPlayer player
                && VanishService.isVanished(player.getUUID())
                && !VanishService.canInteract(player.getUUID())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onProjectileImpact(ProjectileImpactEvent event) {
        if (!EssentialsConfig.get().isModuleEnabled("moderation") || !VanishConfig.get().blockProjectileHit()) {
            return;
        }
        if (event.getRayTraceResult() instanceof EntityHitResult hit
                && hit.getEntity() instanceof ServerPlayer player
                && VanishService.isVanished(player.getUUID())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        EssentialsConfig.ConfigSnapshot config = EssentialsConfig.get();
        if (!config.isModuleEnabled("moderation")) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player) || !VanishService.shouldBlockWorldAction(player.getUUID())) {
            return;
        }
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
            return;
        }
        if (config.vanishSilentContainerPeek()
                && VanishService.trySilentContainerPeek(player, player.serverLevel(), event.getPos())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.SUCCESS);
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.FAIL);
    }

    @SubscribeEvent
    public void onStartTracking(PlayerEvent.StartTracking event) {
        if (!EssentialsConfig.get().isModuleEnabled("moderation")) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer viewer)
                || !(event.getTarget() instanceof ServerPlayer target)) {
            return;
        }
        if (!VanishService.isVanished(target.getUUID()) || VanishService.canViewerSee(viewer, target)) {
            return;
        }
        VanishService.hideFromViewer(viewer, target);
        Scheduler.sync(() -> {
            if (!viewer.hasDisconnected() && !target.hasDisconnected()
                    && VanishService.isVanished(target.getUUID())
                    && !VanishService.canViewerSee(viewer, target)) {
                VanishService.hideFromViewer(viewer, target);
            }
        });
    }

    @SubscribeEvent
    public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!EssentialsConfig.get().isModuleEnabled("moderation")) {
            return;
        }
        if (event.getEntity() instanceof ServerPlayer player) {
            Scheduler.sync(() -> {
                if (!player.hasDisconnected()) {
                    VanishService.reapplyVanishState(player);
                }
            });
        }
    }

    @SubscribeEvent
    public void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!EssentialsConfig.get().isModuleEnabled("moderation")) {
            return;
        }
        if (event.getEntity() instanceof ServerPlayer player) {
            VanishService.reapplyVanishState(player);
        }
    }

    @SubscribeEvent
    public void onServerTick(ServerTickEvent.Post event) {
        tickCounter++;
        if (tickCounter < 20) {
            return;
        }
        tickCounter = 0;
        if (!EssentialsConfig.get().isModuleEnabled("moderation")) {
            return;
        }
        long now = System.currentTimeMillis();
        PunishmentService.sweepExpiredMutes(now);
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server != null) {
            JailService.sweepJailedPlayers(server, now);
            VanishService.trySilentSleep(server);
            actionBarTickCounter++;
            if (actionBarTickCounter >= 2) {
                actionBarTickCounter = 0;
                VanishService.tickActionBar(server);
                VanishService.refreshVanishTeams(server);
            }
            LiteBansExtraConfig.Snapshot extraCfg = LiteBansExtraConfig.get();
            if (extraCfg.crossServerSyncEnabled() && !DatabaseManager.isSQLite()) {
                syncTickCounter++;
                if (syncTickCounter >= extraCfg.crossServerSyncIntervalSeconds()) {
                    syncTickCounter = 0;
                    DatabaseManager.runAsyncDbTask(() -> {
                        PunishmentService.warmCachesFromDatabase(System.currentTimeMillis());
                        StaffNotesAndExtrasService.warmShadowMutes();
                    });
                }
            }
        }
    }
}
