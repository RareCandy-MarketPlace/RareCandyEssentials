package com.rarecandy.essentials;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.rarecandy.essentials.config.EssentialsConfig;
import com.rarecandy.essentials.config.TomlConfigLoader;
import com.rarecandy.essentials.crates.CrateAnimationType;
import com.rarecandy.essentials.crates.CrateDefinition;
import com.rarecandy.essentials.crates.CrateKeyMode;
import com.rarecandy.essentials.crates.CrateReward;
import com.rarecandy.essentials.crates.CrateRarity;
import com.rarecandy.essentials.kits.KitDefinition;
import com.rarecandy.essentials.kits.KitItemSerializer;
import com.rarecandy.essentials.kits.KitMenuConfig;
import com.rarecandy.essentials.moderation.ModerationPolicyEngine;
import com.rarecandy.essentials.moderation.PunishmentDurationParser;
import com.rarecandy.essentials.rewards.RewardConfigStore;
import com.rarecandy.essentials.service.EconomyService;
import com.rarecandy.essentials.service.EntityControlService;
import com.rarecandy.essentials.service.HomeService;
import com.rarecandy.essentials.service.ItemUtilityService;
import com.rarecandy.essentials.ui.gui.GuiSecurityUtil;
import com.rarecandy.essentials.ui.gui.SlotRangeParser;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LiveQaBugfixRegressionTest {

    @Test
    void spawnMobCountHelperAndUnlimitedCapWorkCleanly() {
        assertTrue(EntityControlService.wasEntityAdded(true, false, false));
        assertTrue(EntityControlService.wasEntityAdded(false, true, false));
        assertTrue(EntityControlService.wasEntityAdded(false, false, true));
        assertFalse(EntityControlService.wasEntityAdded(false, false, false));

        assertEquals(5, EntityControlService.clampSpawnCount(5, 25));
        assertEquals(25, EntityControlService.clampSpawnCount(50, 25));
        assertEquals(50, EntityControlService.clampSpawnCount(50, -1));
        assertEquals(120, EntityControlService.clampRadius(120, -1));
    }

    @Test
    void creativePostCloseWatchSweepsOnExpectedTicksAndCaptureSkipsLocked() {
        assertTrue(GuiSecurityUtil.shouldSweepAtElapsedTick(1));
        assertFalse(GuiSecurityUtil.shouldSweepAtElapsedTick(2));
        assertTrue(GuiSecurityUtil.shouldSweepAtElapsedTick(3));
        assertFalse(GuiSecurityUtil.shouldSweepAtElapsedTick(4));
        assertTrue(GuiSecurityUtil.shouldSweepAtElapsedTick(5));
        assertTrue(GuiSecurityUtil.shouldSweepAtElapsedTick(10));

        UUID player = UUID.randomUUID();
        Map<UUID, Integer> tracker = new HashMap<>();
        tracker.put(player, 0);
        int hits = 0;
        for (int tick = 1; tick <= 12; tick++) {
            List<UUID> due = GuiSecurityUtil.advancePostCloseWatch(tracker, GuiSecurityUtil.POST_CLOSE_WATCH_TICKS);
            if (due.contains(player)) {
                hits++;
            }
        }
        assertEquals(4, hits);
        assertTrue(tracker.isEmpty());

        assertTrue(KitItemSerializer.shouldSkipForCapture(true));
        assertFalse(KitItemSerializer.shouldSkipForCapture(false));
    }

    @Test
    void giveItemAndAmountParserHandlesComponentsSnbtAndCustomRefs() {
        ItemUtilityService.ParsedGiveInput simple = ItemUtilityService.parseGiveItemAndAmount("minecraft:diamond 16", 64);
        assertEquals("minecraft:diamond", simple.itemSpec());
        assertEquals(16, simple.amount());
        assertTrue(simple.explicitAmount());

        ItemUtilityService.ParsedGiveInput customRef = ItemUtilityService.parseGiveItemAndAmount("@item:rare_gem 3", 64);
        assertEquals("@item:rare_gem", customRef.itemSpec());
        assertEquals(3, customRef.amount());

        ItemUtilityService.ParsedGiveInput comp = ItemUtilityService.parseGiveItemAndAmount(
                "minecraft:stone[minecraft:custom_name='{\"text\":\"Lucky 5\"}'] 4", 64);
        assertEquals("minecraft:stone[minecraft:custom_name='{\"text\":\"Lucky 5\"}']", comp.itemSpec());
        assertEquals(4, comp.amount());

        ItemUtilityService.ParsedGiveInput snbtOnly = ItemUtilityService.parseGiveItemAndAmount(
                "{id:\"minecraft:emerald\",count:7}", 64);
        assertEquals("{id:\"minecraft:emerald\",count:7}", snbtOnly.itemSpec());
        assertEquals(-1, snbtOnly.amount());
        assertFalse(snbtOnly.explicitAmount());

        ItemUtilityService.ParsedGiveInput snbtCount = ItemUtilityService.parseGiveItemAndAmount(
                "{id:\"minecraft:emerald\",count:7} 12", 64);
        assertEquals("{id:\"minecraft:emerald\",count:7}", snbtCount.itemSpec());
        assertEquals(12, snbtCount.amount());
    }

    @Test
    void negativeOneMeansInfiniteAcrossConfigsAndParsers() {
        EssentialsConfig.RawConfig raw = EssentialsConfig.RawConfig.defaults();
        raw.defaultMaxHomes = -1;
        raw.mailMaxInboxPerPlayer = -1;
        raw.maxKillAllRadius = -1;
        raw.maxSpawnMobCount = -1;
        EssentialsConfig.ConfigSnapshot snap = EssentialsConfig.ConfigSnapshot.fromRaw(raw);
        assertEquals(-1, snap.defaultMaxHomes());
        assertEquals(-1, snap.mailMaxInboxPerPlayer());
        assertEquals(-1, snap.maxKillAllRadius());
        assertEquals(-1, snap.maxSpawnMobCount());

        assertEquals(Integer.MAX_VALUE, HomeService.computeMaxHomes(false, -1, 3));
        assertTrue(EconomyService.isWithinPayBounds(new BigDecimal("999999999999"), BigDecimal.ONE, BigDecimal.valueOf(-1)));

        Optional<PunishmentDurationParser.ParsedDuration> negOne = PunishmentDurationParser.parse("-1");
        assertTrue(negOne.isPresent() && negOne.get().permanent());
        assertTrue(PunishmentDurationParser.parse("-5m").isEmpty());
        assertEquals(-1L, ModerationPolicyEngine.resolveMaxDurationMs(Map.of("admin", "-1"), List.of("admin"), "admin"));

        RewardConfigStore.setMaxClaimsPerIpForTest(-1);
        assertEquals(-1, RewardConfigStore.maxClaimsPerIp());
        RewardConfigStore.setMaxClaimsPerIpForTest(0);

        CrateReward reward = new CrateReward(
                "inf", "&aInf", CrateRarity.COMMON, 10.0, false, false, "minecraft:diamond",
                List.of(), List.of(), List.of(), -1, List.of(), -1, -1, List.of()
        );
        assertEquals(-1, reward.maxWinsPerPlayer());
        assertEquals(-1, reward.globalMaxWins());
        assertEquals(-1, reward.globalResetHours());

        CrateDefinition crate = new CrateDefinition(
                "inf_crate", "&aInf Crate", true, "", CrateAnimationType.CSGO,
                CrateKeyMode.BOTH, "minecraft:tripwire_hook", 0, "&aKey",
                List.of(), true, true, List.of("{crate_name}"),
                "minecraft:block.note_block.hat", "minecraft:entity.player.levelup",
                "minecraft:happy_villager", true, -1, -1, "dollars", BigDecimal.ZERO, 6, List.of(reward)
        );
        assertEquals(-1, crate.pityThreshold());
        assertEquals(-1, crate.cooldownSeconds());
        assertEquals(6, crate.previewRows());

        KitDefinition kit = new KitDefinition(
                "inf_kit", "&aInf Kit", "starter", "minecraft:chest", 1,
                List.of(), "rarecandyessentials.kit.inf_kit", -1L, false, false,
                BigDecimal.ZERO, "dollars", true, false, List.of(), List.of(), List.of(), "Admin", 0L
        );
        assertEquals(-1L, kit.cooldownSeconds());
    }

    @Test
    void backButtonOrderMaterialsFooterAutoAnchorAndSixRowDefaultsAreValid() throws Exception {
        Map<Integer, String> layers = KitMenuConfig.applyLayerPrecedence(
                54, true, List.of(45, 48, 49, 53), List.of(10, 48), Set.of(45, 48, 49, 53));
        assertEquals("button", layers.get(45));
        assertEquals("button", layers.get(48));
        assertEquals("content", layers.get(10));
        assertEquals("filler", layers.get(0));

        assertEquals(18, KitMenuConfig.resolveFooterSlot(45, 3, 0, true));
        assertEquals(21, KitMenuConfig.resolveFooterSlot(48, 3, 3, true));
        assertEquals(26, KitMenuConfig.resolveFooterSlot(53, 3, 8, true));
        assertEquals(-1, KitMenuConfig.resolveFooterSlot(-1, 6, 0, false));

        Path kitsPath = Path.of("src", "main", "resources", "defaults", "rarecandyessentials", "config", "kits.toml");
        String kitsText = Files.readString(kitsPath, StandardCharsets.UTF_8);
        CommentedConfig cfg = TomlConfigLoader.parseString(kitsText, "kits.toml");
        KitMenuConfig.GuiLayouts layouts = KitMenuConfig.readGuiLayouts(cfg);

        assertEquals(6, layouts.hub().rows());
        assertEquals(6, layouts.categoryDefault().rows());
        assertEquals(6, layouts.preview().rows());
        assertEquals("minecraft:oak_door", layouts.categoryDefault().backButtonMaterial());
        assertEquals("minecraft:oak_door", layouts.preview().backButtonMaterial());

        validateNoSlotCollisions("hub", layouts.hub(), Set.of(layouts.hub().closeButtonSlot()));
        validateNoSlotCollisions("category_default", layouts.categoryDefault(), Set.of(
                layouts.categoryDefault().prevPageSlot(),
                layouts.categoryDefault().backButtonSlot(),
                layouts.categoryDefault().pageInfoSlot(),
                layouts.categoryDefault().nextPageSlot()
        ));
        validateNoSlotCollisions("preview", layouts.preview(), Set.of(
                layouts.preview().backButtonSlot(),
                layouts.preview().commandInfoSlot(),
                layouts.preview().claimButtonSlot()
        ));

        String customToml = """
                config_version = 1
                [gui.category_default]
                rows = 6
                back_button_slot = 48
                back_button_material = "pixelmon:trade_holder_left"
                """;
        KitMenuConfig.GuiLayouts custom = KitMenuConfig.readGuiLayouts(TomlConfigLoader.parseString(customToml, "custom.toml"));
        assertEquals("pixelmon:trade_holder_left", custom.categoryDefault().backButtonMaterial());

        KitDefinition stateKit = new KitDefinition(
                "poke_kit", "&ePoke Kit", "starter", "minecraft:chest", 1,
                List.of(), "rarecandyessentials.kit.poke_kit", 0L, false, false,
                BigDecimal.ZERO, "dollars", true, false, List.of(), List.of(), List.of(), "Admin", 0L,
                KitDefinition.KitExtras.defaults()
                        .withIconMeta("{id:\"minecraft:chest\",count:1}", "", null, null)
                        .withStateIcon("on_cooldown", "{id:\"pixelmon:ultra_ball\",count:1}")
        );
        assertEquals("{id:\"pixelmon:ultra_ball\",count:1}", stateKit.resolveIconForState("on_cooldown"));
        assertFalse(stateKit.resolveIconForState("on_cooldown").equals(stateKit.icon()));
    }

    private static void validateNoSlotCollisions(String label, KitMenuConfig.MenuLayout layout, Set<Integer> buttons) {
        int max = layout.rows() * 9;
        Set<Integer> decorSlots = new HashSet<>();
        for (KitMenuConfig.DecorationSpec spec : layout.decorations()) {
            decorSlots.addAll(SlotRangeParser.parseSlotTokens(spec.slotTokens(), layout.rows(), label));
        }
        Set<Integer> contentSlots = new HashSet<>(SlotRangeParser.parseSlotTokens(layout.contentSlotTokens(), layout.rows(), label));
        for (int b : buttons) {
            assertTrue(b >= 0 && b < max, label + " button out of bounds: " + b);
            assertFalse(decorSlots.contains(b), label + " button collides with decoration: " + b);
            assertFalse(contentSlots.contains(b), label + " button collides with content: " + b);
        }
        for (int c : contentSlots) {
            assertTrue(c >= 0 && c < max, label + " content out of bounds: " + c);
            assertFalse(decorSlots.contains(c), label + " content collides with decoration: " + c);
        }
        for (int d : decorSlots) {
            assertTrue(d >= 0 && d < max, label + " decor out of bounds: " + d);
        }
    }
}
