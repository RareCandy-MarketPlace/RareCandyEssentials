package com.rarecandy.essentials.crates;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public record CrateDefinition(
        String id,
        String displayName,
        boolean enabled,
        String permission,
        CrateAnimationType animationType,
        CrateKeyMode keyMode,
        String keyMaterial,
        int keyCustomModelData,
        String keyDisplayName,
        List<String> keyLore,
        boolean keyGlint,
        boolean hologramEnabled,
        List<String> hologramLines,
        String spinSound,
        String winSound,
        String particleType,
        boolean fireworkOnRareWin,
        int pityThreshold,
        int cooldownSeconds,
        String costCurrency,
        BigDecimal costAmount,
        int previewRows,
        List<CrateReward> rewards,
        boolean serialKeys,
        boolean portableItemEnabled,
        List<CrateMilestone> milestones,
        String keySnbt,
        String keyComponents
) {
    public CrateDefinition(
            String id,
            String displayName,
            boolean enabled,
            String permission,
            CrateAnimationType animationType,
            CrateKeyMode keyMode,
            String keyMaterial,
            int keyCustomModelData,
            String keyDisplayName,
            List<String> keyLore,
            boolean keyGlint,
            boolean hologramEnabled,
            List<String> hologramLines,
            String spinSound,
            String winSound,
            String particleType,
            boolean fireworkOnRareWin,
            int pityThreshold,
            int cooldownSeconds,
            String costCurrency,
            BigDecimal costAmount,
            int previewRows,
            List<CrateReward> rewards
    ) {
        this(id, displayName, enabled, permission, animationType, keyMode, keyMaterial,
                keyCustomModelData, keyDisplayName, keyLore, keyGlint, hologramEnabled, hologramLines,
                spinSound, winSound, particleType, fireworkOnRareWin, pityThreshold, cooldownSeconds,
                costCurrency, costAmount, previewRows, rewards, false, false, List.of(), "", "");
    }

    public CrateDefinition(
            String id,
            String displayName,
            boolean enabled,
            String permission,
            CrateAnimationType animationType,
            CrateKeyMode keyMode,
            String keyMaterial,
            int keyCustomModelData,
            String keyDisplayName,
            List<String> keyLore,
            boolean keyGlint,
            boolean hologramEnabled,
            List<String> hologramLines,
            String spinSound,
            String winSound,
            String particleType,
            boolean fireworkOnRareWin,
            int pityThreshold,
            int cooldownSeconds,
            String costCurrency,
            BigDecimal costAmount,
            int previewRows,
            List<CrateReward> rewards,
            boolean serialKeys,
            boolean portableItemEnabled,
            List<CrateMilestone> milestones
    ) {
        this(id, displayName, enabled, permission, animationType, keyMode, keyMaterial,
                keyCustomModelData, keyDisplayName, keyLore, keyGlint, hologramEnabled, hologramLines,
                spinSound, winSound, particleType, fireworkOnRareWin, pityThreshold, cooldownSeconds,
                costCurrency, costAmount, previewRows, rewards, serialKeys, portableItemEnabled, milestones, "", "");
    }

    public CrateDefinition {
        id = normalizeId(id);
        displayName = (displayName == null || displayName.isBlank()) ? "&e" + id : displayName;
        permission = permission == null ? "" : permission.trim();
        animationType = animationType != null ? animationType : CrateAnimationType.CSGO;
        keyMode = keyMode != null ? keyMode : CrateKeyMode.BOTH;
        keyMaterial = (keyMaterial == null || keyMaterial.isBlank()) ? "minecraft:tripwire_hook" : keyMaterial.trim();
        keyDisplayName = (keyDisplayName == null || keyDisplayName.isBlank()) ? "&e" + id + " Key" : keyDisplayName;
        keyLore = keyLore == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(keyLore));
        hologramLines = hologramLines == null ? List.of("{crate_name}", "&7Keys: &e{keys_owned}") : Collections.unmodifiableList(new ArrayList<>(hologramLines));
        spinSound = spinSound == null ? "minecraft:block.note_block.hat" : spinSound.trim();
        winSound = winSound == null ? "minecraft:entity.player.levelup" : winSound.trim();
        particleType = particleType == null ? "minecraft:happy_villager" : particleType.trim();
        pityThreshold = pityThreshold < 0 ? -1 : pityThreshold;
        cooldownSeconds = cooldownSeconds < 0 ? -1 : cooldownSeconds;
        costCurrency = (costCurrency == null || costCurrency.isBlank()) ? "dollars" : costCurrency.trim();
        costAmount = (costAmount == null || costAmount.compareTo(BigDecimal.ZERO) < 0) ? BigDecimal.ZERO : costAmount;
        previewRows = Math.max(3, Math.min(6, previewRows));
        rewards = rewards == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(rewards));
        milestones = milestones == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(milestones));
        keySnbt = keySnbt == null ? "" : keySnbt.trim();
        keyComponents = keyComponents == null ? "" : keyComponents.trim();
    }

    public static String normalizeId(String raw) {
        if (raw == null || raw.isBlank()) {
            return "crate";
        }
        return raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "_");
    }

    public CrateDefinition withEnabled(boolean next) {
        return new CrateDefinition(id, displayName, next, permission, animationType, keyMode, keyMaterial,
                keyCustomModelData, keyDisplayName, keyLore, keyGlint, hologramEnabled, hologramLines,
                spinSound, winSound, particleType, fireworkOnRareWin, pityThreshold, cooldownSeconds,
                costCurrency, costAmount, previewRows, rewards, serialKeys, portableItemEnabled, milestones, keySnbt, keyComponents);
    }

    public CrateDefinition withAnimation(CrateAnimationType next) {
        return new CrateDefinition(id, displayName, enabled, permission, next, keyMode, keyMaterial,
                keyCustomModelData, keyDisplayName, keyLore, keyGlint, hologramEnabled, hologramLines,
                spinSound, winSound, particleType, fireworkOnRareWin, pityThreshold, cooldownSeconds,
                costCurrency, costAmount, previewRows, rewards, serialKeys, portableItemEnabled, milestones, keySnbt, keyComponents);
    }

    public CrateDefinition withKeyMode(CrateKeyMode next) {
        return new CrateDefinition(id, displayName, enabled, permission, animationType, next, keyMaterial,
                keyCustomModelData, keyDisplayName, keyLore, keyGlint, hologramEnabled, hologramLines,
                spinSound, winSound, particleType, fireworkOnRareWin, pityThreshold, cooldownSeconds,
                costCurrency, costAmount, previewRows, rewards, serialKeys, portableItemEnabled, milestones, keySnbt, keyComponents);
    }

    public CrateDefinition withKeyMaterial(String nextMat, int nextCmd) {
        return new CrateDefinition(id, displayName, enabled, permission, animationType, keyMode, nextMat,
                nextCmd, keyDisplayName, keyLore, keyGlint, hologramEnabled, hologramLines,
                spinSound, winSound, particleType, fireworkOnRareWin, pityThreshold, cooldownSeconds,
                costCurrency, costAmount, previewRows, rewards, serialKeys, portableItemEnabled, milestones, "", "");
    }

    public CrateDefinition withKeyMaterialAndMeta(String nextMat, int nextCmd, String nextSnbt, String nextComponents) {
        return new CrateDefinition(id, displayName, enabled, permission, animationType, keyMode, nextMat,
                nextCmd, keyDisplayName, keyLore, keyGlint, hologramEnabled, hologramLines,
                spinSound, winSound, particleType, fireworkOnRareWin, pityThreshold, cooldownSeconds,
                costCurrency, costAmount, previewRows, rewards, serialKeys, portableItemEnabled, milestones, nextSnbt, nextComponents);
    }

    public CrateDefinition withPityThreshold(int nextPity) {
        return new CrateDefinition(id, displayName, enabled, permission, animationType, keyMode, keyMaterial,
                keyCustomModelData, keyDisplayName, keyLore, keyGlint, hologramEnabled, hologramLines,
                spinSound, winSound, particleType, fireworkOnRareWin, nextPity, cooldownSeconds,
                costCurrency, costAmount, previewRows, rewards, serialKeys, portableItemEnabled, milestones, keySnbt, keyComponents);
    }

    public CrateDefinition withCooldownSeconds(int nextCd) {
        return new CrateDefinition(id, displayName, enabled, permission, animationType, keyMode, keyMaterial,
                keyCustomModelData, keyDisplayName, keyLore, keyGlint, hologramEnabled, hologramLines,
                spinSound, winSound, particleType, fireworkOnRareWin, pityThreshold, nextCd,
                costCurrency, costAmount, previewRows, rewards, serialKeys, portableItemEnabled, milestones, keySnbt, keyComponents);
    }

    public CrateDefinition withHologramEnabled(boolean nextHolo) {
        return new CrateDefinition(id, displayName, enabled, permission, animationType, keyMode, keyMaterial,
                keyCustomModelData, keyDisplayName, keyLore, keyGlint, nextHolo, hologramLines,
                spinSound, winSound, particleType, fireworkOnRareWin, pityThreshold, cooldownSeconds,
                costCurrency, costAmount, previewRows, rewards, serialKeys, portableItemEnabled, milestones, keySnbt, keyComponents);
    }

    public CrateDefinition withRewards(List<CrateReward> nextRewards) {
        return new CrateDefinition(id, displayName, enabled, permission, animationType, keyMode, keyMaterial,
                keyCustomModelData, keyDisplayName, keyLore, keyGlint, hologramEnabled, hologramLines,
                spinSound, winSound, particleType, fireworkOnRareWin, pityThreshold, cooldownSeconds,
                costCurrency, costAmount, previewRows, nextRewards, serialKeys, portableItemEnabled, milestones, keySnbt, keyComponents);
    }

    public CrateDefinition withSecurityAndMilestones(boolean nextSerialKeys, boolean nextPortable, List<CrateMilestone> nextMilestones) {
        return new CrateDefinition(id, displayName, enabled, permission, animationType, keyMode, keyMaterial,
                keyCustomModelData, keyDisplayName, keyLore, keyGlint, hologramEnabled, hologramLines,
                spinSound, winSound, particleType, fireworkOnRareWin, pityThreshold, cooldownSeconds,
                costCurrency, costAmount, previewRows, rewards, nextSerialKeys, nextPortable, nextMilestones, keySnbt, keyComponents);
    }

    public CrateReward findReward(String rewardId) {
        if (rewardId == null) {
            return null;
        }
        String norm = CrateReward.normalizeId(rewardId);
        for (CrateReward reward : rewards) {
            if (reward.id().equals(norm)) {
                return reward;
            }
        }
        return null;
    }
}
