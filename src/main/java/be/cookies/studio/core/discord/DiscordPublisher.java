package be.cookies.studio.core.discord;

import java.io.IOException;
import java.time.Duration;
import java.util.HashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Keeps Discord in line with the wanted activity from a single background thread: connection,
 * spaced retries, no repeated or overly frequent updates. Sleeps when there is nothing to do.
 */
final class DiscordPublisher implements AutoCloseable {
    interface Link extends AutoCloseable {
        /** Null removes the activity. Returns false when Discord does not know the large image. */
        boolean publish(DiscordActivity activity) throws IOException;

        CompletableFuture<Void> closed();

        @Override
        void close();
    }

    interface Connector {
        Link connect() throws IOException;
    }

    /** Discord accepts five updates every twenty seconds. */
    record Timing(Duration updates, Duration[] retries) {
        static final Timing DISCORD =
                new Timing(
                        Duration.ofSeconds(4),
                        new Duration[] {
                            Duration.ofSeconds(3),
                            Duration.ofSeconds(5),
                            Duration.ofSeconds(10),
                            Duration.ofSeconds(20),
                            Duration.ofSeconds(30)
                        });
    }

    private static final System.Logger LOG = System.getLogger(DiscordPublisher.class.getName());

    private final Connector connector;
    private final BooleanSupplier enabled;
    private final Supplier<Optional<DiscordActivity>> wanted;
    private final Timing timing;
    private final Thread worker;
    private boolean signalled, stopped;

    // Owned by the worker.
    private volatile Link link;
    private final Set<String> unknownImages = new HashSet<>();
    private Optional<DiscordActivity> shown;
    private int failures;
    private long notBefore = System.nanoTime();

    DiscordPublisher(
            Connector connector,
            BooleanSupplier enabled,
            Supplier<Optional<DiscordActivity>> wanted,
            Timing timing) {
        this.connector = connector;
        this.enabled = enabled;
        this.wanted = wanted;
        this.timing = timing;
        worker = Thread.ofPlatform().daemon().name("discord-presence").unstarted(this::work);
    }

    void start() {
        worker.start();
    }

    boolean connected() {
        var current = link;
        return current != null && !current.closed().isDone();
    }

    /** Something may have changed. Cheap, callable from any thread. */
    synchronized void refresh() {
        signalled = true;
        notifyAll();
    }

    /** Removes the activity, then releases the connection and the thread. */
    @Override
    public void close() {
        synchronized (this) {
            stopped = true;
            notifyAll();
        }
        worker.interrupt();
        try {
            worker.join(2000);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private synchronized boolean stopped() {
        return stopped;
    }

    private void work() {
        try {
            while (!stopped()) {
                try {
                    step();
                } catch (InterruptedException stop) {
                    return;
                } catch (IOException | RuntimeException failure) {
                    if (link != null) LOG.log(System.Logger.Level.INFO, "Discord déconnecté");
                    LOG.log(System.Logger.Level.DEBUG, "Discord indisponible", failure);
                    disconnect();
                    var delays = timing.retries();
                    delay(delays[Math.min(failures++, delays.length - 1)]);
                }
            }
        } finally {
            disconnect();
        }
    }

    private void step() throws IOException, InterruptedException {
        if (!enabled.getAsBoolean()) {
            disconnect();
            failures = 0;
            notBefore = System.nanoTime();
            pause(0);
            return;
        }
        if (link != null && link.closed().isDone()) throw new IOException("Discord fermé");
        if (link != null && wanted.get().equals(shown)) {
            pause(0);
            return;
        }
        long wait = notBefore - System.nanoTime();
        if (wait > 0) {
            pause(wait);
            return;
        }
        if (link == null) {
            link = connector.connect();
            link.closed().thenRun(this::refresh);
            LOG.log(System.Logger.Level.INFO, "Discord connecté");
        }
        // Read last, so that a burst of changes only sends the final one.
        var activity = wanted.get();
        var sent =
                activity.map(a -> unknownImages.contains(a.largeImage()) ? a.withLogo() : a)
                        .orElse(null);
        boolean imageKnown = link.publish(sent);
        failures = 0;
        if (!imageKnown && !Objects.equals(sent.largeImage(), DiscordAssets.LOGO)) {
            LOG.log(System.Logger.Level.WARNING, "Image Discord inconnue : " + sent.largeImage());
            unknownImages.add(sent.largeImage());
            return;
        }
        LOG.log(System.Logger.Level.DEBUG, () -> "Activité Discord : " + sent);
        shown = activity;
        delay(timing.updates());
    }

    private void delay(Duration duration) {
        notBefore = System.nanoTime() + duration.toNanos();
    }

    private void disconnect() {
        if (link != null) link.close();
        link = null;
        shown = null;
        // A picture may have been added since: Discord reloads them when it restarts.
        unknownImages.clear();
    }

    /** Waits for a signal, at most the given nanoseconds (0: no limit). */
    private synchronized void pause(long nanos) throws InterruptedException {
        long end = System.nanoTime() + nanos;
        while (!signalled && !stopped) {
            if (nanos == 0) wait();
            else {
                long left = end - System.nanoTime();
                if (left <= 0) break;
                wait(left / 1_000_000 + 1);
            }
        }
        signalled = false;
    }
}
