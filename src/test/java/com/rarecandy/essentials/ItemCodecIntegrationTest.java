package com.rarecandy.essentials;

import com.rarecandy.essentials.crates.CrateConfigStore;
import com.rarecandy.essentials.crates.CrateDefinition;
import com.rarecandy.essentials.crates.CrateReward;
import com.rarecandy.essentials.kits.KitCategory;
import com.rarecandy.essentials.kits.KitConfigStore;
import com.rarecandy.essentials.kits.KitDefinition;
import com.rarecandy.essentials.kits.KitItemSerializer;
import com.rarecandy.essentials.rewards.RewardConfigStore;
import com.rarecandy.essentials.rewards.RewardTier;
import com.rarecandy.essentials.rewards.RewardTrackType;
import com.rarecandy.rarecandyapi.item.CustomItemRegistry;
import com.rarecandy.rarecandyapi.item.ItemCodecHelper;
import com.rarecandy.rarecandyapi.item.ItemSpec;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ItemCodecIntegrationTest {

    @AfterEach
    void tearDown() {
        CustomItemRegistry.clear();
    }

    @Test
    void customItemShorthandAndSnbtDetectionDelegateToItemCodecHelper() {
        Optional<KitItemSerializer.ShorthandItem> customRef = KitItemSerializer.parseShorthand("@item:starter_blade x3");
        assertTrue(customRef.isPresent());
        assertEquals("@item:starter_blade", customRef.get().itemId());
        assertEquals(3, customRef.get().count());

        Optional<KitItemSerializer.ShorthandItem> bareNoX = KitItemSerializer.parseShorthand("minecraft:diamond 5");
        assertTrue(bareNoX.isEmpty());

        assertTrue(KitItemSerializer.isSnbtEntry("{id:\"minecraft:emerald\",count:2}"));
        assertFalse(KitItemSerializer.isSnbtEntry("minecraft:emerald x2"));
        assertTrue(ItemCodecHelper.isCustomItemRef("@item:starter_blade x2"));
        assertTrue(ItemCodecHelper.hasComponentBrackets("minecraft:paper[custom_model_data=42] x2"));
    }

    @Test
    void kitsConfigLoadsAndSavesCustomItemRefsSnbtAndItemSpecs(@TempDir Path tempDir) throws Exception {
        Path apiDir = tempDir.resolve("rarecandyapi");
        CustomItemRegistry.load(apiDir);
        assertTrue(CustomItemRegistry.saveSnbt("vip_sword", "{id:\"minecraft:diamond_sword\",count:1}", "VIP Blade"));
        assertTrue(CustomItemRegistry.getEntry("vip_sword").isPresent());

        Path modDir = tempDir.resolve("rarecandyessentials");
        Path configDir = modDir.resolve("config");
        Path kitsDir = modDir.resolve("kits");
        Files.createDirectories(configDir);
        Files.createDirectories(kitsDir);

        String kitsToml = """
                config_version = 1
                [settings]
                enabled = true
                [categories.custom]
                display_name = "&dCustom"
                icon = "@item:vip_sword"
                order = 1
                icon_custom_model_data = 777
                icon_glint = true
                icon_components = '{"minecraft:custom_model_data":777}'
                """;
        Files.writeString(configDir.resolve("kits.toml"), kitsToml, StandardCharsets.UTF_8);

        String kitToml = """
                config_version = 1
                display_name = "&6Codec Kit"
                category = "custom"
                icon = "@item:vip_sword"
                icon_custom_model_data = 888
                icon_glint = true
                icon_snbt = '{id:"minecraft:diamond_sword",count:1}'
                icon_components = '{"minecraft:custom_model_data":888}'
                items = [
                  "@item:vip_sword x2",
                  'minecraft:paper[custom_model_data=12] x3',
                  '{id:"minecraft:emerald",count:4}',
                  "minecraft:cooked_beef x8"
                ]
                [[item_specs]]
                material = "minecraft:golden_apple"
                amount = 5
                display_name = "&eSpec Apple"
                lore = ["&7Configured via ItemSpec"]
                custom_model_data = 101
                glint = true
                components = '{"minecraft:custom_model_data":101}'
                """;
        Files.writeString(kitsDir.resolve("codec_kit.toml"), kitToml, StandardCharsets.UTF_8);

        KitConfigStore.LoadedData loaded = KitConfigStore.loadAll(tempDir, Map.of());
        KitCategory cat = loaded.categories().get("custom");
        assertNotNull(cat);
        assertEquals("@item:vip_sword", cat.icon());
        assertEquals(777, cat.iconCustomModelData());
        assertEquals(Boolean.TRUE, cat.iconGlint());

        KitDefinition kit = loaded.kits().get("codec_kit");
        assertNotNull(kit);
        assertEquals(4, kit.itemsRaw().size());
        assertEquals("@item:vip_sword x2", kit.itemsRaw().get(0));
        assertEquals(888, kit.iconCustomModelData());
        assertEquals(Boolean.TRUE, kit.iconGlint());
        assertEquals("{id:\"minecraft:diamond_sword\",count:1}", kit.iconSnbt());
        assertEquals(1, kit.itemSpecs().size());
        ItemSpec spec = kit.itemSpecs().get(0);
        assertEquals("minecraft:golden_apple", spec.material());
        assertEquals(5, spec.amount());
        assertEquals(101, spec.customModelData());
        assertEquals(Boolean.TRUE, spec.glint());

        assertTrue(KitConfigStore.saveKit(tempDir, kit.withIconAndMeta(
                "@item:vip_sword", kit.iconSnbt(), kit.iconComponents(), 999, true)));
        KitConfigStore.LoadedData reloaded = KitConfigStore.loadAll(tempDir, Map.of());
        KitDefinition after = reloaded.kits().get("codec_kit");
        assertEquals(999, after.iconCustomModelData());
        assertEquals(1, after.itemSpecs().size());
    }

    @Test
    void rewardsAndCratesLoadAndRoundTripStructuredItemSpecsAndKeyMeta(@TempDir Path tempDir) throws Exception {
        Path modDir = tempDir.resolve("rarecandyessentials");
        Path rewardsDir = modDir.resolve("rewards");
        Path cratesDir = modDir.resolve("crates");
        Files.createDirectories(rewardsDir);
        Files.createDirectories(cratesDir);

        String dailyToml = """
                config_version = 1
                [[tiers]]
                day = 1
                display_name = "&aDay 1 Codec"
                icon = "@item:reward_gem"
                custom_model_data = 321
                glint = true
                components = '{"minecraft:custom_model_data":321}'
                snbt = '{id:"minecraft:emerald",count:1}'
                items = ["@item:reward_gem x2", '{id:"minecraft:diamond",count:1}']
                [[tiers.item_specs]]
                item = "@item:reward_gem"
                amount = 3
                display_name = "&bBonus Gem"
                custom_model_data = 404
                """;
        Files.writeString(rewardsDir.resolve("daily.toml"), dailyToml, StandardCharsets.UTF_8);

        RewardConfigStore.LoadedRewards rewards = RewardConfigStore.loadAll(tempDir);
        List<RewardTier> daily = rewards.tiersByTrack().get(RewardTrackType.DAILY);
        assertEquals(1, daily.size());
        RewardTier tier = daily.get(0);
        assertEquals("@item:reward_gem", tier.icon());
        assertEquals(321, tier.iconCustomModelData());
        assertEquals(Boolean.TRUE, tier.iconGlint());
        assertEquals(2, tier.itemsRaw().size());
        assertEquals(1, tier.itemSpecs().size());
        assertEquals("@item:reward_gem", tier.itemSpecs().get(0).customItemRef());
        assertEquals(3, tier.itemSpecs().get(0).amount());

        assertTrue(RewardConfigStore.saveTrackTiers(tempDir, RewardTrackType.DAILY, daily));
        RewardTier reloadedTier = RewardConfigStore.loadAll(tempDir).tiersByTrack().get(RewardTrackType.DAILY).get(0);
        assertEquals(321, reloadedTier.iconCustomModelData());
        assertEquals(1, reloadedTier.itemSpecs().size());

        String crateToml = """
                config_version = 1
                id = "codec"
                display_name = "&6Codec Crate"
                [key]
                mode = "BOTH"
                material = "@item:codec_key"
                custom_model_data = 555
                glint = true
                snbt = '{id:"minecraft:tripwire_hook",count:1}'
                components = '{"minecraft:custom_model_data":555}'
                [[rewards]]
                id = "custom_prize"
                display_name = "&dCustom Prize"
                rarity_tier = "EPIC"
                weight = 10.0
                icon = "minecraft:nether_star"
                icon_custom_model_data = 666
                icon_glint = true
                icon_components = '{"minecraft:custom_model_data":666}'
                items = ["@item:epic_orb x1", '{id:"minecraft:gold_ingot",count:8}']
                [[rewards.item_specs]]
                material = "minecraft:diamond"
                amount = 2
                glint = true
                custom_model_data = 77
                """;
        Files.writeString(cratesDir.resolve("codec.toml"), crateToml, StandardCharsets.UTF_8);

        CrateConfigStore.LoadedCrates crates = CrateConfigStore.loadAll(tempDir);
        CrateDefinition crate = crates.crates().get("codec");
        assertNotNull(crate);
        assertEquals("@item:codec_key", crate.keyMaterial());
        assertEquals("{id:\"minecraft:tripwire_hook\",count:1}", crate.keySnbt());
        assertEquals("{\"minecraft:custom_model_data\":555}", crate.keyComponents());
        assertEquals(1, crate.rewards().size());
        CrateReward reward = crate.rewards().get(0);
        assertEquals(666, reward.iconCustomModelData());
        assertEquals(Boolean.TRUE, reward.iconGlint());
        assertEquals(2, reward.itemsRaw().size());
        assertEquals(1, reward.itemSpecs().size());
        assertEquals("minecraft:diamond", reward.itemSpecs().get(0).material());

        assertTrue(CrateConfigStore.saveCrate(tempDir, crate));
        CrateDefinition reloadedCrate = CrateConfigStore.loadAll(tempDir).crates().get("codec");
        assertEquals("{id:\"minecraft:tripwire_hook\",count:1}", reloadedCrate.keySnbt());
        assertEquals(1, reloadedCrate.rewards().get(0).itemSpecs().size());
    }
}
