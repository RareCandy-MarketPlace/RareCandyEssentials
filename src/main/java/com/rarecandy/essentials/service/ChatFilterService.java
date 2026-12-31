package com.rarecandy.essentials.service;

import com.rarecandy.essentials.config.LiteBansExtraConfig;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ChatFilterService {

    private static final Pattern URL_PATTERN = Pattern.compile("(?i)(https?://)?([a-z0-9-]+\\.)+([a-z]{2,})(/\\S*)?");
    private static final Pattern IPV4_PATTERN = Pattern.compile("\\b(?:\\d{1,3}\\.){3}\\d{1,3}(?::\\d{1,5})?\\b");
    private static final Map<UUID, LastMessage> LAST_MESSAGES = new ConcurrentHashMap<>();

    public record LastMessage(String normalized, long timestampMs) {
    }

    public record FilterResult(boolean blocked, String reason) {
        public static FilterResult allow() {
            return new FilterResult(false, "");
        }

        public static FilterResult block(String reason) {
            return new FilterResult(true, reason);
        }
    }

    private ChatFilterService() {
    }

    public static FilterResult checkAndRecord(UUID uuid, String message, long nowMs, LiteBansExtraConfig.Snapshot cfg) {
        FilterResult result = evaluate(uuid, message, nowMs, cfg, LAST_MESSAGES.get(uuid));
        if (!result.blocked() && uuid != null && message != null) {
            LAST_MESSAGES.put(uuid, new LastMessage(normalize(message), nowMs));
        }
        return result;
    }

    public static FilterResult evaluate(
            UUID uuid,
            String message,
            long nowMs,
            LiteBansExtraConfig.Snapshot cfg,
            LastMessage previous
    ) {
        if (cfg == null || !cfg.chatFilterEnabled() || message == null || message.isBlank()) {
            return FilterResult.allow();
        }
        String normalized = normalize(message);

        if (cfg.chatFilterBlockRepeats() && previous != null) {
            long cooldownMs = cfg.chatFilterRepeatCooldownSeconds() * 1000L;
            if (previous.normalized().equals(normalized) && (cooldownMs <= 0L || nowMs - previous.timestampMs() < cooldownMs)) {
                return FilterResult.block("Please do not repeat the same message.");
            }
        }

        if (cfg.chatFilterBlockIps() && IPV4_PATTERN.matcher(message).find()) {
            return FilterResult.block("Server IP addresses are not allowed in chat.");
        }

        if (cfg.chatFilterBlockLinks()) {
            Matcher matcher = URL_PATTERN.matcher(message);
            List<String> allowed = cfg.chatFilterAllowedDomains();
            while (matcher.find()) {
                String domain = matcher.group(2) + matcher.group(3);
                if (!isAllowedDomain(domain, allowed)) {
                    return FilterResult.block("Links and advertisements are not allowed in chat.");
                }
            }
        }

        if (cfg.chatFilterMaxCapsPercent() > 0 && cfg.chatFilterMaxCapsPercent() < 100) {
            int letters = 0;
            int upper = 0;
            for (int i = 0; i < message.length(); i++) {
                char c = message.charAt(i);
                if (Character.isLetter(c)) {
                    letters++;
                    if (Character.isUpperCase(c)) {
                        upper++;
                    }
                }
            }
            if (letters >= cfg.chatFilterMinCapsLength()) {
                int percent = (upper * 100) / letters;
                if (percent >= cfg.chatFilterMaxCapsPercent()) {
                    return FilterResult.block("Please avoid excessive capital letters.");
                }
            }
        }

        for (String word : cfg.chatFilterBlockedWords()) {
            if (word == null || word.isBlank()) {
                continue;
            }
            String token = word.trim().toLowerCase(Locale.ROOT);
            if (normalized.contains(token)) {
                return FilterResult.block("Your message contains blocked language.");
            }
        }

        return FilterResult.allow();
    }

    private static boolean isAllowedDomain(String domain, List<String> allowed) {
        if (allowed == null || allowed.isEmpty()) {
            return false;
        }
        String lower = domain.toLowerCase(Locale.ROOT);
        for (String raw : allowed) {
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String entry = raw.trim().toLowerCase(Locale.ROOT);
            if (lower.equals(entry) || lower.endsWith("." + entry)) {
                return true;
            }
        }
        return false;
    }

    private static String normalize(String message) {
        return message.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    public static void unloadPlayer(UUID uuid) {
        if (uuid != null) {
            LAST_MESSAGES.remove(uuid);
        }
    }

    public static void clearAll() {
        LAST_MESSAGES.clear();
    }
}
