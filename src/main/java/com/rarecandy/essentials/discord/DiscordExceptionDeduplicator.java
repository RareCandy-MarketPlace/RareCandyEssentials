package com.rarecandy.essentials.discord;

import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

public final class DiscordExceptionDeduplicator {

    private static final Pattern NUMBER_PATTERN = Pattern.compile("\\b\\d+\\b");
    private static final Pattern UUID_PATTERN = Pattern.compile("(?i)[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final int MAX_TRACKED_SIGNATURES = 512;

    private static final class Entry {
        long lastAllowedMs;
        final AtomicInteger suppressedCount = new AtomicInteger(0);

        Entry(long lastAllowedMs) {
            this.lastAllowedMs = lastAllowedMs;
        }
    }

    private final ConcurrentHashMap<String, Entry> entries = new ConcurrentHashMap<>();

    public record Decision(boolean allow, int previouslySuppressed) {
    }

    public static String normalizeSignature(String level, String message) {
        String lvl = level == null ? "INFO" : level.trim().toUpperCase(Locale.ROOT);
        String raw = message == null ? "" : message.trim();
        int nl = raw.indexOf('\n');
        if (nl > 0) {
            raw = raw.substring(0, nl);
        }
        String norm = UUID_PATTERN.matcher(raw).replaceAll("<uuid>");
        norm = NUMBER_PATTERN.matcher(norm).replaceAll("<n>");
        if (norm.length() > 200) {
            norm = norm.substring(0, 200);
        }
        return lvl + "|" + norm.toLowerCase(Locale.ROOT);
    }

    public static boolean isExceptionOrError(String level, String message) {
        if (level != null) {
            String upper = level.trim().toUpperCase(Locale.ROOT);
            if ("ERROR".equals(upper) || "FATAL".equals(upper) || "WARN".equals(upper)) {
                return true;
            }
        }
        if (message == null) {
            return false;
        }
        return message.contains("Exception") || message.contains("Error:") || message.contains("Traceback");
    }

    public Decision evaluate(String level, String message, int windowMinutes, long nowMs) {
        if (windowMinutes <= 0 || !isExceptionOrError(level, message)) {
            return new Decision(true, 0);
        }
        long windowMs = windowMinutes * 60_000L;
        String sig = normalizeSignature(level, message);
        if (entries.size() >= MAX_TRACKED_SIGNATURES) {
            pruneExpired(nowMs, windowMs);
        }
        Entry existing = entries.get(sig);
        if (existing == null) {
            Entry created = new Entry(nowMs);
            Entry racer = entries.putIfAbsent(sig, created);
            if (racer == null) {
                return new Decision(true, 0);
            }
            existing = racer;
        }
        synchronized (existing) {
            if (nowMs - existing.lastAllowedMs < windowMs) {
                existing.suppressedCount.incrementAndGet();
                return new Decision(false, 0);
            }
            int suppressed = existing.suppressedCount.getAndSet(0);
            existing.lastAllowedMs = nowMs;
            return new Decision(true, suppressed);
        }
    }

    public void clear() {
        entries.clear();
    }

    private void pruneExpired(long nowMs, long windowMs) {
        long cutoff = nowMs - (windowMs * 2L);
        entries.entrySet().removeIf((Map.Entry<String, Entry> e) -> {
            synchronized (e.getValue()) {
                return e.getValue().lastAllowedMs < cutoff;
            }
        });
    }
}
