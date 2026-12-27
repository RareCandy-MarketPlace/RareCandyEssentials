package com.rarecandy.essentials.crates;

import java.util.Locale;

public enum CrateKeyMode {
    BOTH,
    VIRTUAL,
    PHYSICAL;

    public static CrateKeyMode fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            return BOTH;
        }
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        for (CrateKeyMode m : values()) {
            if (m.name().equals(norm)) {
                return m;
            }
        }
        return BOTH;
    }

    public boolean allowsVirtual() {
        return this == BOTH || this == VIRTUAL;
    }

    public boolean allowsPhysical() {
        return this == BOTH || this == PHYSICAL;
    }

    public CrateKeyMode cycleNext() {
        CrateKeyMode[] all = values();
        return all[(ordinal() + 1) % all.length];
    }
}
