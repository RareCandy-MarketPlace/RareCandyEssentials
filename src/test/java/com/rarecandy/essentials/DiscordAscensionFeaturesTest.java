package com.rarecandy.essentials;

import com.rarecandy.essentials.config.ConnectionsConfig;
import com.rarecandy.essentials.config.DiscordConfig;
import com.rarecandy.essentials.discord.DiscordAvatarResolver;
import com.rarecandy.essentials.discord.DiscordBridgeService;
import com.rarecandy.essentials.discord.DiscordColorParser;
import com.rarecandy.essentials.discord.DiscordExceptionDeduplicator;
import com.rarecandy.essentials.discord.DiscordMuteSyncPolicy;
import com.rarecandy.essentials.discord.DiscordRewardPolicy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiscordAscensionFeaturesTest {

    @Test
    void migratesLegacySecretsFromDiscordTomlIntoConnectionsTomlWithBackup(@TempDir Path tempDir) throws Exception {
        Path discordFile = DiscordConfig.resolveDiscordFile(tempDir);
        Files.createDirectories(discordFile.getParent());
        String legacy = "config_version = 2\n\n"
                + "[connection]\n"
                + "enabled = true\n"
                + "bot_token = \"MTIzNDU2Nzg5.secret.ascension\"\n"
                + "guild_id = \"555666777\"\n\n"
                + "[channels]\n"
                + "chat_channel_id = \"100200\"\n"
                + "chat_webhook_url = \"https://discord.com/api/webhooks/111/chatsec\"\n"
                + "moderation_webhook_url = \"https://discord.com/api/webhooks/222/modsec\"\n";
        Files.writeString(discordFile, legacy, StandardCharsets.UTF_8);

        DiscordConfig.DiscordSnapshot snap = DiscordConfig.load(tempDir);
        assertEquals("MTIzNDU2Nzg5.secret.ascension", snap.botToken());
        assertEquals("https://discord.com/api/webhooks/111/chatsec", snap.chatWebhookUrl());
        assertEquals("https://discord.com/api/webhooks/222/modsec", snap.moderationWebhookUrl());
        assertEquals("555666777", snap.guildId());
        assertEquals("100200", snap.chatChannelId());

        Path connFile = ConnectionsConfig.resolveConnectionsFile(tempDir);
        assertTrue(Files.isRegularFile(connFile));
        String connText = Files.readString(connFile, StandardCharsets.UTF_8);
        assertTrue(connText.contains("MTIzNDU2Nzg5.secret.ascension"));
        assertTrue(connText.contains("https://discord.com/api/webhooks/111/chatsec"));
        assertTrue(connText.contains("https://discord.com/api/webhooks/222/modsec"));

        String sanitizedDiscord = Files.readString(discordFile, StandardCharsets.UTF_8);
        assertFalse(sanitizedDiscord.contains("MTIzNDU2Nzg5.secret.ascension"));
        assertFalse(sanitizedDiscord.contains("https://discord.com/api/webhooks/111/chatsec"));
        assertFalse(sanitizedDiscord.contains("https://discord.com/api/webhooks/222/modsec"));
        assertTrue(sanitizedDiscord.contains("connections.toml"));
        assertTrue(sanitizedDiscord.contains("config_version = 3"));

        Path backupsDir = tempDir.resolve("rarecandyessentials").resolve("backups");
        assertTrue(Files.isDirectory(backupsDir));
        try (Stream<Path> stream = Files.list(backupsDir)) {
            List<Path> backups = stream.toList();
            assertFalse(backups.isEmpty());
            assertTrue(backups.stream().anyMatch(p -> {
                try {
                    return Files.readString(p, StandardCharsets.UTF_8).contains("MTIzNDU2Nzg5.secret.ascension");
                } catch (Exception ex) {
                    return false;
                }
            }));
        }
    }

    @Test
    void enforcesOncePerBothAndOfflineRewardQueuePolicies() {
        assertTrue(DiscordRewardPolicy.isAlreadyClaimed(DiscordRewardPolicy.GrantType.ONCE_PER_BOTH, true, false));
        assertTrue(DiscordRewardPolicy.isAlreadyClaimed(DiscordRewardPolicy.GrantType.ONCE_PER_BOTH, false, true));
        assertFalse(DiscordRewardPolicy.isAlreadyClaimed(DiscordRewardPolicy.GrantType.ONCE_PER_BOTH, false, false));

        assertTrue(DiscordRewardPolicy.isAlreadyClaimed(DiscordRewardPolicy.GrantType.ONCE_PER_PLAYER, true, false));
        assertFalse(DiscordRewardPolicy.isAlreadyClaimed(DiscordRewardPolicy.GrantType.ONCE_PER_PLAYER, false, true));

        assertFalse(DiscordRewardPolicy.isAlreadyClaimed(DiscordRewardPolicy.GrantType.ONCE_PER_DISCORD, true, false));
        assertTrue(DiscordRewardPolicy.isAlreadyClaimed(DiscordRewardPolicy.GrantType.ONCE_PER_DISCORD, false, true));

        assertFalse(DiscordRewardPolicy.isAlreadyClaimed(DiscordRewardPolicy.GrantType.ALWAYS, true, true));

        assertTrue(DiscordRewardPolicy.shouldQueueUntilOnline(true, false));
        assertFalse(DiscordRewardPolicy.shouldQueueUntilOnline(true, true));
        assertFalse(DiscordRewardPolicy.shouldQueueUntilOnline(false, false));
    }

    @Test
    void cancelsPendingJoinEmbedWhenPlayerLeavesWithinWindow() {
        ScheduledExecutorService exec = Executors.newSingleThreadScheduledExecutor();
        try {
            UUID playerId = UUID.randomUUID();
            ScheduledFuture<?> task = exec.schedule(() -> {
            }, 5L, TimeUnit.SECONDS);
            DiscordBridgeService.seedPendingJoinForTest(playerId, task);

            assertTrue(DiscordBridgeService.cancelPendingJoin(playerId));
            assertTrue(task.isCancelled());
            assertFalse(DiscordBridgeService.cancelPendingJoin(playerId));
        } finally {
            exec.shutdownNow();
        }
    }

    @Test
    void muteSyncPlans28DayTimeoutVsMutedRoleFallback() {
        long now = 1_700_000_000_000L;
        long oneHourLater = now + (60L * 60L * 1000L);
        long twentyEightDays = now + DiscordMuteSyncPolicy.MAX_DISCORD_TIMEOUT_MS;
        long thirtyDays = now + (30L * 24L * 60L * 60L * 1000L);

        assertEquals(DiscordMuteSyncPolicy.ActionType.NONE,
                DiscordMuteSyncPolicy.planMute(false, oneHourLater, now, "999").action());

        DiscordMuteSyncPolicy.MutePlan shortMute = DiscordMuteSyncPolicy.planMute(true, oneHourLater, now, "999");
        assertEquals(DiscordMuteSyncPolicy.ActionType.TIMEOUT, shortMute.action());
        assertFalse(shortMute.timeoutUntilIso().isBlank());

        DiscordMuteSyncPolicy.MutePlan exactBoundary = DiscordMuteSyncPolicy.planMute(true, twentyEightDays, now, "999");
        assertEquals(DiscordMuteSyncPolicy.ActionType.TIMEOUT, exactBoundary.action());

        DiscordMuteSyncPolicy.MutePlan longMuteWithRole = DiscordMuteSyncPolicy.planMute(true, thirtyDays, now, "999");
        assertEquals(DiscordMuteSyncPolicy.ActionType.ADD_MUTED_ROLE, longMuteWithRole.action());
        assertEquals("999", longMuteWithRole.mutedRoleId());

        DiscordMuteSyncPolicy.MutePlan permMuteWithRole = DiscordMuteSyncPolicy.planMute(true, 0L, now, "999");
        assertEquals(DiscordMuteSyncPolicy.ActionType.ADD_MUTED_ROLE, permMuteWithRole.action());

        DiscordMuteSyncPolicy.MutePlan longMuteNoRole = DiscordMuteSyncPolicy.planMute(true, thirtyDays, now, "");
        assertEquals(DiscordMuteSyncPolicy.ActionType.SKIP_LONG_MUTE_NO_ROLE, longMuteNoRole.action());
    }

    @Test
    void suppressesDuplicateExceptionsWithinConfiguredWindow() {
        DiscordExceptionDeduplicator dedup = new DiscordExceptionDeduplicator();
        long t0 = 100_000L;

        DiscordExceptionDeduplicator.Decision first = dedup.evaluate("ERROR", "Failed packet 123 from player", 5, t0);
        assertTrue(first.allow());
        assertEquals(0, first.previouslySuppressed());

        DiscordExceptionDeduplicator.Decision dup1 = dedup.evaluate("ERROR", "Failed packet 456 from player", 5, t0 + 10_000L);
        assertFalse(dup1.allow());
        DiscordExceptionDeduplicator.Decision dup2 = dedup.evaluate("ERROR", "Failed packet 789 from player", 5, t0 + 60_000L);
        assertFalse(dup2.allow());

        DiscordExceptionDeduplicator.Decision infoLine = dedup.evaluate("INFO", "Failed packet 123 from player", 5, t0 + 15_000L);
        assertTrue(infoLine.allow());

        DiscordExceptionDeduplicator.Decision afterWindow = dedup.evaluate(
                "ERROR", "Failed packet 999 from player", 5, t0 + (5L * 60_000L) + 1_000L);
        assertTrue(afterWindow.allow());
        assertEquals(2, afterWindow.previouslySuppressed());

        assertTrue(dedup.evaluate("ERROR", "Failed packet 1 from player", 0, t0 + 1_000L).allow());
    }

    @Test
    void resolvesOrderedAvatarUrlsForOnlineOfflineAndFallback() {
        UUID onlineUuid = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");
        UUID offlineUuid = UUID.nameUUIDFromBytes("OfflinePlayer:CrackedAsh".getBytes(StandardCharsets.UTF_8));
        assertTrue(DiscordAvatarResolver.isOnlineModeUuid(onlineUuid));
        assertFalse(DiscordAvatarResolver.isOnlineModeUuid(offlineUuid));

        String onlineUrl = DiscordAvatarResolver.resolvePrimaryUrl(
                onlineUuid,
                "Notch",
                "https://mc-heads.net/avatar/{uuid}/128",
                "https://mc-heads.net/avatar/{player}/128",
                "https://mc-heads.net/avatar/MHF_Steve/128"
        );
        assertEquals("https://mc-heads.net/avatar/" + onlineUuid + "/128", onlineUrl);

        String offlineUrl = DiscordAvatarResolver.resolvePrimaryUrl(
                offlineUuid,
                "CrackedAsh",
                "https://mc-heads.net/avatar/{uuid}/128",
                "https://mc-heads.net/avatar/{player}/128",
                "https://mc-heads.net/avatar/MHF_Steve/128"
        );
        assertEquals("https://mc-heads.net/avatar/CrackedAsh/128", offlineUrl);

        String fallbackUrl = DiscordAvatarResolver.resolvePrimaryUrl(
                offlineUuid,
                "",
                "",
                "",
                "https://mc-heads.net/avatar/MHF_Steve/128"
        );
        assertEquals("https://mc-heads.net/avatar/MHF_Steve/128", fallbackUrl);

        assertEquals(0xFFAA00, DiscordColorParser.parseRgb("#ffaa00", 0xFFFFFF));
        assertEquals(0x55FF55, DiscordColorParser.parseRgb("55ff55", 0xFFFFFF));
        assertEquals(0xFF5555, DiscordColorParser.parseRgb("bad", 0xFF5555));
    }
}
