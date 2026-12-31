package com.rarecandy.essentials;

import com.rarecandy.essentials.config.ModerationConfig;
import com.rarecandy.essentials.moderation.IpMatcher;
import com.rarecandy.essentials.moderation.ModerationPolicyEngine;
import com.rarecandy.essentials.moderation.PunishmentDurationParser;
import com.rarecandy.essentials.moderation.PunishmentFlagParser;
import com.rarecandy.essentials.moderation.PunishmentType;
import com.rarecandy.essentials.service.PunishmentService;
import com.rarecandy.essentials.storage.EssentialsDatabase;
import com.rarecandy.rarecandyapi.database.DatabaseManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LiteBansModerationTest {

    @Test
    void parsesExtendedAndCompoundDurationsAndRejectsInvalidInput() {
        assertTrue(PunishmentDurationParser.parse("perm").orElseThrow().permanent());
        assertTrue(PunishmentDurationParser.parse("permanent").orElseThrow().permanent());
        assertEquals(30_000L, PunishmentDurationParser.parse("30s").orElseThrow().durationMs());
        assertEquals(900_000L, PunishmentDurationParser.parse("15m").orElseThrow().durationMs());
        assertEquals(7_200_000L, PunishmentDurationParser.parse("2h").orElseThrow().durationMs());
        assertEquals(7L * 86_400_000L, PunishmentDurationParser.parse("7d").orElseThrow().durationMs());
        assertEquals(14L * 86_400_000L, PunishmentDurationParser.parse("2w").orElseThrow().durationMs());
        assertEquals(30L * 86_400_000L, PunishmentDurationParser.parse("1mo").orElseThrow().durationMs());
        assertEquals(365L * 86_400_000L, PunishmentDurationParser.parse("1y").orElseThrow().durationMs());

        long compound = 86_400_000L + (12L * 3_600_000L) + (30L * 60_000L);
        assertEquals(compound, PunishmentDurationParser.parse("1d12h30m").orElseThrow().durationMs());
        assertEquals(60_000L, PunishmentDurationParser.parse("1min").orElseThrow().durationMs());
        assertEquals(300_000L, PunishmentDurationParser.parse("5mins").orElseThrow().durationMs());
        assertEquals(120_000L, PunishmentDurationParser.parse("2minutes").orElseThrow().durationMs());
        assertEquals(30_000L, PunishmentDurationParser.parse("30sec").orElseThrow().durationMs());
        assertEquals(5_400_000L, PunishmentDurationParser.parse("1hr30min").orElseThrow().durationMs());
        assertEquals(2L * 3_600_000L, PunishmentDurationParser.parse("2hours").orElseThrow().durationMs());
        assertEquals(3L * 86_400_000L, PunishmentDurationParser.parse("3days").orElseThrow().durationMs());
        assertEquals(7L * 86_400_000L, PunishmentDurationParser.parse("1week").orElseThrow().durationMs());
        assertEquals(30L * 86_400_000L, PunishmentDurationParser.parse("1month").orElseThrow().durationMs());
        assertEquals(365L * 86_400_000L, PunishmentDurationParser.parse("1year").orElseThrow().durationMs());

        assertTrue(PunishmentDurationParser.parse("-5d").isEmpty());
        assertTrue(PunishmentDurationParser.parse("abc").isEmpty());
        assertTrue(PunishmentDurationParser.parse("999999999999y").isEmpty());
        assertTrue(PunishmentDurationParser.parse("").isEmpty());

        List<String> blocked = ModerationConfig.ModerationSnapshot.defaults().muteBlockedCommands();
        assertTrue(ModerationPolicyEngine.isCommandBlockedWhileMuted("/msg Bob hi", blocked));
        assertTrue(ModerationPolicyEngine.isCommandBlockedWhileMuted("minecraft:tell Bob hi", blocked));
        assertTrue(ModerationPolicyEngine.isCommandBlockedWhileMuted("/r ok", blocked));
        assertTrue(ModerationPolicyEngine.isCommandBlockedWhileMuted("/emsg Bob hi", blocked));
        assertTrue(ModerationPolicyEngine.isCommandBlockedWhileMuted("/mail send Bob hi", blocked));
        assertFalse(ModerationPolicyEngine.isCommandBlockedWhileMuted("/spawn", blocked));
    }

    @Test
    void parsesFlagsAndTemplateBeforeOrAfterArguments() {
        PunishmentFlagParser.ParsedArgs before = PunishmentFlagParser.parse("-s --override @hacking Ash 7d cheating");
        assertTrue(before.silent());
        assertFalse(before.extraSilent());
        assertTrue(before.override());
        assertEquals("hacking", before.templateId());
        assertEquals(List.of("Ash", "7d", "cheating"), before.remainingTokens());
        assertEquals(PunishmentFlagParser.Visibility.SILENT, before.resolveVisibility(false));

        PunishmentFlagParser.ParsedArgs after = PunishmentFlagParser.parse("Ash griefing -S");
        assertTrue(after.extraSilent());
        assertEquals("Ash griefing", after.joinedReason());
        assertEquals(PunishmentFlagParser.Visibility.EXTRA_SILENT, after.resolveVisibility(false));

        PunishmentFlagParser.ParsedArgs forcePub = PunishmentFlagParser.parse("Ash spam -p");
        assertEquals(PunishmentFlagParser.Visibility.PUBLIC, forcePub.resolveVisibility(true));
        assertEquals(PunishmentFlagParser.Visibility.SILENT, PunishmentFlagParser.parse("Ash spam").resolveVisibility(true));
    }

    @Test
    void matchesExactAndWildcardIpv4Patterns() {
        assertTrue(IpMatcher.isValidIpOrWildcard("192.168.1.42"));
        assertTrue(IpMatcher.isValidIpOrWildcard("192.168.1.*"));
        assertTrue(IpMatcher.isValidIpOrWildcard("10.*.*.*"));
        assertTrue(IpMatcher.isValidIpOrWildcard("2001:db8::1"));
        assertFalse(IpMatcher.isValidIpOrWildcard("*.*.*.*"));
        assertFalse(IpMatcher.isValidIpOrWildcard("999.1.*.*"));
        assertFalse(IpMatcher.isValidIpOrWildcard("not-an-ip"));

        assertTrue(IpMatcher.matches("192.168.1.*", "192.168.1.55"));
        assertTrue(IpMatcher.matches("10.*.*.*", "10.9.8.7"));
        assertFalse(IpMatcher.matches("192.168.1.*", "192.168.2.55"));
        assertTrue(IpMatcher.matches("127.0.0.1", "127.0.0.1"));
        assertFalse(IpMatcher.matches("127.0.0.1", "127.0.0.2"));
    }

    @Test
    void enforcesHierarchyExemptWeightAndDurationLimits() {
        assertTrue(ModerationPolicyEngine.evaluateHierarchy(true, true, false, false, true, 0, 100, "Owner").allowed());
        assertFalse(ModerationPolicyEngine.evaluateHierarchy(false, true, false, true, true, 100, 10, "Vip").allowed());
        assertTrue(ModerationPolicyEngine.evaluateHierarchy(false, true, true, true, true, 100, 10, "Vip").allowed());
        assertFalse(ModerationPolicyEngine.evaluateHierarchy(false, false, false, false, true, 50, 50, "Peer").allowed());
        assertFalse(ModerationPolicyEngine.evaluateHierarchy(false, false, false, false, true, 50, 80, "Admin").allowed());
        assertTrue(ModerationPolicyEngine.evaluateHierarchy(false, false, false, false, true, 80, 50, "Helper").allowed());

        Map<String, String> limits = Map.of("helper", "6h", "mod", "7d", "admin", "perm");
        assertEquals(6L * 3_600_000L, ModerationPolicyEngine.resolveMaxDurationMs(limits, List.of("default", "helper"), "helper"));
        assertEquals(7L * 86_400_000L, ModerationPolicyEngine.resolveMaxDurationMs(limits, List.of("helper", "mod"), "mod"));
        assertEquals(-1L, ModerationPolicyEngine.resolveMaxDurationMs(limits, List.of("admin"), "admin"));

        assertFalse(ModerationPolicyEngine.evaluateDurationLimit(false, false, false, 86_400_000L, 6L * 3_600_000L, "mute").allowed());
        assertFalse(ModerationPolicyEngine.evaluateDurationLimit(false, false, true, 0L, 7L * 86_400_000L, "ban").allowed());
        assertTrue(ModerationPolicyEngine.evaluateDurationLimit(false, true, true, 0L, 7L * 86_400_000L, "ban").allowed());
        assertTrue(ModerationPolicyEngine.evaluateDurationLimit(false, false, false, 3_600_000L, 6L * 3_600_000L, "mute").allowed());
    }

    @Test
    void escalatesTemplateLaddersAndMatchesWarningThresholds() {
        ModerationPolicyEngine.TemplateLadder hacking = new ModerationPolicyEngine.TemplateLadder(
                "hacking",
                "Cheating",
                List.of(
                        new ModerationPolicyEngine.TemplateStep(PunishmentType.TEMPBAN, 7L * 86_400_000L),
                        new ModerationPolicyEngine.TemplateStep(PunishmentType.TEMPBAN, 30L * 86_400_000L),
                        new ModerationPolicyEngine.TemplateStep(PunishmentType.BAN, 0L)
                )
        );
        assertEquals(PunishmentType.TEMPBAN, hacking.resolveStep(0).type());
        assertEquals(7L * 86_400_000L, hacking.resolveStep(0).durationMs());
        assertEquals(30L * 86_400_000L, hacking.resolveStep(1).durationMs());
        assertEquals(PunishmentType.BAN, hacking.resolveStep(2).type());
        assertEquals(PunishmentType.BAN, hacking.resolveStep(10).type());

        List<ModerationPolicyEngine.WarningActionRule> rules = List.of(
                new ModerationPolicyEngine.WarningActionRule(3, PunishmentType.TEMPMUTE, 3_600_000L, "3 warns"),
                new ModerationPolicyEngine.WarningActionRule(5, PunishmentType.TEMPBAN, 86_400_000L, "5 warns")
        );
        assertTrue(ModerationPolicyEngine.matchWarningAction(rules, 2).isEmpty());
        assertEquals(PunishmentType.TEMPMUTE, ModerationPolicyEngine.matchWarningAction(rules, 3).orElseThrow().type());
        assertEquals(PunishmentType.TEMPBAN, ModerationPolicyEngine.matchWarningAction(rules, 5).orElseThrow().type());
    }

    @Test
    void moderationLegacyTomlMigratesToJsonAndPreservesCustomizations(@TempDir Path tempDir) throws Exception {
        Path modJson = ModerationConfig.resolveFile(tempDir);
        Path modToml = modJson.resolveSibling("moderation.toml");
        Files.createDirectories(modToml.getParent());
        Files.writeString(modToml, "[general]\nserver_name = \"My Custom Pixelmon\"\nsilent_by_default = true\n",
                StandardCharsets.UTF_8);

        ModerationConfig.ModerationSnapshot snap = ModerationConfig.load(tempDir);
        assertEquals("My Custom Pixelmon", snap.serverName());
        assertTrue(snap.silentByDefault());
        assertTrue(snap.templatesEnabled());
        assertTrue(snap.templates().containsKey("hacking"));
        assertTrue(snap.muteBlockedCommands().contains("msg"));
        assertFalse(snap.warningActions().isEmpty());

        assertTrue(Files.isRegularFile(modJson));
        String raw = Files.readString(modJson, StandardCharsets.UTF_8);
        assertTrue(raw.trim().startsWith("{"));
        for (int i = 0; i < raw.length(); i++) {
            assertTrue(raw.charAt(i) <= 127, "Non-ASCII char in moderation.json at " + i);
        }
    }

    @Test
    void sqliteLiteBansLifecycleIpHistoryWarningsRollbackAndLegacyMigration(@TempDir Path tempDir) throws Exception {
        try {
            DatabaseManager.initStandalone(tempDir);
            try (Connection conn = DatabaseManager.getConnection();
                 Statement st = conn.createStatement()) {
                st.execute("CREATE TABLE rce_bans (id INTEGER PRIMARY KEY AUTOINCREMENT, uuid VARCHAR(36), username VARCHAR(32), reason TEXT, banned_by VARCHAR(64), created_at BIGINT, expires_at BIGINT, active INT)");
                st.execute("INSERT INTO rce_bans (uuid, username, reason, banned_by, created_at, expires_at, active) VALUES ('"
                        + UUID.randomUUID() + "', 'LegacyGriefer', 'Old grief', 'Console', 1000, 0, 1)");
            }
            assertTrue(EssentialsDatabase.init());

            List<EssentialsDatabase.PunishmentRecord> legacyHist = EssentialsDatabase.loadPunishmentHistorySync(null, "LegacyGriefer");
            assertEquals(1, legacyHist.size());
            assertEquals("BAN", legacyHist.get(0).punishmentType());
            assertEquals("Old grief", legacyHist.get(0).reason());

            UUID userA = UUID.randomUUID();
            UUID userB = UUID.randomUUID();
            UUID staff = UUID.randomUUID();
            long now = System.currentTimeMillis();

            assertTrue(EssentialsDatabase.recordIpHistorySync(userA, "Alpha", "192.168.1.10", now));
            assertTrue(EssentialsDatabase.recordIpHistorySync(userB, "Beta", "192.168.1.10", now));
            assertEquals(2, EssentialsDatabase.findAccountsByIpSync("192.168.1.*").size());
            assertEquals("192.168.1.10", EssentialsDatabase.findLastKnownIpSync(userA).orElseThrow());

            EssentialsDatabase.insertPunishmentSync("TEMPBAN", userA, "Alpha", "192.168.1.10", staff, "ModOne",
                    "Hacking", now, now + 86_400_000L, true, null, "hacking", true, false);
            assertEquals(1, EssentialsDatabase.countOffensesByTemplateSync(userA, "192.168.1.10", "hacking"));

            long w1 = EssentialsDatabase.insertPunishmentSync("TEMPWARN", userB, "Beta", null, staff, "ModOne",
                    "Spam 1", now, now + 86_400_000L, true, null, "spam", false, false);
            EssentialsDatabase.insertPunishmentSync("TEMPWARN", userB, "Beta", null, staff, "ModOne",
                    "Spam 2", now, now + 86_400_000L, true, null, "spam", false, false);
            assertEquals(2, EssentialsDatabase.loadActiveWarningsSync(userB, now).size());
            assertEquals(1, EssentialsDatabase.revokeWarningByIdSync(w1, userB, "Admin", "Mistake", now));
            assertEquals(1, EssentialsDatabase.loadActiveWarningsSync(userB, now).size());
            assertEquals(1, EssentialsDatabase.loadAllActiveWarningsSync(now).size());

            EssentialsDatabase.insertPunishmentSync("TEMPMUTE", userA, "Alpha", "192.168.1.10", staff, "ModOne",
                    "Spam", now, now + 86_400_000L, true, null, null, false, false);
            assertEquals(1, EssentialsDatabase.loadActiveMutesSync(now).size());
            assertEquals(1, EssentialsDatabase.loadActiveMutesForTargetSync(userA, now).size());
            assertTrue(com.rarecandy.essentials.command.PunishmentCommands.canUnmuteMute(
                    false, false, true, staff, "ModOne", staff, "ModOne"));
            assertFalse(com.rarecandy.essentials.command.PunishmentCommands.canUnmuteMute(
                    false, false, true, userB, "OtherMod", staff, "ModOne"));
            assertTrue(com.rarecandy.essentials.command.PunishmentCommands.canUnmuteMute(
                    false, true, false, userB, "Admin", staff, "ModOne"));
            assertTrue(com.rarecandy.essentials.command.PunishmentCommands.canUnmuteMute(
                    true, false, false, null, "Console", staff, "ModOne"));

            assertEquals(3, EssentialsDatabase.loadStaffHistorySync(staff, "ModOne").size() - 1);
            List<EssentialsDatabase.PunishmentRecord> rolled = EssentialsDatabase.staffRollbackSync(staff, "ModOne", now - 1000L, now + 50L);
            assertEquals(3, rolled.size());
            assertTrue(EssentialsDatabase.loadActiveWarningsSync(userB, now).isEmpty());
            assertTrue(EssentialsDatabase.loadAllActiveWarningsSync(now).isEmpty());
            assertTrue(EssentialsDatabase.loadActiveMutesSync(now).isEmpty());

            PunishmentService.warmCachesFromDatabase(now);
            assertTrue(PunishmentService.getActiveBanCached(userA, now).isEmpty());

            assertEquals(2, EssentialsDatabase.pruneHistorySync(userB, "Beta", 0L));
            assertTrue(EssentialsDatabase.loadPunishmentHistorySync(userB, "Beta").isEmpty());
        } finally {
            PunishmentService.clearAll();
            EssentialsDatabase.resetState();
            DatabaseManager.close();
        }
    }
}
