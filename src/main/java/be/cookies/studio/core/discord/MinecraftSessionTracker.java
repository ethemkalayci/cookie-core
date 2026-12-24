package be.cookies.studio.core.discord;

import be.cookies.studio.core.discord.DiscordPresenceState.Game;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/**
 * Follows the Java process of the game itself, not Prism's: Prism accepting a launch does not mean
 * Minecraft runs. The end of a game comes from Windows through ProcessHandle, without polling.
 */
final class MinecraftSessionTracker implements AutoCloseable {
    record Running(long pid, String id, Instant started, CompletableFuture<?> exit) {}

    interface Probe {
        /** Games not reported before, including those started before Cookie Core. */
        List<Running> newGames() throws IOException, InterruptedException;

        boolean prismRunning();
    }

    interface Library {
        Game describe(String id) throws IOException;

        /** After the process ended: did the game leave a crash report? */
        boolean crashed(Running game) throws IOException;
    }

    /** A first launch may download Minecraft and its libraries. */
    static final Duration LAUNCH_LIMIT = Duration.ofMinutes(10);

    static final Duration PRISM_START = Duration.ofSeconds(20);
    private static final Duration LAUNCHING = Duration.ofSeconds(2), IDLE = Duration.ofSeconds(20);
    private static final System.Logger LOG =
            System.getLogger(MinecraftSessionTracker.class.getName());

    private final Probe probe;
    private final Library library;
    private final DiscordPresenceState state;
    private final BooleanSupplier enabled;
    private final Runnable changed;
    private final InstantSource clock;
    private final Map<String, Instant> requested = new HashMap<>();
    private ScheduledExecutorService worker;

    MinecraftSessionTracker(
            Probe probe,
            Library library,
            DiscordPresenceState state,
            BooleanSupplier enabled,
            Runnable changed,
            InstantSource clock) {
        this.probe = probe;
        this.library = library;
        this.state = state;
        this.enabled = enabled;
        this.changed = changed;
        this.clock = clock;
    }

    synchronized void start() {
        worker =
                Executors.newSingleThreadScheduledExecutor(
                        Thread.ofPlatform().daemon().name("minecraft-sessions").factory());
        worker.execute(this::loop);
    }

    /** Looks again now, for example when the player turns the presence back on. */
    synchronized void wake() {
        if (worker != null && !worker.isShutdown()) worker.execute(this::tick);
    }

    /** Prism accepted the request: from now on, wait for the game's own process. */
    void launched(String id) {
        synchronized (requested) {
            requested.put(id, clock.instant());
        }
        // The idle loop may be sleeping: watch closely until the game appears.
        synchronized (this) {
            if (worker != null && !worker.isShutdown()) worker.execute(this::watchLaunch);
        }
    }

    /** A game runs, or Prism accepted a launch that has neither succeeded nor failed yet. */
    boolean following() {
        synchronized (requested) {
            if (!requested.isEmpty()) return true;
        }
        return state.isPlaying();
    }

    @Override
    public synchronized void close() {
        if (worker != null) worker.shutdownNow();
    }

    private void loop() {
        tick();
        again(this::loop, IDLE);
    }

    private void watchLaunch() {
        tick();
        synchronized (requested) {
            if (requested.isEmpty()) return;
        }
        again(this::watchLaunch, LAUNCHING);
    }

    private synchronized void again(Runnable task, Duration delay) {
        if (!worker.isShutdown()) worker.schedule(task, delay.toMillis(), TimeUnit.MILLISECONDS);
    }

    void tick() {
        try {
            if (enabled.getAsBoolean())
                for (var game : probe.newGames()) {
                    try {
                        follow(game);
                    } catch (IOException | RuntimeException unknown) {
                        state.startFailed(game.id());
                        changed.run();
                        LOG.log(System.Logger.Level.DEBUG, "Session non décrite", unknown);
                    }
                }
        } catch (InterruptedException stop) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException failure) {
            LOG.log(System.Logger.Level.DEBUG, "Sessions Minecraft illisibles", failure);
        }
        expire();
    }

    private void follow(Running game) throws IOException {
        state.playing(game.pid(), library.describe(game.id()), game.started());
        LOG.log(System.Logger.Level.INFO, "Minecraft démarré : " + game.id());
        changed.run();
        game.exit()
                .whenComplete(
                        (ended, failure) -> {
                            state.ended(game.pid());
                            changed.run();
                            boolean crashed = false;
                            try {
                                crashed = library.crashed(game);
                            } catch (IOException | RuntimeException unknown) {
                                LOG.log(System.Logger.Level.DEBUG, "Fin de partie", unknown);
                            }
                            LOG.log(
                                    System.Logger.Level.INFO,
                                    "Minecraft "
                                            + (crashed ? "arrêté par un crash" : "fermé")
                                            + " : "
                                            + game.id());
                        });
    }

    /** Forgets launches that succeeded, that Prism gave up on or that never ended. */
    private void expire() {
        Map<String, Instant> waiting;
        synchronized (requested) {
            requested.keySet().removeIf(id -> !state.isStarting(id));
            waiting = Map.copyOf(requested);
        }
        if (waiting.isEmpty()) return;
        boolean prism = probe.prismRunning();
        waiting.forEach(
                (id, since) -> {
                    var elapsed = Duration.between(since, clock.instant());
                    if (elapsed.compareTo(prism ? LAUNCH_LIMIT : PRISM_START) < 0) return;
                    synchronized (requested) {
                        requested.remove(id, since);
                    }
                    state.startFailed(id);
                    LOG.log(System.Logger.Level.INFO, "Lancement sans suite : " + id);
                    changed.run();
                });
    }
}
