package be.cookies.studio.core.discord;

import static org.junit.jupiter.api.Assertions.*;

import be.cookies.studio.core.discord.DiscordPresenceState.Game;
import be.cookies.studio.core.discord.MinecraftSessionTracker.Running;
import be.cookies.studio.core.model.DiscordPresenceSettings;
import be.cookies.studio.core.model.ModLoader;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

class MinecraftSessionTrackerTest {
    private static final String ID = "cookiecore-official-5";

    private final DiscordPresenceState state = new DiscordPresenceState(Instant.EPOCH);
    private final List<Running> found = new ArrayList<>();
    private Instant now = Instant.ofEpochSecond(100);
    private boolean prism = true, enabled = true;

    private final MinecraftSessionTracker tracker =
            new MinecraftSessionTracker(
                    new MinecraftSessionTracker.Probe() {
                        @Override
                        public List<Running> newGames() {
                            var copy = List.copyOf(found);
                            found.clear();
                            return copy;
                        }

                        @Override
                        public boolean prismRunning() {
                            return prism;
                        }
                    },
                    new MinecraftSessionTracker.Library() {
                        @Override
                        public Game describe(String id) throws IOException {
                            if (!id.equals(ID)) throw new IOException("unknown");
                            return game();
                        }

                        @Override
                        public boolean crashed(Running game) {
                            return true;
                        }
                    },
                    state,
                    () -> enabled,
                    () -> {},
                    () -> now);

    private static Game game() {
        return new Game(ID, "NeoDino", "1.20.1", ModLoader.FORGE, true, "neodino");
    }

    private String shown() {
        return state.current(DiscordPresenceSettings.defaults()).orElseThrow().details();
    }

    private void launch() {
        state.starting(game());
        tracker.launched(ID);
        tracker.tick();
    }

    @Test
    void prismAloneIsNotAGame() {
        launch();
        assertEquals("Démarrage de NeoDino", shown());
        var exit = new CompletableFuture<Void>();
        var started = Instant.ofEpochSecond(140);
        found.add(new Running(42, ID, started, exit));
        tracker.tick();
        assertEquals("Joue à NeoDino", shown());
        assertEquals(
                started, state.current(DiscordPresenceSettings.defaults()).orElseThrow().since());
        now = now.plus(MinecraftSessionTracker.LAUNCH_LIMIT).plusSeconds(1);
        tracker.tick();
        assertEquals("Joue à NeoDino", shown());
        exit.complete(null);
        assertEquals("Navigation dans le launcher", shown());
    }

    @Test
    void prismClosedBeforeTheGame() {
        launch();
        prism = false;
        tracker.tick();
        assertEquals("Démarrage de NeoDino", shown());
        now = now.plus(MinecraftSessionTracker.PRISM_START);
        tracker.tick();
        assertEquals("Navigation dans le launcher", shown());
    }

    @Test
    void launchWithoutEndIsForgotten() {
        launch();
        now = now.plus(MinecraftSessionTracker.LAUNCH_LIMIT);
        tracker.tick();
        assertEquals("Navigation dans le launcher", shown());
    }

    @Test
    void gameStartedWhileOffAppearsWhenTurnedOn() {
        enabled = false;
        found.add(new Running(42, ID, now, new CompletableFuture<>()));
        tracker.tick();
        assertEquals("Navigation dans le launcher", shown());
        enabled = true;
        tracker.tick();
        assertEquals("Joue à NeoDino", shown());
    }

    @Test
    void unknownInstanceDoesNotHideTheOthers() {
        found.add(new Running(41, "cookiecore-official-9", now, new CompletableFuture<>()));
        found.add(new Running(42, ID, now, new CompletableFuture<>()));
        tracker.tick();
        assertEquals("Joue à NeoDino", shown());
    }

    @Test
    void probeOutputOnlyYieldsKnownIdentifiers() {
        assertEquals(
                Map.of(12L, ID),
                WindowsGameProbe.parse("12 " + ID + "\r\n13 other\r\n14 " + ID + " --accessToken x\r\n"));
    }

    @Test
    void followedFromTheLaunchToTheEndOfTheGame() {
        assertFalse(tracker.following());
        launch();
        assertTrue(tracker.following());
        var exit = new CompletableFuture<Void>();
        found.add(new Running(42, ID, now, exit));
        tracker.tick();
        assertTrue(tracker.following());
        exit.complete(null);
        assertFalse(tracker.following());
    }

    @Test
    void reopenedLauncherTakesOver(@org.junit.jupiter.api.io.TempDir java.nio.file.Path root)
            throws Exception {
        var owner = root.resolve("owner");
        assertTrue(DiscordPresenceService.isOwner(owner));
        java.nio.file.Files.writeString(owner, "" + ProcessHandle.current().pid());
        assertTrue(DiscordPresenceService.isOwner(owner));
        java.nio.file.Files.writeString(owner, "1");
        assertFalse(DiscordPresenceService.isOwner(owner));
        assertTimeoutPreemptively(
                java.time.Duration.ofSeconds(5),
                () -> DiscordPresenceService.follow(() -> true, () -> false));
        assertTimeoutPreemptively(
                java.time.Duration.ofSeconds(5),
                () -> DiscordPresenceService.follow(() -> false, () -> true));
    }
}
