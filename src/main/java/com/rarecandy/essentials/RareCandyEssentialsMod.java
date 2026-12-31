package com.rarecandy.essentials;

import com.mojang.logging.LogUtils;
import com.rarecandy.essentials.chat.LuckPermsTablistBridge;
import com.rarecandy.essentials.chat.TablistListener;
import com.rarecandy.essentials.chat.TablistService;
import com.rarecandy.essentials.command.CommandRegistrar;
import com.rarecandy.essentials.config.EssentialsConfig;
import com.rarecandy.essentials.config.EssentialsExtraConfig;
import com.rarecandy.essentials.config.LiteBansExtraConfig;
import com.rarecandy.essentials.config.LocaleConfig;
import com.rarecandy.essentials.config.TextFileStore;
import com.rarecandy.essentials.config.VanishConfig;
import com.rarecandy.essentials.config.WorthConfig;
import com.rarecandy.essentials.customcmd.CustomCommandConfig;
import com.rarecandy.essentials.customcmd.CustomCommandService;
import com.rarecandy.essentials.listener.ChatAndActivityListener;
import com.rarecandy.essentials.listener.EconomyAndSignListener;
import com.rarecandy.essentials.listener.EssentialsExtraListener;
import com.rarecandy.essentials.listener.GuiSecurityListener;
import com.rarecandy.essentials.listener.KitListener;
import com.rarecandy.essentials.listener.ModerationListener;
import com.rarecandy.essentials.listener.PlayerLifecycleListener;
import com.rarecandy.essentials.listener.RewardListener;
import com.rarecandy.essentials.listener.UtilityListener;
import com.rarecandy.essentials.listener.WorldAndDeathListener;
import com.rarecandy.essentials.permission.EssentialsPermissionNodes;
import com.rarecandy.essentials.permission.PixelmonPermissionCompat;
import com.rarecandy.essentials.placeholder.EssentialsPlaceholders;
import com.rarecandy.essentials.service.AfkService;
import com.rarecandy.essentials.service.ChatFilterService;
import com.rarecandy.essentials.service.CommandCooldownService;
import com.rarecandy.essentials.service.DeathAndRespawnService;
import com.rarecandy.essentials.service.EconomyService;
import com.rarecandy.essentials.service.EssentialsSignService;
import com.rarecandy.essentials.service.FreezeService;
import com.rarecandy.essentials.service.HomeService;
import com.rarecandy.essentials.service.IgnoreService;
import com.rarecandy.essentials.service.InventoryInspectionService;
import com.rarecandy.essentials.service.JailService;
import com.rarecandy.essentials.service.KitService;
import com.rarecandy.essentials.service.MailService;
import com.rarecandy.essentials.service.MessagingService;
import com.rarecandy.essentials.service.NicknameService;
import com.rarecandy.essentials.service.PlayerUtilityService;
import com.rarecandy.essentials.service.PunishmentService;
import com.rarecandy.essentials.service.RewardService;
import com.rarecandy.essentials.service.RtpService;
import com.rarecandy.essentials.service.StaffChatAndBroadcastService;
import com.rarecandy.essentials.service.StaffNotesAndExtrasService;
import com.rarecandy.essentials.service.TeleportService;
import com.rarecandy.essentials.service.TpaService;
import com.rarecandy.essentials.service.VanishService;
import com.rarecandy.essentials.service.WarpService;
import com.rarecandy.essentials.service.WorkstationAndMiscService;
import com.rarecandy.essentials.service.WorldTimeWeatherService;
import com.rarecandy.essentials.storage.EssentialsDatabase;
import com.rarecandy.essentials.storage.SpawnService;
import com.rarecandy.essentials.storage.UserRepository;
import com.rarecandy.rarecandyapi.database.DatabaseManager;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

@Mod(RareCandyEssentialsMod.MOD_ID)
public class RareCandyEssentialsMod {

    public static final String MOD_ID = "rarecandyessentials";
    public static final String VERSION = "1.2.0-rc.7";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final AtomicBoolean LISTENERS_REGISTERED = new AtomicBoolean(false);

    public RareCandyEssentialsMod(IEventBus modEventBus) {
        modEventBus.addListener(this::onCommonSetup);
        NeoForge.EVENT_BUS.addListener(EssentialsPermissionNodes::onGatherNodes);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOW, PixelmonPermissionCompat::onGatherNodes);
        NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(this::onServerStarting);
        NeoForge.EVENT_BUS.addListener(this::onServerStarted);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, this::onServerStopping);
        NeoForge.EVENT_BUS.addListener(this::onServerStopped);
        AfkService.setVanishChecker(VanishService::isVanished);
        EssentialsPlaceholders.register();
    }

    private void onCommonSetup(FMLCommonSetupEvent event) {
        Path configRoot = FMLPaths.CONFIGDIR.get();
        EssentialsConfig.load(configRoot);
        EssentialsExtraConfig.load(configRoot);
        VanishConfig.load(configRoot);
        LiteBansExtraConfig.load(configRoot);
        LocaleConfig.load(configRoot);
        TextFileStore.load(configRoot);
        WorthConfig.load(configRoot);
        CustomCommandConfig.load(configRoot);
        PixelmonPermissionCompat.ensurePixelmonMapPopulated();
        registerModuleListeners();
        LOGGER.info("[RareCandyEssentials] Common setup complete (v{}, {} permission nodes).",
                VERSION, EssentialsPermissionNodes.size());
    }

    private void registerModuleListeners() {
        if (!LISTENERS_REGISTERED.compareAndSet(false, true)) {
            return;
        }
        EssentialsConfig.MasterModules master = EssentialsConfig.masterModules();
        NeoForge.EVENT_BUS.register(new PlayerLifecycleListener());
        NeoForge.EVENT_BUS.register(new GuiSecurityListener());
        if (master.essentialsCore()) {
            NeoForge.EVENT_BUS.register(new ChatAndActivityListener());
            NeoForge.EVENT_BUS.register(new TablistListener());
            NeoForge.EVENT_BUS.register(new UtilityListener());
            NeoForge.EVENT_BUS.register(new WorldAndDeathListener());
            NeoForge.EVENT_BUS.register(new EconomyAndSignListener());
            NeoForge.EVENT_BUS.register(new EssentialsExtraListener());
        }
        if (master.moderation()) {
            NeoForge.EVENT_BUS.register(new ModerationListener());
        }
        if (master.kits()) {
            NeoForge.EVENT_BUS.register(new KitListener());
        }
        if (master.rewards()) {
            NeoForge.EVENT_BUS.register(new RewardListener());
        }
    }

    private void onRegisterCommands(RegisterCommandsEvent event) {
        CommandRegistrar.register(event.getDispatcher(), event.getBuildContext());
    }

    private void onServerStarting(ServerStartingEvent event) {
        Path configRoot = FMLPaths.CONFIGDIR.get();
        EssentialsConfig.load(configRoot);
        EssentialsExtraConfig.load(configRoot);
        VanishConfig.load(configRoot);
        LiteBansExtraConfig.load(configRoot);
        LocaleConfig.load(configRoot);
        TextFileStore.load(configRoot);
        WorthConfig.load(configRoot);
        CustomCommandConfig.load(configRoot);
        PixelmonPermissionCompat.ensurePixelmonMapPopulated();

        if (!DatabaseManager.isInitialized()) {
            DatabaseManager.initStandalone(configRoot.resolve("rarecandyapi"));
        }
        boolean dbReady = EssentialsDatabase.init();
        if (dbReady) {
            EssentialsConfig.MasterModules master = EssentialsConfig.masterModules();
            int spawnCount = master.essentialsCore() ? SpawnService.reloadFromDatabase() : 0;
            int warpCount = master.essentialsCore() ? WarpService.reloadFromDatabase() : 0;
            int jailCount = master.moderation() ? JailService.reloadFromDatabase() : 0;
            int kitCount = master.kits() ? KitService.reload(configRoot) : 0;
            int signCount = master.essentialsCore() ? EssentialsSignService.reloadFromDatabase() : 0;
            if (master.moderation()) {
                PunishmentService.warmCachesFromDatabase(System.currentTimeMillis());
                VanishService.reloadFromDatabase();
                StaffNotesAndExtrasService.warmShadowMutes();
            }
            int rewardTiers = master.rewards() ? RewardService.reload(configRoot) : 0;
            int rewardChests = master.rewards() ? RewardService.reloadChestsFromDatabase() : 0;
            LOGGER.info("[RareCandyEssentials] Database ready ({}), loaded {} spawn(s), {} warp(s), {} jail(s), {} kit(s) ({} categories), {} sign(s), {} custom command(s), {} reward tier(s), and {} reward chest(s).",
                    EssentialsDatabase.getBackendName(), spawnCount, warpCount, jailCount, kitCount,
                    KitService.categorySize(), signCount, CustomCommandConfig.get().commands().size(),
                    rewardTiers, rewardChests);
        } else {
            EssentialsConfig.MasterModules master = EssentialsConfig.masterModules();
            int kitCount = master.kits() ? KitService.reload(configRoot) : 0;
            int rewardTiers = master.rewards() ? RewardService.reload(configRoot) : 0;
            LOGGER.warn("[RareCandyEssentials] Running without active database persistence (loaded {} TOML kit(s), {} reward tier(s)).",
                    kitCount, rewardTiers);
        }
        UserRepository.startPeriodicFlush();
    }

    private void onServerStarted(ServerStartedEvent event) {
        TablistService.evaluateState(EssentialsConfig.get());
        LuckPermsTablistBridge.register();
        EssentialsPlaceholders.registerRareCandyPlaceholders();
        LOGGER.info("[RareCandyEssentials] Started v{} (respectEcoBridge={}, enableRootEcoCommands={}, enableChatFormatting={}, tablist={}, pixelmonCompat={}).",
                VERSION,
                EssentialsConfig.get().respectEcoBridge(),
                EssentialsConfig.get().enableRootEcoCommands(),
                EssentialsConfig.get().enableChatFormatting(),
                TablistService.getStatusSummary(),
                EssentialsConfig.get().fixPixelmonMissingPermissionNodes());
    }

    private void onServerStopping(ServerStoppingEvent event) {
        LuckPermsTablistBridge.unregister();
        UserRepository.stopPeriodicFlush();
        if (event.getServer() != null && event.getServer().getPlayerList() != null) {
            for (net.minecraft.server.level.ServerPlayer online : event.getServer().getPlayerList().getPlayers()) {
                UserRepository.getCached(online.getUUID()).ifPresent(user -> {
                    var loc = TeleportService.captureLocation(online);
                    user.setLogoutLocation(loc);
                    user.setLastLocation(loc);
                });
            }
        }
        int flushed = UserRepository.flushAllSync(System.currentTimeMillis());
        PlayerUtilityService.flushAllSync();
        LOGGER.info("[RareCandyEssentials] Flushed {} user record(s) before shutdown.", flushed);
        clearRuntimeCaches();
    }

    private void onServerStopped(ServerStoppedEvent event) {
        EssentialsDatabase.resetState();
        clearRuntimeCaches();
    }

    private static void clearRuntimeCaches() {
        UserRepository.clearCache();
        SpawnService.clear();
        WarpService.clearAll();
        HomeService.clearAll();
        TpaService.clearAll();
        TeleportService.clearAll();
        RtpService.clearAll();
        IgnoreService.clearAll();
        MessagingService.clearAll();
        NicknameService.clearAll();
        AfkService.clearAll();
        PunishmentService.clearAll();
        JailService.clearAll();
        VanishService.clearAll();
        FreezeService.clearAll();
        StaffNotesAndExtrasService.clearAll();
        ChatFilterService.clearAll();
        KitService.clearAll();
        CustomCommandService.clearAll();
        PlayerUtilityService.clearAll();
        WorkstationAndMiscService.clearAll();
        WorldTimeWeatherService.clearAll();
        DeathAndRespawnService.clearAll();
        EconomyService.clearAll();
        EssentialsSignService.clearAll();
        MailService.clearAll();
        CommandCooldownService.clearAll();
        StaffChatAndBroadcastService.clearAll();
        InventoryInspectionService.clearAll();
        RewardService.clearAll();
        com.rarecandy.essentials.ui.gui.GuiSecurityUtil.clearAllWatches();
        com.rarecandy.essentials.ui.gui.SeamlessMenuNavigator.clearAll();
    }
}
