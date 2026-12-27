package com.rarecandy.essentials.crates;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

public final class CrateRollEngine {

    public record RollOutcome(
            CrateReward reward,
            boolean pityTriggered,
            boolean resetPity,
            boolean usedFallback
    ) {
    }

    private CrateRollEngine() {
    }

    public static Map<String, Double> computePercentages(List<CrateReward> rewards) {
        Map<String, Double> out = new LinkedHashMap<>();
        if (rewards == null || rewards.isEmpty()) {
            return out;
        }
        double totalWeight = 0.0;
        for (CrateReward r : rewards) {
            if (r != null && r.weight() > 0.0) {
                totalWeight += r.weight();
            }
        }
        if (totalWeight <= 0.0) {
            for (CrateReward r : rewards) {
                if (r != null) {
                    out.put(r.id(), 0.0);
                }
            }
            return Collections.unmodifiableMap(out);
        }
        for (CrateReward r : rewards) {
            if (r != null) {
                double pct = (r.weight() / totalWeight) * 100.0;
                out.put(r.id(), pct);
            }
        }
        return Collections.unmodifiableMap(out);
    }

    public static RollOutcome roll(
            List<CrateReward> rewards,
            int currentPityCounter,
            int pityThreshold,
            Map<String, Integer> playerWinCounts,
            Random rng
    ) {
        if (rewards == null || rewards.isEmpty()) {
            throw new IllegalArgumentException("Crate has no rewards configured.");
        }
        Random safeRng = rng != null ? rng : new Random();
        boolean pityTriggered = false;
        List<CrateReward> pool = rewards;

        if (pityThreshold > 0 && (currentPityCounter + 1) >= pityThreshold) {
            List<CrateReward> rarePool = new ArrayList<>();
            for (CrateReward r : rewards) {
                if (r != null && r.rarity().isRareOrAbove()) {
                    rarePool.add(r);
                }
            }
            if (!rarePool.isEmpty()) {
                pool = rarePool;
                pityTriggered = true;
            }
        }

        CrateReward chosen = pickWeighted(pool, safeRng);
        int previousWins = playerWinCounts != null ? playerWinCounts.getOrDefault(chosen.id(), 0) : 0;
        boolean usedFallback = chosen.maxWinsPerPlayer() > 0 && previousWins >= chosen.maxWinsPerPlayer();
        boolean resetPity = chosen.rarity().isRareOrAbove();
        return new RollOutcome(chosen, pityTriggered, resetPity, usedFallback);
    }

    public static CrateReward pickWeighted(List<CrateReward> pool, Random rng) {
        double total = 0.0;
        for (CrateReward r : pool) {
            if (r != null && r.weight() > 0.0) {
                total += r.weight();
            }
        }
        if (total <= 0.0) {
            return pool.get(0);
        }
        double target = rng.nextDouble() * total;
        double cumulative = 0.0;
        CrateReward last = pool.get(pool.size() - 1);
        for (CrateReward r : pool) {
            if (r == null || r.weight() <= 0.0) {
                continue;
            }
            cumulative += r.weight();
            last = r;
            if (target < cumulative) {
                return r;
            }
        }
        return last;
    }

    public static String formatCommand(String rawCmd, String playerName, String uuidStr, String crateId, CrateReward reward) {
        if (rawCmd == null || rawCmd.isBlank()) {
            return "";
        }
        String out = rawCmd.trim();
        if (out.startsWith("/")) {
            out = out.substring(1).trim();
        }
        return out.replace("{player}", playerName != null ? playerName : "")
                .replace("{uuid}", uuidStr != null ? uuidStr : "")
                .replace("{crate}", crateId != null ? crateId.toLowerCase(Locale.ROOT) : "")
                .replace("{reward}", reward != null ? reward.id() : "")
                .replace("{tier}", reward != null ? reward.rarity().name() : "");
    }
}
