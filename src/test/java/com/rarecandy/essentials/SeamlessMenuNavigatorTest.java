package com.rarecandy.essentials;

import com.rarecandy.essentials.ui.DailyCalendarGui;
import com.rarecandy.essentials.ui.TrackRewardGui;
import com.rarecandy.essentials.ui.gui.GuiSecurityUtil;
import com.rarecandy.essentials.ui.gui.LockedChestMenu;
import com.rarecandy.essentials.ui.gui.SeamlessMenuNavigator;
import com.rarecandy.essentials.ui.gui.SeamlessMenuNavigator.CarriedAction;
import com.rarecandy.essentials.ui.gui.SeamlessMenuNavigator.CarriedItemPolicy;
import com.rarecandy.essentials.ui.gui.SeamlessMenuNavigator.TransitionKind;
import com.rarecandy.essentials.ui.gui.SeamlessMenuNavigator.TransitionSink;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SeamlessMenuNavigatorTest {

    @Test
    void swapsMenusWithoutClosePacketAndIncrementsContainerId() {
        Object inventoryMenu = new Object();
        Object hubMenu = new Object();
        assertEquals(TransitionKind.FRESH_OPEN, SeamlessMenuNavigator.classifyTransition(inventoryMenu, inventoryMenu));
        assertEquals(TransitionKind.SEAMLESS_SWAP, SeamlessMenuNavigator.classifyTransition(hubMenu, inventoryMenu));

        List<String> events = new ArrayList<>();
        int[] counter = {0};
        TransitionSink sink = new TransitionSink() {
            @Override
            public void onDoCloseContainer() {
                events.add("doCloseContainer");
            }

            @Override
            public int nextContainerCounter() {
                counter[0] = (counter[0] % 100) + 1;
                return counter[0];
            }

            @Override
            public void onSendOpenScreen(int containerId, Object menuType, String title) {
                events.add("openScreen:" + containerId + ":" + title);
            }

            @Override
            public void onSetAndInitMenu(Object newMenu) {
                events.add("initMenu");
            }

            @Override
            public void onFireOpenEvent(Object newMenu) {
                events.add("fireOpenEvent");
            }
        };

        assertTrue(SeamlessMenuNavigator.performSimulatedTransition(
                TransitionKind.FRESH_OPEN, "GENERIC_9x3", "Rewards Hub", id -> new Object(), sink));
        assertEquals(List.of("openScreen:1:Rewards Hub", "initMenu", "fireOpenEvent"), events);

        events.clear();
        assertTrue(SeamlessMenuNavigator.performSimulatedTransition(
                TransitionKind.SEAMLESS_SWAP, "GENERIC_9x6", "Daily Calendar (1/8)", id -> new Object(), sink));
        assertEquals(List.of("doCloseContainer", "openScreen:2:Daily Calendar (1/8)", "initMenu", "fireOpenEvent"), events);
        assertFalse(events.stream().anyMatch(e -> e.contains("closePacket")));
    }

    @Test
    void ignoresStaleSourceMenuDisconnectedPlayerAndRapidDoubleClicks() {
        Map<UUID, Long> debounce = new HashMap<>();
        UUID player = UUID.randomUUID();
        Object menuA = new Object();
        Object menuB = new Object();

        assertFalse(SeamlessMenuNavigator.canPerformTransition(debounce, player, menuA, menuA, true, 1000L, 100L));
        assertFalse(SeamlessMenuNavigator.canPerformTransition(debounce, player, menuB, menuA, false, 1000L, 100L));
        assertTrue(SeamlessMenuNavigator.canPerformTransition(debounce, player, menuA, menuA, false, 1000L, 100L));
        assertFalse(SeamlessMenuNavigator.canPerformTransition(debounce, player, menuA, menuA, false, 1050L, 100L));
        assertTrue(SeamlessMenuNavigator.canPerformTransition(debounce, player, menuA, menuA, false, 1100L, 100L));
    }

    @Test
    void handlesCarriedItemsSafelyForEditableSnapshotAndReadOnlyMenus() {
        assertEquals(CarriedAction.NONE,
                SeamlessMenuNavigator.resolveCarriedItemAction(false, false, CarriedItemPolicy.RETURN_NON_LOCKED));
        assertEquals(CarriedAction.RETURNED_TO_PLAYER,
                SeamlessMenuNavigator.resolveCarriedItemAction(true, false, CarriedItemPolicy.RETURN_NON_LOCKED));
        assertEquals(CarriedAction.WIPED_LOCKED,
                SeamlessMenuNavigator.resolveCarriedItemAction(true, true, CarriedItemPolicy.RETURN_NON_LOCKED));
        assertEquals(CarriedAction.WIPED_TEMP,
                SeamlessMenuNavigator.resolveCarriedItemAction(true, false, CarriedItemPolicy.WIPE_ALL));
        assertEquals(CarriedAction.WIPED_LOCKED,
                SeamlessMenuNavigator.resolveCarriedItemAction(true, true, CarriedItemPolicy.WIPE_ALL));

        CompoundTag raw = new CompoundTag();
        raw.putString("id", "minecraft:diamond");
        CompoundTag stamped = GuiSecurityUtil.stampTag(raw);
        assertTrue(GuiSecurityUtil.hasLockedTag(stamped));
        assertFalse(GuiSecurityUtil.hasLockedTag(GuiSecurityUtil.stripTag(stamped)));
    }

    @Test
    void decidesInPlaceRefreshWhenTagRowsAndTitleMatch() {
        assertTrue(LockedChestMenu.shouldRefreshInPlace(
                true, 6, 6, "rewards_daily:0", "rewards_daily:0", "Daily (1/8)", "Daily (1/8)"));
        assertFalse(LockedChestMenu.shouldRefreshInPlace(
                true, 6, 6, "rewards_daily:0", "rewards_daily:1", "Daily (1/8)", "Daily (2/8)"));
        assertFalse(LockedChestMenu.shouldRefreshInPlace(
                true, 6, 3, "rewards_daily:0", "rewards_hub", "Daily (1/8)", "Rewards Hub"));
        assertFalse(LockedChestMenu.shouldRefreshInPlace(
                false, 6, 6, "kit_editor_contents:starter", "kit_editor_contents:starter", "Edit", "Edit"));
        assertFalse(LockedChestMenu.shouldRefreshInPlace(
                true, 6, 6, "", "", "Any", "Any"));

        assertEquals(8, DailyCalendarGui.SPACED_CONTENT_SLOTS.size());
        assertEquals(List.of(10, 12, 14, 16), TrackRewardGui.spacedSlotsForCount(4));
        assertEquals(List.of(11, 13, 15), TrackRewardGui.spacedSlotsForCount(3));
    }

    @Test
    void preservesPostCloseCreativeSweepAfterMultipleSeamlessTransitions() {
        UUID player = UUID.randomUUID();
        SeamlessMenuNavigator.clearAll();
        for (int i = 0; i < 5; i++) {
            assertFalse(SeamlessMenuNavigator.isInSeamlessTransition(player));
        }

        Map<UUID, Integer> watch = new HashMap<>();
        watch.put(player, 0);
        List<Integer> sweptTicks = new ArrayList<>();
        for (int tick = 1; tick <= GuiSecurityUtil.POST_CLOSE_WATCH_TICKS; tick++) {
            List<UUID> due = GuiSecurityUtil.advancePostCloseWatch(watch, GuiSecurityUtil.POST_CLOSE_WATCH_TICKS);
            if (due.contains(player)) {
                sweptTicks.add(tick);
            }
        }
        assertEquals(List.of(1, 3, 5, 10), sweptTicks);
        assertTrue(watch.isEmpty());
    }
}
