package com.rarecandy.essentials;

import com.rarecandy.essentials.config.DiscordConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TomlConfigLoaderMigrationTest {

    @Test
    void backsUpAndPrunesDeprecatedDiscordConsoleKeysWhilePreservingSecrets(@TempDir Path tempDir) throws Exception {
        Path file = DiscordConfig.resolveDiscordFile(tempDir);
        Files.createDirectories(file.getParent());
        String legacy = "config_version = 1\n\n"
                + "[connection]\n"
                + "enabled = true\n"
                + "bot_token = \"SUPER_SECRET_BOT_TOKEN\"\n"
                + "guild_id = \"444555666\"\n\n"
                + "[channels]\n"
                + "chat_channel_id = \"100100\"\n"
                + "staff_chat_channel_id = \"200200\"\n"
                + "console_channel_id = \"300300\"\n"
                + "moderation_channel_id = \"400400\"\n"
                + "link_channel_id = \"500500\"\n\n"
                + "[chat_and_commands]\n"
                + "mc_to_discord_bot_format = \"[MC] {displayname}: {message}\"\n\n"
                + "[console_commands]\n"
                + "enabled = true\n"
                + "prefix = \"!p\"\n"
                + "allowed_role_ids = [\"999888777\"]\n"
                + "blocked_commands = [\"stop\", \"/ban\"]\n\n"
                + "[console_commands.role_permissions]\n"
                + "\"111222333\" = [\"kick\", \"whois\"]\n";
        Files.writeString(file, legacy, StandardCharsets.UTF_8);

        DiscordConfig.DiscordSnapshot snap = DiscordConfig.load(tempDir);
        assertEquals("SUPER_SECRET_BOT_TOKEN", snap.botToken());
        assertEquals("444555666", snap.guildId());
        assertEquals("100100", snap.chatChannelId());
        assertEquals("200200", snap.staffChatChannelId());
        assertEquals("300300", snap.consoleChannelId());
        assertEquals("400400", snap.moderationChannelId());
        assertEquals("500500", snap.linkChannelId());
        assertEquals("[MC] {displayname}: {message}", snap.mcToDiscordBotFormat());
        assertEquals("!p", snap.consoleCommandsPrefix());
        assertEquals(List.of("kick", "whois"), snap.consoleCommandsRolePermissions().get("111222333"));
        assertEquals(List.of("stop", "ban"), snap.consoleCommandsGlobalBlockedCommands());
        assertEquals(660, snap.channelTopicIntervalSeconds());

        String migrated = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(migrated.contains("config_version = 3"));
        assertFalse(migrated.contains("allowed_role_ids"));
        assertFalse(migrated.contains("\nblocked_commands ="));
        assertTrue(migrated.contains("global_blocked_commands"));
        assertFalse(migrated.contains("SUPER_SECRET_BOT_TOKEN"));
        assertTrue(migrated.contains("100100"));
        assertTrue(migrated.contains("111222333"));

        String connectionsText = Files.readString(
                tempDir.resolve("rarecandyessentials").resolve("connections.toml"), StandardCharsets.UTF_8);
        assertTrue(connectionsText.contains("SUPER_SECRET_BOT_TOKEN"));

        Path backupsDir = tempDir.resolve("rarecandyessentials").resolve("backups");
        assertTrue(Files.isDirectory(backupsDir));
        try (Stream<Path> stream = Files.list(backupsDir)) {
            List<Path> backups = stream.toList();
            assertFalse(backups.isEmpty());
            assertTrue(backups.stream().allMatch(p -> {
                String n = p.getFileName().toString();
                return n.startsWith("discord.toml.pre-migration-") && n.endsWith(".bak");
            }));
            assertTrue(backups.stream().anyMatch(p -> {
                try {
                    String body = Files.readString(p, StandardCharsets.UTF_8);
                    return body.contains("allowed_role_ids") && body.contains("SUPER_SECRET_BOT_TOKEN");
                } catch (Exception ex) {
                    return false;
                }
            }));
        }
    }

    @Test
    void doesNotCreateBackupWhenNoDeprecatedKeysExist(@TempDir Path tempDir) throws Exception {
        DiscordConfig.load(tempDir);
        Path backupsDir = tempDir.resolve("rarecandyessentials").resolve("backups");
        if (Files.exists(backupsDir)) {
            try (Stream<Path> stream = Files.list(backupsDir)) {
                assertEquals(0, stream.count());
            }
        }
    }
}
