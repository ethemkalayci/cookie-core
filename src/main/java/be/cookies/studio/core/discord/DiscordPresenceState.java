package be.cookies.studio.core.discord;

import be.cookies.studio.core.model.DiscordPresenceSettings;
import be.cookies.studio.core.model.ModLoader;

import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * What Cookie Core is doing right now, and which part of it Discord shows: a running game, then a
 * starting game, then an installation or update, then the page being browsed.
 */
public final class DiscordPresenceState {
    public enum Page {
        LAUNCHER,
        STUDIO,
        PERSONAL
    }

    /** Public description of an instance. Never holds a path or an account. */
    public record Game(
            String id,
            String name,
            String minecraft,
            ModLoader loader,
            boolean official,
            String assetKey) {}

    private record Operation(Game game, boolean update) {}

    private record Session(long pid, Game game, Instant started) {}

    private static final String STUDIO = "Cookies Studio";
    private static final String BRAND = "Cookie Core — Cookies Studio";

    private final Instant opened;
    private Page page = Page.LAUNCHER;
    private boolean launcherClosed;
    private final Map<String, Operation> operations = new LinkedHashMap<>();
    private final Map<String, Game> starting = new LinkedHashMap<>();
    private final Map<Long, Session> sessions = new LinkedHashMap<>();

    public DiscordPresenceState(Instant opened) {
        this.opened = opened;
    }

    public synchronized void page(Page value) {
        page = value;
    }

    /** From now on, only games may be shown. */
    public synchronized void launcherClosed() {
        launcherClosed = true;
    }

    public synchronized boolean isPlaying() {
        return !sessions.isEmpty();
    }

    public synchronized void operation(Game game, boolean update) {
        operations.put(game.id(), new Operation(game, update));
    }

    public synchronized void operationDone(String id) {
        operations.remove(id);
    }

    public synchronized void starting(Game game) {
        starting.put(game.id(), game);
    }

    public synchronized boolean isStarting(String id) {
        return starting.containsKey(id);
    }

    public synchronized void startFailed(String id) {
        starting.remove(id);
    }

    public synchronized void playing(long pid, Game game, Instant started) {
        starting.remove(game.id());
        sessions.put(pid, new Session(pid, game, started));
    }

    public synchronized void ended(long pid) {
        sessions.remove(pid);
    }

    /** Empty when nothing may be shown with these preferences. */
    public synchronized Optional<DiscordActivity> current(DiscordPresenceSettings show) {
        if (!show.enabled()) return Optional.empty();
        // Several games at once: the one started last, always the same for the same games.
        var session =
                sessions.values().stream()
                        .max(Comparator.comparing(Session::started).thenComparing(Session::pid));
        if (session.isPresent()) {
            var game = session.get().game();
            return Optional.of(
                    game(
                            "Joue à " + title(game, show),
                            versions(game, show),
                            game,
                            show,
                            session.get().started()));
        }
        var launch = last(starting);
        if (launch != null)
            return Optional.of(
                    game("Démarrage " + of(launch, show), versions(launch, show), launch, show, null));
        if (launcherClosed || !show.launcherActivity()) return Optional.empty();
        var operation = last(operations);
        if (operation != null) {
            String verb = operation.update() ? "Mise à jour " : "Installation ";
            return Optional.of(
                    game(
                            verb + of(operation.game(), show),
                            operation.update() ? "Mise à jour du modpack" : "Préparation du modpack",
                            operation.game(),
                            show,
                            null));
        }
        return Optional.of(
                switch (page) {
                    case LAUNCHER -> browsing("Navigation dans le launcher", STUDIO, show);
                    case STUDIO -> browsing("Découverte des modpacks", STUDIO, show);
                    case PERSONAL -> browsing("Gestion de ses instances", "Mes instances", show);
                });
    }

    private DiscordActivity browsing(String details, String state, DiscordPresenceSettings show) {
        return new DiscordActivity(
                details, state, DiscordAssets.LOGO, BRAND, null, null, show.playTime() ? opened : null);
    }

    private static DiscordActivity game(
            String details, String state, Game game, DiscordPresenceSettings show, Instant since) {
        return new DiscordActivity(
                details,
                state,
                image(game, show),
                capitalized(title(game, show)),
                DiscordAssets.LOGO,
                BRAND,
                show.playTime() ? since : null);
    }

    private static String image(Game game, DiscordPresenceSettings show) {
        // The picture of a modpack gives its name away.
        if (game.official()) {
            if (!show.instanceName()) return DiscordAssets.LOGO;
            // Without a key, try the picture named after the modpack: Discord tells if it exists.
            boolean keyed = game.assetKey() != null && !game.assetKey().isBlank();
            return DiscordAssets.resolve(keyed ? game.assetKey() : game.name());
        }
        return game.loader() == ModLoader.VANILLA ? DiscordAssets.VANILLA : DiscordAssets.LOGO;
    }

    private static String title(Game game, DiscordPresenceSettings show) {
        boolean vanilla = !game.official() && game.loader() == ModLoader.VANILLA;
        if (vanilla && (!show.instanceName() || game.name().strip().equalsIgnoreCase("Vanilla")))
            return "Minecraft Vanilla";
        if (show.instanceName()) return game.name();
        return game.official() ? "un modpack" : "Minecraft";
    }

    private static String of(Game game, DiscordPresenceSettings show) {
        return game.official() && !show.instanceName()
                ? "d’un modpack"
                : "de " + title(game, show);
    }

    private static String capitalized(String title) {
        return title.equals("un modpack") ? "Modpack Cookies Studio" : title;
    }

    private static String versions(Game game, DiscordPresenceSettings show) {
        String version = show.minecraftVersion() ? "Minecraft " + game.minecraft() : null;
        String loader =
                !show.modLoader()
                        ? null
                        : switch (game.loader()) {
                            case FORGE -> "Forge";
                            case NEOFORGE -> "NeoForge";
                            case FABRIC -> "Fabric";
                            case QUILT -> "Quilt";
                            case VANILLA -> null;
                        };
        return version == null ? loader : loader == null ? version : version + " • " + loader;
    }

    private static <T> T last(Map<String, T> values) {
        T result = null;
        for (T value : values.values()) result = value;
        return result;
    }
}
