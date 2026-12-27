package com.rarecandy.essentials;

import com.rarecandy.essentials.config.EssentialsConfig;
import com.rarecandy.essentials.placeholder.EssentialsPlaceholders;
import com.rarecandy.essentials.rewards.RewardConfigStore;
import com.rarecandy.essentials.rewards.RewardPolicy;
import com.rarecandy.essentials.rewards.RewardTier;
import com.rarecandy.essentials.rewards.RewardTrackType;
import com.rarecandy.essentials.service.RewardService;
import com.rarecandy.essentials.storage.EssentialsDatabase;
import com.rarecandy.rarecandyapi.database.DatabaseManager;
import com.rarecandy.rarecandyapi.placeholder.RareCandyPlaceholders;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RewardsSystemTest {

    @Test
    void computesCooldownAndCalendarResetsCorrectly() {
        long now = Instant.parse("2026-06-10T14:30:00Z").toEpochMilli();

        long dailyCd = RewardPolicy.computeNextClaimAt(RewardTrackType.DAILY, RewardPolicy.ResetMode.COOLDOWN, 86_400L, ZoneOffset.UTC, now);
        assertEquals(now + 86_400_000L, dailyCd);

        long dailyCal = RewardPolicy.computeNextClaimAt(RewardTrackType.DAILY, RewardPolicy.ResetMode.CALENDAR, 86_400L, ZoneOffset.UTC, now);
        assertEquals(Instant.parse("2026-06-11T00:00:00Z").toEpochMilli(), dailyCal);

        long weeklyCal = RewardPolicy.computeNextClaimAt(RewardTrackType.WEEKLY, RewardPolicy.ResetMode.CALENDAR, 604_800L, ZoneOffset.UTC, now);
        assertEquals(Instant.parse("2026-06-15T00:00:00Z").toEpochMilli(), weeklyCal);

        long monthlyCal = RewardPolicy.computeNextClaimAt(RewardTrackType.MONTHLY, RewardPolicy.ResetMode.CALENDAR, 2_592_000L, ZoneOffset.UTC, now);
        assertEquals(Instant.parse("2026-07-01T00:00:00Z").toEpochMilli(), monthlyCal);
    }

    @Test
    void handlesStreakIncrementResetAndResetBypassPlusPlaytimeGate() {
        long base = 1_700_000_000_000L;
        long resetMs = 48L * 3_600_000L;

        RewardPolicy.ProgressState state = new RewardPolicy.ProgressState(5, 5, 10, 5, base, base + 86_400_000L);
        RewardPolicy.ClaimPlan normalNext = RewardPolicy.planClaim(
                RewardTrackType.DAILY, state, 30, true, RewardPolicy.ResetMode.COOLDOWN,
                86_400L, resetMs, ZoneOffset.UTC, false, base + 25L * 3_600_000L
        );
        assertEquals(6, normalNext.nextDay());
        assertEquals(6, normalNext.nextStreak());
        assertEquals(10, normalNext.nextBestStreak());
        assertFalse(normalNext.streakWasReset());

        RewardPolicy.ClaimPlan expiredReset = RewardPolicy.planClaim(
                RewardTrackType.DAILY, state, 30, true, RewardPolicy.ResetMode.COOLDOWN,
                86_400L, resetMs, ZoneOffset.UTC, false, base + 72L * 3_600_000L
        );
        assertEquals(1, expiredReset.nextDay());
        assertEquals(1, expiredReset.nextStreak());
        assertTrue(expiredReset.streakWasReset());

        RewardPolicy.ClaimPlan bypassed = RewardPolicy.planClaim(
                RewardTrackType.DAILY, state, 30, true, RewardPolicy.ResetMode.COOLDOWN,
                86_400L, resetMs, ZoneOffset.UTC, true, base + 72L * 3_600_000L
        );
        assertEquals(6, bypassed.nextDay());
        assertEquals(6, bypassed.nextStreak());
        assertFalse(bypassed.streakWasReset());

        RewardPolicy.ProgressState endState = new RewardPolicy.ProgressState(30, 30, 30, 30, base, base + 86_400_000L);
        RewardPolicy.ClaimPlan looped = RewardPolicy.planClaim(
                RewardTrackType.DAILY, endState, 30, true, RewardPolicy.ResetMode.COOLDOWN,
                86_400L, resetMs, ZoneOffset.UTC, false, base + 25L * 3_600_000L
        );
        assertEquals(1, looped.nextDay());
        assertEquals(31, looped.nextStreak());
        assertEquals(31, looped.nextBestStreak());

        RewardPolicy.StatusEvaluation locked = RewardPolicy.evaluateStatus(true, RewardPolicy.ProgressState.empty(), 15L, 5L * 60_000L, false, true, base);
        assertEquals(RewardPolicy.ClaimStatus.PLAYTIME_LOCKED, locked.status());
        assertEquals(10L * 60_000L, locked.remainingPlaytimeMs());

        RewardPolicy.StatusEvaluation bypassPlay = RewardPolicy.evaluateStatus(true, RewardPolicy.ProgressState.empty(), 15L, 0L, true, true, base);
        assertEquals(RewardPolicy.ClaimStatus.READY, bypassPlay.status());
    }

    @Test
    void loadsDefaultAscensionTomlsAndRoundTripsEditorSave(@TempDir Path tempDir) throws Exception {
        RewardConfigStore.LoadedRewards loaded = RewardConfigStore.loadAll(tempDir);
        assertEquals(30, loaded.tiersByTrack().get(RewardTrackType.DAILY).size());
        assertEquals(4, loaded.tiersByTrack().get(RewardTrackType.WEEKLY).size());
        assertEquals(3, loaded.tiersByTrack().get(RewardTrackType.MONTHLY).size());

        for (String rel : List.of("config/rewards.toml", "rewards/daily.toml", "rewards/weekly.toml", "rewards/monthly.toml")) {
            Path f = EssentialsConfig.resolveModDir(tempDir).resolve(rel);
            assertTrue(Files.isRegularFile(f), "Missing generated file: " + rel);
            String text = Files.readString(f, StandardCharsets.UTF_8);
            assertTrue(text.contains("#"), "Expected ASCII '#' docs in " + rel);
            for (int i = 0; i < text.length(); i++) {
                assertTrue(text.charAt(i) <= 127, "Non-ASCII char in " + rel + " at " + i);
            }
        }

        List<RewardTier> edited = new java.util.ArrayList<>(loaded.tiersByTrack().get(RewardTrackType.WEEKLY));
        edited.set(0, edited.get(0).withEconomyAmount(new BigDecimal("9999")).withMilestone(true).withCommands(List.of("say Hi {player} {day}")));
        assertTrue(RewardConfigStore.saveTrackTiers(tempDir, RewardTrackType.WEEKLY, edited));

        RewardConfigStore.LoadedRewards reloaded = RewardConfigStore.loadAll(tempDir);
        RewardTier first = reloaded.tiersByTrack().get(RewardTrackType.WEEKLY).get(0);
        assertEquals(new BigDecimal("9999"), first.economyAmount());
        assertTrue(first.milestone());
        assertEquals(List.of("say Hi {player} {day}"), first.commands());
    }

    @Test
    void sqliteAtomicDoubleClaimGuardOfflineOpsStatsAndPlaceholders(@TempDir Path tempDir) {
        try {
            DatabaseManager.initStandalone(tempDir);
            assertTrue(EssentialsDatabase.init());
            EssentialsPlaceholders.registerRareCandyPlaceholders();
            RewardService.reload(tempDir);

            UUID p1 = UUID.randomUUID();
            long now = System.currentTimeMillis();
            long nextCd = now + 86_400_000L;

            assertTrue(EssentialsDatabase.claimRewardAtomicSync(p1, "daily", 1, 1, 1, 1, now, nextCd, "2026-12-27"));
            assertFalse(EssentialsDatabase.claimRewardAtomicSync(p1, "daily", 2, 2, 2, 2, now + 100L, nextCd + 100L, "2026-12-27"));

            assertTrue(RewardService.setDay(p1, RewardTrackType.DAILY, 7));
            assertEquals(7, RewardService.getProgressSync(p1, RewardTrackType.DAILY).currentDay());
            assertEquals("7", RareCandyPlaceholders.parse(p1, "%rc_daily_streak%"));
            assertEquals("7", RareCandyPlaceholders.parse(p1, "%rc_daily_best_streak%"));
            assertEquals("Ready", RareCandyPlaceholders.parse(p1, "%rc_daily_cooldown%"));
            assertEquals("3", RareCandyPlaceholders.parse(p1, "%rc_rewards_ready%"));

            assertTrue(RewardService.resetStreak(p1, RewardTrackType.DAILY));
            assertEquals(0, RewardService.getProgressSync(p1, RewardTrackType.DAILY).currentStreak());
            assertEquals(7, RewardService.getProgressSync(p1, RewardTrackType.DAILY).bestStreak());

            EssentialsDatabase.RewardChestRow chest = new EssentialsDatabase.RewardChestRow("minecraft:overworld", 10, 64, -5, "hub");
            assertTrue(EssentialsDatabase.saveRewardChestSync(chest));
            assertEquals(1, EssentialsDatabase.loadAllRewardChestsSync().size());
            assertTrue(EssentialsDatabase.deleteRewardChestSync("minecraft:overworld", 10, 64, -5));
            assertTrue(EssentialsDatabase.loadAllRewardChestsSync().isEmpty());

            EssentialsDatabase.RewardStatsSummary stats = EssentialsDatabase.loadRewardStatsSummarySync("2026-12-27", "2026-12-21");
            assertEquals(1L, stats.claimsToday());
            assertEquals(1L, stats.claimsAllTime());
            assertEquals("daily", stats.topTrack());

            assertEquals(1, RewardService.eraseData(p1));
            assertEquals(0, RewardService.getProgressSync(p1, RewardTrackType.DAILY).totalClaims());
        } finally {
            RewardService.clearAll();
            EssentialsDatabase.resetState();
            DatabaseManager.close();
        }
    }
}
