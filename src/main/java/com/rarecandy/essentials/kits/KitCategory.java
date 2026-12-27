package com.rarecandy.essentials.kits;

import java.util.List;
import java.util.Locale;

public record KitCategory(
        String id,
        String displayName,
        String icon,
        int order,
        List<String> description,
        String permission,
        boolean hideLockedKits,
        String iconSnbt,
        String iconComponents,
        Integer iconCustomModelData,
        Boolean iconGlint
) {
    public KitCategory(
            String id,
            String displayName,
            String icon,
            int order,
            List<String> description,
            String permission,
            boolean hideLockedKits
    ) {
        this(id, displayName, icon, order, description, permission, hideLockedKits, "", "", null, null);
    }

    public KitCategory {
        id = normalizeId(id);
        displayName = (displayName == null || displayName.isBlank()) ? id : displayName;
        icon = (icon == null || icon.isBlank()) ? "minecraft:chest" : icon.trim();
        description = description == null ? List.of() : List.copyOf(description);
        permission = permission == null ? "" : permission.trim();
        iconSnbt = iconSnbt == null ? "" : iconSnbt.trim();
        iconComponents = iconComponents == null ? "" : iconComponents.trim();
    }

    public static String normalizeId(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }
}
