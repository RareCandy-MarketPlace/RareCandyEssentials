package com.rarecandy.essentials;

import com.rarecandy.essentials.config.DiscordConfig;
import com.rarecandy.essentials.config.EssentialsConfig;
import com.rarecandy.essentials.config.ModerationConfig;
import com.rarecandy.essentials.crates.CrateAnimationType;
import com.rarecandy.essentials.crates.CrateMilestone;
import com.rarecandy.essentials.kits.KitEquipmentHelper;
import com.rarecandy.essentials.kits.KitRequirementsEvaluator;
import com.rarecandy.essentials.moderation.PunishmentType;
import com.rarecandy.essentials.rewards.RewardTrackType;
import com.rarecandy.essentials.service.CrateService;
import com.rarecandy.essentials.service.KitService;
import com.rarecandy.essentials.service.PunishmentService;
import com.rarecandy.essentials.service.RewardService;
import com.rarecandy.essentials.storage.EssentialsDatabase;
import com.rarecandy.rarecandyapi.database.DatabaseManager;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HardeningGapPatchTest {

    @Test
    void enforcesSqliteWalPragmasAndPoolSizeOne(@TempDir Path tempDir) {
        try {
            DatabaseManager.initStandalone(tempDir);
            assertTrue(EssentialsDatabase.init());
            EssentialsDatabase.SqlitePragmaSnapshot snap = EssentialsDatabase.getSqlitePragmaSnapshot();
            assertEquals("wal", snap.journalMode().toLowerCase());
            assertEquals(1, snap.synchronous());
            assertEquals(5000, snap.busyTimeoutMs());
            assertEquals(1, snap.maxPoolSize());
        } finally {
            EssentialsDatabase.resetState();
            DatabaseManager.close();
        }
    }

    @Test
    void moderationAllowUnlinkCaseInsensitiveBanAndLoopbackGuard(@TempDir Path tempDir) {
        try {
            DatabaseManager.initStandalone(tempDir);
            assertTrue(EssentialsDatabase.init());
            PunishmentService.clearTestState();
            ModerationConfig.setAllowLoopbackIpBanForTest(false);

            assertTrue(PunishmentService.isLoopbackIp("127.0.0.1"));
            assertTrue(PunishmentService.isLoopbackIp("::1"));
            assertTrue(PunishmentService.isLoopbackIp("0:0:0:0:0:0:0:1"));
            PunishmentService.PunishmentResult rejected = PunishmentService.executeIpBan(
                    null, "127.0.0.1", null, "local", null, "Console", "test", 0L, null,
                    com.rarecandy.essentials.moderation.PunishmentFlagParser.Visibility.PUBLIC, true
            );
            assertFalse(rejected.ok());

            UUID bannedUuid = UUID.randomUUID();
            PunishmentService.putActiveBanForTest(new PunishmentService.CachedPunishment(
                    1L, PunishmentType.BAN, bannedUuid, "Dhanraj123", null, "Console", "grief",
                    1000L, 0L, null
            ));
            UUID shiftedUuid = UUID.randomUUID();
            Optional<String> offlineBypass = PunishmentService.checkLoginBanByIdentity(
                    shiftedUuid, "dhanraj123", "10.0.0.5", 2000L);
            assertTrue(offlineBypass.isPresent());

            PunishmentService.putActiveIpBanForTest(new PunishmentService.CachedPunishment(
                    2L, PunishmentType.BANIP, null, "bad", "203.0.113.10", "Console", "alt",
                    1000L, 0L, null
            ));
            UUID siblingUuid = UUID.randomUUID();
            assertTrue(PunishmentService.checkLoginBanByIdentity(siblingUuid, "Innocent", "203.0.113.10", 2000L).isPresent());
            assertTrue(PunishmentService.allowPlayer(siblingUuid, "Innocent", "Console"));
            assertTrue(PunishmentService.checkLoginBanByIdentity(siblingUuid, "Innocent", "203.0.113.10", 2000L).isEmpty());
            assertTrue(PunishmentService.removeAllowedPlayer(siblingUuid, "Innocent"));
            assertTrue(PunishmentService.checkLoginBanByIdentity(siblingUuid, "Innocent", "203.0.113.10", 2000L).isPresent());

            UUID altUuid = UUID.randomUUID();
            assertTrue(EssentialsDatabase.recordIpHistorySync(altUuid, "AltOne", "198.51.100.7", 5000L));
            assertEquals(1, EssentialsDatabase.loadIpHistorySync(altUuid, null).size());
            assertEquals(1, PunishmentService.unlinkPlayerIps(altUuid));
            assertTrue(EssentialsDatabase.loadIpHistorySync(altUuid, null).isEmpty());
        } finally {
            PunishmentService.clearTestState();
            ModerationConfig.setAllowLoopbackIpBanForTest(false);
            EssentialsDatabase.resetState();
            DatabaseManager.close();
        }
    }

    @Test
    void kitPreClaimLockAutoArmorPriorityAndPlaceholderRequirements() {
        UUID u = UUID.randomUUID();
        assertTrue(KitService.tryAcquireClaimLock(u));
        assertFalse(KitService.tryAcquireClaimLock(u));
        KitService.releaseClaimLock(u);
        assertTrue(KitService.tryAcquireClaimLock(u));
        KitService.releaseClaimLock(u);

        List<String> kitItems = List.of(
                "minecraft:elytra",
                "minecraft:diamond_chestplate",
                "minecraft:diamond_helmet",
                "minecraft:shield"
        );
        KitEquipmentHelper.EquipmentPlan<String> plan = KitEquipmentHelper.planEquipment(
                kitItems, s -> s, true, true, true, true, true, true, true
        );
        assertEquals("minecraft:diamond_chestplate", plan.equipped().get(KitEquipmentHelper.SlotTarget.CHEST));
        assertEquals("minecraft:diamond_helmet", plan.equipped().get(KitEquipmentHelper.SlotTarget.HEAD));
        assertEquals("minecraft:shield", plan.equipped().get(KitEquipmentHelper.SlotTarget.OFFHAND));
        assertTrue(plan.inventory().contains("minecraft:elytra"));

        KitRequirementsEvaluator.ConditionResult pass = KitRequirementsEvaluator.evaluateAll(
                List.of("%rc_dex_percent_raw% >= 10"),
                key -> "%rc_dex_percent_raw%".equals(key) ? "12.5" : key
        );
        assertTrue(pass.passed());

        KitRequirementsEvaluator.ConditionResult fail = KitRequirementsEvaluator.evaluateAll(
                List.of("%rc_dex_percent_raw% >= 10"),
                key -> "%rc_dex_percent_raw%".equals(key) ? "4" : key
        );
        assertFalse(fail.passed());

        KitRequirementsEvaluator.ConditionResult eq = KitRequirementsEvaluator.evaluateAll(
                List.of("%rc_rank% == vip"),
                key -> "%rc_rank%".equals(key) ? "VIP" : key
        );
        assertTrue(eq.passed());
    }

    @Test
    void rewardsIpCapAndCrateSerialsMilestonesGlobalLimitsAndCaps(@TempDir Path tempDir) {
        try {
            DatabaseManager.initStandalone(tempDir);
            assertTrue(EssentialsDatabase.init());

            UUID p1 = UUID.randomUUID();
            UUID p2 = UUID.randomUUID();
            UUID p3 = UUID.randomUUID();
            assertTrue(EssentialsDatabase.recordRewardIpClaimSync("198.51.100.20", "daily", p1, "2026-12-27", 1000L));
            assertTrue(EssentialsDatabase.recordRewardIpClaimSync("198.51.100.20", "daily", p2, "2026-12-27", 1001L));
            assertFalse(RewardService.isIpClaimAllowed("198.51.100.20", RewardTrackType.DAILY, p3, "2026-12-27", 2));
            assertTrue(RewardService.isIpClaimAllowed("198.51.100.20", RewardTrackType.DAILY, p1, "2026-12-27", 2));

            assertTrue(EssentialsDatabase.trySpendKeySerialSync("serial-abc", "rare", p1, "Ash", 1000L));
            assertFalse(EssentialsDatabase.trySpendKeySerialSync("serial-abc", "rare", p2, "Misty", 2000L));

            CrateMilestone m10 = new CrateMilestone(10, false, "10 Opens", List.of("say 10"));
            CrateMilestone mRep = new CrateMilestone(25, true, "Every 25", List.of("say 25"));
            assertTrue(m10.matchesOpenCount(10));
            assertFalse(m10.matchesOpenCount(20));
            assertTrue(mRep.matchesOpenCount(25));
            assertTrue(mRep.matchesOpenCount(50));
            assertTrue(EssentialsDatabase.tryClaimCrateMilestoneSync(p1, "vote", 10, 1000L));
            assertFalse(EssentialsDatabase.tryClaimCrateMilestoneSync(p1, "vote", 10, 2000L));

            assertTrue(EssentialsDatabase.tryConsumeCrateGlobalLimitSync("legendary", "mythic", 2, 24, 1000L));
            assertTrue(EssentialsDatabase.tryConsumeCrateGlobalLimitSync("legendary", "mythic", 2, 24, 2000L));
            assertFalse(EssentialsDatabase.tryConsumeCrateGlobalLimitSync("legendary", "mythic", 2, 24, 3000L));
            assertTrue(EssentialsDatabase.tryConsumeCrateGlobalLimitSync("legendary", "mythic", 2, 24, 1000L + (25L * 3_600_000L)));

            assertTrue(CrateService.isWithinEffectRadius(10, 64, 0, 0, 64, 0, 24));
            assertFalse(CrateService.isWithinEffectRadius(25, 64, 0, 0, 64, 0, 24));
            assertEquals(CrateAnimationType.QUICK, CrateService.resolveEffectiveAnimation(CrateAnimationType.QUICK, 2, 3));
            assertEquals(CrateAnimationType.CSGO, CrateService.resolveEffectiveAnimation(CrateAnimationType.QUICK, 3, 3));

            DiscordConfig.setDebugCategoriesForTest(Set.of("RATE_LIMITS", "BAN_SYNC"));
            assertTrue(DiscordConfig.isDebugCategoryEnabled("rate_limits"));
            assertFalse(DiscordConfig.isDebugCategoryEnabled("GROUP_SYNC"));
            assertEquals(true, EssentialsConfig.masterModules().crates());
        } finally {
            DiscordConfig.setDebugCategoriesForTest(Set.of());
            EssentialsDatabase.resetState();
            DatabaseManager.close();
        }
    }
}
