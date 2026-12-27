package com.rarecandy.essentials.moderation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public final class PunishmentFlagParser {

    public enum Visibility {
        PUBLIC,
        SILENT,
        EXTRA_SILENT
    }

    public record ParsedArgs(
            boolean silent,
            boolean extraSilent,
            boolean forcePublic,
            boolean override,
            String templateId,
            List<String> remainingTokens
    ) {
        public Visibility resolveVisibility(boolean silentByDefault) {
            if (extraSilent) {
                return Visibility.EXTRA_SILENT;
            }
            if (forcePublic) {
                return Visibility.PUBLIC;
            }
            if (silent) {
                return Visibility.SILENT;
            }
            return silentByDefault ? Visibility.SILENT : Visibility.PUBLIC;
        }

        public String joinedReason() {
            return String.join(" ", remainingTokens).trim();
        }

        public boolean hasTemplate() {
            return templateId != null && !templateId.isBlank();
        }
    }

    private PunishmentFlagParser() {
    }

    public static ParsedArgs parse(String rawInput) {
        if (rawInput == null || rawInput.isBlank()) {
            return new ParsedArgs(false, false, false, false, null, List.of());
        }
        String[] parts = rawInput.trim().split("\\s+");
        return parseTokens(List.of(parts));
    }

    public static ParsedArgs parseTokens(List<String> tokens) {
        boolean silent = false;
        boolean extraSilent = false;
        boolean forcePublic = false;
        boolean override = false;
        String templateId = null;
        List<String> remaining = new ArrayList<>();

        if (tokens != null) {
            for (String rawToken : tokens) {
                if (rawToken == null || rawToken.isBlank()) {
                    continue;
                }
                String token = rawToken.trim();
                if ("-s".equals(token)) {
                    silent = true;
                    continue;
                }
                if ("-S".equals(token)) {
                    extraSilent = true;
                    continue;
                }
                if ("-p".equals(token)) {
                    forcePublic = true;
                    continue;
                }
                if ("--override".equalsIgnoreCase(token)) {
                    override = true;
                    continue;
                }
                if (token.startsWith("@") && token.length() > 1 && templateId == null
                        && isValidTemplateName(token.substring(1))) {
                    templateId = token.substring(1).toLowerCase(Locale.ROOT);
                    continue;
                }
                remaining.add(token);
            }
        }

        return new ParsedArgs(
                silent,
                extraSilent,
                forcePublic,
                override,
                templateId,
                Collections.unmodifiableList(remaining)
        );
    }

    public static boolean isValidTemplateName(String candidate) {
        if (candidate == null || candidate.isEmpty() || candidate.length() > 48) {
            return false;
        }
        for (int i = 0; i < candidate.length(); i++) {
            char ch = candidate.charAt(i);
            boolean ok = (ch >= 'a' && ch <= 'z')
                    || (ch >= 'A' && ch <= 'Z')
                    || (ch >= '0' && ch <= '9')
                    || ch == '_'
                    || ch == '-';
            if (!ok) {
                return false;
            }
        }
        return true;
    }
}
