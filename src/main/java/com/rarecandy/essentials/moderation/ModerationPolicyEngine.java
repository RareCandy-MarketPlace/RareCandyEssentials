package com.rarecandy.essentials.moderation;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

public final class ModerationPolicyEngine {

    private static final DateTimeFormatter EXPIRY_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'", Locale.ROOT).withZone(ZoneOffset.UTC);

    public record Decision(boolean allowed, String denyMessage) {
        public static Decision allow() {
            return new Decision(true, "");
        }

        public static Decision deny(String message) {
            return new Decision(false, message != null ? message : "Denied.");
        }
    }

    public record WarningActionRule(int threshold, PunishmentType type, long durationMs, String reason) {
    }

    public record TemplateStep(PunishmentType type, long durationMs) {
    }

    public record TemplateLadder(String id, String reason, List<TemplateStep> steps) {
        public TemplateStep resolveStep(int priorCount) {
            if (steps == null || steps.isEmpty()) {
                return new TemplateStep(PunishmentType.WARN, 0L);
            }
            int idx = Math.max(0, Math.min(priorCount, steps.size() - 1));
            return steps.get(idx);
        }
    }

    private ModerationPolicyEngine() {
    }

    public static Decision evaluateHierarchy(
            boolean actorIsConsole,
            boolean targetIsExempt,
            boolean allowExemptBypass,
            boolean actorHasExemptBypass,
            boolean enforceWeightHierarchy,
            int actorWeight,
            int targetWeight,
            String targetName
    ) {
        if (actorIsConsole) {
            return Decision.allow();
        }
        String safeName = targetName != null ? targetName : "Target";
        if (targetIsExempt) {
            if (!(allowExemptBypass && actorHasExemptBypass)) {
                return Decision.deny(safeName + " is exempt from that punishment.");
            }
        }
        if (enforceWeightHierarchy && targetWeight > 0 && targetWeight >= actorWeight) {
            if (!(allowExemptBypass && actorHasExemptBypass)) {
                return Decision.deny("You cannot punish " + safeName + " because their rank weight is equal or higher.");
            }
        }
        return Decision.allow();
    }

    public static long resolveMaxDurationMs(
            Map<String, String> limitsByGroup,
            Collection<String> actorGroups,
            String primaryGroup
    ) {
        if (limitsByGroup == null || limitsByGroup.isEmpty()) {
            return -1L;
        }
        long best = Long.MIN_VALUE;
        boolean matched = false;
        if (actorGroups != null) {
            for (String group : actorGroups) {
                if (group == null || group.isBlank()) {
                    continue;
                }
                String raw = limitsByGroup.get(group.trim().toLowerCase(Locale.ROOT));
                if (raw == null) {
                    continue;
                }
                long parsed = parseLimitEntry(raw);
                if (parsed == -1L) {
                    return -1L;
                }
                if (parsed > best) {
                    best = parsed;
                    matched = true;
                }
            }
        }
        if (!matched && primaryGroup != null && !primaryGroup.isBlank()) {
            String raw = limitsByGroup.get(primaryGroup.trim().toLowerCase(Locale.ROOT));
            if (raw != null) {
                return parseLimitEntry(raw);
            }
        }
        if (!matched && limitsByGroup.containsKey("default")) {
            return parseLimitEntry(limitsByGroup.get("default"));
        }
        return matched ? best : -1L;
    }

    private static long parseLimitEntry(String raw) {
        Optional<PunishmentDurationParser.ParsedDuration> parsed = PunishmentDurationParser.parse(raw);
        if (parsed.isEmpty()) {
            return 0L;
        }
        PunishmentDurationParser.ParsedDuration d = parsed.get();
        return d.permanent() ? -1L : d.durationMs();
    }

    public static Decision evaluateDurationLimit(
            boolean actorIsConsole,
            boolean actorHasUnlimited,
            boolean isPermanent,
            long requestedDurationMs,
            long maxAllowedMs,
            String actionLabel
    ) {
        if (actorIsConsole || actorHasUnlimited || maxAllowedMs == -1L) {
            return Decision.allow();
        }
        String label = actionLabel != null ? actionLabel : "punishment";
        if (maxAllowedMs == 0L) {
            return Decision.deny("Your rank is not allowed to set durations for " + label + ".");
        }
        if (isPermanent) {
            return Decision.deny("Your rank cannot issue permanent " + label + "s (max: "
                    + PunishmentDurationParser.formatDuration(maxAllowedMs) + ").");
        }
        if (requestedDurationMs > maxAllowedMs) {
            return Decision.deny("Duration exceeds your rank limit for " + label + " (max: "
                    + PunishmentDurationParser.formatDuration(maxAllowedMs) + ").");
        }
        return Decision.allow();
    }

    public static Optional<WarningActionRule> matchWarningAction(List<WarningActionRule> rules, int activeWarnCount) {
        if (rules == null || rules.isEmpty() || activeWarnCount <= 0) {
            return Optional.empty();
        }
        for (WarningActionRule rule : rules) {
            if (rule != null && rule.threshold() == activeWarnCount) {
                return Optional.of(rule);
            }
        }
        return Optional.empty();
    }

    public static Optional<TemplateStep> parseTemplateStep(String rawSpec) {
        if (rawSpec == null || rawSpec.isBlank()) {
            return Optional.empty();
        }
        String[] parts = rawSpec.trim().split("\\s+");
        if (parts.length == 0) {
            return Optional.empty();
        }
        PunishmentType type = PunishmentType.fromDb(parts[0]);
        if (parts.length == 1) {
            return Optional.of(new TemplateStep(type, 0L));
        }
        Optional<PunishmentDurationParser.ParsedDuration> parsed = PunishmentDurationParser.parse(parts[1]);
        if (parsed.isEmpty()) {
            return Optional.empty();
        }
        long durMs = parsed.get().permanent() ? 0L : parsed.get().durationMs();
        return Optional.of(new TemplateStep(type, durMs));
    }

    public static String normalizeCommandHead(String rawCommand) {
        if (rawCommand == null) {
            return "";
        }
        String trimmed = rawCommand.trim();
        while (trimmed.startsWith("/")) {
            trimmed = trimmed.substring(1).trim();
        }
        if (trimmed.isEmpty()) {
            return "";
        }
        int space = trimmed.indexOf(' ');
        String head = space > 0 ? trimmed.substring(0, space) : trimmed;
        int colon = head.indexOf(':');
        if (colon >= 0 && colon + 1 < head.length()) {
            head = head.substring(colon + 1);
        }
        return head.toLowerCase(Locale.ROOT);
    }

    public static boolean isCommandBlockedWhileMuted(String rawCommand, List<String> blockedCommands) {
        if (blockedCommands == null || blockedCommands.isEmpty()) {
            return false;
        }
        String head = normalizeCommandHead(rawCommand);
        if (head.isEmpty()) {
            return false;
        }
        for (String entry : blockedCommands) {
            if (entry != null && head.equals(entry.trim().toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    public static String formatExpiryTimestamp(long expiresAtMs) {
        if (expiresAtMs <= 0L) {
            return "Never";
        }
        return EXPIRY_FORMAT.format(Instant.ofEpochMilli(expiresAtMs));
    }

    public static String render(String template, Map<String, String> values) {
        String out = template != null ? template : "";
        if (values != null) {
            for (Map.Entry<String, String> entry : values.entrySet()) {
                String key = "{" + entry.getKey() + "}";
                String val = entry.getValue() != null ? entry.getValue() : "";
                out = out.replace(key, val);
            }
        }
        return out;
    }
}
