package com.rarecandy.essentials;

import com.rarecandy.essentials.config.EssentialsConfig;
import com.rarecandy.essentials.permission.EssentialsPermissions;
import com.rarecandy.essentials.service.InventoryInspectionService;
import com.rarecandy.essentials.service.JailService;
import com.rarecandy.essentials.service.VanishService;
import com.rarecandy.essentials.storage.StoredLocation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VanishAndJailPolicyTest {

    @Test
    void evaluatesVanishVisibilityForNormalAndSeeingPlayers() {
        UUID staff = UUID.randomUUID();
        UUID viewer = UUID.randomUUID();

        assertTrue(VanishService.canSee(false, viewer, staff, false));
        assertFalse(VanishService.canSee(false, viewer, staff, true));
        assertTrue(VanishService.canSee(true, viewer, staff, true));
        assertTrue(VanishService.canSee(false, staff, staff, true));

        assertTrue(VanishService.shouldShowTransparentGhost(false, staff, staff, true));
        assertTrue(VanishService.shouldShowTransparentGhost(true, viewer, staff, true));
        assertFalse(VanishService.shouldShowTransparentGhost(false, viewer, staff, true));
        assertFalse(VanishService.shouldShowTransparentGhost(true, viewer, staff, false));

        VanishService.clearAll();
        assertFalse(VanishService.shouldBlockWorldAction(staff));
        VanishService.putLocal(staff, true);
        assertTrue(VanishService.shouldBlockWorldAction(staff));
        assertTrue(VanishService.toggleInteract(staff));
        assertFalse(VanishService.shouldBlockWorldAction(staff));
        assertFalse(VanishService.toggleInteract(staff));
        assertTrue(VanishService.shouldBlockWorldAction(staff));
        VanishService.unloadPlayer(staff);
        assertTrue(VanishService.isVanished(staff));
        assertFalse(VanishService.canInteract(staff));
        VanishService.clearAll();
        assertFalse(VanishService.shouldBlockWorldAction(staff));

        assertTrue(VanishService.canSeeWithLevels(true, 10, 5, true, viewer, staff, true));
        assertFalse(VanishService.canSeeWithLevels(true, 3, 5, true, viewer, staff, true));
        assertTrue(VanishService.canSeeWithLevels(true, 3, 5, false, viewer, staff, true));
        assertFalse(VanishService.canSeeWithLevels(false, 100, 1, true, viewer, staff, true));

        assertTrue(VanishService.shouldTriggerSilentSleepSkip(true, 2, 1, 50));
        assertFalse(VanishService.shouldTriggerSilentSleepSkip(true, 3, 1, 50));
        assertFalse(VanishService.shouldTriggerSilentSleepSkip(false, 1, 1, 50));

        assertEquals(1, VanishService.resolveContainerRows(5));
        assertEquals(3, VanishService.resolveContainerRows(27));
        assertEquals(6, VanishService.resolveContainerRows(54));
    }

    @Test
    void evaluatesJailEscapeRadiusAndAllowedCommands() {
        StoredLocation jail = new StoredLocation("minecraft:overworld", 0.0, 64.0, 0.0, 0.0f, 0.0f);
        StoredLocation inside = new StoredLocation("minecraft:overworld", 5.0, 64.0, 4.0, 0.0f, 0.0f);
        StoredLocation outside = new StoredLocation("minecraft:overworld", 10.0, 64.0, 0.0, 0.0f, 0.0f);
        StoredLocation otherWorld = new StoredLocation("minecraft:the_nether", 0.0, 64.0, 0.0, 0.0f, 0.0f);

        assertFalse(JailService.hasEscapedJail(jail, inside, 8.0));
        assertTrue(JailService.hasEscapedJail(jail, outside, 8.0));
        assertTrue(JailService.hasEscapedJail(jail, otherWorld, 8.0));

        assertTrue(JailService.isCommandAllowedInJail("/helpop stuck", EssentialsConfig.DEFAULT_JAIL_ALLOWED_COMMANDS));
        assertTrue(JailService.isCommandAllowedInJail("/rarecandyessentials:rules", EssentialsConfig.DEFAULT_JAIL_ALLOWED_COMMANDS));
        assertFalse(JailService.isCommandAllowedInJail("/home", EssentialsConfig.DEFAULT_JAIL_ALLOWED_COMMANDS));
        assertFalse(JailService.isCommandAllowedInJail("/spawn", EssentialsConfig.DEFAULT_JAIL_ALLOWED_COMMANDS));

        String encoded = JailService.encodeExtraData("CellA", inside);
        JailService.DecodedExtra decoded = JailService.decodeExtraData(encoded);
        assertEquals("cella", decoded.jailName());
        assertEquals(inside, decoded.returnLocation());
    }

    @Test
    void parsesSudoChatPrefixCorrectly() {
        assertTrue(InventoryInspectionService.isSudoChat("c:hello world"));
        assertEquals("hello world", InventoryInspectionService.stripSudoChatPrefix("c:hello world"));
        assertFalse(InventoryInspectionService.isSudoChat("/spawn"));
        assertEquals("/spawn", InventoryInspectionService.stripSudoChatPrefix("/spawn"));
    }

    @Test
    void rejectsWildcardsForExplicitVanishJoinOptIn() {
        Map<String, Boolean> wildcardOnly = Map.of(
                "*", true,
                "rarecandyessentials.*", true,
                "rarecandyessentials.vanish.*", true
        );
        assertFalse(EssentialsPermissions.matchesExplicitPermissionMap(wildcardOnly, EssentialsPermissions.VANISH_JOIN));

        Map<String, Boolean> explicitFalse = Map.of(
                "*", true,
                "rarecandyessentials.vanish.join", false
        );
        assertFalse(EssentialsPermissions.matchesExplicitPermissionMap(explicitFalse, EssentialsPermissions.VANISH_JOIN));

        Map<String, Boolean> explicitTrue = Map.of(
                "RareCandyEssentials.Vanish.Join", true
        );
        assertTrue(EssentialsPermissions.matchesExplicitPermissionMap(explicitTrue, EssentialsPermissions.VANISH_JOIN));
        assertFalse(EssentialsPermissions.matchesExplicitPermissionMap(null, EssentialsPermissions.VANISH_JOIN));
    }

    @Test
    void collectsRootAndPassengerIdsAndBuildsJoinNotices() {
        assertArrayEquals(new int[]{42}, VanishService.toEntityIdArray(42, List.of()));
        assertArrayEquals(new int[]{42, 99, 100}, VanishService.toEntityIdArray(42, List.of(99, 42, 100, 99)));
        assertTrue(VanishService.buildJoinVanishNotice(true).contains("/vanish off"));
        assertTrue(VanishService.buildJoinVanishNotice(false).contains("/vanish off"));
        assertTrue(VanishService.buildJoinVanishNotice(true).toLowerCase().contains("rejoined"));
        assertTrue(VanishService.buildJoinVanishNotice(false).toLowerCase().contains("auto-vanish"));
        assertTrue(VanishService.shouldClearInvisibilityOnLogout(false));
        assertFalse(VanishService.shouldClearInvisibilityOnLogout(true));
    }
}
