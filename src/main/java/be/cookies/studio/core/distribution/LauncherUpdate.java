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
        return Path.of(System.getenv("LOCALAPPDATA"),"CookieCore-"+version,"CookieCore-"+version+".exe");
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
                String token=System.getenv("COOKIECORE_UPDATE_HEALTH");
                if(Activation.validId(token)) {
                    Files.writeString(root().resolve(token).resolve("healthy"),version(),CREATE_NEW); return;
                }
                byte[] trusted=key();
                Files.createDirectories(root());
                var client=new ReleaseClient();
                byte[] bytes=client.metadata("release.json"), sig=client.metadata("release.sig");
                var release=Release.verify(bytes,sig,trusted,version(),Instant.now());
                Platform.runLater(()-> {
                    var prompt=new Alert(Alert.AlertType.CONFIRMATION,"Installer Cookie Core "+release.version()+" ? L’ancienne version reste disponible.",ButtonType.OK,ButtonType.CANCEL);
                    prompt.initOwner(owner); prompt.setHeaderText("Mise à jour du launcher disponible");
                    prompt.showAndWait().filter(ButtonType.OK::equals).ifPresent(b->download(owner,release,bytes,sig));
                });
            } catch(Exception e) { System.err.println("Launcher update unavailable: "+e.getMessage()); }
        });
    }
    private static void download(Window owner, Release release, byte[] bytes, byte[] sig) {
        var bar=new ProgressBar(0); bar.setPrefWidth(360);
        var status=new Alert(Alert.AlertType.INFORMATION, "", ButtonType.CANCEL); status.initOwner(owner);
        status.setHeaderText("Téléchargement de Cookie Core "+release.version()); status.getDialogPane().setContent(bar);
        var session = new DownloadSession();
        Thread worker = Thread.ofVirtual().name("launcher-download").unstarted(()->{
            try(var channel=FileChannel.open(root().resolve("update.lock"),CREATE,WRITE);var lock=channel.tryLock()) {
                if(lock==null)throw new IllegalStateException("Une mise à jour est déjà en cours");
                UpdateInstaller.requireNoInstaller(root());
                if(session.cancelled())return;
                Path stage=Files.createDirectory(root().resolve(UUID.randomUUID().toString()));
                Files.write(stage.resolve("release.json"),bytes,CREATE_NEW); Files.write(stage.resolve("release.sig"),sig,CREATE_NEW);
                new ReleaseClient().download(release,stage,p->Platform.runLater(()->{if(!session.cancelled())bar.setProgress(p);}));
                boolean started = session.handOff(() -> {
                    String java=Path.of(System.getProperty("java.home"),"bin","javaw.exe").toString();
                    new ProcessBuilder(java,"-cp",System.getProperty("java.class.path"),UpdateInstaller.class.getName(),
                            stage.getFileName().toString(),Long.toString(ProcessHandle.current().pid()),System.getProperty("jpackage.app-path"))
                            .redirectErrorStream(true).redirectOutput(stage.resolve("helper.log").toFile()).start();
                });
                if(started)Platform.runLater(()->{status.setOnCloseRequest(null);status.close();Platform.exit();});
            } catch(Exception e) {
                if(!session.cancelled())Platform.runLater(()->{
                    status.setOnCloseRequest(null);
                    status.setHeaderText("Mise à jour non installée");
                    status.getDialogPane().setContent(new Label(e.getMessage()));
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
    /** Old shortcuts follow only an authenticated, health-validated newer installation. */
    public static boolean redirect() {
        if(!packaged() || retainedLaunch() || System.getenv("COOKIECORE_UPDATE_HEALTH")!=null)return false;
        try {
            Release release=Activation.selected(root(),key(),version(),Instant.now());
            new ProcessBuilder(installed(release.version()).toString()).start(); return true;
        } catch(Exception e) {System.err.println("Using retained launcher: "+e.getMessage()); return false;}
    }
}
