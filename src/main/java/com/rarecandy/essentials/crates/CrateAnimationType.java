package com.rarecandy.essentials.crates;

import java.util.Locale;

public enum CrateAnimationType {
    CSGO,
    ROULETTE,
    WHEEL,
    COSMIC,
    WONDER,
    QUICK,
    INSTANT;

    public static CrateAnimationType fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            return CSGO;
        }
        String norm = raw.trim().toUpperCase(Locale.ROOT);
        for (CrateAnimationType t : values()) {
            if (t.name().equals(norm)) {
                return t;
            }
        }
        return CSGO;
    }

    public CrateAnimationType cycleNext() {
        CrateAnimationType[] all = values();
        return all[(ordinal() + 1) % all.length];
    }
}
