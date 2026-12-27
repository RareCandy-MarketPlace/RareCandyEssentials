package com.rarecandy.essentials.moderation;

import java.util.Locale;

public enum PunishmentType {
    BAN("Ban", true, false, false, false, false, false),
    TEMPBAN("TempBan", true, false, false, false, false, true),
    BANIP("IPBan", true, false, false, false, true, false),
    TEMPBANIP("TempIPBan", true, false, false, false, true, true),
    MUTE("Mute", false, true, false, false, false, false),
    TEMPMUTE("TempMute", false, true, false, false, false, true),
    MUTEIP("IPMute", false, true, false, false, true, false),
    TEMPMUTEIP("TempIPMute", false, true, false, false, true, true),
    WARN("Warn", false, false, true, false, false, false),
    TEMPWARN("TempWarn", false, false, true, false, false, true),
    KICK("Kick", false, false, false, true, false, false);

    private final String displayName;
    private final boolean ban;
    private final boolean mute;
    private final boolean warn;
    private final boolean kick;
    private final boolean ipScoped;
    private final boolean temporary;

    PunishmentType(
            String displayName,
            boolean ban,
            boolean mute,
            boolean warn,
            boolean kick,
            boolean ipScoped,
            boolean temporary
    ) {
        this.displayName = displayName;
        this.ban = ban;
        this.mute = mute;
        this.warn = warn;
        this.kick = kick;
        this.ipScoped = ipScoped;
        this.temporary = temporary;
    }

    public String displayName() {
        return displayName;
    }

    public boolean isBan() {
        return ban;
    }

    public boolean isMute() {
        return mute;
    }

    public boolean isWarn() {
        return warn;
    }

    public boolean isKick() {
        return kick;
    }

    public boolean isIpScoped() {
        return ipScoped;
    }

    public boolean isTemporary() {
        return temporary;
    }

    public static PunishmentType fromDb(String raw) {
        if (raw == null || raw.isBlank()) {
            return KICK;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "BAN" -> BAN;
            case "TEMPBAN" -> TEMPBAN;
            case "BANIP", "IPBAN" -> BANIP;
            case "TEMPBANIP", "TEMPIPBAN" -> TEMPBANIP;
            case "MUTE" -> MUTE;
            case "TEMPMUTE" -> TEMPMUTE;
            case "MUTEIP", "IPMUTE" -> MUTEIP;
            case "TEMPMUTEIP", "TEMPIPMUTE" -> TEMPMUTEIP;
            case "WARN" -> WARN;
            case "TEMPWARN" -> TEMPWARN;
            case "KICK" -> KICK;
            default -> KICK;
        };
    }
}
