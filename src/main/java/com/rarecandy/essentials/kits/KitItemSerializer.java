package com.rarecandy.essentials.kits;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.mojang.logging.LogUtils;
import com.rarecandy.essentials.config.TomlConfigLoader;
import com.rarecandy.rarecandyapi.item.ItemCodecHelper;
import com.rarecandy.rarecandyapi.item.ItemSpec;
import com.rarecandy.rarecandyapi.item.ItemUtil;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomModelData;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

public final class KitItemSerializer {

    private static final Logger LOGGER = LogUtils.getLogger();
    public static final int MAX_SHORTHAND_COUNT = ItemCodecHelper.MAX_SHORTHAND_COUNT;

    public record ShorthandItem(String itemId, int count) {
    }

    public record IconCapture(String iconId, String snbt, String components, Integer customModelData, Boolean glint) {
    }

    private KitItemSerializer() {
    }

    public static boolean isSnbtEntry(String raw) {
        return ItemCodecHelper.isSnbt(raw);
    }

    public static Optional<ShorthandItem> parseShorthand(String raw) {
        if (raw == null || raw.isBlank()) {
            return Optional.empty();
        }
        String trimmed = raw.trim();
        String[] parts = trimmed.split("\\s+");
        if (parts.length == 2 && !parts[1].toLowerCase(Locale.ROOT).startsWith("x")) {
            return Optional.empty();
        }
        Optional<ItemCodecHelper.ParsedShorthand> parsed = ItemCodecHelper.parseShorthand(trimmed);
        if (parsed.isEmpty()) {
            return Optional.empty();
        }
        ItemCodecHelper.ParsedShorthand sh = parsed.get();
        String id = sh.customItemRef() ? ItemCodecHelper.CUSTOM_ITEM_PREFIX + sh.token() : sh.token();
        return Optional.of(new ShorthandItem(id, sh.count()));
    }

    public static Optional<String> serializeItemStack(ItemStack stack, HolderLookup.Provider registries) {
        return Optional.ofNullable(ItemCodecHelper.serializeToSnbt(stack, registries));
    }

    public static boolean shouldSkipForCapture(boolean locked) {
        return locked;
    }

    public static List<String> serializeInventory(ServerPlayer player) {
        List<String> entries = new ArrayList<>();
        if (player == null) {
            return entries;
        }
        int size = player.getInventory().getContainerSize();
        for (int i = 0; i < size; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (!stack.isEmpty() && !shouldSkipForCapture(com.rarecandy.essentials.ui.gui.GuiSecurityUtil.isLocked(stack))) {
                serializeItemStack(stack, player.registryAccess()).ifPresent(entries::add);
            }
        }
        return entries;
    }

    public static List<String> serializeSlotList(List<ItemStack> stacks, HolderLookup.Provider registries) {
        List<String> entries = new ArrayList<>();
        if (stacks == null || registries == null) {
            return entries;
        }
        for (ItemStack stack : stacks) {
            if (stack != null && !stack.isEmpty()
                    && !shouldSkipForCapture(com.rarecandy.essentials.ui.gui.GuiSecurityUtil.isLocked(stack))) {
                serializeItemStack(stack, registries).ifPresent(entries::add);
            }
        }
        return entries;
    }

    public static Optional<ItemStack> deserializeItemEntry(String raw, HolderLookup.Provider registries) {
        return ItemCodecHelper.parseString(raw, registries);
    }

    public static List<ItemStack> deserializeItems(List<String> rawEntries, HolderLookup.Provider registries) {
        return ItemCodecHelper.parseStringListSplitStacks(rawEntries, registries);
    }

    public static List<ItemStack> resolveAllItems(
            List<String> rawEntries,
            List<ItemSpec> itemSpecs,
            HolderLookup.Provider registries
    ) {
        List<ItemStack> out = new ArrayList<>();
        if (registries == null) {
            return out;
        }
        if (rawEntries != null && !rawEntries.isEmpty()) {
            out.addAll(ItemCodecHelper.parseStringListSplitStacks(rawEntries, registries));
        }
        if (itemSpecs != null && !itemSpecs.isEmpty()) {
            for (ItemSpec spec : itemSpecs) {
                ItemCodecHelper.parseSpec(spec, registries).ifPresent(stack -> {
                    if (!stack.isEmpty()) {
                        int maxStack = Math.max(1, stack.getMaxStackSize());
                        int remaining = stack.getCount();
                        while (remaining > 0) {
                            int batch = Math.min(remaining, maxStack);
                            ItemStack copy = stack.copy();
                            copy.setCount(batch);
                            out.add(copy);
                            remaining -= batch;
                        }
                    }
                });
            }
        }
        return out;
    }

    public static ItemStack resolveItemStack(String specOrIcon, HolderLookup.Provider registries, Item fallback) {
        Item safeFallback = (fallback != null && fallback != Items.AIR) ? fallback : Items.CHEST;
        if (specOrIcon == null || specOrIcon.isBlank()) {
            return new ItemStack(safeFallback);
        }
        if (registries == null) {
            return new ItemStack(resolveIcon(specOrIcon));
        }
        return ItemCodecHelper.parseString(specOrIcon, registries)
                .filter(stack -> !stack.isEmpty())
                .orElseGet(() -> new ItemStack(safeFallback));
    }

    public static ItemStack resolveIconStack(
            String icon,
            String snbt,
            String componentsSnbt,
            Integer customModelData,
            Boolean glint,
            HolderLookup.Provider registries,
            Item fallback
    ) {
        Item safeFallback = (fallback != null && fallback != Items.AIR) ? fallback : Items.CHEST;
        if (registries == null) {
            return new ItemStack(resolveIcon(icon));
        }
        boolean hasExtraMeta = (snbt != null && !snbt.isBlank())
                || (componentsSnbt != null && !componentsSnbt.isBlank() && !"{}".equals(componentsSnbt.trim()))
                || (customModelData != null && customModelData > 0)
                || glint != null;
        if (!hasExtraMeta) {
            return resolveItemStack(icon, registries, safeFallback);
        }
        ItemSpec.Builder builder = ItemSpec.builder().amount(1);
        if (snbt != null && !snbt.isBlank()) {
            builder.fullSnbt(snbt.trim());
        } else if (ItemCodecHelper.isSnbt(icon)) {
            builder.fullSnbt(icon.trim());
        } else if (ItemCodecHelper.isCustomItemRef(icon)) {
            builder.customItemRef(icon.trim());
        } else if (icon != null && !icon.isBlank()) {
            builder.material(icon.trim());
        } else {
            return new ItemStack(safeFallback);
        }
        if (componentsSnbt != null && !componentsSnbt.isBlank() && !"{}".equals(componentsSnbt.trim())) {
            builder.componentsSnbt(componentsSnbt.trim());
        }
        if (customModelData != null && customModelData > 0) {
            builder.customModelData(customModelData);
        }
        if (glint != null) {
            builder.glint(glint);
        }
        return ItemCodecHelper.parseSpec(builder.build(), registries)
                .filter(stack -> !stack.isEmpty())
                .orElseGet(() -> new ItemStack(safeFallback));
    }

    public static IconCapture captureIconMeta(ItemStack held, HolderLookup.Provider registries) {
        if (held == null || held.isEmpty()) {
            return new IconCapture("minecraft:chest", "", "", null, null);
        }
        String iconId = describeItemId(held);
        CustomModelData cmd = held.get(DataComponents.CUSTOM_MODEL_DATA);
        Integer cmdVal = (cmd != null && cmd.value() > 0) ? cmd.value() : null;
        Boolean glint = held.get(DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
        String comps = "";
        String snbt = "";
        if (registries != null && held.getComponentsPatch() != null && !held.getComponentsPatch().isEmpty()) {
            String encodedComps = ItemCodecHelper.serializeComponentsToSnbt(held, registries);
            if (encodedComps != null && !encodedComps.isBlank() && !"{}".equals(encodedComps)) {
                comps = encodedComps;
                String encodedSnbt = ItemCodecHelper.serializeToSnbt(held, registries);
                snbt = encodedSnbt != null ? encodedSnbt : "";
            }
        }
        return new IconCapture(iconId, snbt, comps, cmdVal, glint);
    }

    public static List<ItemSpec> readItemSpecs(UnmodifiableConfig parent, String key) {
        if (parent == null || key == null || key.isBlank()) {
            return List.of();
        }
        Object raw = parent.get(key);
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<ItemSpec> out = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof UnmodifiableConfig entry)) {
                continue;
            }
            parseItemSpec(entry).ifPresent(out::add);
        }
        return Collections.unmodifiableList(out);
    }

    public static Optional<ItemSpec> parseItemSpec(UnmodifiableConfig entry) {
        if (entry == null) {
            return Optional.empty();
        }
        String ref = readNullableString(entry, "item");
        if (ref == null) {
            ref = readNullableString(entry, "ref");
        }
        String material = readNullableString(entry, "material");
        if (material == null) {
            material = readNullableString(entry, "icon");
        }
        String snbt = readNullableString(entry, "snbt");
        String components = readNullableString(entry, "components");
        String displayName = readNullableString(entry, "display_name");
        if (displayName == null) {
            displayName = readNullableString(entry, "name");
        }
        int amount = 1;
        Object rawAmt = entry.get("amount");
        if (rawAmt == null) {
            rawAmt = entry.get("count");
        }
        if (rawAmt instanceof Number n) {
            amount = Math.max(1, n.intValue());
        }
        Integer cmd = null;
        Object rawCmd = entry.get("custom_model_data");
        if (rawCmd instanceof Number n && n.intValue() > 0) {
            cmd = n.intValue();
        }
        Boolean glint = entry.get("glint") instanceof Boolean b ? b : null;
        List<String> lore = readStringList(entry, "lore");

        ItemSpec.Builder builder = ItemSpec.builder()
                .amount(amount)
                .displayName(displayName)
                .lore(lore)
                .customModelData(cmd)
                .glint(glint)
                .componentsSnbt(components)
                .fullSnbt(snbt);

        if (ref != null) {
            if (ItemCodecHelper.isCustomItemRef(ref)) {
                builder.customItemRef(ref);
            } else if (ItemCodecHelper.isSnbt(ref)) {
                if (snbt == null) {
                    builder.fullSnbt(ref);
                }
            } else {
                builder.material(ref);
            }
        }
        if (material != null) {
            if (ItemCodecHelper.isCustomItemRef(material)) {
                builder.customItemRef(material);
            } else {
                builder.material(material);
            }
        }
        ItemSpec spec = builder.build();
        if (spec.customItemRef() == null && spec.fullSnbt() == null && spec.material() == null) {
            LOGGER.warn("[RareCandyEssentials] Skipping item_specs entry missing material, item, and snbt.");
            return Optional.empty();
        }
        return Optional.of(spec);
    }

    public static void writeItemSpecs(CommentedConfig root, String key, List<ItemSpec> specs) {
        if (root == null || key == null || specs == null || specs.isEmpty()) {
            return;
        }
        List<CommentedConfig> out = new ArrayList<>(specs.size());
        for (ItemSpec spec : specs) {
            CommentedConfig entry = TomlConfigLoader.newOrderedConfig();
            if (spec.customItemRef() != null) {
                entry.set("item", spec.customItemRef());
            }
            if (spec.material() != null) {
                entry.set("material", spec.material());
            }
            if (spec.amount() != 1) {
                entry.set("amount", spec.amount());
            }
            if (spec.displayName() != null) {
                entry.set("display_name", spec.displayName());
            }
            if (!spec.lore().isEmpty()) {
                entry.set("lore", new ArrayList<>(spec.lore()));
            }
            if (spec.customModelData() != null && spec.customModelData() > 0) {
                entry.set("custom_model_data", spec.customModelData());
            }
            if (spec.glint() != null) {
                entry.set("glint", spec.glint());
            }
            if (spec.componentsSnbt() != null) {
                entry.set("components", spec.componentsSnbt());
            }
            if (spec.fullSnbt() != null) {
                entry.set("snbt", spec.fullSnbt());
            }
            out.add(entry);
        }
        root.set(key, out);
    }

    public static Item resolveIcon(String iconId) {
        if (iconId == null || iconId.isBlank()) {
            return Items.CHEST;
        }
        String trimmed = iconId.trim();
        if (ItemCodecHelper.isCustomItemRef(trimmed) || ItemCodecHelper.isSnbt(trimmed)) {
            return Items.CHEST;
        }
        String normalized = trimmed.toLowerCase(Locale.ROOT);
        int bracket = normalized.indexOf('[');
        if (bracket > 0) {
            normalized = normalized.substring(0, bracket).trim();
        }
        if (!normalized.contains(":")) {
            normalized = "minecraft:" + normalized;
        }
        return ItemUtil.parseItem(normalized)
                .filter(item -> item != Items.AIR)
                .orElse(Items.CHEST);
    }

    public static String describeItemId(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return "minecraft:chest";
        }
        ResourceLocation id = ItemUtil.getItemId(stack.getItem());
        return id != null ? id.toString() : "minecraft:chest";
    }

    public static int countRequiredSlots(List<ItemStack> items) {
        if (items == null || items.isEmpty()) {
            return 0;
        }
        int slots = 0;
        for (ItemStack stack : items) {
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            int maxStack = Math.max(1, stack.getMaxStackSize());
            slots += (int) Math.ceil(stack.getCount() / (double) maxStack);
        }
        return slots;
    }

    public static boolean hasInventorySpace(ServerPlayer player, List<ItemStack> items) {
        if (player == null) {
            return false;
        }
        if (items == null || items.isEmpty()) {
            return true;
        }
        int required = countRequiredSlots(items);
        return ItemUtil.getFreeSlots(player) >= required;
    }

    public static String formatCommand(String rawCommand, String playerName, UUID uuid, String kitId) {
        if (rawCommand == null) {
            return "";
        }
        String out = rawCommand.trim();
        if (out.startsWith("/")) {
            out = out.substring(1).trim();
        }
        if (playerName != null) {
            out = out.replace("{player}", playerName);
        }
        if (uuid != null) {
            out = out.replace("{uuid}", uuid.toString());
        }
        if (kitId != null) {
            out = out.replace("{kit}", kitId);
        }
        return out;
    }

    private static String readNullableString(UnmodifiableConfig cfg, String key) {
        Object val = cfg.get(key);
        if (val == null) {
            return null;
        }
        String s = String.valueOf(val).trim();
        return s.isEmpty() ? null : s;
    }

    private static List<String> readStringList(UnmodifiableConfig cfg, String key) {
        Object val = cfg.get(key);
        if (!(val instanceof List<?> raw)) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (Object item : raw) {
            if (item != null) {
                out.add(String.valueOf(item));
            }
        }
        return out;
    }
}
