package com.rarecandy.essentials.permission;

import com.mojang.logging.LogUtils;
import com.rarecandy.essentials.config.EssentialsConfig;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;
import org.slf4j.Logger;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

public final class PixelmonPermissionCompat {

    public static final String PIXELMON_MOD_ID = "pixelmon";
    public static final List<String> MISSING_PIXELMON_NODES = List.of(
            "pixelmon.command.givemoney.other",
            "pixelmon.command.lightdrain.other",
            "pixelmon.command.pokerestart.other",
            "pixelmon.command.teraorb.other"
    );

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String PLAYER_HELPER_CLASS = "com.pixelmonmod.pixelmon.api.util.helpers.PlayerHelper";
    private static final String PERMISSION_NODES_FIELD = "PERMISSION_NODES";
    private static final AtomicBoolean LOGGED_COMPAT_SUMMARY = new AtomicBoolean(false);

    private PixelmonPermissionCompat() {
    }

    public static List<String> computeMissingNodeNames(
            Collection<String> candidateNodes,
            Set<String> existingNames
    ) {
        if (candidateNodes == null || candidateNodes.isEmpty()) {
            return List.of();
        }
        Set<String> present = existingNames != null ? existingNames : Set.of();
        List<String> missing = new ArrayList<>();
        for (String node : candidateNodes) {
            if (node == null || node.isBlank() || present.contains(node) || missing.contains(node)) {
                continue;
            }
            missing.add(node);
        }
        return Collections.unmodifiableList(missing);
    }

    public static PermissionNode<Boolean> createDefaultOp2Node(String fullNode) {
        int dot = fullNode.indexOf('.');
        String modId = dot > 0 ? fullNode.substring(0, dot) : PIXELMON_MOD_ID;
        String nodePath = dot > 0 ? fullNode.substring(dot + 1) : fullNode;
        return new PermissionNode<>(
                modId,
                nodePath,
                PermissionTypes.BOOLEAN,
                (player, playerUuid, context) -> player != null && player.hasPermissions(2)
        );
    }

    public static int registerMissingInMap(
            Map<String, PermissionNode<Boolean>> map,
            Collection<String> candidateNodes
    ) {
        if (map == null || candidateNodes == null || candidateNodes.isEmpty()) {
            return 0;
        }
        int added = 0;
        for (String fullNode : computeMissingNodeNames(candidateNodes, map.keySet())) {
            map.put(fullNode, createDefaultOp2Node(fullNode));
            added++;
        }
        return added;
    }

    public static void ensurePixelmonMapPopulated() {
        if (!isEnabled()) {
            return;
        }
        Map<String, PermissionNode<Boolean>> map = resolvePixelmonPermissionMap();
        if (map == null) {
            return;
        }
        int added = registerMissingInMap(map, MISSING_PIXELMON_NODES);
        if (added > 0) {
            LOGGER.info("[RareCandyEssentials] Inserted {} missing Pixelmon permission node(s) into PlayerHelper map: {}",
                    added, MISSING_PIXELMON_NODES);
        }
    }

    public static void onGatherNodes(PermissionGatherEvent.Nodes event) {
        if (event == null || !isEnabled()) {
            return;
        }
        Map<String, PermissionNode<Boolean>> map = resolvePixelmonPermissionMap();
        if (map != null) {
            registerMissingInMap(map, MISSING_PIXELMON_NODES);
        }
        Set<String> existingNames = new HashSet<>();
        for (PermissionNode<?> node : event.getNodes()) {
            if (node != null && node.getNodeName() != null) {
                existingNames.add(node.getNodeName());
            }
        }
        List<String> toAdd = computeMissingNodeNames(MISSING_PIXELMON_NODES, existingNames);
        if (toAdd.isEmpty()) {
            return;
        }
        List<PermissionNode<Boolean>> nodes = new ArrayList<>();
        for (String fullNode : toAdd) {
            PermissionNode<Boolean> node = map != null ? map.get(fullNode) : null;
            if (node == null) {
                node = createDefaultOp2Node(fullNode);
            }
            nodes.add(node);
        }
        event.addNodes(nodes.toArray(new PermissionNode<?>[0]));
        if (LOGGED_COMPAT_SUMMARY.compareAndSet(false, true)) {
            LOGGER.info("[RareCandyEssentials] Registered {} missing Pixelmon 9.4.4 permission node(s): {}",
                    nodes.size(), toAdd);
        }
    }

    public static void resetLogFlagForReload() {
        LOGGED_COMPAT_SUMMARY.set(false);
    }

    private static boolean isEnabled() {
        if (!EssentialsConfig.get().fixPixelmonMissingPermissionNodes()) {
            return false;
        }
        try {
            ModList modList = ModList.get();
            return modList != null && modList.isLoaded(PIXELMON_MOD_ID);
        } catch (Throwable ex) {
            LOGGER.debug("[RareCandyEssentials] Could not check Pixelmon load state: {}", ex.getMessage());
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, PermissionNode<Boolean>> resolvePixelmonPermissionMap() {
        try {
            Class<?> helperClass = Class.forName(PLAYER_HELPER_CLASS);
            Field field = helperClass.getDeclaredField(PERMISSION_NODES_FIELD);
            field.setAccessible(true);
            Object value = field.get(null);
            if (value instanceof Map<?, ?> rawMap) {
                return (Map<String, PermissionNode<Boolean>>) rawMap;
            }
            LOGGER.warn("[RareCandyEssentials] Pixelmon PlayerHelper.PERMISSION_NODES had unexpected type.");
            return null;
        } catch (ClassNotFoundException ex) {
            LOGGER.debug("[RareCandyEssentials] Pixelmon PlayerHelper not present on classpath.");
            return null;
        } catch (Throwable ex) {
            LOGGER.warn("[RareCandyEssentials] Could not access Pixelmon PlayerHelper.PERMISSION_NODES: {}",
                    ex.getMessage());
            return null;
        }
    }
}
