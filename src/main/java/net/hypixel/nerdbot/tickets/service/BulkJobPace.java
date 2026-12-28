package net.hypixel.nerdbot.tickets.service;

import net.hypixel.nerdbot.marmalade.resilience.DiscordRejectionCounter;
import net.hypixel.nerdbot.marmalade.resilience.DiscordRequestPacer;

import java.time.Clock;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

/**
 * Holds back jobs that go through many tickets, so a backlog can't flood Discord. A job waits here
 * before each ticket for as long as the requests it is about to send are worth. While Discord is
 * rejecting too many requests, jobs stay waiting. Buttons, commands and replies don't wait.
 */
public class BulkJobPace implements AutoCloseable {

    /** Closing sends transcripts, control panel edits, permission, category and thread changes, a DM and a log message. */
    static final int REQUESTS_TO_CLOSE = 10;
    /** The channel deletion and a log message. */
    static final int REQUESTS_TO_DELETE = 2;
    /** The reminder, with one to spare. */
    static final int REQUESTS_TO_REMIND = 2;

    private final ScheduledExecutorService scheduler;
    private final DiscordRequestPacer pacer;

    public BulkJobPace(DiscordRejectionCounter rejections) {
        this(rejections, Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().name("bulk-job-pace").factory()), Clock.systemUTC());
    }

    BulkJobPace(DiscordRejectionCounter rejections, ScheduledExecutorService scheduler, Clock clock) {
        this.scheduler = scheduler;
        this.pacer = DiscordRequestPacer.builder().scheduler(scheduler).clock(clock).rejectionCounter(rejections).build();
    }

    /**
     * Blocks the calling job until it may send this many requests.
     *
     * @throws CancellationException if the bot is shutting down, so the job stops where it is
     */
    void awaitTurn(int requests) {
        CompletableFuture<Void> turn = CompletableFuture.completedFuture(null);
        for (int i = 0; i < requests; i++) {
            turn = pacer.submit(() -> CompletableFuture.completedFuture(null));
        }

        try {
            turn.get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new CancellationException("Interrupted while waiting to send requests");
        } catch (ExecutionException exception) {
            throw new IllegalStateException(exception.getCause());
        }
    }

    /** Releases every waiting job with a {@link CancellationException}. */
    @Override
    public void close() {
        pacer.close();
        scheduler.shutdown();
    }
}
