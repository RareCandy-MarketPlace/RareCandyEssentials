package com.rarecandy.essentials.discord;

import java.util.Locale;

public final class DiscordRewardPolicy {

    public enum GrantType {
        ONCE_PER_BOTH,
        ONCE_PER_PLAYER,
        ONCE_PER_DISCORD,
        ALWAYS;

        public static GrantType parse(String raw) {
            if (raw == null || raw.isBlank()) {
                return ONCE_PER_BOTH;
            }
            return switch (raw.trim().toLowerCase(Locale.ROOT)) {
                case "once_per_player", "player" -> ONCE_PER_PLAYER;
                case "once_per_discord", "discord" -> ONCE_PER_DISCORD;
                case "always", "repeat" -> ALWAYS;
                default -> ONCE_PER_BOTH;
            };
        }
    }

    private DiscordRewardPolicy() {
    }

    public static boolean isAlreadyClaimed(
            GrantType grantType,
            boolean uuidPreviouslyClaimed,
            boolean discordIdPreviouslyClaimed
    ) {
        GrantType policy = grantType != null ? grantType : GrantType.ONCE_PER_BOTH;
        return switch (policy) {
            case ONCE_PER_BOTH -> uuidPreviouslyClaimed || discordIdPreviouslyClaimed;
            case ONCE_PER_PLAYER -> uuidPreviouslyClaimed;
            case ONCE_PER_DISCORD -> discordIdPreviouslyClaimed;
            case ALWAYS -> false;
        };
    }

    public static boolean shouldQueueUntilOnline(boolean needsOnline, boolean playerCurrentlyOnline) {
        return needsOnline && !playerCurrentlyOnline;
    }
}
