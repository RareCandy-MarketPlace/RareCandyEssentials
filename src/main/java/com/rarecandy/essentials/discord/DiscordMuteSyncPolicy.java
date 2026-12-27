package com.rarecandy.essentials.discord;

import java.time.Instant;

public final class DiscordMuteSyncPolicy {

    public static final long MAX_DISCORD_TIMEOUT_MS = 28L * 24L * 60L * 60L * 1000L;

    public enum ActionType {
        NONE,
        TIMEOUT,
        ADD_MUTED_ROLE,
        SKIP_LONG_MUTE_NO_ROLE
    }

    public record MutePlan(ActionType action, String timeoutUntilIso, String mutedRoleId) {
    }

    private DiscordMuteSyncPolicy() {
    }

    public static MutePlan planMute(boolean enabled, long expiresAtMs, long nowMs, String mutedRoleId) {
        if (!enabled) {
            return new MutePlan(ActionType.NONE, "", "");
        }
        String role = mutedRoleId == null ? "" : mutedRoleId.trim();
        if (expiresAtMs > nowMs) {
            long durationMs = expiresAtMs - nowMs;
            if (durationMs <= MAX_DISCORD_TIMEOUT_MS) {
                String iso = Instant.ofEpochMilli(expiresAtMs).toString();
                return new MutePlan(ActionType.TIMEOUT, iso, "");
            }
        }
        if (!role.isEmpty()) {
            return new MutePlan(ActionType.ADD_MUTED_ROLE, "", role);
        }
        return new MutePlan(ActionType.SKIP_LONG_MUTE_NO_ROLE, "", "");
    }
}
