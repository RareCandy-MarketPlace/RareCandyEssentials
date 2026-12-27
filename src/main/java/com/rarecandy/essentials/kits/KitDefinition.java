package com.rarecandy.essentials.kits;

import com.rarecandy.essentials.storage.EssentialsDatabase;
import com.rarecandy.rarecandyapi.item.ItemSpec;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public record KitDefinition(
        String id,
        String displayName,
        String category,
        String icon,
        int displayOrder,
        List<String> description,
        String permission,
        long cooldownSeconds,
        boolean oneTime,
        boolean firstJoin,
        BigDecimal cost,
        String currency,
        boolean requireInventorySpace,
        boolean dropOverflowItems,
        List<String> itemsRaw,
        List<String> commands,
        List<String> commandDescriptions,
        String createdBy,
        long updatedAtMs,
        KitExtras extras
) {
    public record KitExtras(
            boolean autoArmor,
            boolean autoOffhand,
            List<String> placeholderConditions,
            boolean oneTimeRequirements,
            Map<String, String> stateIcons,
            List<String> onClaimActions,
            List<String> onErrorActions,
            boolean dropOnFullInventory,
            String iconSnbt,
            String iconComponents,
            Integer iconCustomModelData,
            Boolean iconGlint,
            List<ItemSpec> itemSpecs,
            Integer previewRows,
            List<KitMenuConfig.DecorationSpec> previewDecorations
    ) {
        public KitExtras(
                boolean autoArmor,
                boolean autoOffhand,
                List<String> placeholderConditions,
                boolean oneTimeRequirements,
                Map<String, String> stateIcons,
                List<String> onClaimActions,
                List<String> onErrorActions,
                boolean dropOnFullInventory
        ) {
            this(autoArmor, autoOffhand, placeholderConditions, oneTimeRequirements,
                    stateIcons, onClaimActions, onErrorActions, dropOnFullInventory,
                    "", "", null, null, List.of(), null, List.of());
        }

        public KitExtras(
                boolean autoArmor,
                boolean autoOffhand,
                List<String> placeholderConditions,
                boolean oneTimeRequirements,
                Map<String, String> stateIcons,
                List<String> onClaimActions,
                List<String> onErrorActions,
                boolean dropOnFullInventory,
                String iconSnbt,
                String iconComponents,
                Integer iconCustomModelData,
                Boolean iconGlint,
                List<ItemSpec> itemSpecs
        ) {
            this(autoArmor, autoOffhand, placeholderConditions, oneTimeRequirements,
                    stateIcons, onClaimActions, onErrorActions, dropOnFullInventory,
                    iconSnbt, iconComponents, iconCustomModelData, iconGlint, itemSpecs, null, List.of());
        }

        public static KitExtras defaults() {
            return new KitExtras(false, false, List.of(), false, Map.of(), List.of(), List.of(), false,
                    "", "", null, null, List.of(), null, List.of());
        }

        public KitExtras {
            placeholderConditions = placeholderConditions == null ? List.of() : List.copyOf(placeholderConditions);
            stateIcons = stateIcons == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(stateIcons));
            onClaimActions = onClaimActions == null ? List.of() : List.copyOf(onClaimActions);
            onErrorActions = onErrorActions == null ? List.of() : List.copyOf(onErrorActions);
            iconSnbt = iconSnbt == null ? "" : iconSnbt.trim();
            iconComponents = iconComponents == null ? "" : iconComponents.trim();
            itemSpecs = itemSpecs == null ? List.of() : List.copyOf(itemSpecs);
            previewDecorations = previewDecorations == null ? List.of() : List.copyOf(previewDecorations);
        }

        public KitExtras withIconMeta(String nextSnbt, String nextComponents, Integer nextCmd, Boolean nextGlint) {
            return new KitExtras(autoArmor, autoOffhand, placeholderConditions, oneTimeRequirements,
                    stateIcons, onClaimActions, onErrorActions, dropOnFullInventory,
                    nextSnbt, nextComponents, nextCmd, nextGlint, itemSpecs, previewRows, previewDecorations);
        }

        public KitExtras withPreviewRows(Integer nextRows) {
            Integer clamped = nextRows == null ? null : Math.max(1, Math.min(6, nextRows));
            return new KitExtras(autoArmor, autoOffhand, placeholderConditions, oneTimeRequirements,
                    stateIcons, onClaimActions, onErrorActions, dropOnFullInventory,
                    iconSnbt, iconComponents, iconCustomModelData, iconGlint, itemSpecs, clamped, previewDecorations);
        }

        public KitExtras withToggles(boolean nextAutoArmor, boolean nextAutoOffhand, boolean nextDropOnFull) {
            return new KitExtras(nextAutoArmor, nextAutoOffhand, placeholderConditions, oneTimeRequirements,
                    stateIcons, onClaimActions, onErrorActions, nextDropOnFull,
                    iconSnbt, iconComponents, iconCustomModelData, iconGlint, itemSpecs, previewRows, previewDecorations);
        }

        public KitExtras withStateIcon(String stateKey, String iconId) {
            LinkedHashMap<String, String> next = new LinkedHashMap<>(stateIcons);
            if (iconId == null || iconId.isBlank()) {
                next.remove(stateKey.toLowerCase(Locale.ROOT));
            } else {
                next.put(stateKey.toLowerCase(Locale.ROOT), iconId.trim());
            }
            return new KitExtras(autoArmor, autoOffhand, placeholderConditions, oneTimeRequirements,
                    next, onClaimActions, onErrorActions, dropOnFullInventory,
                    iconSnbt, iconComponents, iconCustomModelData, iconGlint, itemSpecs, previewRows, previewDecorations);
        }
    }

    public KitDefinition(
            String id,
            String displayName,
            String category,
            String icon,
            int displayOrder,
            List<String> description,
            String permission,
            long cooldownSeconds,
            boolean oneTime,
            boolean firstJoin,
            BigDecimal cost,
            String currency,
            boolean requireInventorySpace,
            boolean dropOverflowItems,
            List<String> itemsRaw,
            List<String> commands,
            List<String> commandDescriptions,
            String createdBy,
            long updatedAtMs
    ) {
        this(
                id, displayName, category, icon, displayOrder, description, permission,
                cooldownSeconds, oneTime, firstJoin, cost, currency, requireInventorySpace,
                dropOverflowItems, itemsRaw, commands, commandDescriptions, createdBy, updatedAtMs,
                KitExtras.defaults()
        );
    }

    public KitDefinition {
        id = normalizeId(id);
        displayName = (displayName == null || displayName.isBlank()) ? id : displayName;
        category = (category == null || category.isBlank()) ? "starter" : category.trim().toLowerCase(Locale.ROOT);
        icon = (icon == null || icon.isBlank()) ? "minecraft:chest" : icon.trim();
        description = description == null ? List.of() : List.copyOf(description);
        permission = (permission == null || permission.isBlank())
                ? "rarecandyessentials.kit." + id
                : permission.trim();
        cooldownSeconds = cooldownSeconds < 0L ? -1L : cooldownSeconds;
        cost = (cost == null || cost.compareTo(BigDecimal.ZERO) < 0) ? BigDecimal.ZERO : cost;
        currency = (currency == null || currency.isBlank()) ? "dollars" : currency.trim().toLowerCase(Locale.ROOT);
        itemsRaw = itemsRaw == null ? List.of() : List.copyOf(itemsRaw);
        commands = commands == null ? List.of() : List.copyOf(commands);
        commandDescriptions = commandDescriptions == null ? List.of() : List.copyOf(commandDescriptions);
        createdBy = (createdBy == null || createdBy.isBlank()) ? "Console" : createdBy.trim();
        extras = extras != null ? extras : KitExtras.defaults();
    }

    public static String normalizeId(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }

    public boolean hasCost() {
        return cost.compareTo(BigDecimal.ZERO) > 0;
    }

    public boolean autoArmor() {
        return extras.autoArmor();
    }

    public boolean autoOffhand() {
        return extras.autoOffhand();
    }

    public boolean dropOnFullInventory() {
        return extras.dropOnFullInventory();
    }

    public List<String> placeholderConditions() {
        return extras.placeholderConditions();
    }

    public boolean oneTimeRequirements() {
        return extras.oneTimeRequirements();
    }

    public Map<String, String> stateIcons() {
        return extras.stateIcons();
    }

    public List<String> onClaimActions() {
        return extras.onClaimActions();
    }

    public List<String> onErrorActions() {
        return extras.onErrorActions();
    }

    public String resolveIconForState(String stateKey) {
        if (stateKey != null) {
            String mapped = extras.stateIcons().get(stateKey.toLowerCase(Locale.ROOT));
            if (mapped != null && !mapped.isBlank()) {
                return mapped;
            }
        }
        return icon;
    }

    public EssentialsDatabase.KitRow toLegacyRow() {
        return new EssentialsDatabase.KitRow(
                id,
                cooldownSeconds,
                oneTime,
                firstJoin,
                "",
                createdBy,
                updatedAtMs
        );
    }

    public KitDefinition withExtras(KitExtras newExtras) {
        return new KitDefinition(
                id, displayName, category, icon, displayOrder, description, permission,
                cooldownSeconds, oneTime, firstJoin, cost, currency, requireInventorySpace,
                dropOverflowItems, itemsRaw, commands, commandDescriptions, createdBy,
                System.currentTimeMillis(), newExtras
        );
    }

    public KitDefinition withCategory(String newCategory) {
        return new KitDefinition(
                id, displayName, newCategory, icon, displayOrder, description, permission,
                cooldownSeconds, oneTime, firstJoin, cost, currency, requireInventorySpace,
                dropOverflowItems, itemsRaw, commands, commandDescriptions, createdBy,
                System.currentTimeMillis(), extras
        );
    }

    public KitDefinition withCooldownSeconds(long newCooldownSeconds) {
        return new KitDefinition(
                id, displayName, category, icon, displayOrder, description, permission,
                newCooldownSeconds < 0L ? -1L : newCooldownSeconds, oneTime, firstJoin, cost, currency, requireInventorySpace,
                dropOverflowItems, itemsRaw, commands, commandDescriptions, createdBy,
                System.currentTimeMillis(), extras
        );
    }

    public KitDefinition withCost(BigDecimal newCost, String newCurrency) {
        return new KitDefinition(
                id, displayName, category, icon, displayOrder, description, permission,
                cooldownSeconds, oneTime, firstJoin, newCost,
                (newCurrency == null || newCurrency.isBlank()) ? currency : newCurrency,
                requireInventorySpace, dropOverflowItems, itemsRaw, commands, commandDescriptions,
                createdBy, System.currentTimeMillis(), extras
        );
    }

    public KitDefinition withOneTime(boolean newOneTime) {
        return new KitDefinition(
                id, displayName, category, icon, displayOrder, description, permission,
                cooldownSeconds, newOneTime, firstJoin, cost, currency, requireInventorySpace,
                dropOverflowItems, itemsRaw, commands, commandDescriptions, createdBy,
                System.currentTimeMillis(), extras
        );
    }

    public KitDefinition withFirstJoin(boolean newFirstJoin) {
        return new KitDefinition(
                id, displayName, category, icon, displayOrder, description, permission,
                cooldownSeconds, oneTime, newFirstJoin, cost, currency, requireInventorySpace,
                dropOverflowItems, itemsRaw, commands, commandDescriptions, createdBy,
                System.currentTimeMillis(), extras
        );
    }

    public String iconSnbt() {
        return extras.iconSnbt();
    }

    public String iconComponents() {
        return extras.iconComponents();
    }

    public Integer iconCustomModelData() {
        return extras.iconCustomModelData();
    }

    public Boolean iconGlint() {
        return extras.iconGlint();
    }

    public List<ItemSpec> itemSpecs() {
        return extras.itemSpecs();
    }

    public Integer previewRows() {
        return extras.previewRows();
    }

    public List<KitMenuConfig.DecorationSpec> previewDecorations() {
        return extras.previewDecorations();
    }

    public KitDefinition withPreviewRows(Integer nextRows) {
        return withExtras(extras.withPreviewRows(nextRows));
    }

    public KitDefinition withAutoArmor(boolean nextAutoArmor) {
        return withExtras(extras.withToggles(nextAutoArmor, extras.autoOffhand(), extras.dropOnFullInventory()));
    }

    public KitDefinition withAutoOffhand(boolean nextAutoOffhand) {
        return withExtras(extras.withToggles(extras.autoArmor(), nextAutoOffhand, extras.dropOnFullInventory()));
    }

    public KitDefinition withDropOnFullInventory(boolean nextDropOnFull) {
        return withExtras(extras.withToggles(extras.autoArmor(), extras.autoOffhand(), nextDropOnFull));
    }

    public KitDefinition withStateIcon(String stateKey, String iconId) {
        return withExtras(extras.withStateIcon(stateKey, iconId));
    }

    public KitDefinition withIcon(String newIcon) {
        return new KitDefinition(
                id, displayName, category, newIcon, displayOrder, description, permission,
                cooldownSeconds, oneTime, firstJoin, cost, currency, requireInventorySpace,
                dropOverflowItems, itemsRaw, commands, commandDescriptions, createdBy,
                System.currentTimeMillis(), extras.withIconMeta("", "", null, null)
        );
    }

    public KitDefinition withIconAndMeta(String newIcon, String snbt, String components, Integer cmd, Boolean glint) {
        return new KitDefinition(
                id, displayName, category, newIcon, displayOrder, description, permission,
                cooldownSeconds, oneTime, firstJoin, cost, currency, requireInventorySpace,
                dropOverflowItems, itemsRaw, commands, commandDescriptions, createdBy,
                System.currentTimeMillis(), extras.withIconMeta(snbt, components, cmd, glint)
        );
    }

    public KitDefinition withItems(List<String> newItems) {
        return new KitDefinition(
                id, displayName, category, icon, displayOrder, description, permission,
                cooldownSeconds, oneTime, firstJoin, cost, currency, requireInventorySpace,
                dropOverflowItems, newItems, commands, commandDescriptions, createdBy,
                System.currentTimeMillis(), extras
        );
    }

    public KitDefinition withCommands(List<String> newCommands, List<String> newDescriptions) {
        return new KitDefinition(
                id, displayName, category, icon, displayOrder, description, permission,
                cooldownSeconds, oneTime, firstJoin, cost, currency, requireInventorySpace,
                dropOverflowItems, itemsRaw, newCommands, newDescriptions, createdBy,
                System.currentTimeMillis(), extras
        );
    }
}
