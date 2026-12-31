package com.rarecandy.essentials;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.rarecandy.essentials.config.TomlConfigLoader;
import com.rarecandy.essentials.kits.KitConfigStore;
import com.rarecandy.essentials.kits.KitDefinition;
import com.rarecandy.essentials.kits.KitMenuConfig;
import com.rarecandy.essentials.ui.gui.GuiSecurityUtil;
import com.rarecandy.essentials.ui.gui.SlotRangeParser;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KitGuiAndSecurityTest {

    @Test
    void slotRangeParserHandlesRangesMixedArraysAndOutOfBounds() {
        assertEquals(1, SlotRangeParser.clampRows(0));
        assertEquals(1, SlotRangeParser.clampRows(-5));
        assertEquals(3, SlotRangeParser.clampRows(3));
        assertEquals(6, SlotRangeParser.clampRows(9));
        assertEquals(9, SlotRangeParser.totalSlots(0));
        assertEquals(54, SlotRangeParser.totalSlots(8));

        assertEquals(List.of(0, 1, 2, 3, 4, 5, 6, 7, 8), SlotRangeParser.parseSlots("0-8", 3, "test.range"));
        assertEquals(List.of(0, 1, 2, 9, 17, 45, 46, 53),
                SlotRangeParser.parseSlots(List.of("0-2", 9, "17", "45-46, 53"), 6, "test.mixed"));
        assertEquals(List.of(0, 8), SlotRangeParser.parseSlots(List.of(-1, 0, 8, 9, 54, "5-2", "bad"), 1, "test.oob"));

        assertEquals(7, SlotRangeParser.defaultContentSlots(3).size());
        assertEquals(28, SlotRangeParser.defaultContentSlots(6).size());
        assertEquals(27, SlotRangeParser.defaultPreviewItemSlots(4).size());
        assertEquals(7, SlotRangeParser.defaultPreviewItemSlots(1).size());
    }

    @Test
    void guiSecurityUtilStampsStripsSweepsAndDebounces() {
        CompoundTag original = new CompoundTag();
        original.putString("custom", "keep_me");

        CompoundTag stamped = GuiSecurityUtil.stampTag(original);
        assertFalse(GuiSecurityUtil.hasLockedTag(original));
        assertTrue(GuiSecurityUtil.hasLockedTag(stamped));
        assertEquals("keep_me", stamped.getString("custom"));

        CompoundTag stripped = GuiSecurityUtil.stripTag(stamped);
        assertFalse(GuiSecurityUtil.hasLockedTag(stripped));
        assertEquals("keep_me", stripped.getString("custom"));

        List<String> bag = new ArrayList<>(List.of("sword", "LOCKED:glass", "apple", "LOCKED:pane"));
        int removed = GuiSecurityUtil.sweepList(bag, s -> s.startsWith("LOCKED:"), i -> bag.set(i, ""));
        assertEquals(2, removed);
        assertEquals(List.of("sword", "", "apple", ""), bag);

        Map<UUID, Long> tracker = new HashMap<>();
        UUID playerId = UUID.randomUUID();
        assertTrue(GuiSecurityUtil.tryConsumeClick(tracker, playerId, 1000L, GuiSecurityUtil.CLICK_DEBOUNCE_MS));
        assertFalse(GuiSecurityUtil.tryConsumeClick(tracker, playerId, 1100L, GuiSecurityUtil.CLICK_DEBOUNCE_MS));
        assertTrue(GuiSecurityUtil.tryConsumeClick(tracker, playerId, 1150L, GuiSecurityUtil.CLICK_DEBOUNCE_MS));
    }

    @Test
    void kitMenuConfigParsesLayoutsDecorationsAndCategoryOverrides() {
        String toml = """
                config_version = 1
                [gui.hub]
                title = "&bHub"
                rows = 9
                fill_empty = true
                filler_material = "minecraft:black_stained_glass_pane"
                filler_name = " "
                filler_hide_tooltip = true
                close_button_slot = 49
                content_slots = ["10-16"]
                [[gui.hub.decorations]]
                slots = ["0-8", 45, "53"]
                material = "@item:border_glass"
                display_name = "&7Border"
                lore = ["&8Locked"]
                custom_model_data = 42
                glint = true
                hide_tooltip = false
                components = '{"minecraft:custom_model_data":42}'
                snbt = '{id:"minecraft:cyan_stained_glass_pane",count:1}'

                [gui.category_default]
                title = "{category_name}"
                rows = 4
                back_button_slot = 30
                content_slots = ["10-16"]

                [gui.categories.vip]
                title = "&6VIP"
                rows = 2
                back_button_slot = 13

                [gui.preview]
                title = "Preview"
                rows = 5
                item_slots = ["0-35"]
                claim_button_slot = 44
                """;
        CommentedConfig cfg = TomlConfigLoader.parseString(toml, "inline-kits.toml");
        KitMenuConfig.GuiLayouts layouts = KitMenuConfig.readGuiLayouts(cfg);

        assertEquals(6, layouts.hub().rows());
        assertEquals(49, layouts.hub().closeButtonSlot());
        assertEquals(1, layouts.hub().decorations().size());
        KitMenuConfig.DecorationSpec dec = layouts.hub().decorations().get(0);
        assertEquals(List.of("0-8", "45", "53"), dec.slotTokens());
        assertEquals("@item:border_glass", dec.material());
        assertEquals(42, dec.customModelData());
        assertEquals(Boolean.TRUE, dec.glint());
        assertFalse(dec.hideTooltip());
        assertEquals("{\"minecraft:custom_model_data\":42}", dec.components());
        assertEquals("{id:\"minecraft:cyan_stained_glass_pane\",count:1}", dec.snbt());

        assertEquals(4, layouts.resolveCategoryLayout("starter").rows());
        assertEquals(2, layouts.resolveCategoryLayout("VIP").rows());
        assertEquals("&6VIP", layouts.resolveCategoryLayout("vip").title());
        assertEquals(36, layouts.preview().resolvePreviewItemSlots("gui.preview").size());
        assertEquals(44, layouts.preview().claimButtonSlot());
    }

    @Test
    void kitConfigStoreRoundTripsPreviewOverridesAndPreservesCustomGuiCategories(@TempDir Path tempDir) throws Exception {
        KitMenuConfig.DecorationSpec dec = new KitMenuConfig.DecorationSpec(
                List.of("28-30", "32-34"),
                "minecraft:lime_stained_glass_pane",
                " ",
                List.of(),
                105,
                true,
                true,
                "",
                "{\"minecraft:custom_model_data\":105}"
        );
        KitDefinition.KitExtras extras = new KitDefinition.KitExtras(
                true, true, List.of(), false, Map.of("available", "minecraft:emerald"),
                List.of(), List.of(), false, "", "", null, null, List.of(),
                5, List.of(dec)
        );
        KitDefinition kit = new KitDefinition(
                "fullcap", "&aFull Capture", "starter", "minecraft:chest", 10,
                List.of("&7Captured kit"), "rarecandyessentials.kit.fullcap",
                600L, false, false, BigDecimal.ZERO, "dollars", true, false,
                List.of(
                        "minecraft:diamond_helmet x1",
                        "minecraft:diamond_chestplate x1",
                        "minecraft:diamond_leggings x1",
                        "minecraft:diamond_boots x1",
                        "minecraft:shield x1",
                        "minecraft:golden_apple x8"
                ),
                List.of(), List.of(), "Admin", 123456L, extras
        );

        KitDefinition updated = kit.withStateIcon("on_cooldown", "minecraft:clock")
                .withPreviewRows(6)
                .withAutoArmor(false)
                .withAutoOffhand(false)
                .withDropOnFullInventory(true);
        assertEquals(6, updated.previewRows());
        assertEquals("minecraft:clock", updated.stateIcons().get("on_cooldown"));
        assertEquals("minecraft:emerald", updated.stateIcons().get("available"));
        assertFalse(updated.autoArmor());
        assertFalse(updated.autoOffhand());
        assertTrue(updated.dropOnFullInventory());

        assertTrue(KitConfigStore.saveKit(tempDir, kit));
        String savedText = Files.readString(KitConfigStore.resolveKitFile(tempDir, "fullcap"), StandardCharsets.UTF_8);
        assertTrue(savedText.trim().startsWith("{"));
        assertTrue(savedText.contains("\"preview_rows\": 5"));
        assertTrue(savedText.contains("\"preview_decorations\""));

        Path kitsCfgPath = KitConfigStore.resolveConfigFile(tempDir);
        Path legacyKitsToml = kitsCfgPath.resolveSibling("kits.toml");
        Files.deleteIfExists(kitsCfgPath);
        Files.createDirectories(legacyKitsToml.getParent());
        String customKitsCfg = TomlConfigLoader.readDefaultResource("config/kits.toml")
                + "\n[gui.categories.custom]\ntitle = \"&dCustom\"\nrows = 3\n";
        Files.writeString(legacyKitsToml, customKitsCfg, StandardCharsets.UTF_8);

        KitConfigStore.LoadedData loaded = KitConfigStore.loadAll(tempDir, Map.of());
        KitDefinition roundTripped = loaded.kits().get("fullcap");
        assertNotNull(roundTripped);
        assertEquals(6, roundTripped.itemsRaw().size());
        assertEquals(5, roundTripped.previewRows());
        assertEquals(1, roundTripped.previewDecorations().size());
        assertEquals(List.of("28-30", "32-34"), roundTripped.previewDecorations().get(0).slotTokens());
        assertEquals(105, roundTripped.previewDecorations().get(0).customModelData());
        assertEquals(3, loaded.guiLayouts().resolveCategoryLayout("custom").rows());
        assertEquals("&dCustom", loaded.guiLayouts().resolveCategoryLayout("custom").title());
        assertEquals(Set.of("custom"), loaded.guiLayouts().categoryOverrides().keySet());
    }
}
