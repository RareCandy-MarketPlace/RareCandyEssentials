package com.rarecandy.essentials.kits;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.rarecandy.essentials.ui.gui.GuiSecurityUtil;
import com.rarecandy.essentials.ui.gui.SlotRangeParser;
import com.rarecandy.rarecandyapi.item.ItemBuilder;
import com.rarecandy.rarecandyapi.item.ItemCodecHelper;
import com.rarecandy.rarecandyapi.item.ItemSpec;
import com.rarecandy.rarecandyapi.util.ColorUtils;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Unit;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class KitMenuConfig {

    public static final String DEFAULT_BACK_MATERIAL = "minecraft:oak_door";
    public static final String DEFAULT_PREV_MATERIAL = "minecraft:arrow";
    public static final String DEFAULT_NEXT_MATERIAL = "minecraft:arrow";
    public static final String DEFAULT_CLOSE_MATERIAL = "minecraft:barrier";
    public static final String DEFAULT_CLAIM_MATERIAL = "minecraft:lime_wool";
    public static final String DEFAULT_PAGE_INFO_MATERIAL = "minecraft:book";
    public static final String DEFAULT_COMMAND_INFO_MATERIAL = "minecraft:paper";
    public static final String DEFAULT_FILLER_MATERIAL = "minecraft:black_stained_glass_pane";
    public static final String DEFAULT_FRAME_MATERIAL = "minecraft:tinted_glass";

    public record DecorationSpec(
            List<String> slotTokens,
            String material,
            String displayName,
            List<String> lore,
            Integer customModelData,
            Boolean glint,
            boolean hideTooltip,
            String snbt,
            String components
    ) {
        public DecorationSpec {
            slotTokens = slotTokens == null ? List.of() : List.copyOf(slotTokens);
            material = (material == null || material.isBlank()) ? DEFAULT_FILLER_MATERIAL : material.trim();
            displayName = displayName == null ? " " : displayName;
            lore = lore == null ? List.of() : List.copyOf(lore);
            snbt = snbt == null ? "" : snbt.trim();
            components = components == null ? "" : components.trim();
        }
    }

    public record MenuLayout(
            String title,
            int rows,
            boolean fillEmpty,
            String fillerMaterial,
            String fillerName,
            boolean fillerHideTooltip,
            int backButtonSlot,
            int prevPageSlot,
            int nextPageSlot,
            int pageInfoSlot,
            int claimButtonSlot,
            int commandInfoSlot,
            int closeButtonSlot,
            List<String> contentSlotTokens,
            List<DecorationSpec> decorations,
            String backButtonMaterial,
            String prevPageMaterial,
            String nextPageMaterial,
            String closeButtonMaterial,
            String claimButtonMaterial,
            String pageInfoMaterial,
            String commandInfoMaterial
    ) {
        public MenuLayout(
                String title,
                int rows,
                boolean fillEmpty,
                String fillerMaterial,
                String fillerName,
                boolean fillerHideTooltip,
                int backButtonSlot,
                int prevPageSlot,
                int nextPageSlot,
                int pageInfoSlot,
                int claimButtonSlot,
                int commandInfoSlot,
                int closeButtonSlot,
                List<String> contentSlotTokens,
                List<DecorationSpec> decorations
        ) {
            this(
                    title, rows, fillEmpty, fillerMaterial, fillerName, fillerHideTooltip,
                    backButtonSlot, prevPageSlot, nextPageSlot, pageInfoSlot,
                    claimButtonSlot, commandInfoSlot, closeButtonSlot,
                    contentSlotTokens, decorations,
                    DEFAULT_BACK_MATERIAL, DEFAULT_PREV_MATERIAL, DEFAULT_NEXT_MATERIAL,
                    DEFAULT_CLOSE_MATERIAL, DEFAULT_CLAIM_MATERIAL,
                    DEFAULT_PAGE_INFO_MATERIAL, DEFAULT_COMMAND_INFO_MATERIAL
            );
        }

        public MenuLayout {
            rows = SlotRangeParser.clampRows(rows);
            title = title == null ? "" : title;
            fillerMaterial = nonBlank(fillerMaterial, DEFAULT_FILLER_MATERIAL);
            fillerName = fillerName == null ? " " : fillerName;
            contentSlotTokens = contentSlotTokens == null ? List.of() : List.copyOf(contentSlotTokens);
            decorations = decorations == null ? List.of() : List.copyOf(decorations);
            backButtonMaterial = nonBlank(backButtonMaterial, DEFAULT_BACK_MATERIAL);
            prevPageMaterial = nonBlank(prevPageMaterial, DEFAULT_PREV_MATERIAL);
            nextPageMaterial = nonBlank(nextPageMaterial, DEFAULT_NEXT_MATERIAL);
            closeButtonMaterial = nonBlank(closeButtonMaterial, DEFAULT_CLOSE_MATERIAL);
            claimButtonMaterial = nonBlank(claimButtonMaterial, DEFAULT_CLAIM_MATERIAL);
            pageInfoMaterial = nonBlank(pageInfoMaterial, DEFAULT_PAGE_INFO_MATERIAL);
            commandInfoMaterial = nonBlank(commandInfoMaterial, DEFAULT_COMMAND_INFO_MATERIAL);
        }

        public List<Integer> resolveContentSlots(String label) {
            if (contentSlotTokens.isEmpty()) {
                return SlotRangeParser.defaultContentSlots(rows);
            }
            List<Integer> parsed = SlotRangeParser.parseSlotTokens(contentSlotTokens, rows, label);
            return parsed.isEmpty() ? SlotRangeParser.defaultContentSlots(rows) : parsed;
        }

        public List<Integer> resolvePreviewItemSlots(String label) {
            if (contentSlotTokens.isEmpty()) {
                return SlotRangeParser.defaultPreviewItemSlots(rows);
            }
            List<Integer> parsed = SlotRangeParser.parseSlotTokens(contentSlotTokens, rows, label);
            return parsed.isEmpty() ? SlotRangeParser.defaultPreviewItemSlots(rows) : parsed;
        }
    }

    public record GuiLayouts(
            MenuLayout hub,
            MenuLayout categoryDefault,
            Map<String, MenuLayout> categoryOverrides,
            MenuLayout preview
    ) {
        public static GuiLayouts defaults() {
            DecorationSpec hubBorder = new DecorationSpec(
                    List.of("0-8", "9", "17", "18", "26", "27", "35", "36", "44", "45-48", "50-53"),
                    DEFAULT_FRAME_MATERIAL,
                    " ",
                    List.of(),
                    null,
                    null,
                    true,
                    "",
                    ""
            );
            MenuLayout hub = new MenuLayout(
                    "<#33CCFF>Kit Categories",
                    6,
                    true,
                    DEFAULT_FILLER_MATERIAL,
                    " ",
                    true,
                    -1,
                    -1,
                    -1,
                    -1,
                    -1,
                    -1,
                    49,
                    List.of("19", "21", "23", "25", "37", "39", "41", "43"),
                    List.of(hubBorder)
            );
            DecorationSpec catBorder = new DecorationSpec(
                    List.of("0-8", "9", "17", "18", "26", "27", "35", "36", "44", "46", "47", "50", "51", "52"),
                    DEFAULT_FRAME_MATERIAL,
                    " ",
                    List.of(),
                    null,
                    null,
                    true,
                    "",
                    ""
            );
            MenuLayout categoryDefault = new MenuLayout(
                    "{category_name} &7({page}/{pages})",
                    6,
                    true,
                    DEFAULT_FILLER_MATERIAL,
                    " ",
                    true,
                    48,
                    45,
                    53,
                    49,
                    -1,
                    -1,
                    -1,
                    List.of("10", "12", "14", "16", "28", "30", "32", "34"),
                    List.of(catBorder)
            );
            DecorationSpec previewBorder = new DecorationSpec(
                    List.of("0-8", "9", "17", "18", "26", "27", "35", "36", "44", "46-48", "50-52"),
                    DEFAULT_FRAME_MATERIAL,
                    " ",
                    List.of(),
                    null,
                    null,
                    true,
                    "",
                    ""
            );
            MenuLayout preview = new MenuLayout(
                    "<#33CCFF>Preview: &f{kit_name}",
                    6,
                    true,
                    DEFAULT_FILLER_MATERIAL,
                    " ",
                    true,
                    45,
                    -1,
                    -1,
                    -1,
                    53,
                    49,
                    -1,
                    List.of("10-16", "19-25", "28-34", "37-43"),
                    List.of(previewBorder)
            );
            return new GuiLayouts(hub, categoryDefault, Map.of(), preview);
        }

        public MenuLayout resolveCategoryLayout(String categoryId) {
            if (categoryId == null || categoryOverrides == null || categoryOverrides.isEmpty()) {
                return categoryDefault;
            }
            return categoryOverrides.getOrDefault(KitCategory.normalizeId(categoryId), categoryDefault);
        }
    }

    private KitMenuConfig() {
    }

    public static GuiLayouts readGuiLayouts(CommentedConfig cfg) {
        GuiLayouts defaults = GuiLayouts.defaults();
        if (cfg == null) {
            return defaults;
        }
        MenuLayout hub = readLayout(cfg.get(List.of("gui", "hub")), defaults.hub());
        MenuLayout catDefault = readLayout(cfg.get(List.of("gui", "category_default")), defaults.categoryDefault());
        MenuLayout preview = readLayout(cfg.get(List.of("gui", "preview")), defaults.preview());

        Map<String, MenuLayout> overrides = new LinkedHashMap<>();
        Object ovObj = cfg.get(List.of("gui", "categories"));
        if (ovObj instanceof UnmodifiableConfig ovCfg) {
            for (UnmodifiableConfig.Entry entry : ovCfg.entrySet()) {
                if (entry.getValue() instanceof UnmodifiableConfig sub) {
                    String catId = KitCategory.normalizeId(entry.getKey());
                    overrides.put(catId, readLayout(sub, catDefault));
                }
            }
        }
        return new GuiLayouts(hub, catDefault, Collections.unmodifiableMap(overrides), preview);
    }

    public static int resolveFooterSlot(int configured, int rows, int colFallback, boolean hasRowOverride) {
        int safeRows = SlotRangeParser.clampRows(rows);
        int footerStart = (safeRows - 1) * 9;
        int max = safeRows * 9;
        if (configured < 0) {
            return -1;
        }
        if (hasRowOverride) {
            int col = configured >= 0 ? (configured % 9) : Math.max(0, Math.min(8, colFallback));
            return Math.min(max - 1, footerStart + col);
        }
        if (configured < max) {
            return configured;
        }
        return Math.min(max - 1, footerStart + (configured % 9));
    }

    public static Map<Integer, String> applyLayerPrecedence(
            int totalSlots,
            boolean fillEmpty,
            List<Integer> decorationSlots,
            List<Integer> contentSlots,
            Set<Integer> buttonSlots
    ) {
        Map<Integer, String> result = new LinkedHashMap<>();
        if (fillEmpty) {
            for (int i = 0; i < totalSlots; i++) {
                result.put(i, "filler");
            }
        }
        if (decorationSlots != null) {
            for (int s : decorationSlots) {
                if (s >= 0 && s < totalSlots) {
                    result.put(s, "decoration");
                }
            }
        }
        if (contentSlots != null) {
            for (int s : contentSlots) {
                if (s >= 0 && s < totalSlots) {
                    result.put(s, "content");
                }
            }
        }
        if (buttonSlots != null) {
            for (int s : buttonSlots) {
                if (s >= 0 && s < totalSlots) {
                    result.put(s, "button");
                }
            }
        }
        return result;
    }

    public static ItemStack resolveStateIconStack(
            KitDefinition kit,
            String stateIconKey,
            HolderLookup.Provider registries,
            Item fallback
    ) {
        if (kit == null) {
            return new ItemStack(fallback != null ? fallback : Items.CHEST);
        }
        String resolvedIcon = kit.resolveIconForState(stateIconKey);
        if (!resolvedIcon.equals(kit.icon())) {
            return KitItemSerializer.resolveItemStack(resolvedIcon, registries, fallback);
        }
        return KitItemSerializer.resolveIconStack(
                kit.icon(),
                kit.iconSnbt(),
                kit.iconComponents(),
                kit.iconCustomModelData(),
                kit.iconGlint(),
                registries,
                fallback
        );
    }

    public static ItemStack buildButtonStack(
            String materialSpec,
            String displayName,
            List<String> lore,
            HolderLookup.Provider registries,
            Item fallback
    ) {
        ItemStack base = KitItemSerializer.resolveItemStack(materialSpec, registries, fallback);
        ItemBuilder builder = ItemBuilder.of(base).amount(1);
        if (displayName != null && !displayName.isEmpty()) {
            builder.name(displayName);
        }
        if (lore != null && !lore.isEmpty()) {
            builder.lore(lore);
        }
        return GuiSecurityUtil.stampLocked(builder.build());
    }

    public static List<DecorationSpec> readDecorations(UnmodifiableConfig parent, String key) {
        if (parent == null || key == null) {
            return List.of();
        }
        Object raw = parent.get(key);
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        List<DecorationSpec> out = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof UnmodifiableConfig entry)) {
                continue;
            }
            List<String> slotTokens = SlotRangeParser.normalizeRawTokens(entry.get("slots"));
            if (slotTokens.isEmpty()) {
                slotTokens = SlotRangeParser.normalizeRawTokens(entry.get("slot"));
            }
            String material = readString(entry, "material", DEFAULT_FILLER_MATERIAL);
            if (entry.get("item") instanceof String ref && !ref.isBlank()) {
                material = ref.trim();
            }
            String displayName = readString(entry, "display_name", " ");
            if (entry.get("name") instanceof String n && entry.get("display_name") == null) {
                displayName = n;
            }
            List<String> lore = readStringList(entry, "lore");
            Integer cmd = entry.get("custom_model_data") instanceof Number num && num.intValue() > 0 ? num.intValue() : null;
            Boolean glint = entry.get("glint") instanceof Boolean b ? b : null;
            boolean hideTooltip = entry.get("hide_tooltip") instanceof Boolean b ? b : " ".equals(displayName) && lore.isEmpty();
            String snbt = readString(entry, "snbt", "");
            String components = readString(entry, "components", "");
            out.add(new DecorationSpec(slotTokens, material, displayName, lore, cmd, glint, hideTooltip, snbt, components));
        }
        return Collections.unmodifiableList(out);
    }

    public static void writeDecorations(CommentedConfig parent, String key, List<DecorationSpec> decorations) {
        if (parent == null || key == null || decorations == null || decorations.isEmpty()) {
            return;
        }
        List<CommentedConfig> out = new ArrayList<>(decorations.size());
        for (DecorationSpec spec : decorations) {
            CommentedConfig entry = com.rarecandy.essentials.config.TomlConfigLoader.newOrderedConfig();
            entry.set("slots", new ArrayList<>(spec.slotTokens()));
            entry.set("material", spec.material());
            entry.set("display_name", spec.displayName());
            if (!spec.lore().isEmpty()) {
                entry.set("lore", new ArrayList<>(spec.lore()));
            }
            if (spec.customModelData() != null && spec.customModelData() > 0) {
                entry.set("custom_model_data", spec.customModelData());
            }
            if (spec.glint() != null) {
                entry.set("glint", spec.glint());
            }
            entry.set("hide_tooltip", spec.hideTooltip());
            if (!spec.components().isEmpty()) {
                entry.set("components", spec.components());
            }
            if (!spec.snbt().isEmpty()) {
                entry.set("snbt", spec.snbt());
            }
            out.add(entry);
        }
        parent.set(key, out);
    }

    public static ItemStack buildFillerStack(MenuLayout layout, HolderLookup.Provider registries) {
        ItemStack base = KitItemSerializer.resolveItemStack(layout.fillerMaterial(), registries, Items.BLACK_STAINED_GLASS_PANE);
        base.setCount(1);
        if (layout.fillerHideTooltip()) {
            base.set(DataComponents.HIDE_TOOLTIP, Unit.INSTANCE);
            base.set(DataComponents.CUSTOM_NAME, Component.literal(" "));
        } else if (!layout.fillerName().isEmpty()) {
            base.set(DataComponents.CUSTOM_NAME, ColorUtils.formatNoItalic(layout.fillerName()));
        }
        return GuiSecurityUtil.stampLocked(base);
    }

    public static ItemStack buildDecorationStack(DecorationSpec spec, HolderLookup.Provider registries) {
        ItemSpec.Builder builder = ItemSpec.builder().amount(1);
        if (!spec.snbt().isEmpty()) {
            builder.fullSnbt(spec.snbt());
        } else if (ItemCodecHelper.isSnbt(spec.material())) {
            builder.fullSnbt(spec.material());
        } else if (ItemCodecHelper.isCustomItemRef(spec.material())) {
            builder.customItemRef(spec.material());
        } else {
            builder.material(spec.material());
        }
        if (!spec.components().isEmpty()) {
            builder.componentsSnbt(spec.components());
        }
        if (spec.customModelData() != null && spec.customModelData() > 0) {
            builder.customModelData(spec.customModelData());
        }
        if (spec.glint() != null) {
            builder.glint(spec.glint());
        }
        ItemStack stack = ItemCodecHelper.parseSpec(builder.build(), registries)
                .filter(s -> !s.isEmpty())
                .orElseGet(() -> new ItemStack(Items.BLACK_STAINED_GLASS_PANE));
        stack.setCount(1);
        if (spec.hideTooltip()) {
            stack.set(DataComponents.HIDE_TOOLTIP, Unit.INSTANCE);
            stack.set(DataComponents.CUSTOM_NAME, Component.literal(" "));
        } else {
            if (spec.displayName() != null && !spec.displayName().isEmpty()) {
                stack.set(DataComponents.CUSTOM_NAME, ColorUtils.formatNoItalic(spec.displayName()));
            }
            if (!spec.lore().isEmpty()) {
                List<Component> lines = new ArrayList<>(spec.lore().size());
                for (String line : spec.lore()) {
                    lines.add(ColorUtils.formatNoItalic(line != null ? line : ""));
                }
                stack.set(DataComponents.LORE, new ItemLore(lines));
            }
        }
        return GuiSecurityUtil.stampLocked(stack);
    }

    private static MenuLayout readLayout(Object obj, MenuLayout fallback) {
        if (!(obj instanceof UnmodifiableConfig cfg)) {
            return fallback;
        }
        String title = readString(cfg, "title", fallback.title());
        int rows = cfg.get("rows") instanceof Number n ? SlotRangeParser.clampRows(n.intValue()) : fallback.rows();
        boolean fillEmpty = cfg.get("fill_empty") instanceof Boolean b ? b : fallback.fillEmpty();
        String fillerMat = readString(cfg, "filler_material", fallback.fillerMaterial());
        String fillerName = readString(cfg, "filler_name", fallback.fillerName());
        boolean fillerHideTooltip = cfg.get("filler_hide_tooltip") instanceof Boolean b ? b : fallback.fillerHideTooltip();
        int backSlot = readSlotInt(cfg, "back_button_slot", fallback.backButtonSlot(), rows);
        int prevSlot = readSlotInt(cfg, "prev_page_slot", fallback.prevPageSlot(), rows);
        int nextSlot = readSlotInt(cfg, "next_page_slot", fallback.nextPageSlot(), rows);
        int pageInfoSlot = readSlotInt(cfg, "page_info_slot", fallback.pageInfoSlot(), rows);
        int claimSlot = readSlotInt(cfg, "claim_button_slot", fallback.claimButtonSlot(), rows);
        int cmdInfoSlot = readSlotInt(cfg, "command_info_slot", fallback.commandInfoSlot(), rows);
        int closeSlot = readSlotInt(cfg, "close_button_slot", fallback.closeButtonSlot(), rows);

        List<String> contentTokens = fallback.contentSlotTokens();
        Object rawContent = cfg.get("content_slots");
        if (rawContent == null) {
            rawContent = cfg.get("item_slots");
        }
        if (rawContent != null) {
            contentTokens = SlotRangeParser.normalizeRawTokens(rawContent);
        }
        List<DecorationSpec> decorations = cfg.contains("decorations")
                ? readDecorations(cfg, "decorations")
                : fallback.decorations();

        String backMat = readString(cfg, "back_button_material", fallback.backButtonMaterial());
        String prevMat = readString(cfg, "prev_page_material", fallback.prevPageMaterial());
        String nextMat = readString(cfg, "next_page_material", fallback.nextPageMaterial());
        String closeMat = readString(cfg, "close_button_material", fallback.closeButtonMaterial());
        String claimMat = readString(cfg, "claim_button_material", fallback.claimButtonMaterial());
        String pageInfoMat = readString(cfg, "page_info_material", fallback.pageInfoMaterial());
        String cmdInfoMat = readString(cfg, "command_info_material", fallback.commandInfoMaterial());

        return new MenuLayout(
                title, rows, fillEmpty, fillerMat, fillerName, fillerHideTooltip,
                backSlot, prevSlot, nextSlot, pageInfoSlot, claimSlot, cmdInfoSlot, closeSlot,
                contentTokens, decorations,
                backMat, prevMat, nextMat, closeMat, claimMat, pageInfoMat, cmdInfoMat
        );
    }

    private static int readSlotInt(UnmodifiableConfig cfg, String key, int fallback, int rows) {
        if (!cfg.contains(key)) {
            int max = rows * 9;
            return (fallback >= 0 && fallback < max) ? fallback : -1;
        }
        Object raw = cfg.get(key);
        if (raw instanceof Number n) {
            int val = n.intValue();
            if (val < 0) {
                return -1;
            }
            return val < rows * 9 ? val : -1;
        }
        return fallback;
    }

    private static String nonBlank(String val, String fallback) {
        return (val == null || val.isBlank()) ? fallback : val.trim();
    }

    private static String readString(UnmodifiableConfig cfg, String key, String fallback) {
        Object val = cfg.get(key);
        return val != null ? String.valueOf(val) : fallback;
    }

    private static List<String> readStringList(UnmodifiableConfig cfg, String key) {
        Object val = cfg.get(key);
        if (!(val instanceof List<?> raw)) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (Object entry : raw) {
            if (entry != null) {
                out.add(String.valueOf(entry));
            }
        }
        return Collections.unmodifiableList(out);
    }

    public static String normalizeTitle(String template, Map<String, String> placeholders) {
        String out = template != null ? template : "";
        if (placeholders != null) {
            for (Map.Entry<String, String> entry : placeholders.entrySet()) {
                String k = entry.getKey().toLowerCase(Locale.ROOT);
                out = out.replace("{" + k + "}", entry.getValue() != null ? entry.getValue() : "");
            }
        }
        return out;
    }
}
