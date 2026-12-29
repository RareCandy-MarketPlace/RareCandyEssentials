package com.rarecandy.essentials.ui.gui;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;

import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;

public final class SeamlessMenuNavigator {

    public static final long TRANSITION_DEBOUNCE_MS = 100L;

    public enum TransitionKind {
        FRESH_OPEN,
        SEAMLESS_SWAP
    }

    public enum CarriedItemPolicy {
        WIPE_ALL,
        RETURN_NON_LOCKED
    }

    public enum CarriedAction {
        NONE,
        WIPED_LOCKED,
        WIPED_TEMP,
        RETURNED_TO_PLAYER
    }

    public interface TransitionSink {
        void onDoCloseContainer();

        int nextContainerCounter();

        void onSendOpenScreen(int containerId, Object menuType, String title);

        void onSetAndInitMenu(Object newMenu);

        void onFireOpenEvent(Object newMenu);
    }

    private static final ConcurrentHashMap<UUID, Long> LAST_TRANSITION_MS = new ConcurrentHashMap<>();
    private static final Set<UUID> IN_SEAMLESS_TRANSITION = ConcurrentHashMap.newKeySet();

    private SeamlessMenuNavigator() {
    }

    public static TransitionKind classifyTransition(Object currentMenu, Object inventoryMenu) {
        return currentMenu == inventoryMenu ? TransitionKind.FRESH_OPEN : TransitionKind.SEAMLESS_SWAP;
    }

    public static boolean canPerformTransition(
            Map<UUID, Long> debounceMap,
            UUID playerId,
            Object currentMenu,
            Object expectedSourceMenu,
            boolean disconnected,
            long nowMs,
            long debounceMs
    ) {
        if (playerId == null || disconnected) {
            return false;
        }
        if (expectedSourceMenu != null && currentMenu != expectedSourceMenu) {
            return false;
        }
        if (debounceMap != null && debounceMs > 0L) {
            Long prev = debounceMap.get(playerId);
            if (prev != null && (nowMs - prev) < debounceMs) {
                return false;
            }
            debounceMap.put(playerId, nowMs);
        }
        return true;
    }

    public static CarriedAction resolveCarriedItemAction(
            boolean hasItem,
            boolean isLocked,
            CarriedItemPolicy policy
    ) {
        if (!hasItem) {
            return CarriedAction.NONE;
        }
        if (isLocked) {
            return CarriedAction.WIPED_LOCKED;
        }
        return policy == CarriedItemPolicy.RETURN_NON_LOCKED
                ? CarriedAction.RETURNED_TO_PLAYER
                : CarriedAction.WIPED_TEMP;
    }

    public static boolean performSimulatedTransition(
            TransitionKind kind,
            Object menuType,
            String title,
            Function<Integer, Object> menuFactory,
            TransitionSink sink
    ) {
        if (menuFactory == null || sink == null) {
            return false;
        }
        if (kind == TransitionKind.SEAMLESS_SWAP) {
            sink.onDoCloseContainer();
        }
        int nextId = sink.nextContainerCounter();
        Object newMenu = menuFactory.apply(nextId);
        if (newMenu == null) {
            return false;
        }
        sink.onSendOpenScreen(nextId, menuType, title);
        sink.onSetAndInitMenu(newMenu);
        sink.onFireOpenEvent(newMenu);
        return true;
    }

    public static CarriedItemPolicy resolvePolicyForMenu(AbstractContainerMenu menu) {
        if (menu instanceof LockedChestMenu locked) {
            if (locked.isReadOnlyAll() || locked.isRestoresSnapshotOnClose()) {
                return CarriedItemPolicy.WIPE_ALL;
            }
            return CarriedItemPolicy.RETURN_NON_LOCKED;
        }
        return CarriedItemPolicy.RETURN_NON_LOCKED;
    }

    public static void handleCarriedItemBeforeSwap(ServerPlayer player, AbstractContainerMenu oldMenu) {
        if (player == null || oldMenu == null) {
            return;
        }
        ItemStack carried = oldMenu.getCarried();
        CarriedItemPolicy policy = resolvePolicyForMenu(oldMenu);
        CarriedAction action = resolveCarriedItemAction(
                !carried.isEmpty(),
                GuiSecurityUtil.isLocked(carried),
                policy
        );
        switch (action) {
            case NONE -> {
            }
            case WIPED_LOCKED, WIPED_TEMP -> oldMenu.setCarried(ItemStack.EMPTY);
            case RETURNED_TO_PLAYER -> {
                oldMenu.setCarried(ItemStack.EMPTY);
                if (player.isAlive() && !player.hasDisconnected()) {
                    player.getInventory().placeItemBackInInventory(carried);
                } else {
                    player.drop(carried, false);
                }
            }
        }
    }

    public static OptionalInt openOrSwap(
            ServerPlayer player,
            MenuType<?> menuType,
            Component title,
            Function<Integer, AbstractContainerMenu> menuFactory
    ) {
        if (player == null || player.hasDisconnected() || menuFactory == null) {
            return OptionalInt.empty();
        }
        UUID uuid = player.getUUID();
        boolean isSwap = classifyTransition(player.containerMenu, player.inventoryMenu) == TransitionKind.SEAMLESS_SWAP;
        if (isSwap) {
            handleCarriedItemBeforeSwap(player, player.containerMenu);
        }
        Component safeTitle = title != null ? title : Component.empty();
        MenuProvider provider = new MenuProvider() {
            @Override
            public Component getDisplayName() {
                return safeTitle;
            }

            @Override
            public AbstractContainerMenu createMenu(int containerId, Inventory inv, Player p) {
                return menuFactory.apply(containerId);
            }

            @Override
            public boolean shouldTriggerClientSideContainerClosingOnOpen() {
                return false;
            }
        };
        if (isSwap) {
            IN_SEAMLESS_TRANSITION.add(uuid);
        }
        try {
            return player.openMenu(provider);
        } finally {
            if (isSwap) {
                IN_SEAMLESS_TRANSITION.remove(uuid);
            }
        }
    }

    public static void openOrSwapDeferred(
            ServerPlayer player,
            AbstractContainerMenu expectedSourceMenu,
            Runnable transitionAction
    ) {
        if (player == null || player.hasDisconnected() || transitionAction == null) {
            return;
        }
        UUID uuid = player.getUUID();
        Consumer<ServerPlayer> guarded = p -> {
            if (canPerformTransition(
                    LAST_TRANSITION_MS,
                    uuid,
                    p.containerMenu,
                    expectedSourceMenu,
                    p.hasDisconnected(),
                    System.currentTimeMillis(),
                    TRANSITION_DEBOUNCE_MS
            )) {
                transitionAction.run();
            }
        };
        if (player.getServer() != null) {
            player.getServer().execute(() -> guarded.accept(player));
        } else {
            guarded.accept(player);
        }
    }

    public static boolean isInSeamlessTransition(UUID playerId) {
        return playerId != null && IN_SEAMLESS_TRANSITION.contains(playerId);
    }

    public static void clearPlayer(UUID playerId) {
        if (playerId != null) {
            LAST_TRANSITION_MS.remove(playerId);
            IN_SEAMLESS_TRANSITION.remove(playerId);
        }
    }

    public static void clearAll() {
        LAST_TRANSITION_MS.clear();
        IN_SEAMLESS_TRANSITION.clear();
    }
}
