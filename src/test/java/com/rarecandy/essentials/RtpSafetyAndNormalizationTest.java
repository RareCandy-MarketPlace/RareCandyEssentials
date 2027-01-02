package com.rarecandy.essentials;

import com.rarecandy.essentials.service.RtpService;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RtpSafetyAndNormalizationTest {

    @Test
    void normalizesDimensionIdsAcrossAllowedWorldsAndBiomes() {
        assertEquals("minecraft:overworld", RtpService.normalizeDimensionId("overworld"));
        assertEquals("minecraft:overworld", RtpService.normalizeDimensionId(" Minecraft:Overworld "));
        assertEquals("pixelmon:ultra_space", RtpService.normalizeDimensionId("pixelmon:ultra_space"));

        assertTrue(RtpService.isWorldAllowed("minecraft:overworld", List.of("overworld"), false));
        assertTrue(RtpService.isWorldAllowed("overworld", List.of("minecraft:overworld"), false));
        assertFalse(RtpService.isWorldAllowed("minecraft:the_nether", List.of("overworld"), false));
        assertTrue(RtpService.isWorldAllowed("minecraft:the_nether", List.of("overworld"), true));

        assertTrue(RtpService.isOceanOrRiverBiome("minecraft:deep_ocean"));
        assertTrue(RtpService.isOceanOrRiverBiome("minecraft:frozen_river"));
        assertFalse(RtpService.isOceanOrRiverBiome("minecraft:plains"));
        assertTrue(RtpService.isBiomeBlocked("deep_ocean", List.of("minecraft:deep_ocean")));
    }

    @Test
    void validatesSafeSurfaceFlagsAndRejectsHazardsAndUnloadedHeight() {
        assertTrue(RtpService.isUnsafeGroundBlock(null));

        assertEquals("unloaded_height", RtpService.classifyUnsafeFlags(
                false, false, false, -64, -64, 319, false, true, true, true));
        assertEquals("unloaded_height", RtpService.classifyUnsafeFlags(
                false, false, false, 64, -64, 319, false, true, true, true));
        assertEquals("nether_ceiling", RtpService.classifyUnsafeFlags(
                true, false, false, 120, 0, 255, true, true, true, true));
        assertEquals("liquid", RtpService.classifyUnsafeFlags(
                true, true, false, 63, -64, 319, false, false, true, true));
        assertEquals("hazard", RtpService.classifyUnsafeFlags(
                true, false, true, 64, -64, 319, false, true, true, true));
        assertEquals("unsafe_floor", RtpService.classifyUnsafeFlags(
                true, false, false, 64, -64, 319, false, false, true, true));
        assertEquals("obstructed_head", RtpService.classifyUnsafeFlags(
                true, false, false, 64, -64, 319, false, true, true, false));
        assertEquals("obstructed_head", RtpService.classifyUnsafeFlags(
                true, false, false, 64, -64, 319, false, true, false, true));
        assertNull(RtpService.classifyUnsafeFlags(
                true, false, false, 64, -64, 319, false, true, true, true));
    }

    @Test
    void computesStandYAboveInclusiveChunkHeight() {
        assertEquals(65, RtpService.standYFromChunkHeight(64));
        assertEquals(-62, RtpService.standYFromChunkHeight(-63));
    }

    @Test
    void guardsRadiusAndBorderClamping() {
        RtpService.CandidateCoord coord = RtpService.pickRandomCoord(0, 0, 500, 100, 0.0, 0.5);
        assertTrue(coord.x() >= 500 && coord.x() <= 501);

        RtpService.CandidateCoord clamped = RtpService.clampToBorder(9999, -9999, 0, 0, 1000, 16);
        assertEquals(484, clamped.x());
        assertEquals(-484, clamped.z());
    }
}
