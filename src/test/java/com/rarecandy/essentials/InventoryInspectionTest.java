package com.rarecandy.essentials;

import com.rarecandy.essentials.config.EssentialsConfig;
import com.rarecandy.essentials.permission.EssentialsPermissionNodes;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.service.InspectionLayout;
import com.rarecandy.essentials.service.InspectionLayout.AccessDecision;
import com.rarecandy.essentials.service.InspectionLayout.InspectionMode;
import com.rarecandy.essentials.service.InspectionLayout.InspectionType;
import com.rarecandy.essentials.service.InspectionLayout.SessionRecord;
import com.rarecandy.essentials.service.InspectionLayout.SessionTracker;
import com.rarecandy.essentials.ui.gui.GuiSecurityUtil;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InventoryInspectionTest {

    @Test
    void registersAllNewInspectionPermissionNodesWithExpectedFallbacks() {
        var nodes = EssentialsPermissionNodes.getNodesByName();
        assertTrue(nodes.containsKey(EssentialsPermissions.INVSEE));
        assertTrue(nodes.containsKey(EssentialsPermissions.INVSEE_MODIFY));
        assertTrue(nodes.containsKey(EssentialsPermissions.INVSEE_OFFLINE));
        assertTrue(nodes.containsKey(EssentialsPermissions.INVSEE_EXEMPT));
        assertTrue(nodes.containsKey(EssentialsPermissions.INVSEE_EXEMPT_BYPASS));
        assertTrue(nodes.containsKey(EssentialsPermissions.ENDERSEE));
        assertTrue(nodes.containsKey(EssentialsPermissions.ENDERSEE_MODIFY));
        assertTrue(nodes.containsKey(EssentialsPermissions.ENDERSEE_OFFLINE));
        assertTrue(nodes.containsKey(EssentialsPermissions.ENDERSEE_EXEMPT));
        assertTrue(nodes.containsKey(EssentialsPermissions.ENDERSEE_EXEMPT_BYPASS));
        assertTrue(nodes.containsKey(EssentialsPermissions.ENDERCHEST));

        assertEquals(2, EssentialsPermissions.fallbackOpLevel(EssentialsPermissions.INVSEE));
        assertEquals(2, EssentialsPermissions.fallbackOpLevel(EssentialsPermissions.INVSEE_MODIFY));
        assertEquals(2, EssentialsPermissions.fallbackOpLevel(EssentialsPermissions.INVSEE_OFFLINE));
        assertEquals(2, EssentialsPermissions.fallbackOpLevel(EssentialsPermissions.INVSEE_EXEMPT));
        assertEquals(2, EssentialsPermissions.fallbackOpLevel(EssentialsPermissions.INVSEE_EXEMPT_BYPASS));
        assertEquals(2, EssentialsPermissions.fallbackOpLevel(EssentialsPermissions.ENDERSEE));
        assertEquals(2, EssentialsPermissions.fallbackOpLevel(EssentialsPermissions.ENDERSEE_MODIFY));
        assertEquals(2, EssentialsPermissions.fallbackOpLevel(EssentialsPermissions.ENDERSEE_OFFLINE));
        assertEquals(2, EssentialsPermissions.fallbackOpLevel(EssentialsPermissions.ENDERSEE_EXEMPT));
        assertEquals(2, EssentialsPermissions.fallbackOpLevel(EssentialsPermissions.ENDERSEE_EXEMPT_BYPASS));
        assertEquals(0, EssentialsPermissions.fallbackOpLevel(EssentialsPermissions.ENDERCHEST));
    }

    @Test
    void evaluatesTwoTierAccessMatrixWithOfflineAndExemptGuards() {
        assertEquals(AccessDecision.DENIED,
                InspectionLayout.evaluateAccess(false, false, false, false, false, false, false));
        assertEquals(AccessDecision.VIEW_ONLY,
                InspectionLayout.evaluateAccess(true, false, false, false, false, false, false));
        assertEquals(AccessDecision.EDIT,
                InspectionLayout.evaluateAccess(false, true, false, false, false, false, false));
        assertEquals(AccessDecision.EDIT,
                InspectionLayout.evaluateAccess(true, true, false, false, false, false, false));

        assertEquals(AccessDecision.OFFLINE_DENIED,
                InspectionLayout.evaluateAccess(true, false, true, false, false, false, false));
        assertEquals(AccessDecision.OFFLINE_DENIED,
                InspectionLayout.evaluateAccess(false, true, true, false, false, false, false));
        assertEquals(AccessDecision.VIEW_ONLY,
                InspectionLayout.evaluateAccess(true, false, true, true, false, false, false));
        assertEquals(AccessDecision.EDIT,
                InspectionLayout.evaluateAccess(false, true, true, true, false, false, false));

        assertEquals(AccessDecision.EXEMPT,
                InspectionLayout.evaluateAccess(true, true, false, false, false, true, false));
        assertEquals(AccessDecision.EDIT,
                InspectionLayout.evaluateAccess(false, true, false, false, false, true, true));
        assertEquals(AccessDecision.VIEW_ONLY,
                InspectionLayout.evaluateAccess(true, false, false, false, false, true, true));
        assertEquals(AccessDecision.EDIT,
                InspectionLayout.evaluateAccess(false, true, false, false, true, true, false));

        assertFalse(EssentialsPermissions.evaluateStrictPermission(true, true, false, null, true, 4, 2));
        assertFalse(EssentialsPermissions.evaluateStrictPermission(true, true, true, Boolean.FALSE, true, 4, 0));
        assertTrue(EssentialsPermissions.evaluateStrictPermission(true, true, false, Boolean.TRUE, false, 0, 2));
    }

    @Test
    void mapsAllInvseeGuiAndNbtSlotsBidirectionallyWithExactLockSet() {
        assertEquals(6, InspectionLayout.INVSEE_ROWS);
        assertEquals(54, InspectionLayout.INVSEE_SIZE);
        assertEquals(3, InspectionLayout.ENDERSEE_ROWS);
        assertEquals(27, InspectionLayout.ENDERSEE_SIZE);

        Set<Integer> mappedInvIndices = new HashSet<>();
        for (int gui = 0; gui < 27; gui++) {
            int inv = InspectionLayout.mapGuiSlotToInventoryIndex(gui);
            assertEquals(gui + 9, inv);
            assertEquals(gui, InspectionLayout.mapInventoryIndexToGuiSlot(inv));
            assertFalse(InspectionLayout.isLockedInvseeSlot(gui));
            mappedInvIndices.add(inv);
        }
        for (int gui = 27; gui < 36; gui++) {
            int inv = InspectionLayout.mapGuiSlotToInventoryIndex(gui);
            assertEquals(gui - 27, inv);
            assertEquals(gui, InspectionLayout.mapInventoryIndexToGuiSlot(inv));
            assertFalse(InspectionLayout.isLockedInvseeSlot(gui));
            mappedInvIndices.add(inv);
        }
        for (int divider = 36; divider <= 44; divider++) {
            assertEquals(-1, InspectionLayout.mapGuiSlotToInventoryIndex(divider));
            assertTrue(InspectionLayout.isLockedInvseeSlot(divider));
        }

        assertEquals(39, InspectionLayout.mapGuiSlotToInventoryIndex(45));
        assertEquals(38, InspectionLayout.mapGuiSlotToInventoryIndex(46));
        assertEquals(37, InspectionLayout.mapGuiSlotToInventoryIndex(47));
        assertEquals(36, InspectionLayout.mapGuiSlotToInventoryIndex(48));
        assertEquals(40, InspectionLayout.mapGuiSlotToInventoryIndex(50));

        assertEquals(45, InspectionLayout.mapInventoryIndexToGuiSlot(39));
        assertEquals(46, InspectionLayout.mapInventoryIndexToGuiSlot(38));
        assertEquals(47, InspectionLayout.mapInventoryIndexToGuiSlot(37));
        assertEquals(48, InspectionLayout.mapInventoryIndexToGuiSlot(36));
        assertEquals(50, InspectionLayout.mapInventoryIndexToGuiSlot(40));

        assertTrue(InspectionLayout.isLockedInvseeSlot(49));
        assertTrue(InspectionLayout.isLockedInvseeSlot(51));
        assertTrue(InspectionLayout.isLockedInvseeSlot(52));
        assertTrue(InspectionLayout.isLockedInvseeSlot(53));
        assertEquals(13, InspectionLayout.INVSEE_LOCKED_SLOTS.size());
        assertEquals(41, InspectionLayout.INVSEE_EDITABLE_SLOTS.size());

        mappedInvIndices.add(39);
        mappedInvIndices.add(38);
        mappedInvIndices.add(37);
        mappedInvIndices.add(36);
        mappedInvIndices.add(40);
        assertEquals(41, mappedInvIndices.size());

        for (int inv = 0; inv < 36; inv++) {
            assertEquals(inv, InspectionLayout.mapInventoryIndexToNbtSlot(inv));
            assertEquals(inv, InspectionLayout.mapNbtSlotToInventoryIndex(inv));
        }
        assertEquals(100, InspectionLayout.mapInventoryIndexToNbtSlot(36));
        assertEquals(101, InspectionLayout.mapInventoryIndexToNbtSlot(37));
        assertEquals(102, InspectionLayout.mapInventoryIndexToNbtSlot(38));
        assertEquals(103, InspectionLayout.mapInventoryIndexToNbtSlot(39));
        assertEquals(150, InspectionLayout.mapInventoryIndexToNbtSlot(40));
        assertEquals(36, InspectionLayout.mapNbtSlotToInventoryIndex(100));
        assertEquals(37, InspectionLayout.mapNbtSlotToInventoryIndex(101));
        assertEquals(38, InspectionLayout.mapNbtSlotToInventoryIndex(102));
        assertEquals(39, InspectionLayout.mapNbtSlotToInventoryIndex(103));
        assertEquals(40, InspectionLayout.mapNbtSlotToInventoryIndex(150));
        assertEquals(40, InspectionLayout.mapNbtSlotToInventoryIndex(((byte) 150) & 255));
        assertEquals(-1, InspectionLayout.mapNbtSlotToInventoryIndex(99));
        assertEquals(-1, InspectionLayout.mapNbtSlotToInventoryIndex(104));
        assertEquals(-1, InspectionLayout.mapNbtSlotToInventoryIndex(151));
    }

    @Test
    void enforcesConcurrentOfflineEditDisconnectAndLoginAbortGuards() {
        SessionTracker tracker = new SessionTracker();
        UUID staffA = UUID.randomUUID();
        UUID staffB = UUID.randomUUID();
        UUID target = UUID.randomUUID();
        UUID otherTarget = UUID.randomUUID();

        SessionRecord offlineEditA = new SessionRecord(
                tracker.allocateId(), staffA, "StaffA", target, "Victim", InspectionType.INVSEE, InspectionMode.OFFLINE_EDIT
        );
        assertTrue(tracker.tryRegister(offlineEditA));
        assertEquals(staffA, tracker.getOfflineEditor(target).orElse(null));

        SessionRecord offlineEditB = new SessionRecord(
                tracker.allocateId(), staffB, "StaffB", target, "Victim", InspectionType.INVSEE, InspectionMode.OFFLINE_EDIT
        );
        assertFalse(tracker.tryRegister(offlineEditB));

        SessionRecord offlineViewB = new SessionRecord(
                tracker.allocateId(), staffB, "StaffB", target, "Victim", InspectionType.INVSEE, InspectionMode.OFFLINE_VIEW
        );
        assertTrue(tracker.tryRegister(offlineViewB));

        List<SessionRecord> loginAborted = tracker.popOfflineSessionsForTarget(target);
        assertEquals(2, loginAborted.size());
        assertTrue(tracker.getOfflineEditor(target).isEmpty());
        assertTrue(tracker.isEmpty());

        SessionRecord liveEditA = new SessionRecord(
                tracker.allocateId(), staffA, "StaffA", target, "Victim", InspectionType.INVSEE, InspectionMode.LIVE_EDIT
        );
        SessionRecord liveViewB = new SessionRecord(
                tracker.allocateId(), staffB, "StaffB", target, "Victim", InspectionType.ENDERSEE, InspectionMode.LIVE_VIEW
        );
        assertTrue(tracker.tryRegister(liveEditA));
        assertTrue(tracker.tryRegister(liveViewB));

        SessionRecord switchedA = new SessionRecord(
                tracker.allocateId(), staffA, "StaffA", otherTarget, "Other", InspectionType.INVSEE, InspectionMode.LIVE_VIEW
        );
        assertTrue(tracker.tryRegister(switchedA));
        assertFalse(tracker.unregister(staffA, liveEditA.sessionId()));
        assertTrue(tracker.getSession(staffA).isPresent());

        List<SessionRecord> logoutClosed = tracker.popLiveSessionsForTarget(target);
        assertEquals(1, logoutClosed.size());
        assertEquals(staffB, logoutClosed.get(0).viewerUuid());
        assertTrue(tracker.getSession(staffA).isPresent());
        assertTrue(tracker.unregister(staffA, switchedA.sessionId()));
        assertTrue(tracker.isEmpty());
    }

    @Test
    void formatsTitlesAuditLinesAndLockedTagRoundTrips() {
        assertEquals("Steve's Inventory [View Only]",
                InspectionLayout.formatTitle("Steve", InspectionType.INVSEE, false, false));
        assertEquals("Steve's Inventory [Edit]",
                InspectionLayout.formatTitle("Steve", InspectionType.INVSEE, true, false));
        assertEquals("Steve's Inventory (Offline) [Edit]",
                InspectionLayout.formatTitle("Steve", InspectionType.INVSEE, true, true));
        assertEquals("Steve's Ender Chest [View Only]",
                InspectionLayout.formatTitle("Steve", InspectionType.ENDERSEE, false, false));
        assertEquals("Steve's Ender Chest (Offline) [View Only]",
                InspectionLayout.formatTitle("Steve", InspectionType.ENDERSEE, false, true));

        assertEquals("Admin edited Steve's inventory (offline, 3 slot change(s)).",
                InspectionLayout.formatAuditMessage("Admin", "Steve", InspectionType.INVSEE, true, 3));

        CompoundTag raw = new CompoundTag();
        raw.putString("Custom", "KeepMe");
        CompoundTag stamped = GuiSecurityUtil.stampTag(raw);
        assertTrue(GuiSecurityUtil.hasLockedTag(stamped));
        assertFalse(GuiSecurityUtil.hasLockedTag(raw));
        CompoundTag stripped = GuiSecurityUtil.stripTag(stamped);
        assertFalse(GuiSecurityUtil.hasLockedTag(stripped));
        assertEquals("KeepMe", stripped.getString("Custom"));
    }

    @Test
    void loadsAndClampsInspectionConfigDefaults(@TempDir Path tempDir) {
        EssentialsConfig.ConfigSnapshot snap = EssentialsConfig.load(tempDir);
        assertTrue(snap.inspectionEnableInvsee());
        assertTrue(snap.inspectionEnableEndersee());
        assertTrue(snap.inspectionEnableOffline());
        assertEquals(5, snap.inspectionLiveRefreshTicks());
        assertTrue(snap.inspectionLogInventoryEdits());

        EssentialsConfig.RawConfig raw = EssentialsConfig.RawConfig.defaults();
        raw.inspectionLiveRefreshTicks = 0;
        assertEquals(1, EssentialsConfig.ConfigSnapshot.fromRaw(raw).inspectionLiveRefreshTicks());
        raw.inspectionLiveRefreshTicks = 999;
        assertEquals(100, EssentialsConfig.ConfigSnapshot.fromRaw(raw).inspectionLiveRefreshTicks());
    }
}
