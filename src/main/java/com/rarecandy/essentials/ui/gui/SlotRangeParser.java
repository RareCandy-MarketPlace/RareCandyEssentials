package com.rarecandy.essentials.ui.gui;

import com.mojang.logging.LogUtils;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class SlotRangeParser {

    public static final int MIN_ROWS = 1;
    public static final int MAX_ROWS = 6;
    private static final Logger LOGGER = LogUtils.getLogger();

    private SlotRangeParser() {
    }

    public static int clampRows(int rows) {
        return Math.max(MIN_ROWS, Math.min(MAX_ROWS, rows));
    }

    public static int totalSlots(int rows) {
        return clampRows(rows) * 9;
    }

    public static MenuType<ChestMenu> menuTypeForRows(int rows) {
        return switch (clampRows(rows)) {
            case 1 -> MenuType.GENERIC_9x1;
            case 2 -> MenuType.GENERIC_9x2;
            case 3 -> MenuType.GENERIC_9x3;
            case 4 -> MenuType.GENERIC_9x4;
            case 5 -> MenuType.GENERIC_9x5;
            default -> MenuType.GENERIC_9x6;
        };
    }

    public static List<Integer> parseSlots(Object rawValue, int rows, String contextLabel) {
        if (rawValue == null) {
            return List.of();
        }
        int safeRows = clampRows(rows);
        int maxSlotExclusive = safeRows * 9;
        Set<Integer> result = new LinkedHashSet<>();

        if (rawValue instanceof Number n) {
            addSlotIfValid(n.intValue(), maxSlotExclusive, contextLabel, result);
        } else if (rawValue instanceof String s) {
            parseTokenString(s, maxSlotExclusive, contextLabel, result);
        } else if (rawValue instanceof List<?> list) {
            for (Object entry : list) {
                if (entry instanceof Number n) {
                    addSlotIfValid(n.intValue(), maxSlotExclusive, contextLabel, result);
                } else if (entry != null) {
                    parseTokenString(String.valueOf(entry), maxSlotExclusive, contextLabel, result);
                }
            }
        } else {
            LOGGER.warn("[RareCandyEssentials] Unsupported slot entry '{}' in {} (expected integer, string range, or list).",
                    rawValue, contextLabel);
        }
        return Collections.unmodifiableList(new ArrayList<>(result));
    }

    public static List<Integer> parseSlotTokens(List<String> tokens, int rows, String contextLabel) {
        if (tokens == null || tokens.isEmpty()) {
            return List.of();
        }
        return parseSlots(tokens, rows, contextLabel);
    }

    public static List<String> normalizeRawTokens(Object rawValue) {
        if (rawValue == null) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        if (rawValue instanceof Number n) {
            out.add(String.valueOf(n.intValue()));
        } else if (rawValue instanceof String s) {
            String trimmed = s.trim();
            if (!trimmed.isEmpty()) {
                out.add(trimmed);
            }
        } else if (rawValue instanceof List<?> list) {
            for (Object entry : list) {
                if (entry instanceof Number n) {
                    out.add(String.valueOf(n.intValue()));
                } else if (entry != null) {
                    String trimmed = String.valueOf(entry).trim();
                    if (!trimmed.isEmpty()) {
                        out.add(trimmed);
                    }
                }
            }
        }
        return Collections.unmodifiableList(out);
    }

    public static List<Integer> defaultContentSlots(int rows) {
        int safeRows = clampRows(rows);
        List<Integer> out = new ArrayList<>();
        if (safeRows <= 2) {
            int max = safeRows == 1 ? 8 : 9;
            for (int i = 0; i < max; i++) {
                out.add(i);
            }
            return Collections.unmodifiableList(out);
        }
        for (int r = 1; r < safeRows - 1; r++) {
            for (int c = 1; c <= 7; c++) {
                out.add(r * 9 + c);
            }
        }
        return Collections.unmodifiableList(out);
    }

    public static List<Integer> defaultPreviewItemSlots(int rows) {
        int safeRows = clampRows(rows);
        List<Integer> out = new ArrayList<>();
        int endExclusive = safeRows == 1 ? 7 : (safeRows - 1) * 9;
        for (int i = 0; i < endExclusive; i++) {
            out.add(i);
        }
        return Collections.unmodifiableList(out);
    }

    private static void parseTokenString(String raw, int maxSlotExclusive, String contextLabel, Set<Integer> out) {
        if (raw == null || raw.isBlank()) {
            return;
        }
        String[] parts = raw.split(",");
        for (String part : parts) {
            String token = part.trim();
            if (token.isEmpty()) {
                continue;
            }
            int dash = token.indexOf('-');
            if (dash > 0) {
                String startRaw = token.substring(0, dash).trim();
                String endRaw = token.substring(dash + 1).trim();
                try {
                    int start = Integer.parseInt(startRaw);
                    int end = Integer.parseInt(endRaw);
                    if (end < start) {
                        LOGGER.warn("[RareCandyEssentials] Ignoring inverted slot range '{}' in {}.", token, contextLabel);
                        continue;
                    }
                    for (int slot = start; slot <= end; slot++) {
                        addSlotIfValid(slot, maxSlotExclusive, contextLabel, out);
                    }
                } catch (NumberFormatException ex) {
                    LOGGER.warn("[RareCandyEssentials] Ignoring invalid slot range '{}' in {}.", token, contextLabel);
                }
            } else {
                try {
                    addSlotIfValid(Integer.parseInt(token), maxSlotExclusive, contextLabel, out);
                } catch (NumberFormatException ex) {
                    LOGGER.warn("[RareCandyEssentials] Ignoring invalid slot token '{}' in {}.", token, contextLabel);
                }
            }
        }
    }

    private static void addSlotIfValid(int slot, int maxSlotExclusive, String contextLabel, Set<Integer> out) {
        if (slot < 0 || slot >= maxSlotExclusive) {
            LOGGER.warn("[RareCandyEssentials] Ignoring out-of-bounds slot {} in {} (valid range: 0..{}).",
                    slot, contextLabel, maxSlotExclusive - 1);
            return;
        }
        out.add(slot);
    }
}
