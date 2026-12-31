package com.rarecandy.essentials;

import com.rarecandy.essentials.placeholder.EssentialsPlaceholders;
import com.rarecandy.essentials.service.AfkService;
import com.rarecandy.essentials.service.EconomyService;
import com.rarecandy.essentials.service.HomeService;
import com.rarecandy.essentials.service.NicknameService;
import com.rarecandy.essentials.service.VanishService;
import com.rarecandy.essentials.storage.EssentialsDatabase;
import com.rarecandy.essentials.storage.UserData;
import com.rarecandy.essentials.storage.UserRepository;
import com.rarecandy.rarecandyapi.placeholder.PlaceholderRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RareCandyPlaceholdersIntegrationTest {

    @AfterEach
    void tearDown() {
        AfkService.clearAll();
        VanishService.clearAll();
        NicknameService.clearAll();
        HomeService.clearAll();
        UserRepository.clearCache();
    }

    @Test
    void registersAndResolvesAllEssentialsRcPlaceholdersWithoutBlockingDb() {
        EssentialsPlaceholders.registerRareCandyPlaceholders();
        for (String id : EssentialsPlaceholders.RC_PLACEHOLDER_IDS) {
            String suffix = id.substring(3);
            assertTrue(PlaceholderRegistry.getNamespace("rc").map(ns -> ns.exactSuffixes().contains(suffix)).orElse(false),
                    "Missing registered placeholder: %" + id + "%");
        }

        UUID uuid = UUID.randomUUID();
        long now = System.currentTimeMillis();
        UserData user = new UserData(uuid, "AshKetchum", now - 3_720_000L);
        user.setPlaytimeMs(3_720_000L);
        user.startSession(now);
        UserRepository.putForTest(user);
        NicknameService.applyLoadedProfile(new EssentialsDatabase.SocialProfile(uuid, "&cChampionAsh", true, false, now));
        AfkService.setAfk(uuid, true, "snack", now);
        VanishService.putLocal(uuid, true);

        assertEquals("~ChampionAsh", PlaceholderRegistry.parse(uuid, "%rc_nickname%"));
        assertFalse(PlaceholderRegistry.parse(uuid, "%rc_afk%").isBlank());
        assertEquals("true", PlaceholderRegistry.parse(uuid, "%rc_vanished%"));
        assertEquals("0", PlaceholderRegistry.parse(uuid, "%rc_homes%"));
        assertFalse(PlaceholderRegistry.parse(uuid, "%rc_playtime%").isBlank());
        assertEquals("0", PlaceholderRegistry.parse((UUID) null, "%rc_total_joined%"));

        AfkService.setAfk(uuid, false, null, now + 1000L);
        VanishService.putLocal(uuid, false);
        assertEquals("", PlaceholderRegistry.parse(uuid, "%rc_afk%"));
        assertEquals("false", PlaceholderRegistry.parse(uuid, "%rc_vanished%"));
    }

    @Test
    void economyHelperPrimaryProviderIdAndPlaceholderCountsAreAccessible() {
        String provider = EconomyService.getActivePrimaryProviderId();
        assertNotNull(provider);
        assertEquals(12, EssentialsPlaceholders.getRcRegisteredCount());
        assertEquals(32, EssentialsPlaceholders.getTotalRegisteredCount());
    }
}
