package com.rarecandy.essentials.kits;

import com.rarecandy.rarecandyapi.placeholder.RareCandyPlaceholders;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class KitRequirementsEvaluator {

    private static final Pattern CONDITION_PATTERN = Pattern.compile(
            "^\\s*(.+?)\\s*(==|!=|>=|<=|>|<)\\s*(.+?)\\s*$"
    );

    private KitRequirementsEvaluator() {
    }

    public record ConditionResult(boolean passed, String failedExpression, String resolvedLeft, String expectedRight) {
        public static ConditionResult ok() {
            return new ConditionResult(true, "", "", "");
        }
    }

    public static ConditionResult evaluateAll(UUID playerUuid, List<String> expressions) {
        if (expressions == null || expressions.isEmpty()) {
            return ConditionResult.ok();
        }
        return evaluateAll(expressions, raw -> resolveWithRareCandyPlaceholders(playerUuid, raw));
    }

    public static ConditionResult evaluateAll(List<String> expressions, Function<String, String> placeholderResolver) {
        if (expressions == null || expressions.isEmpty()) {
            return ConditionResult.ok();
        }
        Function<String, String> resolver = placeholderResolver != null ? placeholderResolver : s -> s;
        for (String expr : expressions) {
            if (expr == null || expr.isBlank()) {
                continue;
            }
            ConditionResult single = evaluateSingle(expr, resolver);
            if (!single.passed()) {
                return single;
            }
        }
        return ConditionResult.ok();
    }

    public static ConditionResult evaluateSingle(String rawExpression, Function<String, String> resolver) {
        if (rawExpression == null || rawExpression.isBlank()) {
            return ConditionResult.ok();
        }
        Matcher matcher = CONDITION_PATTERN.matcher(rawExpression);
        if (!matcher.matches()) {
            return new ConditionResult(false, rawExpression.trim(), rawExpression.trim(), "valid operator");
        }
        String leftRaw = unquote(matcher.group(1).trim());
        String op = matcher.group(2);
        String rightRaw = unquote(matcher.group(3).trim());

        String leftVal = unquote(resolver.apply(leftRaw));
        String rightVal = unquote(resolver.apply(rightRaw));
        if (leftVal == null) {
            leftVal = "";
        }
        if (rightVal == null) {
            rightVal = "";
        }

        boolean passed;
        Double leftNum = parseNumber(leftVal);
        Double rightNum = parseNumber(rightVal);
        if (leftNum != null && rightNum != null) {
            int cmp = Double.compare(leftNum, rightNum);
            passed = switch (op) {
                case "==" -> cmp == 0;
                case "!=" -> cmp != 0;
                case ">=" -> cmp >= 0;
                case "<=" -> cmp <= 0;
                case ">" -> cmp > 0;
                case "<" -> cmp < 0;
                default -> false;
            };
        } else {
            passed = switch (op) {
                case "==" -> leftVal.equalsIgnoreCase(rightVal);
                case "!=" -> !leftVal.equalsIgnoreCase(rightVal);
                case ">=" -> leftVal.compareToIgnoreCase(rightVal) >= 0;
                case "<=" -> leftVal.compareToIgnoreCase(rightVal) <= 0;
                case ">" -> leftVal.compareToIgnoreCase(rightVal) > 0;
                case "<" -> leftVal.compareToIgnoreCase(rightVal) < 0;
                default -> false;
            };
        }
        return passed
                ? ConditionResult.ok()
                : new ConditionResult(false, rawExpression.trim(), leftVal, rightVal);
    }

    private static String resolveWithRareCandyPlaceholders(UUID playerUuid, String input) {
        if (input == null || input.isBlank()) {
            return "";
        }
        if (!input.contains("%")) {
            return input;
        }
        try {
            String parsed = RareCandyPlaceholders.parse(playerUuid, input);
            return parsed != null ? parsed : input;
        } catch (Throwable t) {
            return input;
        }
    }

    private static Double parseNumber(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String cleaned = raw.trim().replace(",", "").replace("%", "").toLowerCase(Locale.ROOT);
        try {
            double val = Double.parseDouble(cleaned);
            return Double.isFinite(val) ? val : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String unquote(String value) {
        if (value == null || value.length() < 2) {
            return value == null ? "" : value;
        }
        if ((value.startsWith("\"") && value.endsWith("\""))
                || (value.startsWith("'") && value.endsWith("'"))) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }
}
