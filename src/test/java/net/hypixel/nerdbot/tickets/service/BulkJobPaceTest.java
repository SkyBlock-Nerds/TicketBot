package net.hypixel.nerdbot.tickets.service;

import net.hypixel.nerdbot.marmalade.resilience.DiscordRejectionCounter;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BulkJobPaceTest {

    private final DiscordRejectionCounter rejections = new DiscordRejectionCounter(Clock.systemUTC());

    @Test
    void closesAtMostTwoTicketsASecond() {
        try (BulkJobPace pace = new BulkJobPace(rejections)) {
            pace.awaitTurn(1);
            long start = System.nanoTime();
            for (int ticket = 0; ticket < 5; ticket++) {
                pace.awaitTurn(BulkJobPace.REQUESTS_TO_CLOSE);
            }
            assertTrue(Duration.ofNanos(System.nanoTime() - start).toMillis() >= 2_400, "50 requests at 20 a second take 2.5 seconds");
        }
    }

    @Test
    void waitsWhileDiscordRejectsRequestsAndStopsTheJobOnShutdown() throws Exception {
        BulkJobPace pace = new BulkJobPace(rejections);
        for (int i = 0; i <= DiscordRejectionCounter.DEFAULT_PAUSE_THRESHOLD; i++) {
            rejections.recordResponse(429);
        }

        AtomicInteger ticketsHandled = new AtomicInteger();
        CompletableFuture<Void> job = CompletableFuture.runAsync(() -> {
            while (true) {
                pace.awaitTurn(BulkJobPace.REQUESTS_TO_DELETE);
                ticketsHandled.incrementAndGet();
            }
        });
        Thread.sleep(500);
        assertTrue(!job.isDone());
        assertEquals(0, ticketsHandled.get());

        pace.close();
        Throwable stopped = assertThrows(Exception.class, () -> job.get(2, TimeUnit.SECONDS));
        assertInstanceOf(CancellationException.class, stopped instanceof CancellationException ? stopped : stopped.getCause());
        assertThrows(CancellationException.class, () -> pace.awaitTurn(1));
    }
}
