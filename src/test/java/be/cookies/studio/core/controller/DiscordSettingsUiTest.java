package be.cookies.studio.core.controller;

import static org.junit.jupiter.api.Assertions.*;

import be.cookies.studio.core.model.DiscordPresenceSettings;
import be.cookies.studio.core.service.SettingsService;
import be.cookies.studio.core.service.ThemeService;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.CheckBox;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

class DiscordSettingsUiTest {
    @TempDir Path root;

    private static <T> T fx(Callable<T> action) throws Exception {
        try {
            Platform.startup(() -> Platform.setImplicitExit(false));
        } catch (IllegalStateException started) {
            // Shared by the whole test run.
        }
        var result = new CompletableFuture<T>();
        Platform.runLater(
                () -> {
                    try {
                        result.complete(action.call());
                    } catch (Throwable failure) {
                        result.completeExceptionally(failure);
                    }
                });
        return result.get(40, TimeUnit.SECONDS);
    }

    @Test
    void everythingIsOnAndAChoiceIsSavedAtOnce() throws Exception {
        var settings = new SettingsService(root);
        var loader =
                fx(() -> {
                    var l = new FXMLLoader(getClass().getResource("/view/settings-view.fxml"));
                    l.setControllerFactory(type -> new SettingsController(settings));
                    Parent view = l.load();
                    ThemeService.attach(new Scene(view, 1200, 900));
                    return l;
                });
        var names = loader.getNamespace();
        fx(() -> {
            for (String id :
                    List.of(
                            "discordEnabled",
                            "discordLauncher",
                            "discordName",
                            "discordTime",
                            "discordVersion",
                            "discordLoader"))
                assertTrue(((CheckBox) names.get(id)).isSelected(), id);
            assertFalse(Files.exists(root.resolve("settings.json")));
            ((CheckBox) names.get("discordEnabled")).fire();
            assertTrue(((CheckBox) names.get("discordName")).isDisabled());
            return null;
        });
        long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (settings.current().discord().enabled() && System.nanoTime() < limit) Thread.sleep(20);
        assertEquals(
                new DiscordPresenceSettings(false, true, true, true, true, true),
                new SettingsService(root).current().discord());
    }
}
