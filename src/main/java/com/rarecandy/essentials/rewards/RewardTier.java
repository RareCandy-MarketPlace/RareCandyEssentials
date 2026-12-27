package com.rarecandy.essentials.rewards;

import com.rarecandy.rarecandyapi.item.ItemSpec;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public record RewardTier(
        int day,
        String displayName,
        String icon,
        List<String> lore,
        boolean milestone,
        String permission,
        String currency,
        BigDecimal economyAmount,
        List<String> itemsRaw,
        List<String> commands,
        String sound,
        String particle,
        String title,
        String subtitle,
        boolean broadcast,
        String iconSnbt,
        String iconComponents,
        Integer iconCustomModelData,
        Boolean iconGlint,
        List<ItemSpec> itemSpecs
) {
    public RewardTier(
            int day,
            String displayName,
            String icon,
            List<String> lore,
            boolean milestone,
            String permission,
            String currency,
            BigDecimal economyAmount,
            List<String> itemsRaw,
            List<String> commands,
            String sound,
            String particle,
            String title,
            String subtitle,
            boolean broadcast
    ) {
        this(day, displayName, icon, lore, milestone, permission, currency, economyAmount,
                itemsRaw, commands, sound, particle, title, subtitle, broadcast,
                "", "", null, null, List.of());
    }

    public RewardTier {
        day = Math.max(1, day);
        displayName = (displayName == null || displayName.isBlank()) ? "&eDay " + day : displayName;
        icon = (icon == null || icon.isBlank()) ? "minecraft:emerald" : icon.trim();
        lore = lore == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(lore));
        permission = permission == null ? "" : permission.trim();
        currency = (currency == null || currency.isBlank()) ? "dollars" : currency.trim();
        economyAmount = (economyAmount == null || economyAmount.compareTo(BigDecimal.ZERO) < 0)
                ? BigDecimal.ZERO
                : economyAmount;
        itemsRaw = itemsRaw == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(itemsRaw));
        commands = commands == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(commands));
        sound = sound == null ? "" : sound.trim();
        particle = particle == null ? "" : particle.trim();
        title = title == null ? "" : title;
        subtitle = subtitle == null ? "" : subtitle;
        iconSnbt = iconSnbt == null ? "" : iconSnbt.trim();
        iconComponents = iconComponents == null ? "" : iconComponents.trim();
        itemSpecs = itemSpecs == null ? List.of() : Collections.unmodifiableList(new ArrayList<>(itemSpecs));
    }

    public RewardTier withItems(List<String> newItems) {
        return new RewardTier(
                day, displayName, icon, lore, milestone, permission, currency, economyAmount,
                newItems, commands, sound, particle, title, subtitle, broadcast,
                iconSnbt, iconComponents, iconCustomModelData, iconGlint, itemSpecs
        );
    }

    public RewardTier withIcon(String newIcon) {
        return new RewardTier(
                day, displayName, newIcon, lore, milestone, permission, currency, economyAmount,
                itemsRaw, commands, sound, particle, title, subtitle, broadcast,
                "", "", null, null, itemSpecs
        );
    }

    public RewardTier withIconAndMeta(String newIcon, String newSnbt, String newComponents, Integer newCmd, Boolean newGlint) {
        return new RewardTier(
                day, displayName, newIcon, lore, milestone, permission, currency, economyAmount,
                itemsRaw, commands, sound, particle, title, subtitle, broadcast,
                newSnbt, newComponents, newCmd, newGlint, itemSpecs
        );
    }

    public RewardTier withEconomyAmount(BigDecimal newAmount) {
        return new RewardTier(
                day, displayName, icon, lore, milestone, permission, currency, newAmount,
                itemsRaw, commands, sound, particle, title, subtitle, broadcast,
                iconSnbt, iconComponents, iconCustomModelData, iconGlint, itemSpecs
        );
    }

    public RewardTier withCommands(List<String> newCommands) {
        return new RewardTier(
                day, displayName, icon, lore, milestone, permission, currency, economyAmount,
                itemsRaw, newCommands, sound, particle, title, subtitle, broadcast,
                iconSnbt, iconComponents, iconCustomModelData, iconGlint, itemSpecs
        );
    }

    public RewardTier withMilestone(boolean newMilestone) {
        return new RewardTier(
                day, displayName, icon, lore, newMilestone, permission, currency, economyAmount,
                itemsRaw, commands, sound, particle, title, subtitle, broadcast,
                iconSnbt, iconComponents, iconCustomModelData, iconGlint, itemSpecs
        );
    }
}
