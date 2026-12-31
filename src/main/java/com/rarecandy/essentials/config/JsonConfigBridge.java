package com.rarecandy.essentials.config;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import com.mojang.logging.LogUtils;
import com.rarecandy.rarecandyapi.config.JsonConfigHelper;
import org.slf4j.Logger;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class JsonConfigBridge {

    private static final Logger LOGGER = LogUtils.getLogger();

    private JsonConfigBridge() {
    }

    public static Path legacyTomlSibling(Path jsonFile) {
        if (jsonFile == null) {
            return null;
        }
        String name = jsonFile.getFileName().toString();
        if (name.endsWith(".json")) {
            return jsonFile.resolveSibling(name.substring(0, name.length() - ".json".length()) + ".toml");
        }
        return jsonFile;
    }

    @SuppressWarnings("unchecked")
    public static CommentedConfig loadJsonOrMigrate(
            Path jsonFile,
            String defaultResourcePath,
            Path backupsDir,
            Set<String> skipMergeSections,
            List<String> deprecatedPaths,
            boolean automaticUpgrade
    ) {
        String resourceText = TomlConfigLoader.readDefaultResource(defaultResourcePath);
        CommentedConfig defaults = TomlConfigLoader.parseString(resourceText, defaultResourcePath + " (bundled default)");
        Map<String, Object> defaultMap = toOrderedMap(defaults);

        if (!Files.exists(jsonFile)) {
            Path legacyToml = legacyTomlSibling(jsonFile);
            if (legacyToml != null && !legacyToml.equals(jsonFile) && Files.isRegularFile(legacyToml)) {
                try {
                    String tomlText = Files.readString(legacyToml, StandardCharsets.UTF_8);
                    if (!tomlText.isBlank()) {
                        CommentedConfig migrated = TomlConfigLoader.parseString(tomlText, legacyToml.toString());
                        Map<String, Object> migratedMap = toOrderedMap(migrated);
                        JsonConfigHelper.save(jsonFile, migratedMap);
                        LOGGER.info("[RareCandyEssentials] Migrated legacy '{}' to '{}' (original TOML left intact as backup).",
                                legacyToml.getFileName(), jsonFile.getFileName());
                        if (!automaticUpgrade) {
                            return migrated;
                        }
                        return upgradeAndPersistIfNeeded(jsonFile, migrated, defaults, backupsDir, skipMergeSections, deprecatedPaths);
                    }
                } catch (Exception ex) {
                    LOGGER.error("[RareCandyEssentials] Failed migrating legacy TOML '{}' to JSON: {}. Writing defaults to '{}'.",
                            legacyToml, ex.getMessage(), jsonFile);
                    TomlConfigLoader.backupCorruptFile(legacyToml, backupsDir);
                }
            }
            JsonConfigHelper.save(jsonFile, defaultMap);
            return defaults;
        }

        LinkedHashMap<String, Object> loadedMap = JsonConfigHelper.loadOrCreate(
                jsonFile,
                LinkedHashMap.class,
                () -> new LinkedHashMap<>(defaultMap)
        );
        if (loadedMap == null || loadedMap.isEmpty()) {
            JsonConfigHelper.save(jsonFile, defaultMap);
            return defaults;
        }
        CommentedConfig working = toCommentedConfig(loadedMap);
        if (!automaticUpgrade) {
            return working;
        }
        return upgradeAndPersistIfNeeded(jsonFile, working, defaults, backupsDir, skipMergeSections, deprecatedPaths);
    }

    private static CommentedConfig upgradeAndPersistIfNeeded(
            Path jsonFile,
            CommentedConfig working,
            CommentedConfig defaults,
            Path backupsDir,
            Set<String> skipMergeSections,
            List<String> deprecatedPaths
    ) {
        List<String> prunedKeys = TomlConfigLoader.findPresentPaths(working, deprecatedPaths);
        boolean needsMigration = !prunedKeys.isEmpty();
        boolean changed = TomlConfigLoader.mergeMissingDefaults(working, defaults, new ArrayList<>(), skipMergeSections);
        int targetVersion = TomlConfigLoader.getInt(defaults, List.of("config_version"), 1);
        int currentVersion = TomlConfigLoader.getInt(working, List.of("config_version"), 0);
        boolean versionChanged = currentVersion < targetVersion;
        if (needsMigration || changed || versionChanged) {
            Path backupPath = TomlConfigLoader.backupMigrationCopy(jsonFile, backupsDir);
            if (needsMigration) {
                for (String dotted : prunedKeys) {
                    TomlConfigLoader.removeDottedPath(working, dotted);
                }
                LOGGER.info("[RareCandyEssentials] Pruned deprecated key(s) {} from '{}' (backup: '{}').",
                        prunedKeys, jsonFile.getFileName(), backupPath);
            }
            if (versionChanged) {
                working.set(List.of("config_version"), targetVersion);
            }
            saveJson(jsonFile, working);
            if (changed) {
                LOGGER.info("[RareCandyEssentials] Merged new default keys into '{}' (backup: '{}').",
                        jsonFile.getFileName(), backupPath);
            }
        }
        return working;
    }

    public static boolean saveJson(Path jsonFile, UnmodifiableConfig config) {
        if (jsonFile == null || config == null) {
            return false;
        }
        Map<String, Object> map = toOrderedMap(config);
        return JsonConfigHelper.save(jsonFile, map);
    }

    @SuppressWarnings("unchecked")
    public static CommentedConfig readJsonFile(Path jsonFile) {
        if (jsonFile == null || !Files.exists(jsonFile)) {
            return null;
        }
        LinkedHashMap<String, Object> loaded = JsonConfigHelper.loadOrCreate(jsonFile, LinkedHashMap.class, LinkedHashMap::new);
        return toCommentedConfig(loaded);
    }

    public static Map<String, Object> toOrderedMap(UnmodifiableConfig config) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (config == null) {
            return out;
        }
        for (UnmodifiableConfig.Entry entry : config.entrySet()) {
            out.put(entry.getKey(), toJsonValue(entry.getValue()));
        }
        return out;
    }

    private static Object toJsonValue(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof UnmodifiableConfig sub) {
            return toOrderedMap(sub);
        }
        if (value instanceof Map<?, ?> rawMap) {
            Map<String, Object> copy = new LinkedHashMap<>();
            for (Map.Entry<?, ?> entry : rawMap.entrySet()) {
                if (entry.getKey() != null) {
                    copy.put(String.valueOf(entry.getKey()), toJsonValue(entry.getValue()));
                }
            }
            return copy;
        }
        if (value instanceof List<?> list) {
            List<Object> copy = new ArrayList<>(list.size());
            for (Object item : list) {
                copy.add(toJsonValue(item));
            }
            return copy;
        }
        return value;
    }

    public static CommentedConfig toCommentedConfig(Map<?, ?> map) {
        CommentedConfig cfg = TomlConfigLoader.newOrderedConfig();
        if (map == null) {
            return cfg;
        }
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (entry.getKey() == null) {
                continue;
            }
            String key = String.valueOf(entry.getKey());
            Object converted = toConfigValue(entry.getValue());
            if (converted != null) {
                cfg.set(List.of(key), converted);
            }
        }
        return cfg;
    }

    private static Object toConfigValue(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Map<?, ?> sub) {
            return toCommentedConfig(sub);
        }
        if (value instanceof List<?> list) {
            List<Object> out = new ArrayList<>(list.size());
            for (Object item : list) {
                Object converted = toConfigValue(item);
                if (converted != null) {
                    out.add(converted);
                }
            }
            return out;
        }
        if (value instanceof Double d && Double.isFinite(d) && d == Math.rint(d)
                && d >= Long.MIN_VALUE && d <= Long.MAX_VALUE) {
            long asLong = d.longValue();
            if (asLong >= Integer.MIN_VALUE && asLong <= Integer.MAX_VALUE) {
                return (int) asLong;
            }
            return asLong;
        }
        return value;
    }
}
