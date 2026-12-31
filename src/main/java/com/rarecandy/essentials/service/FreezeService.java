package com.rarecandy.essentials.service;

import com.rarecandy.essentials.storage.StoredLocation;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class FreezeService {

    private static final List<String> ALLOWED_COMMANDS = List.of("helpop", "ac", "rules", "motd", "ehelp");
    private static final Map<UUID, StoredLocation> FROZEN = new ConcurrentHashMap<>();

    private FreezeService() {
    }

    public static boolean isFrozen(UUID uuid) {
        return uuid != null && FROZEN.containsKey(uuid);
    }

    public static void freeze(UUID uuid, StoredLocation anchor) {
        if (uuid != null && anchor != null) {
            FROZEN.put(uuid, anchor);
        }
    }

    public static boolean unfreeze(UUID uuid) {
        return uuid != null && FROZEN.remove(uuid) != null;
    }

    public static Optional<StoredLocation> getAnchor(UUID uuid) {
        return uuid == null ? Optional.empty() : Optional.ofNullable(FROZEN.get(uuid));
    }

    public static Map<UUID, StoredLocation> snapshot() {
        return Map.copyOf(FROZEN);
    }

    public static boolean hasMovedFromAnchor(StoredLocation anchor, StoredLocation current, double maxRadius) {
        if (anchor == null || current == null) {
            return false;
        }
        if (!anchor.worldId().equals(current.worldId())) {
            return true;
        }
        double dx = current.x() - anchor.x();
        double dy = current.y() - anchor.y();
        double dz = current.z() - anchor.z();
        return (dx * dx + dy * dy + dz * dz) > (maxRadius * maxRadius);
    }

    public static boolean isCommandAllowedWhileFrozen(String rawCommand) {
        if (rawCommand == null || rawCommand.isBlank()) {
            return true;
        }
        String clean = rawCommand.trim();
        if (clean.startsWith("/")) {
            clean = clean.substring(1);
        }
        int spaceIdx = clean.indexOf(' ');
        String label = spaceIdx >= 0 ? clean.substring(0, spaceIdx) : clean;
        int colonIdx = label.indexOf(':');
        if (colonIdx >= 0 && colonIdx + 1 < label.length()) {
            label = label.substring(colonIdx + 1);
        }
        return ALLOWED_COMMANDS.contains(label.toLowerCase(Locale.ROOT));
    }

    public static void clearAll() {
        FROZEN.clear();
    }
}
