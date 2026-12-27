package com.rarecandy.essentials.discord;

public final class DiscordColorParser {

    private DiscordColorParser() {
    }

    public static int parseRgb(String raw, int fallbackRgb) {
        if (raw == null || raw.isBlank()) {
            return fallbackRgb & 0xFFFFFF;
        }
        String cleaned = raw.trim();
        if (cleaned.startsWith("#")) {
            cleaned = cleaned.substring(1);
        } else if (cleaned.startsWith("0x") || cleaned.startsWith("0X")) {
            cleaned = cleaned.substring(2);
        }
        if (cleaned.length() != 6) {
            return fallbackRgb & 0xFFFFFF;
        }
        try {
            return Integer.parseInt(cleaned, 16) & 0xFFFFFF;
        } catch (NumberFormatException ex) {
            return fallbackRgb & 0xFFFFFF;
        }
    }
}
