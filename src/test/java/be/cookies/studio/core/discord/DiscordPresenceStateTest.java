package be.cookies.studio.core.discord;

import static org.junit.jupiter.api.Assertions.*;

import be.cookies.studio.core.discord.DiscordPresenceState.Game;
import be.cookies.studio.core.discord.DiscordPresenceState.Page;
import be.cookies.studio.core.model.DiscordPresenceSettings;
import be.cookies.studio.core.model.ModLoader;
import org.junit.jupiter.api.Test;

import java.time.Instant;

class DiscordPresenceStateTest {
    private static final Instant OPEN = Instant.ofEpochSecond(1_000);
    private static final DiscordPresenceSettings ALL = DiscordPresenceSettings.defaults();
    private static final Game NEO =
            new Game("cookiecore-official-5", "NeoDino", "1.20.1", ModLoader.FORGE, true, "neodino");
    private static final Game GOOSE =
            new Game("cookiecore-official-6", "Goose World", "26.2", ModLoader.FABRIC, true, "goose world");

    private final DiscordPresenceState state = new DiscordPresenceState(OPEN);

    private static Game personal(String name, ModLoader loader) {
        return new Game("cookiecore-personal-x", name, "1.21.4", loader, false, null);
    }

    private DiscordActivity shown() {
        return state.current(ALL).orElseThrow();
    }

    @Test
    void openingNeedsNoAction() {
        var activity = shown();
        assertEquals("Navigation dans le launcher", activity.details());
        assertEquals("Cookies Studio", activity.state());
        assertEquals("cookies_core", activity.largeImage());
        assertEquals("Cookie Core — Cookies Studio", activity.largeText());
        assertNull(activity.smallImage());
        assertEquals(OPEN, activity.since());
        state.page(Page.STUDIO);
        assertEquals("Découverte des modpacks", shown().details());
        state.page(Page.PERSONAL);
        assertEquals("Gestion de ses instances", shown().details());
        assertEquals("Mes instances", shown().state());
    }

    @Test
    void prioritiesAndReturnToTheLauncher() {
        state.operation(NEO, false);
        assertEquals("Installation de NeoDino", shown().details());
        assertEquals("Préparation du modpack", shown().state());
        assertEquals("neodino", shown().largeImage());
        state.operation(NEO, true);
        assertEquals("Mise à jour de NeoDino", shown().details());
        state.starting(NEO);
        assertEquals("Démarrage de NeoDino", shown().details());
        assertNull(shown().since());
        var started = Instant.ofEpochSecond(5_000);
        state.playing(8, NEO, started);
        state.page(Page.STUDIO);
        assertEquals("Joue à NeoDino", shown().details());
        assertEquals("Minecraft 1.20.1 • Forge", shown().state());
        assertEquals("NeoDino", shown().largeText());
        assertEquals("cookies_core", shown().smallImage());
        assertEquals(started, shown().since());
        state.operationDone(NEO.id());
        state.ended(8);
        assertEquals("Découverte des modpacks", shown().details());
        assertEquals(OPEN, shown().since());
    }

    @Test
    void latestGameWinsThenThePreviousOneComesBack() {
        state.playing(12, GOOSE, Instant.ofEpochSecond(9_000));
        state.playing(8, NEO, Instant.ofEpochSecond(5_000));
        assertEquals("Joue à Goose World", shown().details());
        assertEquals("goose-world", shown().largeImage());
        state.ended(12);
        assertEquals("Joue à NeoDino", shown().details());
    }

    @Test
    void modpackWithoutKeyTriesItsOwnName() {
        for (String key : new String[] {null, " "}) {
            state.playing(8, new Game("a", "Goose World", "26.2", ModLoader.FABRIC, true, key), OPEN);
            assertEquals("goose-world", shown().largeImage());
        }
        state.playing(8, new Game("a", "NeoDino", "1.20.1", ModLoader.FORGE, true, null), OPEN);
        assertEquals("neodino", shown().largeImage());
        state.playing(8, new Game("a", "Été", "26.2", ModLoader.FABRIC, true, null), OPEN);
        assertEquals("cookies_core", shown().largeImage());
    }

    @Test
    void failedLaunchReturnsToTheLauncher() {
        state.starting(NEO);
        state.startFailed(NEO.id());
        assertEquals("Navigation dans le launcher", shown().details());
    }

    @Test
    void personalAndVanillaGames() {
        state.playing(1, personal("Mon monde", ModLoader.VANILLA), OPEN);
        assertEquals("Joue à Mon monde", shown().details());
        assertEquals("Minecraft 1.21.4", shown().state());
        assertEquals("vanilla", shown().largeImage());
        state.playing(1, personal("Vanilla", ModLoader.VANILLA), OPEN);
        assertEquals("Joue à Minecraft Vanilla", shown().details());
        state.playing(1, personal("Tests", ModLoader.NEOFORGE), OPEN);
        assertEquals("Minecraft 1.21.4 • NeoForge", shown().state());
        assertEquals("cookies_core", shown().largeImage());
        assertNull(shown().smallImage());
    }

    @Test
    void preferencesHideWhatTheyName() {
        state.playing(8, NEO, OPEN);
        var hidden =
                state.current(new DiscordPresenceSettings(true, true, false, false, true, false))
                        .orElseThrow();
        assertEquals("Joue à un modpack", hidden.details());
        assertEquals("Minecraft 1.20.1", hidden.state());
        assertNull(hidden.since());
        assertFalse(hidden.json().toString().toLowerCase().contains("neodino"));
        assertEquals(
                "Forge",
                state.current(new DiscordPresenceSettings(true, true, true, true, false, true))
                        .orElseThrow()
                        .state());
        assertNull(
                state.current(new DiscordPresenceSettings(true, true, true, true, false, false))
                        .orElseThrow()
                        .state());
        var gamesOnly = new DiscordPresenceSettings(true, false, true, true, true, true);
        assertTrue(state.current(gamesOnly).isPresent());
        state.ended(8);
        assertTrue(state.current(gamesOnly).isEmpty());
        state.operation(NEO, false);
        assertTrue(state.current(gamesOnly).isEmpty());
        assertTrue(
                state.current(new DiscordPresenceSettings(false, true, true, true, true, true))
                        .isEmpty());
    }

    @Test
    void assetKeysAndFallback() {
        assertEquals("neodino", DiscordAssets.resolve(" NeoDino "));
        assertEquals("goose-world", DiscordAssets.resolve("goose world"));
        for (String key : new String[] {null, "", "  ", "https://example.org/a.png", "é", "a".repeat(65)})
            assertEquals("cookies_core", DiscordAssets.resolve(key));
    }

    @Test
    void jsonHasButtonTimeAndBoundedTexts() {
        var activity =
                new DiscordActivity("x".repeat(300), "a\nb", "neodino", "N", null, null, OPEN);
        var json = activity.json();
        assertEquals(128, json.get("details").getAsString().length());
        assertEquals("a b", json.get("state").getAsString());
        assertEquals(1_000_000, json.getAsJsonObject("timestamps").get("start").getAsLong());
        assertFalse(json.getAsJsonObject("assets").has("large_text"));
        var button = json.getAsJsonArray("buttons").get(0).getAsJsonObject();
        assertEquals("Télécharger Cookie Core", button.get("label").getAsString());
        assertEquals(
                "https://ethemkalayci.github.io/cookie-core-data/", button.get("url").getAsString());
    }

    @Test
    void closedLauncherOnlyShowsGames() {
        state.operation(NEO, false);
        state.playing(8, NEO, OPEN);
        state.launcherClosed();
        assertEquals("Joue à NeoDino", shown().details());
        state.ended(8);
        assertTrue(state.current(ALL).isEmpty());
    }
}
