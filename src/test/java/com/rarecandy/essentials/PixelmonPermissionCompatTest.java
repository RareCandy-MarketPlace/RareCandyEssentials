package com.rarecandy.essentials;

import com.rarecandy.essentials.permission.PixelmonPermissionCompat;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PixelmonPermissionCompatTest {

    @Test
    void registersMissingPixelmonNodesWithoutOverwritingExistingAndIsIdempotent() {
        assertTrue(PixelmonPermissionCompat.MISSING_PIXELMON_NODES.contains("pixelmon.command.teraorb.other"));
        assertTrue(PixelmonPermissionCompat.MISSING_PIXELMON_NODES.contains("pixelmon.command.givemoney.other"));
        assertTrue(PixelmonPermissionCompat.MISSING_PIXELMON_NODES.contains("pixelmon.command.lightdrain.other"));
        assertTrue(PixelmonPermissionCompat.MISSING_PIXELMON_NODES.contains("pixelmon.command.pokerestart.other"));

        PermissionNode<Boolean> existingTera = PixelmonPermissionCompat.createDefaultOp2Node("pixelmon.command.teraorb.other");
        Map<String, PermissionNode<Boolean>> map = new HashMap<>();
        map.put("pixelmon.command.teraorb.other", existingTera);

        int firstAdded = PixelmonPermissionCompat.registerMissingInMap(map, PixelmonPermissionCompat.MISSING_PIXELMON_NODES);
        assertEquals(3, firstAdded);
        assertEquals(4, map.size());
        assertSame(existingTera, map.get("pixelmon.command.teraorb.other"));

        int secondAdded = PixelmonPermissionCompat.registerMissingInMap(map, PixelmonPermissionCompat.MISSING_PIXELMON_NODES);
        assertEquals(0, secondAdded);
    }

    @Test
    void skipsDuplicatesWhenComputingNodesToRegister() {
        List<String> missing = PixelmonPermissionCompat.computeMissingNodeNames(
                List.of("pixelmon.command.teraorb.other", "pixelmon.command.teraorb.other", "pixelmon.command.givemoney.other"),
                Set.of("pixelmon.command.teraorb.other")
        );
        assertEquals(List.of("pixelmon.command.givemoney.other"), missing);
    }
}
