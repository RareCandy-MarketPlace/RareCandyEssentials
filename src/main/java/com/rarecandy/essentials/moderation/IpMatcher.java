package com.rarecandy.essentials.moderation;

import java.util.Locale;

public final class IpMatcher {

    private IpMatcher() {
    }

    public static String normalize(String input) {
        if (input == null) {
            return "";
        }
        return input.trim().toLowerCase(Locale.ROOT);
    }

    public static boolean isWildcard(String input) {
        return input != null && input.indexOf('*') >= 0;
    }

    public static boolean isValidExactIp(String input) {
        if (input == null || input.isBlank()) {
            return false;
        }
        String trimmed = input.trim();
        String[] ipv4 = trimmed.split("\\.", -1);
        if (ipv4.length == 4) {
            for (String octet : ipv4) {
                if (!isValidIpv4Octet(octet)) {
                    return false;
                }
            }
            return true;
        }
        return trimmed.contains(":") && trimmed.matches("^[0-9a-fA-F:]{2,39}$");
    }

    public static boolean isValidIpOrWildcard(String input) {
        if (input == null || input.isBlank()) {
            return false;
        }
        String trimmed = input.trim();
        if (!isWildcard(trimmed)) {
            return isValidExactIp(trimmed);
        }
        String[] octets = trimmed.split("\\.", -1);
        if (octets.length != 4) {
            return false;
        }
        boolean hasNumeric = false;
        for (String octet : octets) {
            if ("*".equals(octet)) {
                continue;
            }
            if (!isValidIpv4Octet(octet)) {
                return false;
            }
            hasNumeric = true;
        }
        return hasNumeric;
    }

    public static boolean matches(String patternOrIp, String candidateIp) {
        String pattern = normalize(patternOrIp);
        String candidate = normalize(candidateIp);
        if (pattern.isEmpty() || candidate.isEmpty()) {
            return false;
        }
        if (pattern.equals(candidate)) {
            return true;
        }
        if (!isWildcard(pattern)) {
            return false;
        }
        String[] pOctets = pattern.split("\\.", -1);
        String[] cOctets = candidate.split("\\.", -1);
        if (pOctets.length != 4 || cOctets.length != 4) {
            return false;
        }
        for (int i = 0; i < 4; i++) {
            if (!"*".equals(pOctets[i]) && !pOctets[i].equals(cOctets[i])) {
                return false;
            }
        }
        return true;
    }

    private static boolean isValidIpv4Octet(String octet) {
        if (octet == null || octet.isEmpty() || octet.length() > 3) {
            return false;
        }
        for (int i = 0; i < octet.length(); i++) {
            if (!Character.isDigit(octet.charAt(i))) {
                return false;
            }
        }
        int value = Integer.parseInt(octet);
        return value >= 0 && value <= 255;
    }
}
