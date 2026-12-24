package be.cookies.studio.core.discord;

import be.cookies.studio.core.discord.DiscordPresenceState.Game;
import be.cookies.studio.core.discord.DiscordPresenceState.Page;
import be.cookies.studio.core.model.DiscordPresenceSettings;
import be.cookies.studio.core.model.OfficialInstance;
import be.cookies.studio.core.service.InstanceManager;
import be.cookies.studio.core.service.OfficialInstanceService;
import be.cookies.studio.core.service.SettingsService;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.InstantSource;
import java.util.function.BooleanSupplier;

/**
 * Discord Rich Presence of Cookie Core. Started with the application and silent about its own
 * failures: nothing here may prevent installing, updating or playing.
 */
public final class DiscordPresenceService implements AutoCloseable {
    private static final DiscordPresenceService INSTANCE = new DiscordPresenceService();
    private static final System.Logger LOG =
            System.getLogger(DiscordPresenceService.class.getName());

    public static DiscordPresenceService get() {
        return INSTANCE;
    }

    private final DiscordPresenceState state = new DiscordPresenceState(Instant.now());
    private volatile DiscordPublisher publisher;
    private volatile MinecraftSessionTracker tracker;
    private volatile boolean closedByPlayer;

    private DiscordPresenceService() {}

    /** Without this call (tests, tools), activities are ignored and Discord is never contacted. */
    public synchronized void start() {
        if (publisher != null || !System.getProperty("os.name").startsWith("Windows")) return;
        try {
            var output =
                    new DiscordPublisher(
                            DiscordIpc::connect,
                            () -> settings().enabled(),
                            () -> state.current(settings()),
                            DiscordPublisher.Timing.DISCORD);
            tracker =
                    new MinecraftSessionTracker(
                            new WindowsGameProbe(),
                            new Installed(),
                            state,
                            () -> settings().enabled(),
                            output::refresh,
                            InstantSource.system());
            publisher = output;
            takeOver();
            output.start();
            tracker.start();
        } catch (RuntimeException | LinkageError failure) {
            LOG.log(System.Logger.Level.WARNING, "Discord Rich Presence désactivée", failure);
        }
    }

    @Override
    public synchronized void close() {
        if (tracker != null) tracker.close();
        if (publisher != null) publisher.close();
    }

    /**
     * The player closed the window. Updates and moves also stop Cookie Core, but wait for this
     * process to end: they never come through here.
     */
    public void windowClosedByPlayer() {
        closedByPlayer = true;
    }

    /**
     * Call once the interface is gone and its locks released. Keeps the presence, and this process,
     * until the last game ends. Returns at once without a game, without Discord, or after an update.
     */
    public void finish() {
        try {
            if (closedByPlayer
                    && publisher != null
                    && publisher.connected()
                    && settings().enabled()
                    && tracker.following()) {
                state.launcherClosed();
                refresh();
                LOG.log(System.Logger.Level.INFO, "Interface fermée, partie suivie");
                follow(tracker::following, () -> isOwner(owner()));
            }
        } catch (InterruptedException stop) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException failure) {
            LOG.log(System.Logger.Level.DEBUG, "Suivi interrompu", failure);
        } finally {
            close();
        }
    }

    static void follow(BooleanSupplier playing, BooleanSupplier owner)
            throws InterruptedException {
        while (playing.getAsBoolean() && owner.getAsBoolean()) Thread.sleep(1000);
    }

    private static Path owner() {
        return SettingsService.get().root().resolve("discord-presence.owner");
    }

    /** A reopened Cookie Core finds the running game itself: the former process then leaves. */
    private static void takeOver() {
        try {
            Files.writeString(owner(), Long.toString(ProcessHandle.current().pid()));
        } catch (IOException unavailable) {
            LOG.log(System.Logger.Level.DEBUG, "Relais Discord indisponible", unavailable);
        }
    }

    static boolean isOwner(Path file) {
        try {
            String pid = Files.readString(file).strip();
            return pid.isEmpty() || pid.equals(Long.toString(ProcessHandle.current().pid()));
        } catch (IOException unreadable) {
            return true;
        }
    }

    /** Applies the preferences that were just saved. */
    public void settingsChanged() {
        refresh();
        if (tracker != null) tracker.wake();
    }

    public void page(Page page) {
        state.page(page);
        refresh();
    }

    /** Installation or update of a modpack, until {@link #operationDone}. */
    public void operation(String id, OfficialInstance pack, boolean update) {
        state.operation(official(id, pack), update);
        refresh();
    }

    public void operationDone(String id) {
        state.operationDone(id);
        refresh();
    }

    /** Followed by {@link #launched} once Prism accepted, or {@link #launchFailed}. */
    public void launching(String id) {
        if (tracker == null) return;
        try {
            state.starting(Installed.game(id));
            refresh();
        } catch (IOException | RuntimeException failure) {
            LOG.log(System.Logger.Level.DEBUG, "Instance non décrite", failure);
        }
    }

    public void launched(String id) {
        if (tracker != null) tracker.launched(id);
    }

    public void launchFailed(String id) {
        state.startFailed(id);
        refresh();
    }

    private void refresh() {
        if (publisher != null) publisher.refresh();
    }

    private static DiscordPresenceSettings settings() {
        return SettingsService.get().current().discord();
    }

    private static Game official(String id, OfficialInstance pack) {
        return new Game(
                id,
                pack.getName(),
                pack.getMinecraftVersion(),
                pack.getModLoader(),
                true,
                pack.discordAssetKey());
    }

    private static final class Installed implements MinecraftSessionTracker.Library {
        static Game game(String id) throws IOException {
            var local = new InstanceManager().get(id);
            String key = null;
            if (local.official() != null) {
                // The picture may have been chosen after this copy was installed.
                int catalogId = local.official().getId();
                key =
                        new OfficialInstanceService()
                                .cachedCatalog().stream()
                                        .flatMap(catalog -> catalog.instances().stream())
                                        .filter(pack -> pack.getId() == catalogId)
                                        .findFirst()
                                        .orElse(local.official())
                                        .discordAssetKey();
            }
            return new Game(
                    id,
                    local.name(),
                    local.minecraft(),
                    local.loader(),
                    local.official() != null,
                    key);
        }

        @Override
        public Game describe(String id) throws IOException {
            return game(id);
        }

        @Override
        public boolean crashed(MinecraftSessionTracker.Running game) throws IOException {
            Path folder = new InstanceManager().folder(game.id());
            for (String name : new String[] {".minecraft", "minecraft"}) {
                Path data = folder.resolve(name);
                if (Files.exists(data.resolve("hs_err_pid" + game.pid() + ".log"))) return true;
                Path reports = data.resolve("crash-reports");
                if (!Files.isDirectory(reports)) continue;
                try (var files = Files.list(reports)) {
                    for (var file : files.toList())
                        if (Files.getLastModifiedTime(file).toInstant().isAfter(game.started()))
                            return true;
                }
            }
            return false;
        }
    }
}
