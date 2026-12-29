package com.rarecandy.essentials.service;

import com.mojang.logging.LogUtils;
import com.rarecandy.essentials.config.EssentialsConfig;
import com.rarecandy.essentials.config.LocaleConfig;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.service.InspectionLayout.AccessDecision;
import com.rarecandy.essentials.service.InspectionLayout.InspectionMode;
import com.rarecandy.essentials.service.InspectionLayout.InspectionType;
import com.rarecandy.essentials.service.InspectionLayout.SessionRecord;
import com.rarecandy.essentials.service.InspectionLayout.SessionTracker;
import com.rarecandy.essentials.storage.EssentialsDatabase;
import com.rarecandy.essentials.ui.gui.GuiSecurityUtil;
import com.rarecandy.essentials.ui.gui.InspectionEditMenu;
import com.rarecandy.essentials.ui.gui.LockedChestMenu;
import com.rarecandy.essentials.util.PlayerLookupService;
import com.rarecandy.rarecandyapi.command.CommandHelper;
import com.rarecandy.rarecandyapi.database.DatabaseManager;
import com.rarecandy.rarecandyapi.util.ColorUtils;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Unit;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.PlayerEnderChestContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

public final class InventoryInspectionService {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final long CI_CONFIRM_WINDOW_MS = 30_000L;
    private static final ConcurrentHashMap<UUID, Boolean> CI_CONFIRM_ENABLED = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<UUID, Long> CI_CONFIRM_EXPIRES = new ConcurrentHashMap<>();

    private static final SessionTracker SESSION_TRACKER = new SessionTracker();
    private static final ConcurrentHashMap<Long, ActiveSession> ACTIVE_SESSIONS = new ConcurrentHashMap<>();
    private static final AtomicLong TICK_COUNTER = new AtomicLong(0L);

    private InventoryInspectionService() {
    }

    public static void loadCiConfirmOnJoin(UUID uuid) {
        if (uuid == null || !DatabaseManager.isAvailable()) {
            return;
        }
        DatabaseManager.runAsyncDbTask(() -> {
            boolean enabled = EssentialsDatabase.loadCiConfirmSync(uuid);
            CI_CONFIRM_ENABLED.put(uuid, enabled);
        });
    }

    public static boolean isCiConfirmEnabled(UUID uuid) {
        return uuid != null && Boolean.TRUE.equals(CI_CONFIRM_ENABLED.get(uuid));
    }

    public static boolean toggleCiConfirm(UUID uuid) {
        boolean next = !isCiConfirmEnabled(uuid);
        CI_CONFIRM_ENABLED.put(uuid, next);
        if (!next) {
            CI_CONFIRM_EXPIRES.remove(uuid);
        }
        long now = System.currentTimeMillis();
        DatabaseManager.runAsyncDbTask(() -> EssentialsDatabase.saveCiConfirmSync(uuid, next, now));
        return next;
    }

    public static boolean consumeOrArmCiConfirm(UUID uuid, long nowMs) {
        if (uuid == null || !isCiConfirmEnabled(uuid)) {
            return true;
        }
        Long expires = CI_CONFIRM_EXPIRES.get(uuid);
        if (expires != null && nowMs < expires) {
            CI_CONFIRM_EXPIRES.remove(uuid);
            return true;
        }
        CI_CONFIRM_EXPIRES.put(uuid, nowMs + CI_CONFIRM_WINDOW_MS);
        return false;
    }

    public static boolean isCiConfirmArmed(UUID uuid, long nowMs) {
        if (uuid == null) {
            return false;
        }
        Long expires = CI_CONFIRM_EXPIRES.get(uuid);
        return expires != null && nowMs < expires;
    }

    public static void unloadPlayer(UUID uuid) {
        if (uuid != null) {
            CI_CONFIRM_ENABLED.remove(uuid);
            CI_CONFIRM_EXPIRES.remove(uuid);
        }
    }

    public static void clearAll() {
        CI_CONFIRM_ENABLED.clear();
        CI_CONFIRM_EXPIRES.clear();
        SESSION_TRACKER.clear();
        ACTIVE_SESSIONS.clear();
        TICK_COUNTER.set(0L);
    }

    public static boolean isSudoChat(String input) {
        return input != null && input.startsWith("c:");
    }

    public static String stripSudoChatPrefix(String input) {
        if (!isSudoChat(input)) {
            return input == null ? "" : input;
        }
        return input.substring(2).trim();
    }

    public static AccessDecision resolveInvseeAccess(ServerPlayer viewer, ServerPlayer onlineTarget, boolean targetOffline) {
        if (viewer == null) {
            return AccessDecision.DENIED;
        }
        boolean hasView = EssentialsPermissions.has(viewer, EssentialsPermissions.INVSEE);
        boolean hasModify = EssentialsPermissions.has(viewer, EssentialsPermissions.INVSEE_MODIFY);
        boolean hasOffline = EssentialsPermissions.has(viewer, EssentialsPermissions.INVSEE_OFFLINE);
        boolean isSelf = onlineTarget != null && viewer.getUUID().equals(onlineTarget.getUUID());
        boolean targetExempt = onlineTarget != null && EssentialsPermissions.has(onlineTarget, EssentialsPermissions.INVSEE_EXEMPT);
        boolean viewerBypass = EssentialsPermissions.has(viewer, EssentialsPermissions.INVSEE_EXEMPT_BYPASS);
        return InspectionLayout.evaluateAccess(hasView, hasModify, targetOffline, hasOffline, isSelf, targetExempt, viewerBypass);
    }

    public static AccessDecision resolveEnderseeAccess(ServerPlayer viewer, ServerPlayer onlineTarget, boolean targetOffline) {
        if (viewer == null) {
            return AccessDecision.DENIED;
        }
        boolean hasView = EssentialsPermissions.has(viewer, EssentialsPermissions.ENDERSEE);
        boolean hasModify = EssentialsPermissions.has(viewer, EssentialsPermissions.ENDERSEE_MODIFY);
        boolean hasOffline = EssentialsPermissions.has(viewer, EssentialsPermissions.ENDERSEE_OFFLINE);
        boolean isSelf = onlineTarget != null && viewer.getUUID().equals(onlineTarget.getUUID());
        boolean targetExempt = onlineTarget != null && EssentialsPermissions.has(onlineTarget, EssentialsPermissions.ENDERSEE_EXEMPT);
        boolean viewerBypass = EssentialsPermissions.has(viewer, EssentialsPermissions.ENDERSEE_EXEMPT_BYPASS);
        return InspectionLayout.evaluateAccess(hasView, hasModify, targetOffline, hasOffline, isSelf, targetExempt, viewerBypass);
    }

    public static boolean tryOpenInvsee(ServerPlayer viewer, String targetQuery) {
        return tryOpenInspection(viewer, targetQuery, InspectionType.INVSEE);
    }

    public static boolean tryOpenEndersee(ServerPlayer viewer, String targetQuery) {
        return tryOpenInspection(viewer, targetQuery, InspectionType.ENDERSEE);
    }

    public static boolean tryOpenEnderChestSelf(ServerPlayer viewer) {
        if (viewer == null) {
            return false;
        }
        if (!EssentialsPermissions.has(viewer, EssentialsPermissions.ENDERCHEST)) {
            CommandHelper.sendError(viewer.createCommandSourceStack(),
                    LocaleConfig.withPrefix(LocaleConfig.get(), "&cYou do not have permission to open your Ender Chest."));
            return false;
        }
        openLive(viewer, viewer, InspectionType.ENDERSEE, true);
        return true;
    }

    private static boolean tryOpenInspection(ServerPlayer viewer, String targetQuery, InspectionType type) {
        if (viewer == null || viewer.getServer() == null) {
            return false;
        }
        EssentialsConfig.ConfigSnapshot config = EssentialsConfig.get();
        LocaleConfig.LocaleSnapshot locale = LocaleConfig.get();
        if (type == InspectionType.INVSEE && !config.inspectionEnableInvsee()) {
            CommandHelper.sendError(viewer.createCommandSourceStack(),
                    LocaleConfig.withPrefix(locale, "&c/invsee is currently disabled in config/gameplay.toml."));
            return false;
        }
        if (type == InspectionType.ENDERSEE && !config.inspectionEnableEndersee()) {
            CommandHelper.sendError(viewer.createCommandSourceStack(),
                    LocaleConfig.withPrefix(locale, "&c/endersee is currently disabled in config/gameplay.toml."));
            return false;
        }
        MinecraftServer server = viewer.getServer();
        PlayerLookupService.LookupResult lookup = PlayerLookupService.resolve(server, targetQuery);
        if (lookup.isAmbiguous()) {
            CommandHelper.sendError(viewer.createCommandSourceStack(),
                    LocaleConfig.withPrefix(locale, "&cMultiple players matched '&f" + targetQuery + "&c': &e"
                            + PlayerLookupService.formatMatches(lookup.ambiguousMatches())));
            return false;
        }
        if (lookup.isNeverJoined() || lookup.uuid() == null) {
            CommandHelper.sendError(viewer.createCommandSourceStack(),
                    LocaleConfig.withPrefix(locale, "&cPlayer '&f" + targetQuery + "&c' has never joined this server."));
            return false;
        }
        ServerPlayer onlineTarget = server.getPlayerList().getPlayer(lookup.uuid());
        boolean isOffline = onlineTarget == null || onlineTarget.hasDisconnected();
        if (isOffline && !config.inspectionEnableOffline()) {
            CommandHelper.sendError(viewer.createCommandSourceStack(),
                    LocaleConfig.withPrefix(locale, "&cOffline player inspection is disabled in config/gameplay.toml."));
            return false;
        }
        AccessDecision decision = type == InspectionType.INVSEE
                ? resolveInvseeAccess(viewer, onlineTarget, isOffline)
                : resolveEnderseeAccess(viewer, onlineTarget, isOffline);
        switch (decision) {
            case DENIED -> {
                CommandHelper.sendError(viewer.createCommandSourceStack(),
                        LocaleConfig.withPrefix(locale, "&cYou do not have permission to inspect players' " + type.label() + "."));
                return false;
            }
            case OFFLINE_DENIED -> {
                CommandHelper.sendError(viewer.createCommandSourceStack(),
                        LocaleConfig.withPrefix(locale, "&cYou do not have permission to inspect offline players' " + type.label() + "."));
                return false;
            }
            case EXEMPT -> {
                CommandHelper.sendError(viewer.createCommandSourceStack(),
                        LocaleConfig.withPrefix(locale, "&c" + lookup.name() + " is exempt from " + type.label() + " inspection."));
                return false;
            }
            case VIEW_ONLY, EDIT -> {
                boolean allowModify = decision == AccessDecision.EDIT;
                if (isOffline) {
                    return openOffline(viewer, server, lookup.uuid(), lookup.name(), type, allowModify);
                }
                openLive(viewer, onlineTarget, type, allowModify);
                return true;
            }
        }
        return false;
    }

    public static void openInvsee(ServerPlayer viewer, ServerPlayer target, boolean allowModify) {
        if (viewer == null || target == null) {
            return;
        }
        openLive(viewer, target, InspectionType.INVSEE, allowModify);
    }

    public static void openEnderChest(ServerPlayer viewer, ServerPlayer target, boolean allowModify) {
        if (viewer == null || target == null) {
            return;
        }
        openLive(viewer, target, InspectionType.ENDERSEE, allowModify);
    }

    private static void openLive(ServerPlayer viewer, ServerPlayer target, InspectionType type, boolean allowModify) {
        if (viewer == null || target == null || target.hasDisconnected()) {
            return;
        }
        InspectionMode mode = allowModify ? InspectionMode.LIVE_EDIT : InspectionMode.LIVE_VIEW;
        long sessionId = SESSION_TRACKER.allocateId();
        String viewerName = viewer.getGameProfile().getName();
        String targetName = target.getGameProfile().getName();
        SessionRecord record = new SessionRecord(sessionId, viewer.getUUID(), viewerName, target.getUUID(), targetName, type, mode);
        if (!SESSION_TRACKER.tryRegister(record)) {
            return;
        }
        int rows = type == InspectionType.INVSEE ? InspectionLayout.INVSEE_ROWS : InspectionLayout.ENDERSEE_ROWS;
        Component title = Component.literal(InspectionLayout.formatTitle(targetName, type, allowModify, false));

        if (!allowModify) {
            SimpleContainer snapshot = new SimpleContainer(rows * 9);
            populateLockedSnapshot(snapshot, target, type);
            ActiveSession session = new ActiveSession(record, viewer, target, snapshot, null, null);
            ACTIVE_SESSIONS.put(sessionId, session);
            LockedChestMenu.open(
                    viewer,
                    title,
                    rows,
                    snapshot,
                    Set.of(),
                    Map.of(),
                    menu -> closeSessionCleanup(session, false)
            );
            return;
        }

        if (type == InspectionType.INVSEE) {
            LiveInventoryAdapter adapter = new LiveInventoryAdapter(target);
            ActiveSession session = new ActiveSession(record, viewer, target, null, adapter, null);
            ACTIVE_SESSIONS.put(sessionId, session);
            InspectionEditMenu.open(
                    viewer,
                    title,
                    rows,
                    adapter,
                    InspectionLayout.INVSEE_LOCKED_SLOTS,
                    player -> !session.isAborted() && target.isAlive() && !target.hasDisconnected(),
                    menu -> closeSessionCleanup(session, true)
            );
        } else {
            DirtyTrackingLiveContainer adapter = new DirtyTrackingLiveContainer(target.getEnderChestInventory(), target);
            ActiveSession session = new ActiveSession(record, viewer, target, null, null, adapter);
            ACTIVE_SESSIONS.put(sessionId, session);
            InspectionEditMenu.open(
                    viewer,
                    title,
                    rows,
                    adapter,
                    InspectionLayout.ENDERSEE_LOCKED_SLOTS,
                    player -> !session.isAborted() && target.isAlive() && !target.hasDisconnected(),
                    menu -> closeSessionCleanup(session, true)
            );
        }
    }

    private static boolean openOffline(
            ServerPlayer viewer,
            MinecraftServer server,
            UUID targetUuid,
            String targetName,
            InspectionType type,
            boolean allowModify
    ) {
        LocaleConfig.LocaleSnapshot locale = LocaleConfig.get();
        Path datPath = OfflinePlayerDataStorage.resolvePlayerDataPath(server, targetUuid);
        if (datPath == null || !OfflinePlayerDataStorage.hasPlayerData(server, targetUuid)) {
            CommandHelper.sendError(viewer.createCommandSourceStack(),
                    LocaleConfig.withPrefix(locale, "&cNo playerdata file found for offline player '&f" + targetName + "&c'."));
            return false;
        }
        if (allowModify) {
            Optional<UUID> existingEditor = SESSION_TRACKER.getOfflineEditor(targetUuid);
            if (existingEditor.isPresent() && !existingEditor.get().equals(viewer.getUUID())) {
                CommandHelper.sendError(viewer.createCommandSourceStack(),
                        LocaleConfig.withPrefix(locale, "&cAnother staff member is currently editing &f" + targetName + "&c's offline data."));
                return false;
            }
        }
        int rows = type == InspectionType.INVSEE ? InspectionLayout.INVSEE_ROWS : InspectionLayout.ENDERSEE_ROWS;
        int size = rows * 9;
        ItemStack[] loadedItems;
        if (type == InspectionType.INVSEE) {
            Optional<ItemStack[]> invOpt = OfflinePlayerDataStorage.loadInventory(datPath, server.registryAccess());
            if (invOpt.isEmpty()) {
                CommandHelper.sendError(viewer.createCommandSourceStack(),
                        LocaleConfig.withPrefix(locale, "&cFailed to read offline inventory data for &f" + targetName + "&c."));
                return false;
            }
            loadedItems = invOpt.get();
        } else {
            Optional<PlayerEnderChestContainer> ecOpt = OfflinePlayerDataStorage.loadEnderChest(datPath, server.registryAccess());
            if (ecOpt.isEmpty()) {
                CommandHelper.sendError(viewer.createCommandSourceStack(),
                        LocaleConfig.withPrefix(locale, "&cFailed to read offline ender chest data for &f" + targetName + "&c."));
                return false;
            }
            PlayerEnderChestContainer ec = ecOpt.get();
            loadedItems = new ItemStack[InspectionLayout.ENDERSEE_SIZE];
            for (int i = 0; i < loadedItems.length; i++) {
                loadedItems[i] = ec.getItem(i).copy();
            }
        }

        InspectionMode mode = allowModify ? InspectionMode.OFFLINE_EDIT : InspectionMode.OFFLINE_VIEW;
        long sessionId = SESSION_TRACKER.allocateId();
        SessionRecord record = new SessionRecord(
                sessionId, viewer.getUUID(), viewer.getGameProfile().getName(), targetUuid, targetName, type, mode
        );
        if (!SESSION_TRACKER.tryRegister(record)) {
            CommandHelper.sendError(viewer.createCommandSourceStack(),
                    LocaleConfig.withPrefix(locale, "&cAnother staff member is currently editing &f" + targetName + "&c's offline data."));
            return false;
        }
        Component title = Component.literal(InspectionLayout.formatTitle(targetName, type, allowModify, true));

        if (!allowModify) {
            SimpleContainer snapshot = new SimpleContainer(size);
            if (type == InspectionType.INVSEE) {
                populateInvseeFromArray(snapshot, loadedItems, true, false, true);
            } else {
                for (int i = 0; i < InspectionLayout.ENDERSEE_SIZE; i++) {
                    ItemStack stack = loadedItems[i];
                    snapshot.setItem(i, (stack == null || stack.isEmpty()) ? ItemStack.EMPTY : GuiSecurityUtil.stampLocked(stack));
                }
            }
            ActiveSession session = new ActiveSession(record, viewer, null, snapshot, null, null);
            ACTIVE_SESSIONS.put(sessionId, session);
            LockedChestMenu.open(
                    viewer,
                    title,
                    rows,
                    snapshot,
                    Set.of(),
                    Map.of(),
                    menu -> closeSessionCleanup(session, false)
            );
            return true;
        }

        OfflineTrackingContainer editable = new OfflineTrackingContainer(size, type, loadedItems);
        ActiveSession session = new ActiveSession(record, viewer, null, editable, null, null);
        session.setOfflineTarget(server, datPath);
        ACTIVE_SESSIONS.put(sessionId, session);
        Set<Integer> lockedSlots = type == InspectionType.INVSEE
                ? InspectionLayout.INVSEE_LOCKED_SLOTS
                : InspectionLayout.ENDERSEE_LOCKED_SLOTS;
        InspectionEditMenu.open(
                viewer,
                title,
                rows,
                editable,
                lockedSlots,
                player -> !session.isAborted() && server.getPlayerList().getPlayer(targetUuid) == null,
                menu -> closeOfflineEditSession(session, editable)
        );
        return true;
    }

    private static void closeSessionCleanup(ActiveSession session, boolean isLiveEdit) {
        if (session == null) {
            return;
        }
        try {
            if (isLiveEdit && !session.isAborted() && EssentialsConfig.get().inspectionLogInventoryEdits()) {
                int changes = 0;
                if (session.liveInvAdapter != null) {
                    changes = session.liveInvAdapter.getChangedSlotCount();
                } else if (session.liveEcAdapter != null) {
                    changes = session.liveEcAdapter.getChangedSlotCount();
                }
                if (changes > 0) {
                    LOGGER.info("[RareCandyEssentials] [Inspection] {}", InspectionLayout.formatAuditMessage(
                            session.record.viewerName(),
                            session.record.targetName(),
                            session.record.type(),
                            false,
                            changes
                    ));
                }
            }
        } finally {
            ACTIVE_SESSIONS.remove(session.record.sessionId());
            SESSION_TRACKER.unregister(session.record.viewerUuid(), session.record.sessionId());
        }
    }

    private static void closeOfflineEditSession(ActiveSession session, OfflineTrackingContainer container) {
        try {
            if (session.isAborted()) {
                return;
            }
            MinecraftServer server = session.server;
            if (server == null || session.datPath == null) {
                return;
            }
            if (server.getPlayerList().getPlayer(session.record.targetUuid()) != null) {
                LOGGER.warn("[RareCandyEssentials] Aborted offline save for {} because target is now online.",
                        session.record.targetName());
                return;
            }
            int changes = container.countChangesFromInitial();
            if (changes <= 0) {
                return;
            }
            boolean saved;
            if (session.record.type() == InspectionType.INVSEE) {
                ItemStack[] out = container.exportInventoryArray();
                saved = OfflinePlayerDataStorage.saveInventory(session.datPath, server.registryAccess(), out);
            } else {
                SimpleContainer ecOut = container.exportEnderChestContainer();
                saved = OfflinePlayerDataStorage.saveEnderChest(session.datPath, server.registryAccess(), ecOut);
            }
            if (saved) {
                if (EssentialsConfig.get().inspectionLogInventoryEdits()) {
                    LOGGER.info("[RareCandyEssentials] [Inspection] {}", InspectionLayout.formatAuditMessage(
                            session.record.viewerName(),
                            session.record.targetName(),
                            session.record.type(),
                            true,
                            changes
                    ));
                }
                if (!session.viewer.hasDisconnected()) {
                    CommandHelper.sendSuccess(session.viewer.createCommandSourceStack(),
                            LocaleConfig.withPrefix(LocaleConfig.get(),
                                    "&aSaved &f" + changes + " &aoffline change(s) to &f" + session.record.targetName()
                                            + "&a's " + session.record.type().label() + "."));
                }
            } else if (!session.viewer.hasDisconnected()) {
                CommandHelper.sendError(session.viewer.createCommandSourceStack(),
                        LocaleConfig.withPrefix(LocaleConfig.get(),
                                "&cFailed to save offline changes for &f" + session.record.targetName() + "&c. Check server logs."));
            }
        } finally {
            ACTIVE_SESSIONS.remove(session.record.sessionId());
            SESSION_TRACKER.unregister(session.record.viewerUuid(), session.record.sessionId());
        }
    }

    public static void onTargetLoggedOut(ServerPlayer target) {
        if (target == null) {
            return;
        }
        List<SessionRecord> affected = SESSION_TRACKER.popLiveSessionsForTarget(target.getUUID());
        for (SessionRecord rec : affected) {
            ActiveSession session = ACTIVE_SESSIONS.remove(rec.sessionId());
            if (session != null) {
                session.markAborted();
                if (!session.viewer.hasDisconnected()) {
                    session.viewer.closeContainer();
                    CommandHelper.sendError(session.viewer.createCommandSourceStack(),
                            LocaleConfig.withPrefix(LocaleConfig.get(),
                                    "&eClosed inspection of &f" + rec.targetName() + " &ebecause they logged out."));
                }
            }
        }
    }

    public static void onTargetLoggedIn(UUID targetUuid) {
        if (targetUuid == null) {
            return;
        }
        List<SessionRecord> affected = SESSION_TRACKER.popOfflineSessionsForTarget(targetUuid);
        for (SessionRecord rec : affected) {
            ActiveSession session = ACTIVE_SESSIONS.remove(rec.sessionId());
            if (session != null) {
                session.markAborted();
                if (!session.viewer.hasDisconnected()) {
                    session.viewer.closeContainer();
                    CommandHelper.sendError(session.viewer.createCommandSourceStack(),
                            LocaleConfig.withPrefix(LocaleConfig.get(),
                                    "&cClosed offline inspection of &f" + rec.targetName()
                                            + " &cbecause they logged in. No offline changes were saved."));
                }
            }
        }
    }

    public static void tickSessions(MinecraftServer server) {
        if (server == null || ACTIVE_SESSIONS.isEmpty()) {
            return;
        }
        long tick = TICK_COUNTER.incrementAndGet();
        int refreshInterval = Math.max(1, EssentialsConfig.get().inspectionLiveRefreshTicks());
        boolean refreshDue = (tick % refreshInterval) == 0L;

        for (ActiveSession session : List.copyOf(ACTIVE_SESSIONS.values())) {
            if (session.isAborted()) {
                continue;
            }
            if (session.viewer.hasDisconnected()) {
                session.markAborted();
                ACTIVE_SESSIONS.remove(session.record.sessionId());
                SESSION_TRACKER.unregister(session.record.viewerUuid(), session.record.sessionId());
                continue;
            }
            if (!session.record.mode().isOffline()) {
                ServerPlayer target = session.onlineTarget;
                if (target == null || target.hasDisconnected() || !target.isAlive()) {
                    session.markAborted();
                    ACTIVE_SESSIONS.remove(session.record.sessionId());
                    SESSION_TRACKER.unregister(session.record.viewerUuid(), session.record.sessionId());
                    session.viewer.closeContainer();
                    CommandHelper.sendError(session.viewer.createCommandSourceStack(),
                            LocaleConfig.withPrefix(LocaleConfig.get(),
                                    "&eClosed inspection of &f" + session.record.targetName() + " &ebecause they went offline."));
                    continue;
                }
                if (refreshDue && session.record.mode() == InspectionMode.LIVE_VIEW && session.snapshotContainer != null) {
                    populateLockedSnapshot(session.snapshotContainer, target, session.record.type());
                    if (session.viewer.containerMenu != null) {
                        session.viewer.containerMenu.broadcastChanges();
                    }
                }
            }
        }
    }

    private static void populateLockedSnapshot(SimpleContainer container, ServerPlayer target, InspectionType type) {
        if (type == InspectionType.INVSEE) {
            Inventory inv = target.getInventory();
            ItemStack[] items = new ItemStack[InspectionLayout.INV_TOTAL_SLOTS];
            for (int i = 0; i < InspectionLayout.INV_TOTAL_SLOTS; i++) {
                items[i] = inv.getItem(i);
            }
            populateInvseeFromArray(container, items, true, false, false);
        } else {
            PlayerEnderChestContainer ec = target.getEnderChestInventory();
            for (int i = 0; i < InspectionLayout.ENDERSEE_SIZE; i++) {
                ItemStack stack = ec.getItem(i);
                container.setItem(i, stack.isEmpty() ? ItemStack.EMPTY : GuiSecurityUtil.stampLocked(stack));
            }
        }
    }

    private static void populateInvseeFromArray(
            SimpleContainer container,
            ItemStack[] items,
            boolean lockItems,
            boolean editMode,
            boolean offline
    ) {
        for (int guiSlot = 0; guiSlot < InspectionLayout.INVSEE_SIZE; guiSlot++) {
            int invIndex = InspectionLayout.mapGuiSlotToInventoryIndex(guiSlot);
            if (invIndex >= 0) {
                ItemStack stack = (invIndex < items.length && items[invIndex] != null) ? items[invIndex] : ItemStack.EMPTY;
                if (stack.isEmpty()) {
                    container.setItem(guiSlot, ItemStack.EMPTY);
                } else {
                    container.setItem(guiSlot, lockItems ? GuiSecurityUtil.stampLocked(stack) : stack.copy());
                }
            } else if (guiSlot == InspectionLayout.STATUS_SLOT) {
                container.setItem(guiSlot, createStatusIndicator(editMode, offline));
            } else {
                container.setItem(guiSlot, createDividerGlass());
            }
        }
    }

    private static ItemStack createDividerGlass() {
        ItemStack glass = new ItemStack(Items.TINTED_GLASS);
        glass.set(DataComponents.HIDE_TOOLTIP, Unit.INSTANCE);
        return GuiSecurityUtil.stampLocked(glass);
    }

    private static ItemStack createStatusIndicator(boolean editMode, boolean offline) {
        ItemStack indicator = new ItemStack(editMode ? Items.LIME_CONCRETE : Items.GRAY_CONCRETE);
        String nameText = editMode ? "&aEdit Mode" : "&7View Only";
        String line1 = editMode ? "&7Changes save to target." : "&7Read-only snapshot.";
        String line2 = offline ? "&eTarget is offline (.dat)." : "&aTarget is online (live).";
        indicator.set(DataComponents.CUSTOM_NAME, ColorUtils.format(nameText));
        indicator.set(DataComponents.LORE, new ItemLore(List.of(ColorUtils.format(line1), ColorUtils.format(line2))));
        return GuiSecurityUtil.stampLocked(indicator);
    }

    public static int clearInventory(ServerPlayer target, String optionalItemId) {
        if (target == null) {
            return 0;
        }
        Inventory inv = target.getInventory();
        Item filter = null;
        if (optionalItemId != null && !optionalItemId.isBlank()) {
            ResourceLocation id = ResourceLocation.tryParse(optionalItemId.trim());
            if (id == null) {
                return -1;
            }
            Optional<Item> itemOpt = BuiltInRegistries.ITEM.getOptional(id);
            if (itemOpt.isEmpty()) {
                return -1;
            }
            filter = itemOpt.get();
        }
        int removed = 0;
        int size = inv.getContainerSize();
        for (int i = 0; i < size; i++) {
            ItemStack stack = inv.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (filter == null || stack.is(filter)) {
                removed += stack.getCount();
                inv.setItem(i, ItemStack.EMPTY);
            }
        }
        inv.setChanged();
        target.inventoryMenu.broadcastChanges();
        return removed;
    }

    private static final class ActiveSession {
        final SessionRecord record;
        final ServerPlayer viewer;
        final ServerPlayer onlineTarget;
        final SimpleContainer snapshotContainer;
        final LiveInventoryAdapter liveInvAdapter;
        final DirtyTrackingLiveContainer liveEcAdapter;
        final AtomicBoolean aborted = new AtomicBoolean(false);
        MinecraftServer server;
        Path datPath;

        ActiveSession(
                SessionRecord record,
                ServerPlayer viewer,
                ServerPlayer onlineTarget,
                SimpleContainer snapshotContainer,
                LiveInventoryAdapter liveInvAdapter,
                DirtyTrackingLiveContainer liveEcAdapter
        ) {
            this.record = record;
            this.viewer = viewer;
            this.onlineTarget = onlineTarget;
            this.snapshotContainer = snapshotContainer;
            this.liveInvAdapter = liveInvAdapter;
            this.liveEcAdapter = liveEcAdapter;
        }

        void setOfflineTarget(MinecraftServer server, Path datPath) {
            this.server = server;
            this.datPath = datPath;
        }

        void markAborted() {
            aborted.set(true);
        }

        boolean isAborted() {
            return aborted.get();
        }
    }

    private static final class LiveInventoryAdapter implements Container {
        private final ServerPlayer target;
        private final ItemStack dividerItem = createDividerGlass();
        private final ItemStack statusItem = createStatusIndicator(true, false);
        private final Set<Integer> changedSlots = new HashSet<>();
        private boolean mutated = false;

        LiveInventoryAdapter(ServerPlayer target) {
            this.target = target;
        }

        int getChangedSlotCount() {
            return Math.max(changedSlots.size(), mutated ? 1 : 0);
        }

        @Override
        public int getContainerSize() {
            return InspectionLayout.INVSEE_SIZE;
        }

        @Override
        public boolean isEmpty() {
            return false;
        }

        @Override
        public ItemStack getItem(int guiSlot) {
            int invIndex = InspectionLayout.mapGuiSlotToInventoryIndex(guiSlot);
            if (invIndex >= 0) {
                return target.getInventory().getItem(invIndex);
            }
            if (guiSlot == InspectionLayout.STATUS_SLOT) {
                return statusItem.copy();
            }
            return dividerItem.copy();
        }

        @Override
        public ItemStack removeItem(int guiSlot, int amount) {
            int invIndex = InspectionLayout.mapGuiSlotToInventoryIndex(guiSlot);
            if (invIndex < 0) {
                return ItemStack.EMPTY;
            }
            ItemStack result = target.getInventory().removeItem(invIndex, amount);
            if (!result.isEmpty()) {
                changedSlots.add(invIndex);
                target.inventoryMenu.broadcastChanges();
            }
            return result;
        }

        @Override
        public ItemStack removeItemNoUpdate(int guiSlot) {
            int invIndex = InspectionLayout.mapGuiSlotToInventoryIndex(guiSlot);
            if (invIndex < 0) {
                return ItemStack.EMPTY;
            }
            ItemStack result = target.getInventory().removeItemNoUpdate(invIndex);
            if (!result.isEmpty()) {
                changedSlots.add(invIndex);
            }
            return result;
        }

        @Override
        public void setItem(int guiSlot, ItemStack stack) {
            int invIndex = InspectionLayout.mapGuiSlotToInventoryIndex(guiSlot);
            if (invIndex < 0) {
                return;
            }
            ItemStack prev = target.getInventory().getItem(invIndex);
            if (!ItemStack.matches(prev, stack)) {
                changedSlots.add(invIndex);
            }
            target.getInventory().setItem(invIndex, stack);
            target.inventoryMenu.broadcastChanges();
        }

        @Override
        public void setChanged() {
            mutated = true;
            target.getInventory().setChanged();
            target.inventoryMenu.broadcastChanges();
        }

        @Override
        public boolean stillValid(Player player) {
            return target.isAlive() && !target.hasDisconnected();
        }

        @Override
        public void clearContent() {
            for (int i = 0; i < InspectionLayout.INV_TOTAL_SLOTS; i++) {
                if (!target.getInventory().getItem(i).isEmpty()) {
                    changedSlots.add(i);
                }
            }
            target.getInventory().clearContent();
            target.inventoryMenu.broadcastChanges();
        }
    }

    private static final class DirtyTrackingLiveContainer implements Container {
        private final Container delegate;
        private final ServerPlayer target;
        private final Set<Integer> changedSlots = new HashSet<>();
        private boolean mutated = false;

        DirtyTrackingLiveContainer(Container delegate, ServerPlayer target) {
            this.delegate = delegate;
            this.target = target;
        }

        int getChangedSlotCount() {
            return Math.max(changedSlots.size(), mutated ? 1 : 0);
        }

        @Override
        public int getContainerSize() {
            return delegate.getContainerSize();
        }

        @Override
        public boolean isEmpty() {
            return delegate.isEmpty();
        }

        @Override
        public ItemStack getItem(int slot) {
            return delegate.getItem(slot);
        }

        @Override
        public ItemStack removeItem(int slot, int amount) {
            ItemStack removed = delegate.removeItem(slot, amount);
            if (!removed.isEmpty()) {
                changedSlots.add(slot);
                target.inventoryMenu.broadcastChanges();
            }
            return removed;
        }

        @Override
        public ItemStack removeItemNoUpdate(int slot) {
            ItemStack removed = delegate.removeItemNoUpdate(slot);
            if (!removed.isEmpty()) {
                changedSlots.add(slot);
            }
            return removed;
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
            ItemStack prev = delegate.getItem(slot);
            if (!ItemStack.matches(prev, stack)) {
                changedSlots.add(slot);
            }
            delegate.setItem(slot, stack);
            target.inventoryMenu.broadcastChanges();
        }

        @Override
        public void setChanged() {
            mutated = true;
            delegate.setChanged();
            target.inventoryMenu.broadcastChanges();
        }

        @Override
        public boolean stillValid(Player player) {
            return target.isAlive() && !target.hasDisconnected();
        }

        @Override
        public void clearContent() {
            for (int i = 0; i < delegate.getContainerSize(); i++) {
                if (!delegate.getItem(i).isEmpty()) {
                    changedSlots.add(i);
                }
            }
            delegate.clearContent();
            target.inventoryMenu.broadcastChanges();
        }
    }

    private static final class OfflineTrackingContainer extends SimpleContainer {
        private final InspectionType type;
        private final ItemStack[] initialSnapshot;

        OfflineTrackingContainer(int size, InspectionType type, ItemStack[] loadedItems) {
            super(size);
            this.type = type;
            this.initialSnapshot = new ItemStack[loadedItems.length];
            for (int i = 0; i < loadedItems.length; i++) {
                this.initialSnapshot[i] = loadedItems[i] != null ? loadedItems[i].copy() : ItemStack.EMPTY;
            }
            if (type == InspectionType.INVSEE) {
                populateInvseeFromArray(this, loadedItems, false, true, true);
            } else {
                for (int i = 0; i < InspectionLayout.ENDERSEE_SIZE; i++) {
                    ItemStack stack = loadedItems[i];
                    setItem(i, stack != null ? stack.copy() : ItemStack.EMPTY);
                }
            }
        }

        int countChangesFromInitial() {
            int changes = 0;
            if (type == InspectionType.INVSEE) {
                ItemStack[] current = exportInventoryArray();
                for (int i = 0; i < InspectionLayout.INV_TOTAL_SLOTS; i++) {
                    if (!ItemStack.matches(initialSnapshot[i], current[i])) {
                        changes++;
                    }
                }
            } else {
                for (int i = 0; i < InspectionLayout.ENDERSEE_SIZE; i++) {
                    if (!ItemStack.matches(initialSnapshot[i], getItem(i))) {
                        changes++;
                    }
                }
            }
            return changes;
        }

        ItemStack[] exportInventoryArray() {
            ItemStack[] out = new ItemStack[InspectionLayout.INV_TOTAL_SLOTS];
            Arrays.fill(out, ItemStack.EMPTY);
            for (int guiSlot = 0; guiSlot < InspectionLayout.INVSEE_SIZE; guiSlot++) {
                int invIndex = InspectionLayout.mapGuiSlotToInventoryIndex(guiSlot);
                if (invIndex >= 0 && invIndex < out.length) {
                    ItemStack stack = getItem(guiSlot);
                    out[invIndex] = stack.isEmpty() ? ItemStack.EMPTY : stack.copy();
                }
            }
            return out;
        }

        SimpleContainer exportEnderChestContainer() {
            SimpleContainer out = new SimpleContainer(InspectionLayout.ENDERSEE_SIZE);
            for (int i = 0; i < InspectionLayout.ENDERSEE_SIZE; i++) {
                ItemStack stack = getItem(i);
                out.setItem(i, stack.isEmpty() ? ItemStack.EMPTY : stack.copy());
            }
            return out;
        }
    }
}
