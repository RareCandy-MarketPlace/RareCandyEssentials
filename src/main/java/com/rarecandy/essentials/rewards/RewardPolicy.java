package com.rarecandy.essentials.rewards;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;

public final class RewardPolicy {

    public enum ResetMode {
        COOLDOWN,
        CALENDAR;

        public static ResetMode fromString(String raw) {
            if (raw != null && "calendar".equalsIgnoreCase(raw.trim())) {
                return CALENDAR;
            }
            return COOLDOWN;
        }
    }

    public enum PlaytimeMode {
        LIFETIME,
        DAY_AFTER_RESET,
        SINCE_RESET_CAPPED;

        public static PlaytimeMode fromString(String raw, PlaytimeMode fallback) {
            if (raw == null || raw.isBlank()) {
                return fallback != null ? fallback : LIFETIME;
            }
            return switch (raw.trim().toUpperCase(Locale.ROOT)) {
                case "DAY_AFTER_RESET", "DAILY_RESET", "TODAY_AFTER_RESET" -> DAY_AFTER_RESET;
                case "SINCE_RESET_CAPPED", "SINCE_RESET", "CYCLE_CAPPED", "CYCLE" -> SINCE_RESET_CAPPED;
                case "LIFETIME", "TOTAL" -> LIFETIME;
                default -> fallback != null ? fallback : LIFETIME;
            };
        }
    }

    public enum ClaimStatus {
        READY,
        ON_COOLDOWN,
        PLAYTIME_LOCKED,
        PERMISSION_LOCKED,
        TRACK_DISABLED
    }

    public record ProgressState(
            int currentDay,
            int currentStreak,
            int bestStreak,
            int totalClaims,
            long lastClaimAt,
            long nextClaimAt,
            long cyclePlaytimeMs,
            String cycleDayKey
    ) {
        public ProgressState(
                int currentDay,
                int currentStreak,
                int bestStreak,
                int totalClaims,
                long lastClaimAt,
                long nextClaimAt
        ) {
            this(currentDay, currentStreak, bestStreak, totalClaims, lastClaimAt, nextClaimAt, 0L, "");
        }

        public ProgressState {
            cyclePlaytimeMs = Math.max(0L, cyclePlaytimeMs);
            cycleDayKey = cycleDayKey == null ? "" : cycleDayKey;
        }

        public static ProgressState empty() {
            return new ProgressState(0, 0, 0, 0, 0L, 0L, 0L, "");
        }
    }

    public record StreakEvaluation(int effectiveStreak, boolean wasReset) {
    }

    public record ClaimPlan(
            int nextDay,
            int nextStreak,
            int nextBestStreak,
            int nextTotalClaims,
            long nextClaimAt,
            boolean streakWasReset
    ) {
    }

    public record StatusEvaluation(ClaimStatus status, long remainingCooldownMs, long remainingPlaytimeMs) {
        public boolean isReady() {
            return status == ClaimStatus.READY;
        }
    }

    private RewardPolicy() {
    }

    public static ZoneId parseZoneId(String raw) {
        if (raw == null || raw.isBlank()) {
            return ZoneOffset.UTC;
        }
        try {
            return ZoneId.of(raw.trim());
        } catch (Exception ex) {
            return ZoneOffset.UTC;
        }
    }

    public static long computeNextClaimAt(
            RewardTrackType track,
            ResetMode mode,
            long cooldownSeconds,
            ZoneId zoneId,
            long nowMs
    ) {
        if (mode == ResetMode.CALENDAR) {
            ZoneId zone = zoneId != null ? zoneId : ZoneOffset.UTC;
            LocalDate today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate();
            LocalDate nextDate;
            if (track == RewardTrackType.WEEKLY) {
                nextDate = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY));
            } else if (track == RewardTrackType.MONTHLY) {
                nextDate = today.with(TemporalAdjusters.firstDayOfNextMonth());
            } else {
                nextDate = today.plusDays(1);
            }
            return nextDate.atStartOfDay(zone).toInstant().toEpochMilli();
        }
        long safeSec = Math.max(1L, cooldownSeconds);
        return nowMs + (safeSec * 1000L);
    }

    public static StreakEvaluation evaluateEffectiveStreak(
            int storedStreak,
            long lastClaimAt,
            long streakResetMs,
            boolean hasResetBypass,
            long nowMs
    ) {
        if (storedStreak <= 0 || lastClaimAt <= 0L) {
            return new StreakEvaluation(0, false);
        }
        if (!hasResetBypass && streakResetMs > 0L && (nowMs - lastClaimAt) > streakResetMs) {
            return new StreakEvaluation(0, true);
        }
        return new StreakEvaluation(storedStreak, false);
    }

    public static ClaimPlan planClaim(
            RewardTrackType track,
            ProgressState current,
            int totalTiers,
            boolean loopAfterFinalDay,
            ResetMode mode,
            long cooldownSeconds,
            long streakResetMs,
            ZoneId zoneId,
            boolean hasResetBypass,
            long nowMs
    ) {
        ProgressState safe = current != null ? current : ProgressState.empty();
        int maxDay = Math.max(1, totalTiers);
        StreakEvaluation streakEval = evaluateEffectiveStreak(
                safe.currentStreak(), safe.lastClaimAt(), streakResetMs, hasResetBypass, nowMs
        );
        int nextDay;
        if (safe.totalClaims() <= 0 || streakEval.wasReset()) {
            nextDay = 1;
        } else {
            nextDay = safe.currentDay() + 1;
            if (nextDay > maxDay) {
                nextDay = loopAfterFinalDay ? 1 : maxDay;
            }
        }
        int nextStreak = streakEval.effectiveStreak() + 1;
        int nextBest = Math.max(safe.bestStreak(), nextStreak);
        long nextClaimAt = computeNextClaimAt(track, mode, cooldownSeconds, zoneId, nowMs);
        return new ClaimPlan(nextDay, nextStreak, nextBest, safe.totalClaims() + 1, nextClaimAt, streakEval.wasReset());
    }

    public static int previewNextDay(
            ProgressState current,
            int totalTiers,
            boolean loopAfterFinalDay,
            long streakResetMs,
            boolean hasResetBypass,
            long nowMs
    ) {
        ProgressState safe = current != null ? current : ProgressState.empty();
        int maxDay = Math.max(1, totalTiers);
        StreakEvaluation streakEval = evaluateEffectiveStreak(
                safe.currentStreak(), safe.lastClaimAt(), streakResetMs, hasResetBypass, nowMs
        );
        if (safe.totalClaims() <= 0 || streakEval.wasReset()) {
            return 1;
        }
        int nextDay = safe.currentDay() + 1;
        if (nextDay > maxDay) {
            return loopAfterFinalDay ? 1 : maxDay;
        }
        return nextDay;
    }

    public static StatusEvaluation evaluateStatus(
            boolean trackEnabled,
            ProgressState state,
            long minPlaytimeMinutes,
            long playerPlaytimeMs,
            boolean hasPlaytimeBypass,
            boolean hasTierPermission,
            long nowMs
    ) {
        if (!trackEnabled) {
            return new StatusEvaluation(ClaimStatus.TRACK_DISABLED, 0L, 0L);
        }
        if (state != null && state.nextClaimAt() > nowMs) {
            return new StatusEvaluation(ClaimStatus.ON_COOLDOWN, state.nextClaimAt() - nowMs, 0L);
        }
        if (minPlaytimeMinutes > 0L && !hasPlaytimeBypass) {
            long requiredMs = minPlaytimeMinutes * 60_000L;
            if (playerPlaytimeMs < requiredMs) {
                return new StatusEvaluation(ClaimStatus.PLAYTIME_LOCKED, 0L, requiredMs - playerPlaytimeMs);
            }
        }
        if (!hasTierPermission) {
            return new StatusEvaluation(ClaimStatus.PERMISSION_LOCKED, 0L, 0L);
        }
        return new StatusEvaluation(ClaimStatus.READY, 0L, 0L);
    }

    public static String currentDayKey(ZoneId zoneId, long nowMs) {
        ZoneId zone = zoneId != null ? zoneId : ZoneOffset.UTC;
        return Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate().toString();
    }

    public static ProgressState accumulateCyclePlaytime(
            ProgressState state,
            PlaytimeMode mode,
            long minPlaytimeMinutes,
            long deltaMs,
            ZoneId zoneId,
            long nowMs
    ) {
        ProgressState safe = state != null ? state : ProgressState.empty();
        if (mode == null || mode == PlaytimeMode.LIFETIME || minPlaytimeMinutes <= 0L || deltaMs <= 0L) {
            return safe;
        }
        if (safe.nextClaimAt() > nowMs) {
            return safe;
        }
        long requiredMs = minPlaytimeMinutes * 60_000L;
        long baseMs = safe.cyclePlaytimeMs();
        String dayKey = safe.cycleDayKey();
        if (mode == PlaytimeMode.DAY_AFTER_RESET) {
            String today = currentDayKey(zoneId, nowMs);
            if (!today.equals(dayKey)) {
                baseMs = 0L;
                dayKey = today;
            }
        }
        if (baseMs >= requiredMs && (mode != PlaytimeMode.DAY_AFTER_RESET || dayKey.equals(safe.cycleDayKey()))) {
            return safe;
        }
        long nextMs = Math.min(requiredMs, baseMs + deltaMs);
        if (nextMs == safe.cyclePlaytimeMs() && dayKey.equals(safe.cycleDayKey())) {
            return safe;
        }
        return new ProgressState(
                safe.currentDay(), safe.currentStreak(), safe.bestStreak(),
                safe.totalClaims(), safe.lastClaimAt(), safe.nextClaimAt(),
                nextMs, dayKey
        );
    }

    public static long effectivePlaytimeForWindow(
            ProgressState state,
            PlaytimeMode mode,
            long lifetimePlaytimeMs,
            ZoneId zoneId,
            long nowMs
    ) {
        if (mode == null || mode == PlaytimeMode.LIFETIME) {
            return Math.max(0L, lifetimePlaytimeMs);
        }
        ProgressState safe = state != null ? state : ProgressState.empty();
        if (safe.nextClaimAt() > nowMs) {
            return 0L;
        }
        if (mode == PlaytimeMode.DAY_AFTER_RESET) {
            String today = currentDayKey(zoneId, nowMs);
            if (!today.equals(safe.cycleDayKey())) {
                return 0L;
            }
        }
        return Math.max(0L, safe.cyclePlaytimeMs());
    }

    public static String formatCountdown(long remainingMs) {
        if (remainingMs <= 0L) {
            return "Ready";
        }
        long totalSeconds = (remainingMs + 999L) / 1000L;
        long days = totalSeconds / 86_400L;
        long hours = (totalSeconds % 86_400L) / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;
        if (days > 0L) {
            return days + "d " + hours + "h";
        }
        if (hours > 0L) {
            return hours + "h " + minutes + "m";
        }
        if (minutes > 0L) {
            return minutes + "m " + seconds + "s";
        }
        return seconds + "s";
    }

    public static String formatCommand(String rawCmd, String playerName, String uuidStr, int day, int streak, String trackId) {
        if (rawCmd == null || rawCmd.isBlank()) {
            return "";
        }
        String out = rawCmd.trim();
        if (out.startsWith("/")) {
            out = out.substring(1).trim();
        }
        return out.replace("{player}", playerName != null ? playerName : "")
                .replace("{uuid}", uuidStr != null ? uuidStr : "")
                .replace("{day}", String.valueOf(day))
                .replace("{streak}", String.valueOf(streak))
                .replace("{track}", trackId != null ? trackId.toLowerCase(Locale.ROOT) : "");
    }
}
