package com.rarecandy.essentials.crates;

import com.rarecandy.rarecandyapi.item.ItemSpec;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public record CrateReward(
        String id,
        String displayName,
        CrateRarity rarity,
        double weight,
        boolean broadcast,
        boolean giveDisplayItem,
        String icon,
        List<String> lore,
        List<String> itemsRaw,
        List<String> commands,
        int maxWinsPerPlayer,
        List<String> fallbackCommands,
        int globalMaxWins,
        int globalResetHours,
        List<String> grantKeys,
        String iconSnbt,
        String iconComponents,
        Integer iconCustomModelData,
        Boolean iconGlint,
        List<ItemSpec> itemSpecs
) {
    public CrateReward(
            String id,
            String displayName,
            CrateRarity rarity,
            double weight,
            boolean broadcast,
            boolean giveDisplayItem,
            String icon,
            List<String> lore,
            List<String> itemsRaw,
            List<String> commands,
            int maxWinsPerPlayer,
            List<String> fallbackCommands
    ) {
        this(id, displayName, rarity, weight, broadcast, giveDisplayItem, icon, lore, itemsRaw,
                commands, maxWinsPerPlayer, fallbackCommands, 0, 0, List.of(), "", "", null, null, List.of());
    }

    public CrateReward(
            String id,
            String displayName,
            CrateRarity rarity,
            double weight,
            boolean broadcast,
            boolean giveDisplayItem,
            String icon,
            List<String> lore,
            List<String> itemsRaw,
            List<String> commands,
            int maxWinsPerPlayer,
            List<String> fallbackCommands,
            int globalMaxWins,
            int globalResetHours,
            List<String> grantKeys
    ) {
        this(id, displayName, rarity, weight, broadcast, giveDisplayItem, icon, lore, itemsRaw,
                commands, maxWinsPerPlayer, fallbackCommands, globalMaxWins, globalResetHours, grantKeys,
                "", "", null, null, List.of());
    }

    public CrateReward {
        id = normalizeId(id);
        displayName = (displayName == null || displayName.isBlank()) ? "&f" + id : displayName;
        rarity = rarity != null ? rarity : CrateRarity.COMMON;
        weight = (Double.isFinite(weight) && weight > 0.0) ? weight : 1.0;
        icon = (icon == null || icon.isBlank()) ? "minecraft:chest" : icon.trim();
        lore = lore == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(lore));
        itemsRaw = itemsRaw == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(itemsRaw));
        commands = commands == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(commands));
        maxWinsPerPlayer = maxWinsPerPlayer < 0 ? -1 : maxWinsPerPlayer;
        fallbackCommands = fallbackCommands == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(fallbackCommands));
        globalMaxWins = globalMaxWins < 0 ? -1 : globalMaxWins;
        globalResetHours = globalResetHours < 0 ? -1 : globalResetHours;
        grantKeys = grantKeys == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(grantKeys));
        iconSnbt = iconSnbt == null ? "" : iconSnbt.trim();
        iconComponents = iconComponents == null ? "" : iconComponents.trim();
        itemSpecs = itemSpecs == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(itemSpecs));
    }

    public static String normalizeId(String raw) {
        if (raw == null || raw.isBlank()) {
            return "reward";
        }
        return raw.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "_");
    }

    public CrateReward withWeight(double nextWeight) {
        return new CrateReward(id, displayName, rarity, nextWeight, broadcast, giveDisplayItem,
                icon, lore, itemsRaw, commands, maxWinsPerPlayer, fallbackCommands,
                globalMaxWins, globalResetHours, grantKeys,
                iconSnbt, iconComponents, iconCustomModelData, iconGlint, itemSpecs);
    }

    public CrateReward withRarity(CrateRarity nextRarity) {
        return new CrateReward(id, displayName, nextRarity, weight, broadcast, giveDisplayItem,
                icon, lore, itemsRaw, commands, maxWinsPerPlayer, fallbackCommands,
                globalMaxWins, globalResetHours, grantKeys,
                iconSnbt, iconComponents, iconCustomModelData, iconGlint, itemSpecs);
    }

    public CrateReward withBroadcast(boolean nextBroadcast) {
        return new CrateReward(id, displayName, rarity, weight, nextBroadcast, giveDisplayItem,
                icon, lore, itemsRaw, commands, maxWinsPerPlayer, fallbackCommands,
                globalMaxWins, globalResetHours, grantKeys,
                iconSnbt, iconComponents, iconCustomModelData, iconGlint, itemSpecs);
    }

    public CrateReward withIcon(String nextIcon) {
        return new CrateReward(id, displayName, rarity, weight, broadcast, giveDisplayItem,
                nextIcon, lore, itemsRaw, commands, maxWinsPerPlayer, fallbackCommands,
                globalMaxWins, globalResetHours, grantKeys,
                "", "", null, null, itemSpecs);
    }

    public CrateReward withIconAndMeta(String nextIcon, String nextSnbt, String nextComponents, Integer nextCmd, Boolean nextGlint) {
        return new CrateReward(id, displayName, rarity, weight, broadcast, giveDisplayItem,
                nextIcon, lore, itemsRaw, commands, maxWinsPerPlayer, fallbackCommands,
                globalMaxWins, globalResetHours, grantKeys,
                nextSnbt, nextComponents, nextCmd, nextGlint, itemSpecs);
    }

    public CrateReward withItems(List<String> nextItems) {
        return new CrateReward(id, displayName, rarity, weight, broadcast, giveDisplayItem,
                icon, lore, nextItems, commands, maxWinsPerPlayer, fallbackCommands,
                globalMaxWins, globalResetHours, grantKeys,
                iconSnbt, iconComponents, iconCustomModelData, iconGlint, itemSpecs);
    }

    public CrateReward withCommands(List<String> nextCommands) {
        return new CrateReward(id, displayName, rarity, weight, broadcast, giveDisplayItem,
                icon, lore, itemsRaw, nextCommands, maxWinsPerPlayer, fallbackCommands,
                globalMaxWins, globalResetHours, grantKeys,
                iconSnbt, iconComponents, iconCustomModelData, iconGlint, itemSpecs);
    }

    public CrateReward withGlobalLimits(int maxWins, int resetHours) {
        return new CrateReward(id, displayName, rarity, weight, broadcast, giveDisplayItem,
                icon, lore, itemsRaw, commands, maxWinsPerPlayer, fallbackCommands,
                maxWins, resetHours, grantKeys,
                iconSnbt, iconComponents, iconCustomModelData, iconGlint, itemSpecs);
    }

    public CrateReward withGrantKeys(List<String> nextGrantKeys) {
        return new CrateReward(id, displayName, rarity, weight, broadcast, giveDisplayItem,
                icon, lore, itemsRaw, commands, maxWinsPerPlayer, fallbackCommands,
                globalMaxWins, globalResetHours, nextGrantKeys,
                iconSnbt, iconComponents, iconCustomModelData, iconGlint, itemSpecs);
    }
}
