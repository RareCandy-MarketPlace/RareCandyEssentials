package com.rarecandy.essentials.crates;

import java.util.Locale;

public enum CrateRarity {
    COMMON("&f", 0xAAAAAA),
    UNCOMMON("&a", 0x55FF55),
    RARE("&b", 0x55FFFF),
    EPIC("&d", 0xFF55FF),
    LEGENDARY("&6", 0xFFAA00);

    private final String colorCode;
    private final int rgb;

    CrateRarity(String colorCode, int rgb) {
        this.colorCode = colorCode;
        this.rgb = rgb;
    }

    public String colorCode() {
        return colorCode;
    }

    public int rgb() {
        return rgb;
    }

    public boolean isRareOrAbove() {
        return ordinal() >= RARE.ordinal();
    }

    public boolean isEpicOrAbove() {
        return ordinal() >= EPIC.ordinal();
    }

    public CrateRarity cycleNext() {
        CrateRarity[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    public static CrateRarity fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            return COMMON;
        }
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        for (CrateRarity r : values()) {
            if (r.name().equals(norm)) {
                return r;
            }
        }
        return COMMON;
    }
}
