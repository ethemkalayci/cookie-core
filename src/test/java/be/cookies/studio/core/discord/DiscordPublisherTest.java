package be.cookies.studio.core.discord;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

class DiscordPublisherTest {
    private static final Object CLEARED = "cleared";

    /** Discord without Discord. */
    private final class Link implements DiscordPublisher.Link {
        final CompletableFuture<Void> closed = new CompletableFuture<>();

        @Override
        public boolean publish(DiscordActivity activity) throws IOException {
            if (closed.isDone()) throw new IOException("closed");
            if (activity != null && activity.largeImage().equals("missing")) return false;
            sent.add(activity == null ? CLEARED : activity);
            return true;
        }

        @Override
        public CompletableFuture<Void> closed() {
            return closed;
        }

        @Override
        public void close() {
            closed.complete(null);
        }
    }

    private final BlockingQueue<Object> sent = new LinkedBlockingQueue<>();
    private final AtomicInteger attempts = new AtomicInteger();
    private volatile boolean available = true, enabled = true;
    private volatile Optional<DiscordActivity> wanted = Optional.of(activity("one", "logo"));
    private volatile Link link;
    private final DiscordPublisher publisher =
            new DiscordPublisher(
                    () -> {
                        attempts.incrementAndGet();
                        if (!available) throw new IOException("absent");
                        return link = new Link();
                    },
                    () -> enabled,
                    () -> wanted,
                    new DiscordPublisher.Timing(
                            Duration.ofMillis(150), new Duration[] {Duration.ofMillis(100)}));

    private static DiscordActivity activity(String details, String image) {
        return new DiscordActivity(details, null, image, null, null, null, null);
    }

    private void want(DiscordActivity activity) {
        wanted = Optional.ofNullable(activity);
        publisher.refresh();
    }

    private Object next() throws InterruptedException {
        return sent.poll(5, TimeUnit.SECONDS);
    }

    private void silence() throws InterruptedException {
        assertNull(sent.poll(400, TimeUnit.MILLISECONDS));
    }

    @AfterEach
    void stop() {
        publisher.close();
    }

    @Test
    void publishesAtOnceThenOnlyRealChanges() throws Exception {
        publisher.start();
        assertEquals(wanted.get(), next());
        for (int i = 0; i < 20; i++) publisher.refresh();
        silence();
        assertEquals(1, attempts.get());
        want(null);
        assertEquals(CLEARED, next());
    }

    @Test
    void burstsAreMerged() throws Exception {
        publisher.start();
        next();
        for (int i = 0; i < 30; i++) want(activity("step" + i, "logo"));
        assertEquals(activity("step29", "logo"), next());
        silence();
    }

    @Test
    void discordOpenedLaterThenRestarted() throws Exception {
        available = false;
        publisher.start();
        silence();
        // Navigation must not turn spaced retries into a busy loop.
        int before = attempts.get();
        for (int i = 0; i < 200; i++) publisher.refresh();
        assertTrue(attempts.get() - before <= 2);
        available = true;
        var expected = wanted.get();
        assertEquals(expected, next());
        link.close();
        assertEquals(expected, next());
    }

    @Test
    void turnedOffStopsEverythingAndTurnedOnRestores() throws Exception {
        publisher.start();
        next();
        enabled = false;
        publisher.refresh();
        link.closed.get(5, TimeUnit.SECONDS);
        int before = attempts.get();
        silence();
        assertEquals(before, attempts.get());
        want(activity("two", "logo"));
        silence();
        enabled = true;
        publisher.refresh();
        assertEquals(activity("two", "logo"), next());
    }

    @Test
    void neverContactsDiscordWhenOff() throws Exception {
        enabled = false;
        publisher.start();
        silence();
        assertEquals(0, attempts.get());
    }

    @Test
    void unknownImageGivesTheLogo() throws Exception {
        wanted = Optional.of(activity("game", "missing"));
        publisher.start();
        assertEquals(activity("game", DiscordAssets.LOGO), next());
        silence();
    }

    @Test
    void closeReleasesConnectionAndThread() throws Exception {
        publisher.start();
        next();
        publisher.close();
        assertTrue(link.closed.isDone());
        assertTrue(
                Thread.getAllStackTraces().keySet().stream()
                        .noneMatch(t -> t.getName().equals("discord-presence")));
    }

    @Test
    void discordAnswers() throws Exception {
        var game = activity("game", "neodino");
        assertTrue(
                DiscordIpc.imageKnown(
                        game,
                        JsonParser.parseString(
                                        "{\"data\":{\"assets\":{\"large_image\":\"1\"}},\"evt\":null}")
                                .getAsJsonObject()));
        assertFalse(
                DiscordIpc.imageKnown(
                        game,
                        JsonParser.parseString("{\"data\":{\"assets\":{}},\"evt\":null}")
                                .getAsJsonObject()));
        assertTrue(
                DiscordIpc.imageKnown(
                        null, JsonParser.parseString("{\"data\":null}").getAsJsonObject()));
        assertThrows(
                IOException.class,
                () ->
                        DiscordIpc.imageKnown(
                                game, JsonParser.parseString("{\"evt\":\"ERROR\"}").getAsJsonObject()));
    }
}
