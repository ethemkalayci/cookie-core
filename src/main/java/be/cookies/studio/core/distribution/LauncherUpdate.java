package be.cookies.studio.core.distribution;

import javafx.application.Platform;
import javafx.scene.control.*;
import javafx.stage.Window;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.time.Instant;
import java.util.UUID;
import static java.nio.file.StandardOpenOption.*;

/** Launcher updates never use the Prism or instance directories. */
public final class LauncherUpdate {
    private LauncherUpdate() {}
    public static String version() throws Exception {
        try(var in=LauncherUpdate.class.getResourceAsStream("/version.txt")) { return new String(in.readAllBytes()).trim(); }
    }
    public static byte[] key() throws Exception {
        try(var in=LauncherUpdate.class.getResourceAsStream("/distribution-key.der")) {
            if(in==null)throw new IllegalStateException("No trusted release key provisioned"); return in.readAllBytes();
        }
    }
    public static Path root() { return Path.of(System.getenv("LOCALAPPDATA"),"CookiesStudio","CookieCore-updates"); }
    public static Path installed(String version) {
        Release.compare(version,version);
        Path runtime=Path.of(System.getProperty("java.home")).toAbsolutePath().normalize();
        if(!runtime.endsWith("runtime"))return Path.of(System.getenv("LOCALAPPDATA"),"CookieCore-"+version,"CookieCore-"+version+".exe");
        return executable(runtime.getParent(),version);
    }
    static Path executable(Path directory,String version) {
        Release.compare(version,version);
        return directory.resolve("CookieCore-"+version+".exe");
    }
    static Path nextTo(Path current,String version){
        return executable(current.getParent().resolveSibling("CookieCore-"+version),version);
    }
    public static boolean packaged() {
        String exe=System.getProperty("jpackage.app-path");
        try {return exe!=null && System.getProperty("os.arch").equals("amd64")
                && Files.isSameFile(Path.of(exe),installed(version()));}
        catch(Exception e){return false;}
    }
    public static void configureLaunch(String[] args) {
        if (java.util.Arrays.asList(args).contains("--cookiecore-retained"))
            System.setProperty("cookiecore.retainedLaunch", "true");
    }
    private static boolean retainedLaunch() {
        return Boolean.getBoolean("cookiecore.retainedLaunch") || "1".equals(System.getenv("COOKIECORE_RETAINED_LAUNCH"));
    }
    public static void afterShown(Window owner) {
        if(!packaged() || retainedLaunch())return;
        Thread.ofVirtual().name("launcher-update").start(()->{
            try {
                // Health acknowledgement is off the JavaFX thread and cannot select an arbitrary path.
                String move=System.getenv("COOKIECORE_MOVE_HEALTH");
                if(Activation.validId(move)){
                    Files.writeString(root().resolve(move).resolve("started"),version(),CREATE_NEW);
                    return;
                }
                String token=System.getenv("COOKIECORE_UPDATE_HEALTH");
                if(Activation.validId(token)) {
                    var parent=ProcessHandle.current().parent();
                    // Le processus natif jpackage peut être entre l’interface et l’assistant.
                    if(parent.isPresent() && parent.get().info().command().map(Path::of).filter(installed(version())::equals).isPresent())
                        parent=parent.get().parent();
                    var command=parent.flatMap(p -> p.info().command());
                    Files.writeString(root().resolve(token).resolve("healthy"),version(),CREATE_NEW);
                    if(parent.isEmpty())return;
                    var helper=parent.get();
                    helper.onExit().get(120,java.util.concurrent.TimeUnit.SECONDS);
                    if(command.isPresent())PreviousInstallation.cleanup(root(),token,Path.of(command.get()),installed(version()),version());
                    return;
                }
                byte[] trusted=key();
                Files.createDirectories(root());
                var client=new ReleaseClient();
                byte[] bytes=client.metadata("release.json"), sig=client.metadata("release.sig");
                var release=Release.verify(bytes,sig,trusted,version(),Instant.now());
                Platform.runLater(() -> schedule(owner, release, bytes, sig));
            } catch(Exception e) { System.err.println("Launcher update unavailable: "+e.getClass().getSimpleName()); }
        });
    }
    private static void schedule(Window owner, Release release, byte[] bytes, byte[] sig) {
        if (!owner.isShowing()) return;
        var now = new ButtonType("Installer maintenant", ButtonBar.ButtonData.OK_DONE);
        var later = new ButtonType("Annuler", ButtonBar.ButtonData.CANCEL_CLOSE);
        var prompt = new Alert(Alert.AlertType.INFORMATION, "", now, later);
        prompt.initOwner(owner);
        prompt.setTitle("Mise à jour de Cookie Core");
        prompt.setHeaderText("Cookie Core " + release.version() + " est disponible");
        var seconds = new javafx.beans.property.SimpleIntegerProperty(10);
        prompt.contentTextProperty().bind(seconds.asString(
                "Téléchargement automatique dans %d s. Le launcher redémarrera après installation.\n"
                + "Annuler reporte la mise à jour au prochain démarrage."));
        var timer = new javafx.animation.Timeline(new javafx.animation.KeyFrame(
                javafx.util.Duration.seconds(1), event -> seconds.set(seconds.get() - 1)));
        timer.setCycleCount(10);
        timer.setOnFinished(event -> {
            if (prompt.isShowing()) prompt.setResult(now);
        });
        prompt.setOnHidden(event -> {
            timer.stop();
            if (owner.isShowing() && prompt.getResult() == now)
                Platform.runLater(() -> { if (owner.isShowing()) download(owner, release, bytes, sig); });
        });
        prompt.show();
        timer.play();
    }
    private static void download(Window owner, Release release, byte[] bytes, byte[] sig) {
        var bar=new ProgressBar(0); bar.setPrefWidth(360);
        var status=new Alert(Alert.AlertType.INFORMATION, "", ButtonType.CANCEL); status.initOwner(owner);
        status.setHeaderText("Téléchargement de Cookie Core "+release.version());
        var percent = new Label();
        percent.textProperty().bind(bar.progressProperty().multiply(100).asString("%.0f %%"));
        var content = new javafx.scene.layout.VBox(8, bar, percent,
                new Label("Après vérification, Cookie Core redémarrera automatiquement."));
        status.getDialogPane().setContent(content);
        var session = new DownloadSession();
        Thread worker = Thread.ofVirtual().name("launcher-download").unstarted(()->{
            try(var channel=FileChannel.open(root().resolve("update.lock"),CREATE,WRITE);var lock=channel.tryLock()) {
                if(lock==null)throw new IllegalStateException("Une mise à jour est déjà en cours");
                UpdateInstaller.requireNoInstaller(root());
                if(session.cancelled())return;
                Path stage=Files.createDirectory(root().resolve(UUID.randomUUID().toString()));
                boolean started = false;
                try {
                    Files.write(stage.resolve("release.json"),bytes,CREATE_NEW); Files.write(stage.resolve("release.sig"),sig,CREATE_NEW);
                    new ReleaseClient().download(release,stage,p->Platform.runLater(()->{if(!session.cancelled())bar.setProgress(p);}));
                    started = session.handOff(() -> {
                        String java=Path.of(System.getProperty("java.home"),"bin","javaw.exe").toString();
                        new ProcessBuilder(java,"-cp",System.getProperty("java.class.path"),UpdateInstaller.class.getName(),
                                stage.getFileName().toString(),Long.toString(ProcessHandle.current().pid()),System.getProperty("jpackage.app-path"))
                                .redirectErrorStream(true).redirectOutput(stage.resolve("helper.log").toFile()).start();
                    });
                } finally {
                    if (!started) discardDownload(stage);
                }
                if(started)Platform.runLater(()->{status.setOnCloseRequest(null);status.close();Platform.exit();});
            } catch(Exception e) {
                if(!session.cancelled())Platform.runLater(()->{
                    status.setOnCloseRequest(null);
                    status.setHeaderText("Mise à jour non installée");
                    status.getDialogPane().setContent(new Label("Vérifiez votre connexion et l’espace libre, puis réessayez. (" + e.getClass().getSimpleName() + ")"));
                    status.getButtonTypes().setAll(ButtonType.CLOSE);
                });
            }
        });
        status.setOnCloseRequest(event -> {
            if(session.cancel())worker.interrupt(); else event.consume();
        });
        status.show();
        worker.start();
    }
    static void discardDownload(Path stage) {
        if (!Activation.validId(stage.getFileName().toString()) || !Files.isDirectory(stage, LinkOption.NOFOLLOW_LINKS)) return;
        try {
            for (String file : new String[]{"installer.exe", "release.json", "release.sig"})
                Files.deleteIfExists(stage.resolve(file));
            Files.delete(stage); // Never recurse into unexpected contents.
        } catch (java.io.IOException cleanup) {
            System.err.println("Incomplete download cleanup deferred");
        }
    }
    /** Old shortcuts follow only an authenticated, health-validated newer installation. */
    public static boolean redirect() {
        if(!packaged() || retainedLaunch() || System.getenv("COOKIECORE_UPDATE_HEALTH")!=null || System.getenv("COOKIECORE_MOVE_HEALTH")!=null)return false;
        try {
            Release release=Activation.selected(root(),key(),version(),Instant.now());
            new ProcessBuilder(nextTo(installed(version()),release.version()).toString()).start(); return true;
        } catch(Exception e) {System.err.println("Using retained launcher: "+e.getMessage()); return false;}
    }
}
