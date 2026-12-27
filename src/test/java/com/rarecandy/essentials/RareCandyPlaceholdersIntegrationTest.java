package com.rarecandy.essentials;

import com.rarecandy.essentials.discord.DiscordBridgeService;
import com.rarecandy.essentials.placeholder.EssentialsPlaceholders;
import com.rarecandy.essentials.service.AfkService;
import com.rarecandy.essentials.service.HomeService;
import com.rarecandy.essentials.service.NicknameService;
import com.rarecandy.essentials.service.VanishService;
import com.rarecandy.essentials.storage.EssentialsDatabase;
import com.rarecandy.essentials.storage.UserData;
import com.rarecandy.essentials.storage.UserRepository;
import com.rarecandy.rarecandyapi.economy.EconomyHelper;
import com.rarecandy.rarecandyapi.placeholder.RareCandyPlaceholders;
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
        DiscordBridgeService.seedCachedTotalJoinedUsersForTest(0);
    }

    @Test
    void registersAndResolvesAllSixEssentialsRcPlaceholdersWithoutBlockingDb() {
        EssentialsPlaceholders.registerRareCandyPlaceholders();
        for (String id : EssentialsPlaceholders.RC_PLACEHOLDER_IDS) {
            assertTrue(RareCandyPlaceholders.listRegisteredIds().contains("%" + id + "%"),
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
        DiscordBridgeService.seedCachedTotalJoinedUsersForTest(321);

        assertEquals("~ChampionAsh", RareCandyPlaceholders.parse(uuid, "%rc_nickname%"));
        assertFalse(RareCandyPlaceholders.parse(uuid, "%rc_afk%").isBlank());
        assertEquals("true", RareCandyPlaceholders.parse(uuid, "%rc_vanished%"));
        assertEquals("0", RareCandyPlaceholders.parse(uuid, "%rc_homes%"));
        assertFalse(RareCandyPlaceholders.parse(uuid, "%rc_playtime%").isBlank());
        assertEquals("321", RareCandyPlaceholders.parse((UUID) null, "%rc_total_joined%"));

        AfkService.setAfk(uuid, false, null, now + 1000L);
        VanishService.putLocal(uuid, false);
        assertEquals("", RareCandyPlaceholders.parse(uuid, "%rc_afk%"));
        assertEquals("false", RareCandyPlaceholders.parse(uuid, "%rc_vanished%"));
    }

    @Test
    void resolvesRcPlaceholdersInsideDiscordTopicAndEmbedFormattingWithoutBreakingBraces() {
        EssentialsPlaceholders.registerRareCandyPlaceholders();
        DiscordBridgeService.seedCachedTotalJoinedUsersForTest(450);

        String topic = DiscordBridgeService.formatTopicTemplate(
                "Online: {online}/{max} | TPS: {tps} | Joined: {total_joined_server} | RC: %rc_total_joined%",
                8, 50, "19.9", "1h 10m", 450L
        );
        assertEquals("Online: 8/50 | TPS: 19.9 | Joined: 450 | RC: 450", topic);

        String presence = DiscordBridgeService.formatPresenceTemplate(
                "{online}/{max} | %rc_total_joined% unique",
                8, 50, 450L
        );
        assertEquals("8/50 | 450 unique", presence);

        UUID uuid = UUID.randomUUID();
        NicknameService.applyLoadedProfile(new EssentialsDatabase.SocialProfile(uuid, "&aMisty", true, false, System.currentTimeMillis()));
        String embedTitle = DiscordBridgeService.resolveDiscordPlaceholders(
                uuid, "%rc_nickname% joined the server! (total=%rc_total_joined%)");
        assertTrue(embedTitle.contains("Misty joined the server! (total=450)"));
    }

    @Test
    void economyHelperPrimaryProviderIdAndPlaceholderCountsAreAccessible() {
        String provider = EconomyHelper.getActivePrimaryProviderId();
        assertNotNull(provider);
        assertEquals(14, EssentialsPlaceholders.getRcRegisteredCount());
        assertTrue(EssentialsPlaceholders.getTotalRegisteredCount() >= 35);
    }
}
