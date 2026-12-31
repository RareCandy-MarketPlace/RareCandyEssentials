package com.rarecandy.essentials;

import com.rarecandy.essentials.config.EssentialsExtraConfig;
import com.rarecandy.essentials.config.LiteBansExtraConfig;
import com.rarecandy.essentials.moderation.PunishmentType;
import com.rarecandy.essentials.service.ChatFilterService;
import com.rarecandy.essentials.service.FreezeService;
import com.rarecandy.essentials.service.StaffNotesAndExtrasService;
import com.rarecandy.essentials.storage.StoredLocation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ParityEnhancementsTest {

    @Test
    void chatFilterEvaluatesLinksIpsCapsRepeatsAndWords() {
        UUID player = UUID.randomUUID();
        LiteBansExtraConfig.Snapshot enabled = new LiteBansExtraConfig.Snapshot(
                true, true, 0, "", false, 5,
                true, true, true, true, 3, 70, 8,
                List.of("badword"), List.of("rarecandymc.com"),
                false, "", 3000
        );

        assertFalse(ChatFilterService.evaluate(player, "hello everyone", 1000L, enabled, null).blocked());
        assertTrue(ChatFilterService.evaluate(player, "hello everyone", 2000L, enabled,
                new ChatFilterService.LastMessage("hello everyone", 1000L)).blocked());
        assertFalse(ChatFilterService.evaluate(player, "hello everyone", 5000L, enabled,
                new ChatFilterService.LastMessage("hello everyone", 1000L)).blocked());
        assertTrue(ChatFilterService.evaluate(player, "join 123.45.67.89 now", 1000L, enabled, null).blocked());
        assertTrue(ChatFilterService.evaluate(player, "visit evil-site.net", 1000L, enabled, null).blocked());
        assertFalse(ChatFilterService.evaluate(player, "visit play.rarecandymc.com", 1000L, enabled, null).blocked());
        assertTrue(ChatFilterService.evaluate(player, "STOP SHOUTING RIGHT NOW", 1000L, enabled, null).blocked());
        assertTrue(ChatFilterService.evaluate(player, "this has a badword inside", 1000L, enabled, null).blocked());
    }

    @Test
    void matchesHistoryFiltersAndEvidenceUrls() {
        long now = 10_000L;
        assertTrue(StaffNotesAndExtrasService.matchesHistoryFilter(PunishmentType.BAN, true, 0L, now, "bans"));
        assertFalse(StaffNotesAndExtrasService.matchesHistoryFilter(PunishmentType.MUTE, true, 0L, now, "bans"));
        assertTrue(StaffNotesAndExtrasService.matchesHistoryFilter(PunishmentType.TEMPMUTE, true, 20_000L, now, "active"));
        assertFalse(StaffNotesAndExtrasService.matchesHistoryFilter(PunishmentType.TEMPMUTE, true, 5_000L, now, "active"));
        assertTrue(StaffNotesAndExtrasService.matchesHistoryFilter(PunishmentType.WARN, false, 0L, now, "warns"));
        assertTrue(StaffNotesAndExtrasService.matchesHistoryFilter(PunishmentType.KICK, false, 0L, now, "kicks"));

        assertTrue(StaffNotesAndExtrasService.isValidEvidenceUrl("https://imgur.com/abc123"));
        assertTrue(StaffNotesAndExtrasService.isValidEvidenceUrl("http://example.com/proof.png"));
        assertFalse(StaffNotesAndExtrasService.isValidEvidenceUrl("javascript:alert(1)"));
        assertFalse(StaffNotesAndExtrasService.isValidEvidenceUrl(""));
    }

    @Test
    void freezeTracksMovementAndAllowedCommands() {
        UUID uuid = UUID.randomUUID();
        StoredLocation anchor = new StoredLocation("minecraft:overworld", 10.0, 64.0, 10.0, 0.0f, 0.0f);
        StoredLocation tiny = new StoredLocation("minecraft:overworld", 10.1, 64.0, 10.1, 0.0f, 0.0f);
        StoredLocation moved = new StoredLocation("minecraft:overworld", 12.0, 64.0, 10.0, 0.0f, 0.0f);
        StoredLocation otherWorld = new StoredLocation("minecraft:the_nether", 10.0, 64.0, 10.0, 0.0f, 0.0f);

        FreezeService.clearAll();
        FreezeService.freeze(uuid, anchor);
        assertTrue(FreezeService.isFrozen(uuid));
        assertFalse(FreezeService.hasMovedFromAnchor(anchor, tiny, 0.25));
        assertTrue(FreezeService.hasMovedFromAnchor(anchor, moved, 0.25));
        assertTrue(FreezeService.hasMovedFromAnchor(anchor, otherWorld, 0.25));
        assertTrue(FreezeService.isCommandAllowedWhileFrozen("/helpop stuck"));
        assertTrue(FreezeService.isCommandAllowedWhileFrozen("/rarecandyessentials:rules"));
        assertFalse(FreezeService.isCommandAllowedWhileFrozen("/home"));
        assertTrue(FreezeService.unfreeze(uuid));
        assertFalse(FreezeService.isFrozen(uuid));
    }

    @Test
    void antiBuildSnapshotMatchesBlockedIdsCaseInsensitively() {
        EssentialsExtraConfig.Snapshot snap = new EssentialsExtraConfig.Snapshot(
                true,
                Set.of("minecraft:spawner"),
                Set.of("minecraft:tnt"),
                Set.of("minecraft:lava_bucket"),
                true
        );
        assertTrue(snap.isBreakBlocked("MINECRAFT:SPAWNER"));
        assertFalse(snap.isBreakBlocked("minecraft:stone"));
        assertTrue(snap.isPlaceBlocked("minecraft:tnt"));
        assertTrue(snap.isUseBlocked("minecraft:lava_bucket"));
        assertTrue(snap.blockPvp());

        EssentialsExtraConfig.Snapshot off = EssentialsExtraConfig.Snapshot.defaults();
        assertFalse(off.antiBuildEnabled());
        assertFalse(off.isBreakBlocked("minecraft:spawner"));
    }

    @Test
    void shadowMuteExpiresProperly() {
        UUID uuid = UUID.randomUUID();
        StaffNotesAndExtrasService.clearAll();
        StaffNotesAndExtrasService.setShadowMute(uuid, "Mod", "spam", 5000L, 1000L);
        assertTrue(StaffNotesAndExtrasService.getActiveShadowMute(uuid, 3000L).isPresent());
        assertTrue(StaffNotesAndExtrasService.getActiveShadowMute(uuid, 6000L).isEmpty());
        StaffNotesAndExtrasService.clearAll();
    }
}
