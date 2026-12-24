
package be.cookies.studio.core;
import be.cookies.studio.core.controller.ShellController;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.scene.layout.StackPane;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.scene.media.MediaView;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

import java.net.URL;
import java.util.Objects;

public class CookieCoreApp extends Application {
    private be.cookies.studio.core.service.LauncherSession session;
    private String startupError;
    private String launcherVersion = "development";
    @Override public void init() {
        try { launcherVersion = be.cookies.studio.core.distribution.LauncherUpdate.version(); } catch (Exception ignored) { }
        try { session = be.cookies.studio.core.service.LauncherSession.acquire(); }
        catch (java.io.IOException | IllegalStateException error) { startupError = error.getMessage(); return; }
        be.cookies.studio.core.service.SettingsService.get();
    }
    @Override public void stop() {
        if (session != null) session.close();
    }

    @Override
    public void start(Stage stage) {
        if (startupError != null) {
            var alert = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.WARNING);
            alert.setTitle("Cookie Core"); alert.setHeaderText("Lancement indisponible");
            alert.setContentText(startupError); alert.showAndWait();
            javafx.application.Platform.exit(); return;
        }
        be.cookies.studio.core.discord.DiscordPresenceService.get().start();
        var logoUrl = getClass().getResource("/images/logo/logo-core.png");

        if (logoUrl == null) {
            throw new IllegalStateException("Logo introuvable");
        }
        stage.getIcons().add(new Image(logoUrl.toExternalForm()));

        // Récupération de la vidéo d'introduction
        URL videoUrl = getClass().getResource(
                "/videos/CoreIntro.mp4"
        );

        // Si la vidéo est absente, ouvrir directement le launcher
        if (videoUrl == null) {
            afficherInterfacePrincipale(stage);
            return;
        }

        Stage introStage = new Stage();
        introStage.initStyle(StageStyle.UNDECORATED);
        introStage.setResizable(false);
        introStage.getIcons().add(new Image(logoUrl.toExternalForm()));

        // Création du lecteur vidéo
        final Media media;
        final MediaPlayer player;
        try {
            media = new Media(videoUrl.toExternalForm());
            player = new MediaPlayer(media);
        } catch (javafx.scene.media.MediaException | IllegalArgumentException error) {
            System.err.println("Introduction indisponible : " + error.getClass().getSimpleName());
            afficherInterfacePrincipale(stage);
            return;
        }
        MediaView mediaView = new MediaView(player);

        // Conteneur de la vidéo
        StackPane root = new StackPane(mediaView);
        

        Scene introScene = new Scene(root, 900, 600);
        be.cookies.studio.core.service.ThemeService.restore();
        be.cookies.studio.core.service.ThemeService.attach(introScene);

        // Adaptation de la vidéo aux dimensions de la fenêtre
        mediaView.setPreserveRatio(true);
        mediaView.fitWidthProperty().bind(
                introScene.widthProperty()
        );
        mediaView.fitHeightProperty().bind(
                introScene.heightProperty()
        );

        // Action commune pour quitter l'introduction
        var timeout = new javafx.animation.PauseTransition(javafx.util.Duration.seconds(25));
        var finished = new java.util.concurrent.atomic.AtomicBoolean();
        Runnable terminerIntroduction = () -> {
            if (!finished.compareAndSet(false, true)) return;
            timeout.stop();
            player.dispose();
            afficherInterfacePrincipale(stage);
            introStage.close();
        };

        // Lorsque la vidéo se termine
        player.setOnEndOfMedia(terminerIntroduction);
        player.setOnHalted(terminerIntroduction);
        media.setOnError(terminerIntroduction);
        timeout.setOnFinished(event -> terminerIntroduction.run());

        // Si la lecture rencontre une erreur
        player.setOnError(() -> {
            System.err.println(
                    "Erreur vidéo : " + player.getError()
            );
            terminerIntroduction.run();
        });

        // Affichage de l'introduction
        introStage.setScene(introScene);
        introStage.show();

        // Démarrage de la lecture
        timeout.play();
        try {
            if (media.getError() != null || player.getError() != null) terminerIntroduction.run();
            else player.play();
        } catch (javafx.scene.media.MediaException error) {
            terminerIntroduction.run();
        }
    }

    private void afficherInterfacePrincipale(Stage stage) {
        try {
            FXMLLoader loader = new FXMLLoader(
                    Objects.requireNonNull(
                            getClass().getResource(
                                    "/view/shell-view.fxml"
                            ),
                            "Le fichier /view/shell-view.fxml est introuvable"
                    )
            );

            Parent root = loader.load();
            ShellController shellController = loader.getController();
            shellController.setHostServices(getHostServices());
            Scene scene = new Scene(root,1280,720);
            be.cookies.studio.core.service.ThemeService.restore();
            be.cookies.studio.core.service.ThemeService.attach(scene);
            stage.setTitle("Cookie Core " + launcherVersion + " — Cookies Studio");
            stage.setMinWidth(760); stage.setMinHeight(480);
            stage.setMaximized(true);
            stage.setScene(scene);
            stage.addEventHandler(javafx.stage.WindowEvent.WINDOW_CLOSE_REQUEST,
                    event -> be.cookies.studio.core.discord.DiscordPresenceService.get().windowClosedByPlayer());
            stage.show();
            be.cookies.studio.core.distribution.LauncherUpdate.afterShown(stage);


        } catch (Exception e) {
            throw new RuntimeException(
                    "Impossible de charger l'interface principale", e
            );
        }
    }

    public static void main(String[] args) {
        launch(args);
        // The interface and its locks are gone. A running game may keep its Discord presence.
        be.cookies.studio.core.discord.DiscordPresenceService.get().finish();
    }
}
