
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
        catch (java.io.IOException error) { startupError = error.getMessage(); return; }
        be.cookies.studio.core.service.SettingsService.get();
    }
    @Override public void stop() { if (session != null) session.close(); }

    @Override
    public void start(Stage stage) {
        if (startupError != null) {
            var alert = new javafx.scene.control.Alert(javafx.scene.control.Alert.AlertType.WARNING);
            alert.setTitle("Cookie Core"); alert.setHeaderText("Lancement indisponible");
            alert.setContentText(startupError); alert.showAndWait();
            javafx.application.Platform.exit(); return;
        }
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
        Media media = new Media(videoUrl.toExternalForm());
        MediaPlayer player = new MediaPlayer(media);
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
        Runnable terminerIntroduction = () -> {
            player.dispose();
            afficherInterfacePrincipale(stage);
            introStage.close();
        };

        // Lorsque la vidéo se termine
        player.setOnEndOfMedia(terminerIntroduction);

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
        player.play();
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
    }
}
