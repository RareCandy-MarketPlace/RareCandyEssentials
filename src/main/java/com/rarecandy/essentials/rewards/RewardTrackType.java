package com.rarecandy.essentials.rewards;

import java.util.Locale;
import java.util.Optional;

public enum RewardTrackType {
    DAILY("daily", "Daily"),
    WEEKLY("weekly", "Weekly"),
    MONTHLY("monthly", "Monthly");

    private final String id;
    private final String displayName;

    RewardTrackType(String id, String displayName) {
        this.id = id;
        this.displayName = displayName;
    }

    public String id() {
        return id;
    }

    public String displayName() {
        return displayName;
    }

    public static Optional<RewardTrackType> fromString(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        return switch (norm) {
            case "daily", "day", "d" -> Optional.of(DAILY);
            case "weekly", "week", "w" -> Optional.of(WEEKLY);
            case "monthly", "month", "m" -> Optional.of(MONTHLY);
            default -> Optional.empty();
        };
    }

    public static boolean isValidChestTarget(String raw) {
        if (raw == null || raw.isBlank()) {
            return false;
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        return "hub".equals(norm) || fromString(norm).isPresent();
    }
}
