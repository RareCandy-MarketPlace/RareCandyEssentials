package com.rarecandy.essentials.discord;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class DiscordAvatarResolver {

    public static final String DEFAULT_ONLINE_UUID_TEMPLATE = "https://mc-heads.net/avatar/{uuid}/128";
    public static final String DEFAULT_OFFLINE_NAME_TEMPLATE = "https://mc-heads.net/avatar/{player}/128";
    public static final String DEFAULT_FALLBACK_URL = "https://mc-heads.net/avatar/MHF_Steve/128";

    private DiscordAvatarResolver() {
    }

    public static boolean isOnlineModeUuid(UUID uuid) {
        return uuid != null && uuid.version() == 4;
    }

    public static String resolvePrimaryUrl(
            UUID uuid,
            String playerName,
            String onlineUuidTemplate,
            String offlineNameTemplate,
            String defaultAvatarUrl
    ) {
        List<String> candidates = resolveCandidates(
                uuid, playerName, onlineUuidTemplate, offlineNameTemplate, defaultAvatarUrl
        );
        return candidates.isEmpty() ? "" : candidates.get(0);
    }

    public static List<String> resolveCandidates(
            UUID uuid,
            String playerName,
            String onlineUuidTemplate,
            String offlineNameTemplate,
            String defaultAvatarUrl
    ) {
        List<String> out = new ArrayList<>();
        String safeName = sanitizeSegment(playerName);
        String safeUuid = uuid != null ? uuid.toString() : "";

        if (isOnlineModeUuid(uuid) && isHttpsTemplate(onlineUuidTemplate)) {
            addUnique(out, render(onlineUuidTemplate, safeUuid, safeName));
        }
        if (!safeName.isEmpty() && isHttpsTemplate(offlineNameTemplate)) {
            addUnique(out, render(offlineNameTemplate, safeUuid, safeName));
        }
        if (!safeUuid.isEmpty() && !isOnlineModeUuid(uuid) && isHttpsTemplate(onlineUuidTemplate)) {
            addUnique(out, render(onlineUuidTemplate, safeUuid, safeName));
        }
        if (isHttpsTemplate(defaultAvatarUrl)) {
            addUnique(out, render(defaultAvatarUrl, safeUuid, safeName));
        }
        return out;
    }

    private static String render(String template, String uuid, String playerName) {
        return template.trim()
                .replace("{uuid}", uuid)
                .replace("{player}", playerName.isEmpty() ? "MHF_Steve" : playerName);
    }

    private static boolean isHttpsTemplate(String value) {
        return value != null && value.trim().startsWith("https://");
    }

    private static String sanitizeSegment(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        StringBuilder sb = new StringBuilder(trimmed.length());
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (Character.isLetterOrDigit(c) || c == '_' || c == '-') {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static void addUnique(List<String> list, String candidate) {
        if (candidate != null && candidate.startsWith("https://") && !list.contains(candidate)) {
            list.add(candidate);
        }
    }
}
