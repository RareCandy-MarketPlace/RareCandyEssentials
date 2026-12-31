package com.rarecandy.essentials.moderation;

import com.rarecandy.rarecandyapi.util.TimeUtil;

import java.util.Locale;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class PunishmentDurationParser {

    private static final long SECOND_MS = 1000L;
    private static final long MINUTE_MS = 60L * SECOND_MS;
    private static final long HOUR_MS = 60L * MINUTE_MS;
    private static final long DAY_MS = 24L * HOUR_MS;
    private static final long WEEK_MS = 7L * DAY_MS;
    private static final long MONTH_MS = 30L * DAY_MS;
    private static final long YEAR_MS = 365L * DAY_MS;

    private static final Pattern EXTENDED_TOKEN_PATTERN = Pattern.compile(
            "(\\d+)(years|year|yrs|yr|y|months|month|mos|mo|weeks|week|wks|wk|w|days|day|d|hours|hour|hrs|hr|h|minutes|minute|mins|min|m|seconds|second|secs|sec|s)");

    public record ParsedDuration(boolean permanent, long durationMs) {
        public static ParsedDuration perm() {
            return new ParsedDuration(true, 0L);
        }

        public static ParsedDuration temporary(long millis) {
            return new ParsedDuration(false, millis);
        }

        public long toExpiresAtMs(long nowMs) {
            if (permanent || durationMs <= 0L) {
                return 0L;
            }
            if (Long.MAX_VALUE - nowMs < durationMs) {
                return Long.MAX_VALUE;
            }
            return nowMs + durationMs;
        }
    }

    private PunishmentDurationParser() {
    }

    public static Optional<ParsedDuration> parse(String rawInput) {
        if (rawInput == null) {
            return Optional.empty();
        }
        String normalized = rawInput.trim().toLowerCase(Locale.ROOT).replace(" ", "");
        if (normalized.isEmpty()) {
            return Optional.empty();
        }
        if ("-1".equals(normalized)
                || "perm".equals(normalized)
                || "permanent".equals(normalized)
                || "forever".equals(normalized)
                || "inf".equals(normalized)
                || "infinite".equals(normalized)
                || "0".equals(normalized)
                || "0s".equals(normalized)) {
            return Optional.of(ParsedDuration.perm());
        }
        if (normalized.startsWith("-")) {
            return Optional.empty();
        }

        OptionalLong apiMillis = TimeUtil.parseDurationMillis(normalized, false);
        if (apiMillis.isPresent()) {
            long value = apiMillis.getAsLong();
            return value > 0L ? Optional.of(ParsedDuration.temporary(value)) : Optional.of(ParsedDuration.perm());
        }

        Matcher matcher = EXTENDED_TOKEN_PATTERN.matcher(normalized);
        long totalMs = 0L;
        int cursor = 0;
        boolean matchedAny = false;

        while (matcher.find()) {
            if (matcher.start() != cursor) {
                return Optional.empty();
            }
            cursor = matcher.end();
            matchedAny = true;

            long amount;
            try {
                amount = Long.parseLong(matcher.group(1));
            } catch (NumberFormatException ex) {
                return Optional.empty();
            }

            String unit = matcher.group(2);
            long unitMs = switch (unit) {
                case "y", "yr", "yrs", "year", "years" -> YEAR_MS;
                case "mo", "mos", "month", "months" -> MONTH_MS;
                case "w", "wk", "wks", "week", "weeks" -> WEEK_MS;
                case "d", "day", "days" -> DAY_MS;
                case "h", "hr", "hrs", "hour", "hours" -> HOUR_MS;
                case "m", "min", "mins", "minute", "minutes" -> MINUTE_MS;
                case "s", "sec", "secs", "second", "seconds" -> SECOND_MS;
                default -> 0L;
            };
            if (unitMs <= 0L) {
                return Optional.empty();
            }
            try {
                long segment = Math.multiplyExact(amount, unitMs);
                totalMs = Math.addExact(totalMs, segment);
            } catch (ArithmeticException ex) {
                return Optional.empty();
            }
        }

        if (!matchedAny || cursor != normalized.length()) {
            return Optional.empty();
        }
        return totalMs > 0L ? Optional.of(ParsedDuration.temporary(totalMs)) : Optional.of(ParsedDuration.perm());
    }

    public static String formatDuration(long durationMs) {
        if (durationMs <= 0L) {
            return "Permanent";
        }
        long remaining = durationMs;
        if (remaining >= YEAR_MS) {
            long years = remaining / YEAR_MS;
            remaining %= YEAR_MS;
            long months = remaining / MONTH_MS;
            remaining %= MONTH_MS;
            long days = remaining / DAY_MS;
            StringBuilder sb = new StringBuilder();
            sb.append(years).append("y");
            if (months > 0L) {
                sb.append(" ").append(months).append("mo");
            }
            if (days > 0L) {
                sb.append(" ").append(days).append("d");
            }
            return sb.toString();
        }
        if (remaining >= MONTH_MS) {
            long months = remaining / MONTH_MS;
            remaining %= MONTH_MS;
            long days = remaining / DAY_MS;
            long hours = (remaining % DAY_MS) / HOUR_MS;
            StringBuilder sb = new StringBuilder();
            sb.append(months).append("mo");
            if (days > 0L) {
                sb.append(" ").append(days).append("d");
            }
            if (hours > 0L) {
                sb.append(" ").append(hours).append("h");
            }
            return sb.toString();
        }
        return TimeUtil.formatDuration(durationMs);
    }

    public static String formatRemaining(long expiresAtMs, long nowMs) {
        if (expiresAtMs <= 0L) {
            return "Permanent";
        }
        long diff = Math.max(0L, expiresAtMs - nowMs);
        if (diff == 0L) {
            return "0s";
        }
        return formatDuration(diff);
    }
}
