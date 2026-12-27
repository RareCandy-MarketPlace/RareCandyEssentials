package com.rarecandy.essentials;

import com.rarecandy.essentials.config.EssentialsConfig;
import com.rarecandy.essentials.crates.CrateAnimationState;
import com.rarecandy.essentials.crates.CrateAnimationType;
import com.rarecandy.essentials.crates.CrateConfigStore;
import com.rarecandy.essentials.crates.CrateDefinition;
import com.rarecandy.essentials.crates.CrateKeyMode;
import com.rarecandy.essentials.crates.CrateRarity;
import com.rarecandy.essentials.crates.CrateReward;
import com.rarecandy.essentials.crates.CrateRollEngine;
import com.rarecandy.essentials.placeholder.EssentialsPlaceholders;
import com.rarecandy.essentials.service.CrateService;
import com.rarecandy.essentials.storage.EssentialsDatabase;
import com.rarecandy.rarecandyapi.database.DatabaseManager;
import com.rarecandy.rarecandyapi.placeholder.RareCandyPlaceholders;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CratesSystemTest {

    private static List<CrateReward> sampleRewards() {
        return List.of(
                new CrateReward("common_em", "&aEmeralds", CrateRarity.COMMON, 50.0, false, false,
                        "minecraft:emerald", List.of(), List.of("minecraft:emerald x4"), List.of(), 0, List.of()),
                new CrateReward("uncommon_gap", "&aGapples", CrateRarity.UNCOMMON, 30.0, false, false,
                        "minecraft:golden_apple", List.of(), List.of("minecraft:golden_apple x2"), List.of(), 0, List.of()),
                new CrateReward("rare_dia", "&bDiamonds", CrateRarity.RARE, 15.0, false, false,
                        "minecraft:diamond", List.of(), List.of("minecraft:diamond x4"), List.of(), 1, List.of("say fallback {player}")),
                new CrateReward("leg_star", "&6Star", CrateRarity.LEGENDARY, 5.0, true, false,
                        "minecraft:nether_star", List.of(), List.of("minecraft:nether_star x1"), List.of("say {player} won {reward}"), 0, List.of())
        );
    }

    @Test
    void computesExactPercentagesPityAndMaxWinsFallback() {
        List<CrateReward> rewards = sampleRewards();
        Map<String, Double> pcts = CrateRollEngine.computePercentages(rewards);
        double sum = 0.0;
        for (double v : pcts.values()) {
            sum += v;
        }
        assertEquals(100.0, sum, 0.0001);
        assertEquals(50.0, pcts.get("common_em"), 0.0001);
        assertEquals(5.0, pcts.get("leg_star"), 0.0001);

        Random rng = new Random(42L);
        for (int i = 0; i < 40; i++) {
            CrateRollEngine.RollOutcome pityOutcome = CrateRollEngine.roll(rewards, 9, 10, Map.of(), rng);
            assertTrue(pityOutcome.pityTriggered());
            assertTrue(pityOutcome.resetPity());
            assertTrue(pityOutcome.reward().rarity().isRareOrAbove());
        }

        boolean sawFallback = false;
        for (int i = 0; i < 100; i++) {
            CrateRollEngine.RollOutcome out = CrateRollEngine.roll(rewards, 9, 10, Map.of("rare_dia", 1), new Random(i));
            if (out.reward().id().equals("rare_dia")) {
                assertTrue(out.usedFallback());
                sawFallback = true;
                break;
            }
        }
        assertTrue(sawFallback);

        String formatted = CrateRollEngine.formatCommand("/eco give {player} 100 {uuid} {crate} {reward} {tier}",
                "Ash", "u-1", "Vote", rewards.get(3));
        assertEquals("eco give Ash 100 u-1 vote leg_star LEGENDARY", formatted);
    }

    @Test
    void advancesAllSevenAnimationStateMachinesDeterministically() {
        List<CrateReward> rewards = sampleRewards();
        CrateReward winner = rewards.get(3);

        for (CrateAnimationType type : CrateAnimationType.values()) {
            CrateAnimationState state = new CrateAnimationState(type, winner, rewards, new Random(123L));
            int guard = 0;
            while (!state.isFinished() && guard < 1000) {
                state.advanceTick();
                guard++;
            }
            assertTrue(state.isFinished(), "Animation did not finish: " + type);
            if (type == CrateAnimationType.CSGO) {
                assertEquals(winner.id(), state.getCsgoItemAtDisplayIndex(4).id());
            } else if (type == CrateAnimationType.WONDER) {
                assertEquals(4, state.wonderLockedColumns());
            } else if (type == CrateAnimationType.QUICK) {
                assertEquals(CrateAnimationState.QUICK_TOTAL_TICKS, state.tick());
                assertEquals(2.30, state.quickRiseOffset(), 0.01);
            } else if (type == CrateAnimationType.WHEEL) {
                assertTrue(state.currentWheelSlot() >= 0 && state.currentWheelSlot() < 54);
            } else if (type == CrateAnimationType.INSTANT) {
                assertEquals(0, guard);
            }
        }

        CrateAnimationState cosmic = new CrateAnimationState(CrateAnimationType.COSMIC, winner, rewards, new Random(7L));
        assertEquals(CrateAnimationState.CosmicPhase.PICK_FOUR, cosmic.cosmicPhase());
        assertTrue(cosmic.selectCosmicSlot(10));
        assertTrue(cosmic.selectCosmicSlot(12));
        assertTrue(cosmic.selectCosmicSlot(14));
        assertTrue(cosmic.selectCosmicSlot(16));
        assertEquals(CrateAnimationState.CosmicPhase.REVEAL_OTHERS, cosmic.cosmicPhase());
        for (int i = 0; i < 35; i++) {
            cosmic.advanceTick();
        }
        assertEquals(CrateAnimationState.CosmicPhase.PICK_FINAL, cosmic.cosmicPhase());
        assertTrue(cosmic.selectCosmicSlot(12));
        assertTrue(cosmic.isFinished());
    }

    @Test
    void loadsDefaultAscensionTomlsVanillaIdsAndRoundTripsEditorSave(@TempDir Path tempDir) throws Exception {
        CrateConfigStore.LoadedCrates loaded = CrateConfigStore.loadAll(tempDir);
        assertTrue(loaded.crates().containsKey("vote"));
        assertTrue(loaded.crates().containsKey("rare"));
        assertTrue(loaded.crates().containsKey("legendary"));

        for (String rel : List.of("config/crates.toml", "crates/vote.toml", "crates/rare.toml", "crates/legendary.toml")) {
            Path f = EssentialsConfig.resolveModDir(tempDir).resolve(rel);
            assertTrue(Files.isRegularFile(f), "Missing generated crate file: " + rel);
            String text = Files.readString(f, StandardCharsets.UTF_8);
            assertTrue(text.contains("#"), "Expected ASCII '#' docs in " + rel);
            for (int i = 0; i < text.length(); i++) {
                assertTrue(text.charAt(i) <= 127, "Non-ASCII char in " + rel + " at " + i);
            }
            if (rel.startsWith("crates/")) {
                assertFalse(text.contains("pixelmon:"), "Default template must use vanilla IDs only: " + rel);
            }
        }

        CrateDefinition vote = loaded.crates().get("vote");
        List<CrateReward> editedRewards = new ArrayList<>(vote.rewards());
        editedRewards.set(0, editedRewards.get(0).withWeight(77.5).withRarity(CrateRarity.EPIC).withBroadcast(true));
        CrateDefinition edited = vote
                .withAnimation(CrateAnimationType.WHEEL)
                .withKeyMode(CrateKeyMode.VIRTUAL)
                .withPityThreshold(12)
                .withCooldownSeconds(30)
                .withHologramEnabled(false)
                .withRewards(editedRewards);
        assertTrue(CrateConfigStore.saveCrate(tempDir, edited));

        CrateConfigStore.LoadedCrates reloaded = CrateConfigStore.loadAll(tempDir);
        CrateDefinition voteReloaded = reloaded.crates().get("vote");
        assertEquals(CrateAnimationType.WHEEL, voteReloaded.animationType());
        assertEquals(CrateKeyMode.VIRTUAL, voteReloaded.keyMode());
        assertEquals(12, voteReloaded.pityThreshold());
        assertEquals(30, voteReloaded.cooldownSeconds());
        assertFalse(voteReloaded.hologramEnabled());
        assertEquals(77.5, voteReloaded.rewards().get(0).weight(), 0.0001);
        assertEquals(CrateRarity.EPIC, voteReloaded.rewards().get(0).rarity());
        assertTrue(voteReloaded.rewards().get(0).broadcast());
    }

    @Test
    void sqliteAtomicKeyDeductionPendingClaimsLocationsHistoryAndPlaceholders(@TempDir Path tempDir) {
        try {
            DatabaseManager.initStandalone(tempDir);
            assertTrue(EssentialsDatabase.init());
            EssentialsPlaceholders.registerRareCandyPlaceholders();
            CrateService.reload(tempDir);

            UUID p1 = UUID.randomUUID();
            assertTrue(EssentialsDatabase.modifyVirtualKeysSync(p1, "vote", 2, false));
            assertEquals(2, EssentialsDatabase.loadCrateKeysForUuidSync(p1).get("vote").amount());

            assertTrue(EssentialsDatabase.consumeVirtualKeyAtomicSync(p1, "vote", 2));
            assertFalse(EssentialsDatabase.consumeVirtualKeyAtomicSync(p1, "vote", 1));
            assertEquals(0, EssentialsDatabase.loadCrateKeysForUuidSync(p1).get("vote").amount());

            assertTrue(EssentialsDatabase.modifyVirtualKeysSync(p1, "vote", 5, true));
            assertEquals(5, EssentialsDatabase.loadCrateKeysForUuidSync(p1).get("vote").amount());
            assertTrue(EssentialsDatabase.modifyVirtualKeysSync(p1, "vote", -99, false));
            assertEquals(0, EssentialsDatabase.loadCrateKeysForUuidSync(p1).get("vote").amount());

            assertTrue(EssentialsDatabase.recordCrateOpenStatsSync(p1, "vote", false, 1));
            assertTrue(EssentialsDatabase.recordCrateOpenStatsSync(p1, "vote", false, 1));
            assertEquals(2, EssentialsDatabase.loadCrateKeysForUuidSync(p1).get("vote").totalOpened());
            assertEquals(2, EssentialsDatabase.loadCrateKeysForUuidSync(p1).get("vote").pityCounter());
            assertTrue(EssentialsDatabase.recordCrateOpenStatsSync(p1, "vote", true, 1));
            assertEquals(3, EssentialsDatabase.loadCrateKeysForUuidSync(p1).get("vote").totalOpened());
            assertEquals(0, EssentialsDatabase.loadCrateKeysForUuidSync(p1).get("vote").pityCounter());

            long pendId = EssentialsDatabase.insertCratePendingClaimSync(p1, "vote", "diamonds", false, 1_700_000_000_000L);
            assertTrue(pendId > 0L);
            List<EssentialsDatabase.CratePendingRow> popped = EssentialsDatabase.popAllCratePendingClaimsSync(p1);
            assertEquals(1, popped.size());
            assertEquals("diamonds", popped.get(0).rewardId());
            assertTrue(EssentialsDatabase.popAllCratePendingClaimsSync(p1).isEmpty());

            EssentialsDatabase.incrementCrateWinCountSync(p1, "vote", "diamonds");
            EssentialsDatabase.incrementCrateWinCountSync(p1, "vote", "diamonds");
            assertEquals(2, EssentialsDatabase.loadCrateWinCountsSync(p1, "vote").get("diamonds"));

            EssentialsDatabase.CrateLocationRow loc = new EssentialsDatabase.CrateLocationRow("minecraft:overworld", 12, 65, -8, "vote");
            assertTrue(EssentialsDatabase.saveCrateLocationSync(loc));
            assertEquals(1, EssentialsDatabase.loadAllCrateLocationsSync().size());
            assertTrue(EssentialsDatabase.deleteCrateLocationSync("minecraft:overworld", 12, 65, -8));
            assertTrue(EssentialsDatabase.loadAllCrateLocationsSync().isEmpty());

            EssentialsDatabase.insertCrateHistorySync(p1, "Ash", "vote", "diamonds", "RARE", 1_700_000_000_000L);
            List<EssentialsDatabase.CrateHistoryRow> hist = EssentialsDatabase.loadCrateHistorySync(p1, 10);
            assertEquals(1, hist.size());
            assertEquals("Ash", hist.get(0).playerName());

            CrateService.modifyVirtualKeys(p1, "vote", 4, true);
            assertEquals("4", RareCandyPlaceholders.parse(p1, "%rc_crate_keys_total%"));
            assertEquals("0", RareCandyPlaceholders.parse(p1, "%rc_crate_opens_total%"));
        } finally {
            CrateService.clearAll();
            EssentialsDatabase.resetState();
            DatabaseManager.close();
        }
    }
}
