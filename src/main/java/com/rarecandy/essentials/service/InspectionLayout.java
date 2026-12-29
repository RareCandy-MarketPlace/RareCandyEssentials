package com.rarecandy.essentials.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

public final class InspectionLayout {

    public static final int INVSEE_ROWS = 6;
    public static final int INVSEE_SIZE = INVSEE_ROWS * 9;
    public static final int ENDERSEE_ROWS = 3;
    public static final int ENDERSEE_SIZE = ENDERSEE_ROWS * 9;

    public static final int DIVIDER_START = 36;
    public static final int DIVIDER_END_EXCLUSIVE = 45;
    public static final int HELMET_GUI_SLOT = 45;
    public static final int CHEST_GUI_SLOT = 46;
    public static final int LEGS_GUI_SLOT = 47;
    public static final int BOOTS_GUI_SLOT = 48;
    public static final int SPACER_SLOT_49 = 49;
    public static final int OFFHAND_GUI_SLOT = 50;
    public static final int SPACER_SLOT_51 = 51;
    public static final int SPACER_SLOT_52 = 52;
    public static final int STATUS_SLOT = 53;

    public static final int INV_HOTBAR_START = 0;
    public static final int INV_MAIN_START = 9;
    public static final int INV_MAIN_END_EXCLUSIVE = 36;
    public static final int INV_BOOTS = 36;
    public static final int INV_LEGS = 37;
    public static final int INV_CHEST = 38;
    public static final int INV_HELMET = 39;
    public static final int INV_OFFHAND = 40;
    public static final int INV_TOTAL_SLOTS = 41;

    public static final int NBT_ARMOR_BASE = 100;
    public static final int NBT_OFFHAND_SLOT = 150;

    public static final Set<Integer> INVSEE_LOCKED_SLOTS = buildLockedInvseeSlots();
    public static final Set<Integer> INVSEE_EDITABLE_SLOTS = buildEditableInvseeSlots();
    public static final Set<Integer> ENDERSEE_LOCKED_SLOTS = Set.of();
    public static final Set<Integer> ENDERSEE_EDITABLE_SLOTS = buildEditableEnderseeSlots();

    public enum InspectionType {
        INVSEE("inventory"),
        ENDERSEE("ender chest");

        private final String label;

        InspectionType(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public enum InspectionMode {
        LIVE_VIEW(false, false),
        LIVE_EDIT(true, false),
        OFFLINE_VIEW(false, true),
        OFFLINE_EDIT(true, true);

        private final boolean editMode;
        private final boolean offline;

        InspectionMode(boolean editMode, boolean offline) {
            this.editMode = editMode;
            this.offline = offline;
        }

        public boolean isEditMode() {
            return editMode;
        }

        public boolean isOffline() {
            return offline;
        }
    }

    public enum AccessDecision {
        DENIED,
        OFFLINE_DENIED,
        EXEMPT,
        VIEW_ONLY,
        EDIT
    }

    public record SessionRecord(
            long sessionId,
            UUID viewerUuid,
            String viewerName,
            UUID targetUuid,
            String targetName,
            InspectionType type,
            InspectionMode mode
    ) {
    }

    private InspectionLayout() {
    }

    private static Set<Integer> buildLockedInvseeSlots() {
        Set<Integer> locked = new HashSet<>();
        for (int s = DIVIDER_START; s < DIVIDER_END_EXCLUSIVE; s++) {
            locked.add(s);
        }
        locked.add(SPACER_SLOT_49);
        locked.add(SPACER_SLOT_51);
        locked.add(SPACER_SLOT_52);
        locked.add(STATUS_SLOT);
        return Collections.unmodifiableSet(locked);
    }

    private static Set<Integer> buildEditableInvseeSlots() {
        Set<Integer> editable = new HashSet<>();
        for (int s = 0; s < INVSEE_SIZE; s++) {
            if (!INVSEE_LOCKED_SLOTS.contains(s)) {
                editable.add(s);
            }
        }
        return Collections.unmodifiableSet(editable);
    }

    private static Set<Integer> buildEditableEnderseeSlots() {
        Set<Integer> editable = new HashSet<>();
        for (int s = 0; s < ENDERSEE_SIZE; s++) {
            editable.add(s);
        }
        return Collections.unmodifiableSet(editable);
    }

    public static AccessDecision evaluateAccess(
            boolean hasView,
            boolean hasModify,
            boolean targetOffline,
            boolean hasOffline,
            boolean isSelf,
            boolean targetExempt,
            boolean viewerExemptBypass
    ) {
        if (!hasModify && !hasView) {
            return AccessDecision.DENIED;
        }
        if (targetOffline && !hasOffline) {
            return AccessDecision.OFFLINE_DENIED;
        }
        if (!isSelf && !targetOffline && targetExempt && !viewerExemptBypass) {
            return AccessDecision.EXEMPT;
        }
        return hasModify ? AccessDecision.EDIT : AccessDecision.VIEW_ONLY;
    }

    public static int mapGuiSlotToInventoryIndex(int guiSlot) {
        if (guiSlot >= 0 && guiSlot < 27) {
            return guiSlot + INV_MAIN_START;
        }
        if (guiSlot >= 27 && guiSlot < 36) {
            return guiSlot - 27 + INV_HOTBAR_START;
        }
        return switch (guiSlot) {
            case HELMET_GUI_SLOT -> INV_HELMET;
            case CHEST_GUI_SLOT -> INV_CHEST;
            case LEGS_GUI_SLOT -> INV_LEGS;
            case BOOTS_GUI_SLOT -> INV_BOOTS;
            case OFFHAND_GUI_SLOT -> INV_OFFHAND;
            default -> -1;
        };
    }

    public static int mapInventoryIndexToGuiSlot(int invIndex) {
        if (invIndex >= INV_MAIN_START && invIndex < INV_MAIN_END_EXCLUSIVE) {
            return invIndex - INV_MAIN_START;
        }
        if (invIndex >= INV_HOTBAR_START && invIndex < INV_MAIN_START) {
            return invIndex + 27;
        }
        return switch (invIndex) {
            case INV_HELMET -> HELMET_GUI_SLOT;
            case INV_CHEST -> CHEST_GUI_SLOT;
            case INV_LEGS -> LEGS_GUI_SLOT;
            case INV_BOOTS -> BOOTS_GUI_SLOT;
            case INV_OFFHAND -> OFFHAND_GUI_SLOT;
            default -> -1;
        };
    }

    public static boolean isLockedInvseeSlot(int guiSlot) {
        return guiSlot < 0 || guiSlot >= INVSEE_SIZE || INVSEE_LOCKED_SLOTS.contains(guiSlot);
    }

    public static int mapNbtSlotToInventoryIndex(int unsignedNbtSlot) {
        if (unsignedNbtSlot >= 0 && unsignedNbtSlot < INV_MAIN_END_EXCLUSIVE) {
            return unsignedNbtSlot;
        }
        if (unsignedNbtSlot >= NBT_ARMOR_BASE && unsignedNbtSlot < NBT_ARMOR_BASE + 4) {
            return INV_BOOTS + (unsignedNbtSlot - NBT_ARMOR_BASE);
        }
        if (unsignedNbtSlot == NBT_OFFHAND_SLOT) {
            return INV_OFFHAND;
        }
        return -1;
    }

    public static int mapInventoryIndexToNbtSlot(int invIndex) {
        if (invIndex >= 0 && invIndex < INV_MAIN_END_EXCLUSIVE) {
            return invIndex;
        }
        if (invIndex >= INV_BOOTS && invIndex <= INV_HELMET) {
            return NBT_ARMOR_BASE + (invIndex - INV_BOOTS);
        }
        if (invIndex == INV_OFFHAND) {
            return NBT_OFFHAND_SLOT;
        }
        return -1;
    }

    public static String formatTitle(String targetName, InspectionType type, boolean editMode, boolean offline) {
        String safeName = (targetName == null || targetName.isBlank()) ? "Player" : targetName;
        String containerLabel = type == InspectionType.ENDERSEE ? "Ender Chest" : "Inventory";
        String offlineTag = offline ? " (Offline)" : "";
        String modeTag = editMode ? " [Edit]" : " [View Only]";
        return safeName + "'s " + containerLabel + offlineTag + modeTag;
    }

    public static String formatAuditMessage(
            String viewerName,
            String targetName,
            InspectionType type,
            boolean offline,
            int changedSlots
    ) {
        String viewer = (viewerName == null || viewerName.isBlank()) ? "Unknown" : viewerName;
        String target = (targetName == null || targetName.isBlank()) ? "Unknown" : targetName;
        String label = type == InspectionType.ENDERSEE ? "ender chest" : "inventory";
        String state = offline ? "offline" : "online";
        return viewer + " edited " + target + "'s " + label + " (" + state + ", " + changedSlots + " slot change(s)).";
    }

    public static final class SessionTracker {
        private final AtomicLong nextId = new AtomicLong(1L);
        private final Map<UUID, SessionRecord> byViewer = new HashMap<>();
        private final Map<UUID, UUID> offlineEditorsByTarget = new HashMap<>();

        public long allocateId() {
            return nextId.getAndIncrement();
        }

        public synchronized boolean tryRegister(SessionRecord record) {
            if (record == null || record.viewerUuid() == null || record.targetUuid() == null) {
                return false;
            }
            if (record.mode() == InspectionMode.OFFLINE_EDIT) {
                UUID existingOwner = offlineEditorsByTarget.get(record.targetUuid());
                if (existingOwner != null && !existingOwner.equals(record.viewerUuid())) {
                    return false;
                }
            }
            SessionRecord previous = byViewer.remove(record.viewerUuid());
            if (previous != null && previous.mode() == InspectionMode.OFFLINE_EDIT) {
                UUID owner = offlineEditorsByTarget.get(previous.targetUuid());
                if (record.viewerUuid().equals(owner)) {
                    offlineEditorsByTarget.remove(previous.targetUuid());
                }
            }
            byViewer.put(record.viewerUuid(), record);
            if (record.mode() == InspectionMode.OFFLINE_EDIT) {
                offlineEditorsByTarget.put(record.targetUuid(), record.viewerUuid());
            }
            return true;
        }

        public synchronized boolean unregister(UUID viewerUuid, long sessionId) {
            if (viewerUuid == null) {
                return false;
            }
            SessionRecord current = byViewer.get(viewerUuid);
            if (current == null || current.sessionId() != sessionId) {
                return false;
            }
            byViewer.remove(viewerUuid);
            if (current.mode() == InspectionMode.OFFLINE_EDIT) {
                UUID owner = offlineEditorsByTarget.get(current.targetUuid());
                if (viewerUuid.equals(owner)) {
                    offlineEditorsByTarget.remove(current.targetUuid());
                }
            }
            return true;
        }

        public synchronized List<SessionRecord> popLiveSessionsForTarget(UUID targetUuid) {
            if (targetUuid == null || byViewer.isEmpty()) {
                return List.of();
            }
            List<SessionRecord> removed = new ArrayList<>();
            byViewer.entrySet().removeIf(entry -> {
                SessionRecord rec = entry.getValue();
                if (targetUuid.equals(rec.targetUuid()) && !rec.mode().isOffline()) {
                    removed.add(rec);
                    return true;
                }
                return false;
            });
            return removed;
        }

        public synchronized List<SessionRecord> popOfflineSessionsForTarget(UUID targetUuid) {
            if (targetUuid == null || byViewer.isEmpty()) {
                return List.of();
            }
            List<SessionRecord> removed = new ArrayList<>();
            byViewer.entrySet().removeIf(entry -> {
                SessionRecord rec = entry.getValue();
                if (targetUuid.equals(rec.targetUuid()) && rec.mode().isOffline()) {
                    removed.add(rec);
                    return true;
                }
                return false;
            });
            offlineEditorsByTarget.remove(targetUuid);
            return removed;
        }

        public synchronized Optional<UUID> getOfflineEditor(UUID targetUuid) {
            if (targetUuid == null) {
                return Optional.empty();
            }
            return Optional.ofNullable(offlineEditorsByTarget.get(targetUuid));
        }

        public synchronized Optional<SessionRecord> getSession(UUID viewerUuid) {
            if (viewerUuid == null) {
                return Optional.empty();
            }
            return Optional.ofNullable(byViewer.get(viewerUuid));
        }

        public synchronized List<SessionRecord> snapshotAll() {
            return List.copyOf(byViewer.values());
        }

        public synchronized boolean isEmpty() {
            return byViewer.isEmpty();
        }

        public synchronized void clear() {
            byViewer.clear();
            offlineEditorsByTarget.clear();
        }
    }
}
