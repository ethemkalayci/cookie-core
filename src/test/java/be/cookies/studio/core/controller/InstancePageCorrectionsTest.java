package be.cookies.studio.core.controller;

import static org.junit.jupiter.api.Assertions.*;

import be.cookies.studio.core.model.*;
import be.cookies.studio.core.service.ThemeService;

import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.Window;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;

class InstancePageCorrectionsTest {
    @TempDir Path temp;

    @Test
    void personalSectionExcludesOfficialAndContentTabsStayInsidePage() throws Exception {
        var ready = new CountDownLatch(1);
        try {
            Platform.startup(
                    () -> {
                        Platform.setImplicitExit(false);
                        ready.countDown();
                    });
        } catch (IllegalStateException e) {
            ready.countDown();
        }
        assertTrue(ready.await(10, TimeUnit.SECONDS));
        var done = new CompletableFuture<Void>();
        Platform.runLater(
                () -> {
                    try {
                        var loader =
                                new FXMLLoader(getClass().getResource("/view/instance-view.fxml"));
                        loader.setControllerFactory(
                                t ->
                                        new InstanceController(
                                                false,
                                                new be.cookies.studio.core.service.InstanceManager(
                                                        temp)));
                        ScrollPane root = loader.load();
                        ThemeService.attach(new Scene(root, 1050, 760));
                        root.applyCss();
                        root.layout();
                        InstanceController controller = loader.getController();
                        var official =
                                new OfficialInstance(
                                        1,
                                        "1.20.1",
                                        "alpha",
                                        ModLoader.VANILLA,
                                        "",
                                        "Official fixture",
                                        "",
                                        "",
                                        "");
                        var personal =
                                new LocalInstance(
                                        "cookiecore-personal-" + UUID.randomUUID(),
                                        UUID.randomUUID().toString(),
                                        "Personal fixture",
                                        temp.resolve("personal").toString(),
                                        "1.20.1",
                                        ModLoader.VANILLA,
                                        "",
                                        "",
                                        null);
                        var managed =
                                new LocalInstance(
                                        "cookiecore-official-1",
                                        UUID.randomUUID().toString(),
                                        "Official fixture",
                                        temp.resolve("official").toString(),
                                        "1.20.1",
                                        ModLoader.VANILLA,
                                        "",
                                        "",
                                        official);
                        controller.display(List.of(managed, personal), List.of(official));
                        assertNull(root.lookup("#instancesGrid"));
                        assertNotNull(root.lookup("#bannerPane"));
                        var selector = (ComboBox<?>) root.lookup("#instanceSelector");
                        assertEquals(List.of(official), selector.getItems());
                        var second =
                                new OfficialInstance(
                                        2,
                                        "1.21",
                                        "2",
                                        ModLoader.VANILLA,
                                        "",
                                        "Second",
                                        "",
                                        "",
                                        "");
                        controller.display(List.of(managed, personal), List.of(official, second));
                        ((Button) root.lookup("#previousInstanceButton")).fire();
                        assertEquals(
                                "Second", ((Label) root.lookup("#instanceNameLabel")).getText());
                        ((Button) root.lookup("#nextInstanceButton")).fire();
                        assertEquals(official, selector.getValue());
                        org.junit.jupiter.api.Assertions.assertNull(root.lookup("#studioDetails"));
                    org.junit.jupiter.api.Assertions.assertNull(root.lookup("#newsNav"));
                    org.junit.jupiter.api.Assertions.assertEquals(
                            java.util.List.of("Désinstaller l’instance", "Restaurer une instance…"),
                            ((javafx.scene.control.MenuButton) root.lookup("#studioMenu")).getItems().stream()
                                    .map(javafx.scene.control.MenuItem::getText).toList());
                    controller.details(managed.id());
                        root.applyCss();
                        root.layout();
                        int windows = Window.getWindows().size();
                        for (String tab : List.of("Mods", "Packs de ressources", "Shaders")) {
                            root.lookupAll(".button").stream()
                                    .filter(n -> n instanceof Button b && b.getText().equals(tab))
                                    .map(n -> (Button) n)
                                    .findFirst()
                                    .orElseThrow()
                                    .fire();
                            assertEquals(windows, Window.getWindows().size());
                            assertEquals(
                                    switch (tab) {
                                        case "Mods" -> "MODS";
                                        case "Shaders" -> "SHADERS";
                                        default -> "RESOURCE_PACKS";
                                    },
                                    ((be.cookies.studio.core.ui.InstanceContentsPane)
                                                    root.lookup("#inlineContentList").getParent())
                                            .selectedKind()
                                            .name());
                        }
                        controller.display(List.of(managed, personal), List.of());
                        root.lookupAll(".button").stream()
                                .filter(
                                        n ->
                                                n instanceof Button b
                                                        && b.getText().contains("Cookies Studio"))
                                .map(n -> (Button) n)
                                .findFirst()
                                .orElseThrow()
                                .fire();
                        assertTrue(selector.getItems().isEmpty());
                        assertTrue(((Button) root.lookup("#instancePlayButton")).isDisabled());
                        done.complete(null);
                    } catch (Throwable error) {
                        done.completeExceptionally(error);
                    }
                });
        done.get(20, TimeUnit.SECONDS);
    }
}
