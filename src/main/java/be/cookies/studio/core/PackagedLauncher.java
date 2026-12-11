package be.cookies.studio.core;

/** Non-Application entry point required by the packaged JavaFX classpath launcher.
 * The native Windows installer bundles this application and its own runtime. */
public final class PackagedLauncher {
    private PackagedLauncher() { }
    public static void main(String[] args) {
        be.cookies.studio.core.distribution.LauncherUpdate.configureLaunch(args);
        if (!be.cookies.studio.core.distribution.LauncherUpdate.redirect()) CookieCoreApp.main(args);
    }
}