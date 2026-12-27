package com.rarecandy.essentials;

import com.rarecandy.essentials.discord.DiscordBridgeService;
import com.rarecandy.essentials.discord.DiscordRestClient;
import org.junit.jupiter.api.Test;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DiscordRateLimitTest {

    @Test
    void parsesRetryAfterHeaderAndFractionalJsonBody() {
        DiscordRestClient.RateLimitInfo fromHeader = DiscordRestClient.parseRateLimitInfo("12.5", "user", "");
        assertEquals(13_000L, fromHeader.backoffMs());
        assertFalse(fromHeader.global());
        assertEquals("user", fromHeader.scope());

        DiscordRestClient.RateLimitInfo fromBody = DiscordRestClient.parseRateLimitInfo(
                null,
                null,
                "{\"message\":\"You are being rate limited.\",\"retry_after\":1.25,\"global\":false}"
        );
        assertEquals(1_750L, fromBody.backoffMs());
        assertFalse(fromBody.global());

        DiscordRestClient.RateLimitInfo clampedHigh = DiscordRestClient.parseRateLimitInfo("5000", null, "");
        assertEquals(900_000L, clampedHigh.backoffMs());

        DiscordRestClient.RateLimitInfo clampedLow = DiscordRestClient.parseRateLimitInfo("0.1", null, "");
        assertEquals(1_000L, clampedLow.backoffMs());
    }

    @Test
    void routeSpecificBackoffDoesNotBlockOtherRoutes() {
        DiscordRestClient client = new DiscordRestClient();
        String topicBucket = DiscordRestClient.normalizeRouteBucket("PATCH", "/channels/123456789012345678");
        String messageBucket = DiscordRestClient.normalizeRouteBucket("POST", "/channels/123456789012345678/messages");
        assertEquals("PATCH:/channels/{id}", topicBucket);
        assertEquals("POST:/channels/{id}/messages", messageBucket);

        long now = 10_000L;
        client.recordRateLimit(topicBucket, new DiscordRestClient.RateLimitInfo(60_000L, false, "user"), now);

        assertTrue(client.isBackedOff(topicBucket, now + 1_000L));
        assertFalse(client.isBackedOff(messageBucket, now + 1_000L));
        assertFalse(client.isBackedOff(topicBucket, now + 61_000L));
    }

    @Test
    void globalRateLimitBlocksAllRoutes() {
        DiscordRestClient client = new DiscordRestClient();
        String topicBucket = DiscordRestClient.normalizeRouteBucket("PATCH", "/channels/123456789012345678");
        String messageBucket = DiscordRestClient.normalizeRouteBucket("POST", "/channels/987654321098765432/messages");

        DiscordRestClient.RateLimitInfo globalFromHeader = DiscordRestClient.parseRateLimitInfo(
                "5",
                "global",
                "{\"retry_after\":3.0}"
        );
        assertTrue(globalFromHeader.global());
        assertEquals(5_500L, globalFromHeader.backoffMs());

        long now = 50_000L;
        client.recordRateLimit(topicBucket, globalFromHeader, now);

        assertTrue(client.isBackedOff(topicBucket, now + 1_000L));
        assertTrue(client.isBackedOff(messageBucket, now + 1_000L));
        assertFalse(client.isBackedOff(messageBucket, now + 6_000L));

        client.clearBackoffState();
        assertFalse(client.isBackedOff(topicBucket, now));
    }

    @Test
    void cancelScheduledTasksCancelsAllTrackedFuturesOnReloadOrStop() {
        ScheduledExecutorService exec = Executors.newSingleThreadScheduledExecutor();
        try {
            ScheduledFuture<?> presence = exec.scheduleAtFixedRate(() -> {
            }, 60L, 60L, TimeUnit.SECONDS);
            ScheduledFuture<?> topic = exec.scheduleAtFixedRate(() -> {
            }, 60L, 600L, TimeUnit.SECONDS);
            ScheduledFuture<?> initial = exec.schedule(() -> {
            }, 15L, TimeUnit.SECONDS);

            DiscordBridgeService.seedScheduledTasksForTest(presence, topic, initial);
            assertTrue(DiscordBridgeService.hasAnyActiveScheduledTask());

            DiscordBridgeService.cancelScheduledTasks();

            assertTrue(presence.isCancelled());
            assertTrue(topic.isCancelled());
            assertTrue(initial.isCancelled());
            assertFalse(DiscordBridgeService.hasAnyActiveScheduledTask());
        } finally {
            exec.shutdownNow();
        }
    }
}
