package com.rarecandy.essentials.kits;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class KitEquipmentHelper {

    public enum SlotTarget {
        HEAD,
        CHEST,
        LEGS,
        FEET,
        OFFHAND,
        INVENTORY
    }

    public record EquipmentPlan<T>(Map<SlotTarget, T> equipped, List<T> inventory) {
    }

    private KitEquipmentHelper() {
    }

    public static SlotTarget classifyItemId(String rawItemId) {
        if (rawItemId == null || rawItemId.isBlank()) {
            return SlotTarget.INVENTORY;
        }
        String id = rawItemId.trim().toLowerCase(Locale.ROOT);
        int colon = id.indexOf(':');
        String path = colon >= 0 ? id.substring(colon + 1) : id;

        if (path.endsWith("_helmet") || path.equals("turtle_helmet") || path.equals("carved_pumpkin")) {
            return SlotTarget.HEAD;
        }
        if (path.endsWith("_chestplate") || path.equals("elytra")) {
            return SlotTarget.CHEST;
        }
        if (path.endsWith("_leggings")) {
            return SlotTarget.LEGS;
        }
        if (path.endsWith("_boots")) {
            return SlotTarget.FEET;
        }
        if (path.equals("shield") || path.equals("totem_of_undying")) {
            return SlotTarget.OFFHAND;
        }
        return SlotTarget.INVENTORY;
    }

    public static boolean isChestplate(String rawItemId) {
        if (rawItemId == null) {
            return false;
        }
        return rawItemId.trim().toLowerCase(Locale.ROOT).endsWith("_chestplate");
    }

    public static boolean isElytra(String rawItemId) {
        if (rawItemId == null) {
            return false;
        }
        String id = rawItemId.trim().toLowerCase(Locale.ROOT);
        return id.equals("elytra") || id.endsWith(":elytra");
    }

    public static <T> EquipmentPlan<T> planEquipment(
            List<T> items,
            java.util.function.Function<T, String> idExtractor,
            boolean autoArmor,
            boolean autoOffhand,
            boolean headEmpty,
            boolean chestEmpty,
            boolean legsEmpty,
            boolean feetEmpty,
            boolean offhandEmpty
    ) {
        Map<SlotTarget, T> equipped = new EnumMap<>(SlotTarget.class);
        List<T> inventory = new ArrayList<>();
        if (items == null || items.isEmpty()) {
            return new EquipmentPlan<>(equipped, inventory);
        }

        boolean hasChestplate = false;
        if (autoArmor && chestEmpty) {
            for (T item : items) {
                if (isChestplate(idExtractor.apply(item))) {
                    hasChestplate = true;
                    break;
                }
            }
        }

        boolean headFilled = !headEmpty;
        boolean chestFilled = !chestEmpty;
        boolean legsFilled = !legsEmpty;
        boolean feetFilled = !feetEmpty;
        boolean offhandFilled = !offhandEmpty;

        for (T item : items) {
            String itemId = idExtractor.apply(item);
            SlotTarget target = classifyItemId(itemId);

            if (autoArmor && target == SlotTarget.HEAD && !headFilled) {
                equipped.put(SlotTarget.HEAD, item);
                headFilled = true;
            } else if (autoArmor && target == SlotTarget.CHEST && !chestFilled) {
                if (hasChestplate && isElytra(itemId)) {
                    inventory.add(item);
                } else {
                    equipped.put(SlotTarget.CHEST, item);
                    chestFilled = true;
                }
            } else if (autoArmor && target == SlotTarget.LEGS && !legsFilled) {
                equipped.put(SlotTarget.LEGS, item);
                legsFilled = true;
            } else if (autoArmor && target == SlotTarget.FEET && !feetFilled) {
                equipped.put(SlotTarget.FEET, item);
                feetFilled = true;
            } else if (autoOffhand && target == SlotTarget.OFFHAND && !offhandFilled) {
                equipped.put(SlotTarget.OFFHAND, item);
                offhandFilled = true;
            } else {
                inventory.add(item);
            }
        }
        return new EquipmentPlan<>(equipped, inventory);
    }
}
