package be.cookies.studio.core.controller;

import static org.junit.jupiter.api.Assertions.*;

import be.cookies.studio.core.service.ThemeService;
import be.cookies.studio.core.ui.ImmersiveShell;

import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.stage.Stage;

import org.junit.jupiter.api.Test;

import java.util.concurrent.*;

/** Captures des vrais FXML, sans réseau, connexion ni création de données joueur. */
class ImmersiveVisualTest {
    private <T> T fx(Callable<T> work) throws Exception {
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
        var result = new CompletableFuture<T>();
        Platform.runLater(
                () -> {
                    try {
                        result.complete(work.call());
                    } catch (Throwable e) {
                        result.completeExceptionally(e);
                    }
                });
        return result.get(20, TimeUnit.SECONDS);
    }

    @Test
    void realViewsRenderAfterArtworkLoadAtBothDesktopSizes() throws Exception {
        var loader = new FXMLLoader(getClass().getResource("/view/shell-view.fxml"));
        loader.setControllerFactory(t -> new ShellController(false));
        ImmersiveShell shell = fx(() -> loader.load());
        Stage stage =
                fx(
                        () -> {
                            var window = new Stage();
                            window.setScene(new Scene(shell, 1280, 720));
                            ThemeService.attach(window.getScene());
                            window.show();
                            return window;
                        });
        try {
            for (String id :
                    new String[] {
                        "accueilButton",
                        "instancesButton",
                        "vanillaButton",
                        "settingsButton",
                        "accountButton"
                    }) {
                fx(
                        () -> {
                            ((Button) loader.getNamespace().get(id)).fire();
                            return null;
                        });
                Thread.sleep(450);
                for (int[] size :
                        new int[][] {
                            {760, 480},
                            {1280, 720},
                            {1366, 768},
                            {1920, 1080},
                            {2560, 1440},
                            {2560, 1600},
                            {3440, 1440}
                        })
                    fx(
                            () -> {
                                shell.resize(size[0], size[1]);
                                shell.applyCss();
                                shell.layout();
                                shell.layout();
                                assertNotNull(shell.displayedImage());
                                for (var node : shell.lookupAll(".scroll-pane"))
                                    if (node instanceof ScrollPane scroll) scroll.setVvalue(0);
                                shell.layout();
                                var page = (javafx.scene.layout.Region) shell.lookup(".page");
                                assertNotNull(page, id);
                                var host = (javafx.scene.layout.Region) page.getParent();
                                assertEquals(
                                        (host.getWidth() - page.getWidth()) / 2,
                                        page.getLayoutX(),
                                        1,
                                        id + " centered");
                                assertTrue(page.getWidth() <= host.getWidth() + 1, id + " fits");
                                for (var node : page.lookupAll(".scroll-pane"))
                                    if (node instanceof ScrollPane scroll) {
                                        assertTrue(
                                                scroll.getContent().getLayoutBounds().getWidth()
                                                        <= scroll.getViewportBounds().getWidth()
                                                                + 2,
                                                id + " scroll content fits");
                                    }
                                var shade =
                                        (javafx.scene.layout.Region) shell.lookup(".world-shade");
                                assertEquals(size[0], shade.getWidth(), .5);
                                ThemeViewsTest.snapshot(
                                        shell,
                                        "build/glass-"
                                                + id
                                                + "-"
                                                + size[0]
                                                + "x"
                                                + size[1]
                                                + ".png");
                                return null;
                            });
            }
        } finally {
            fx(
                    () -> {
                        stage.close();
                        return null;
                    });
        }
    }

    @Test
    void populatedCardsAndOfficialContents(
            @org.junit.jupiter.api.io.TempDir java.nio.file.Path temp) throws Exception {
        var manager = new be.cookies.studio.core.service.InstanceManager(temp);
        var banner =
                getClass().getResource("/images/banners/default-background.png").toExternalForm();
        var loader = be.cookies.studio.core.model.ModLoader.FABRIC;
        var official =
                new be.cookies.studio.core.model.OfficialInstance(
                                7,
                                "1.20.1",
                                "1.4",
                                loader,
                                "0.16",
                                "Au-delà des cimes",
                                banner,
                                "",
                                "")
                        .withDescription(
                                "Explore les sommets et installe ton premier camp en altitude.");
        var folder = temp.resolve("prism-data/instances/cookiecore-official-7");
        var profile =
                new be.cookies.studio.core.model.LocalInstance(
                        "cookiecore-official-7",
                        java.util.UUID.randomUUID().toString(),
                        official.getName(),
                        folder.toString(),
                        "1.20.1",
                        loader,
                        "0.16",
                        banner,
                        official);
        var files = folder.resolve(".minecraft");
        java.nio.file.Files.createDirectories(files.resolve("mods"));
        java.nio.file.Files.createDirectories(temp.resolve("inventory"));
        var json = new com.google.gson.Gson().toJson(profile);
        java.nio.file.Files.writeString(folder.resolve(".cookiecore-instance.json"), json);
        java.nio.file.Files.writeString(temp.resolve("inventory/" + profile.id() + ".json"), json);
        java.nio.file.Files.writeString(
                folder.resolve("instance.cfg"),
                "InstanceType=OneSix\n"
                        + "name=Alpes\n"
                        + "totalTimePlayed=8255\n"
                        + "lastLaunchTime=1772400000000\n");
        java.nio.file.Files.writeString(
                folder.resolve("mmc-pack.json"),
                "{\"formatVersion\":1,\"components\":[{\"uid\":\"net.minecraft\",\"version\":\"1.20.1\"}]}");
        for (int i = 0; i < 320; i++) {
            try (var zip =
                    new java.util.zip.ZipOutputStream(
                            java.nio.file.Files.newOutputStream(
                                    files.resolve("mods/mod" + i + ".jar")))) {
                zip.putNextEntry(new java.util.zip.ZipEntry("fabric.mod.json"));
                zip.write(
                        ("{\"id\":\"mod"
                                        + i
                                        + "\",\"name\":\"Exploration "
                                        + i
                                        + "\",\"version\":\"1.2\",\"authors\":[\"Studio\"],\"description\":\"Données"
                                        + " de test\"}")
                                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }
        }
        for (var name : java.util.List.of("Aquarelle", "Brume", "Crépuscule", "Douce lumière")) {
            var dir = java.nio.file.Files.createDirectories(files.resolve("resourcepacks/" + name));
            java.nio.file.Files.writeString(
                    dir.resolve("pack.mcmeta"),
                    "{\"pack\":{\"pack_format\":15,\"description\":\"Textures et couleurs du"
                            + " paysage\",\"author\":\"Atelier\"}}");
            try (var in = getClass().getResourceAsStream("/images/logo/logo-core.png")) {
                java.nio.file.Files.copy(in, dir.resolve("pack.png"));
            }
        }
        java.nio.file.Files.writeString(
                files.resolve("options.txt"), "resourcePacks:[\"vanilla\",\"file/Brume\"]");
        var window = new Stage[1];
        var studioController = new InstanceController[1];
        var shell =
                fx(
                        () -> {
                            var l = new FXMLLoader(getClass().getResource("/view/shell-view.fxml"));
                            l.setControllerFactory(type -> new ShellController(false));
                            ImmersiveShell root = l.load();
                            ThemeService.attach(new Scene(root, 1366, 768));
                            ((Button) l.getNamespace().get("instancesButton")).fire();
                            var view =
                                    new FXMLLoader(
                                            getClass().getResource("/view/instance-view.fxml"));
                            var ui = new InstanceController(false, manager);
                            studioController[0] = ui;
                            view.setControllerFactory(type -> ui);
                            ((javafx.scene.layout.BorderPane)
                                            l.getNamespace().get("contentContainer"))
                                    .setCenter(view.load());
                            window[0] = new Stage();
                            window[0].setScene(root.getScene());
                            window[0].show();
                            ui.setArtworkConsumer(root::showArtwork);
                            ui.display(java.util.List.of(profile), java.util.List.of(official));

                            root.applyCss();
                            root.layout();
                            return root;
                        });
        Thread.sleep(500);
        fx(
                () -> {
                    shell.applyCss();
                    shell.layout();
                    ThemeViewsTest.snapshot(shell, "build/studio-restored.png");
                    org.junit.jupiter.api.Assertions.assertNull(shell.lookup("#studioDetails"));
                    org.junit.jupiter.api.Assertions.assertNull(shell.lookup("#newsNav"));
                    org.junit.jupiter.api.Assertions.assertEquals(
                            java.util.List.of("Désinstaller l’instance", "Restaurer une instance…"),
                            ((javafx.scene.control.MenuButton) shell.lookup("#studioMenu")).getItems().stream()
                                    .map(javafx.scene.control.MenuItem::getText).toList());
                    studioController[0].details(profile.id());
                    return null;
                });
        for (var section : java.util.List.of("Mods", "Packs de ressources")) {
            if (!section.equals("Mods"))
                fx(
                        () -> {
                            shell.lookupAll(".button").stream()
                                    .filter(
                                            n ->
                                                    n instanceof Button b
                                                            && b.getText().startsWith(section))
                                    .map(n -> (Button) n)
                                    .findFirst()
                                    .orElseThrow()
                                    .fire();
                            return null;
                        });
            int expected = section.equals("Mods") ? 320 : 4;
            for (int i = 0;
                    i < 100
                            && fx(
                                            () ->
                                                    ((ListView<?>)
                                                                    shell.lookup(
                                                                            "#inlineContentList"))
                                                            .getItems()
                                                            .size())
                                    != expected;
                    i++) Thread.sleep(100);
            Thread.sleep(400);
            fx(
                    () -> {
                        shell.applyCss();
                        shell.layout();
                        shell.layout();
                        var list = (ListView<?>) shell.lookup("#inlineContentList");
                        assertEquals(expected, list.getItems().size());
                        assertTrue(list.lookupAll(".list-cell").size() < 30);
                        assertEquals(
                                section.equals("Mods"), list.lookupAll(".pack-switch").isEmpty());
                        ThemeViewsTest.snapshot(shell, "build/instance-" + expected + ".png");
                        return null;
                    });
        }
        fx(
                () -> {
                    ((Button) shell.lookup("#vanillaButton")).fire();
                    assertTrue(shell.lookup("#vanillaButton").getStyleClass().contains("active"));
                    var view = new FXMLLoader(getClass().getResource("/view/vanilla-view.fxml"));
                    var ui = new InstanceController(false, manager);
                    view.setControllerFactory(type -> ui);
                    ((javafx.scene.layout.BorderPane) shell.lookup("#contentContainer"))
                            .setCenter(view.load());
                    var profiles =
                            new java.util.ArrayList<be.cookies.studio.core.model.LocalInstance>();
                    for (var name :
                            java.util.List.of(
                                    "Au-delà des cimes", "Récif de corail", "Mon aventure")) {
                        String id = java.util.UUID.randomUUID().toString();
                        profiles.add(
                                new be.cookies.studio.core.model.LocalInstance(
                                        "cookiecore-personal-" + id,
                                        id,
                                        name,
                                        folder.toString(),
                                        "1.20.1",
                                        loader,
                                        "0.16",
                                        profiles.isEmpty() ? banner : "",
                                        null));
                    }
                    ui.display(profiles, java.util.List.of());
                    shell.applyCss();
                    shell.layout();
                    return null;
                });
        Thread.sleep(400);
        fx(
                () -> {
                    shell.applyCss();
                    shell.layout();
                    ThemeViewsTest.snapshot(shell, "build/profiles.png");
                    window[0].close();
                    return null;
                });
    }
}
