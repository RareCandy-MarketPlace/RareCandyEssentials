package com.rarecandy.essentials.config;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

public final class ConnectionsConfig {

    public static final String CONNECTIONS_FILE_NAME = "connections.toml";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final AtomicReference<ConnectionsSnapshot> SNAPSHOT = new AtomicReference<>(ConnectionsSnapshot.defaults());

    private ConnectionsConfig() {
    }

    public static ConnectionsSnapshot get() {
        return SNAPSHOT.get();
    }

    public static Path resolveConnectionsFile(Path configRootDir) {
        return EssentialsConfig.resolveModDir(configRootDir).resolve(CONNECTIONS_FILE_NAME);
    }

    public static ConnectionsSnapshot load(Path configRootDir) {
        return load(configRootDir, true);
    }

    public static ConnectionsSnapshot load(Path configRootDir, boolean autoUpgrade) {
        Path baseDir = EssentialsConfig.resolveModDir(configRootDir);
        TomlConfigLoader.ensureDirectories(baseDir);
        Path file = resolveConnectionsFile(configRootDir);
        CommentedConfig cfg = TomlConfigLoader.load(
                file,
                CONNECTIONS_FILE_NAME,
                TomlConfigLoader.backupsDir(baseDir),
                java.util.Set.of(),
                List.of(),
                autoUpgrade
        );
        ConnectionsSnapshot snap = fromToml(cfg);
        SNAPSHOT.set(snap);
        return snap;
    }

    public static boolean save(Path configRootDir, ConnectionsSnapshot s) {
        if (configRootDir == null || s == null) {
            return false;
        }
        Path baseDir = EssentialsConfig.resolveModDir(configRootDir);
        TomlConfigLoader.ensureDirectories(baseDir);
        Path file = resolveConnectionsFile(configRootDir);
        CommentedConfig cfg = TomlConfigLoader.load(
                file,
                CONNECTIONS_FILE_NAME,
                TomlConfigLoader.backupsDir(baseDir)
        );
        cfg.set(List.of("discord", "bot_token"), s.botToken());
        cfg.set(List.of("discord", "chat_webhook_url"), s.chatWebhookUrl());
        cfg.set(List.of("discord", "staff_webhook_url"), s.staffWebhookUrl());
        cfg.set(List.of("discord", "moderation_webhook_url"), s.moderationWebhookUrl());
        cfg.set(List.of("database", "host"), s.dbHost());
        cfg.set(List.of("database", "port"), s.dbPort());
        cfg.set(List.of("database", "database"), s.dbDatabase());
        cfg.set(List.of("database", "username"), s.dbUsername());
        cfg.set(List.of("database", "password"), s.dbPassword());
        cfg.set(List.of("database", "jdbc_params"), s.dbJdbcParams());
        boolean ok = TomlConfigLoader.save(file, cfg);
        if (ok) {
            SNAPSHOT.set(s);
        }
        return ok;
    }

    public static List<String> migrateDiscordSecretsIfPresent(
            Path configRootDir,
            Path discordFile,
            CommentedConfig discordCfg,
            CommentedConfig preMergeDiscordCfg
    ) {
        List<String> migratedKeys = new ArrayList<>();
        if (configRootDir == null || preMergeDiscordCfg == null || discordCfg == null) {
            return migratedKeys;
        }
        String legacyToken = TomlConfigLoader.getString(preMergeDiscordCfg, List.of("connection", "bot_token"), "").trim();
        String legacyChatHook = TomlConfigLoader.getString(preMergeDiscordCfg, List.of("channels", "chat_webhook_url"), "").trim();
        String legacyStaffHook = TomlConfigLoader.getString(preMergeDiscordCfg, List.of("channels", "staff_webhook_url"), "").trim();
        String legacyModHook = TomlConfigLoader.getString(preMergeDiscordCfg, List.of("channels", "moderation_webhook_url"), "").trim();

        boolean anyLegacySecret = !legacyToken.isEmpty()
                || !legacyChatHook.isEmpty()
                || !legacyStaffHook.isEmpty()
                || !legacyModHook.isEmpty();
        if (!anyLegacySecret) {
            return migratedKeys;
        }

        ConnectionsSnapshot current = load(configRootDir, true);
        String nextToken = current.botToken();
        String nextChatHook = current.chatWebhookUrl();
        String nextStaffHook = current.staffWebhookUrl();
        String nextModHook = current.moderationWebhookUrl();

        if (!legacyToken.isEmpty()) {
            if (nextToken.isEmpty()) {
                nextToken = legacyToken;
            }
            migratedKeys.add("connection.bot_token");
        }
        if (!legacyChatHook.isEmpty()) {
            if (nextChatHook.isEmpty()) {
                nextChatHook = legacyChatHook;
            }
            migratedKeys.add("channels.chat_webhook_url");
        }
        if (!legacyStaffHook.isEmpty()) {
            if (nextStaffHook.isEmpty()) {
                nextStaffHook = legacyStaffHook;
            }
            migratedKeys.add("channels.staff_webhook_url");
        }
        if (!legacyModHook.isEmpty()) {
            if (nextModHook.isEmpty()) {
                nextModHook = legacyModHook;
            }
            migratedKeys.add("channels.moderation_webhook_url");
        }

        Path backupsDir = TomlConfigLoader.backupsDir(EssentialsConfig.resolveModDir(configRootDir));
        Path backupPath = TomlConfigLoader.backupMigrationCopy(discordFile, backupsDir);

        ConnectionsSnapshot updated = new ConnectionsSnapshot(
                nextToken,
                nextChatHook,
                nextStaffHook,
                nextModHook,
                current.dbHost(),
                current.dbPort(),
                current.dbDatabase(),
                current.dbUsername(),
                current.dbPassword(),
                current.dbJdbcParams()
        );
        save(configRootDir, updated);

        discordCfg.remove(List.of("connection", "bot_token"));
        discordCfg.remove(List.of("channels", "chat_webhook_url"));
        discordCfg.remove(List.of("channels", "staff_webhook_url"));
        discordCfg.remove(List.of("channels", "moderation_webhook_url"));
        discordCfg.setComment(List.of("connection"),
                " Bot secrets live in config/rarecandyessentials/connections.toml.\n"
                        + " NEVER share connections.toml publicly.");
        TomlConfigLoader.save(discordFile, discordCfg);

        LOGGER.info("[RareCandyEssentials] Migrated secret key(s) {} from 'config/discord.toml' into 'connections.toml' (backup: '{}').",
                migratedKeys, backupPath);
        return migratedKeys;
    }

    private static ConnectionsSnapshot fromToml(CommentedConfig cfg) {
        ConnectionsSnapshot d = ConnectionsSnapshot.defaults();
        return new ConnectionsSnapshot(
                TomlConfigLoader.getString(cfg, List.of("discord", "bot_token"), d.botToken()),
                TomlConfigLoader.getString(cfg, List.of("discord", "chat_webhook_url"), d.chatWebhookUrl()),
                TomlConfigLoader.getString(cfg, List.of("discord", "staff_webhook_url"), d.staffWebhookUrl()),
                TomlConfigLoader.getString(cfg, List.of("discord", "moderation_webhook_url"), d.moderationWebhookUrl()),
                TomlConfigLoader.getString(cfg, List.of("database", "host"), d.dbHost()),
                TomlConfigLoader.getInt(cfg, List.of("database", "port"), d.dbPort()),
                TomlConfigLoader.getString(cfg, List.of("database", "database"), d.dbDatabase()),
                TomlConfigLoader.getString(cfg, List.of("database", "username"), d.dbUsername()),
                TomlConfigLoader.getString(cfg, List.of("database", "password"), d.dbPassword()),
                TomlConfigLoader.getString(cfg, List.of("database", "jdbc_params"), d.dbJdbcParams())
        );
    }

    public record ConnectionsSnapshot(
            String botToken,
            String chatWebhookUrl,
            String staffWebhookUrl,
            String moderationWebhookUrl,
            String dbHost,
            int dbPort,
            String dbDatabase,
            String dbUsername,
            String dbPassword,
            String dbJdbcParams
    ) {
        public ConnectionsSnapshot {
            botToken = safeTrim(botToken);
            chatWebhookUrl = safeTrim(chatWebhookUrl);
            staffWebhookUrl = safeTrim(staffWebhookUrl);
            moderationWebhookUrl = safeTrim(moderationWebhookUrl);
            dbHost = safeTrim(dbHost);
            dbPort = dbPort <= 0 ? 3306 : Math.min(65535, dbPort);
            dbDatabase = safeTrim(dbDatabase);
            dbUsername = safeTrim(dbUsername);
            dbPassword = dbPassword == null ? "" : dbPassword;
            dbJdbcParams = safeTrim(dbJdbcParams);
        }

        public static ConnectionsSnapshot defaults() {
            return new ConnectionsSnapshot("", "", "", "", "", 3306, "", "", "", "");
        }

        public ConnectionsSnapshot withDiscordSecrets(
                String nextBotToken,
                String nextChatWebhookUrl,
                String nextStaffWebhookUrl,
                String nextModerationWebhookUrl
        ) {
            return new ConnectionsSnapshot(
                    nextBotToken,
                    nextChatWebhookUrl,
                    nextStaffWebhookUrl,
                    nextModerationWebhookUrl,
                    dbHost,
                    dbPort,
                    dbDatabase,
                    dbUsername,
                    dbPassword,
                    dbJdbcParams
            );
        }

        private static String safeTrim(String value) {
            return value == null ? "" : value.trim();
        }
    }
}
