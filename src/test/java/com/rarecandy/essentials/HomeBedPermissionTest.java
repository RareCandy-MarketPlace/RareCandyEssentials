package com.rarecandy.essentials;

import com.rarecandy.essentials.service.HomeService;
import com.rarecandy.essentials.storage.StoredLocation;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HomeBedPermissionTest {

    @Test
    void detectsAndRestrictsBedHomeNameWithoutPermission() {
        assertTrue(HomeService.isBedHomeName("bed"));
        assertTrue(HomeService.isBedHomeName("BED"));
        assertTrue(HomeService.isBedHomeName(" Bed "));
        assertFalse(HomeService.isBedHomeName("bedroom"));
        assertFalse(HomeService.isBedHomeName("base"));

        assertFalse(HomeService.canAccessHomeName("bed", false));
        assertFalse(HomeService.canAccessHomeName("BED", false));
        assertTrue(HomeService.canAccessHomeName("bed", true));
        assertTrue(HomeService.canAccessHomeName("base", false));
    }

    @Test
    void filtersBedOutOfVisibleHomesOnlyWhenDenied() {
        Map<String, StoredLocation> raw = new LinkedHashMap<>();
        raw.put("base", new StoredLocation("minecraft:overworld", 0.5, 64.0, 0.5, 0.0f, 0.0f));
        raw.put("bed", new StoredLocation("minecraft:overworld", 10.5, 64.0, 10.5, 0.0f, 0.0f));
        raw.put("mining", new StoredLocation("minecraft:overworld", -20.5, 12.0, 30.5, 0.0f, 0.0f));

        Map<String, StoredLocation> denied = HomeService.filterVisibleHomes(raw, false);
        assertEquals(2, denied.size());
        assertFalse(denied.containsKey("bed"));
        assertTrue(denied.containsKey("base"));
        assertTrue(denied.containsKey("mining"));

        Map<String, StoredLocation> allowed = HomeService.filterVisibleHomes(raw, true);
        assertEquals(3, allowed.size());
        assertTrue(allowed.containsKey("bed"));
    }
}
