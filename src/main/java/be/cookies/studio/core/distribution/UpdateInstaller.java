package be.cookies.studio.core.distribution;

import java.io.IOException;
import java.nio.channels.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import static java.nio.file.StandardOpenOption.*;

/** Separate process using the retained runtime; only the candidate process is stopped. */
public final class UpdateInstaller {
    private UpdateInstaller() { }

    public static void main(String[] args) throws Exception {
        if (args.length != 3 || !Activation.validId(args[0]))
            throw new IllegalArgumentException("Invalid helper arguments");
        String current = LauncherUpdate.version();
        Path previous = LauncherUpdate.installed(current);
        if (!Files.isSameFile(previous, Path.of(args[2])))
            throw new SecurityException("Unexpected previous installation");
        run(new Environment(LauncherUpdate.root(), args[0], current, previous,
                LauncherUpdate.key(), Long.parseLong(args[1])));
    }

    /** A durable interlock survives helper crashes and MSI timeouts. Only manual recovery
     * may clear an unresolved transaction, after checking Windows Installer in the lab. */
    static void requireNoInstaller(Path root) throws IOException {
        if (Files.exists(root.resolve("installer-transaction"), LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Installation non résolue : récupération manuelle nécessaire");
    }

    static void run(Environment env) throws Exception {
        try {
            if (!env.awaitParent()) throw new IOException("Parent still running; no duplicate launcher started");
        } catch (Exception failure) {
            recordFailure(env, failure);
            throw failure;
        }
        // A failed lock acquisition must not compete with the helper that owns it.
        AutoCloseable lock;
        try {
            lock = env.acquireLock();
            if (lock == null) throw new IOException("Another update owns the lock; no concurrent recovery launch");
        } catch (Exception failure) {
            recordFailure(env, failure);
            throw failure;
        }
        try (lock) {
            Process candidate = null;
            Path unusedInstaller = null;
            try {
                requireNoInstaller(env.root);
                Release release = Release.verify(Activation.read(env.stage.resolve("release.json"), 16384),
                        Activation.read(env.stage.resolve("release.sig"), 64), env.key, env.current, env.now());
                Path installer = env.stage.resolve("installer.exe"), target = env.target(release.version());
                release.verifyFile(installer);
                unusedInstaller = installer;
                env.destination=target.getParent();
                if (Files.exists(target.getParent(), LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("Version directory exists; recover/uninstall it explicitly before retrying");
                if (Files.exists(env.stage.resolve("healthy"), LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("Stage already probed; create a new update attempt");
                env.state("INSTALLING");
                Files.writeString(env.root.resolve("installer-transaction"), env.id, CREATE_NEW);
                Process setup;
                try {
                    setup = env.startInstaller(installer);
                    unusedInstaller = null; // A live or timed-out installer owns its payload.
                } catch (Exception startFailure) {
                    // No process was created, so this transaction can be released.
                    try { Files.delete(env.root.resolve("installer-transaction")); }
                    catch (Exception cleanup) { startFailure.addSuppressed(cleanup); }
                    throw startFailure;
                }
                if (!env.awaitInstaller(setup))
                    throw new IOException("Installer still running; interlock retained, installer not terminated");
                Files.delete(env.root.resolve("installer-transaction"));
                // Setup exited. Activation needs only the signed metadata and health journal.
                try { Files.deleteIfExists(installer); }
                catch (IOException cleanup) { System.err.println("Installer cleanup deferred (file locked or inaccessible)"); }
                if (setup.exitValue() != 0) throw new IOException("Installer exit " + setup.exitValue());
                env.state("PROBING");
                candidate = env.startCandidate(target);
                if (!env.awaitHealth(candidate, release.version()))
                    throw new IOException("New launcher did not acknowledge a working UI");
                // Prepare every fallible journal write BEFORE the atomic commit point.
                // If the helper crashes here, the old active pointer is still authoritative.
                env.state("COMMITTED");
                env.activate();
                // No rollback or journal write after successful activation.
            } catch (Exception failure) {
                if (unusedInstaller != null) {
                    try { Files.deleteIfExists(unusedInstaller); }
                    catch (IOException cleanup) { failure.addSuppressed(cleanup); }
                }
                boolean stopped = true;
                if (candidate != null) {
                    try { stopped = env.stopCandidate(candidate); }
                    catch (Exception stopFailure) { stopped = false; failure.addSuppressed(stopFailure); }
                }
                if (!stopped) failure.addSuppressed(new IOException("Candidate remains alive; retained launcher not started concurrently"));
                recordFailure(env, failure);
                if (stopped) {
                    try { env.startPrevious(); }
                    catch (Exception launchFailure) { failure.addSuppressed(launchFailure); }
                }
                throw failure;
            }
        }
    }

    private static void recordFailure(Environment env, Exception failure) {
        try { env.state("RECOVERY: " + failure); }
        catch (Exception journalFailure) { failure.addSuppressed(journalFailure); }
        System.err.println("Update recovery: " + failure);
    }

    /** OS boundary: overridden only by unit tests, never selected by a production flag. */
    static class Environment {
        final Path root, stage, previous;
        final String id, current;
        final byte[] key;
        final long parentPid;
        Environment(Path root, String id, String current, Path previous, byte[] key, long parentPid) {
            this.root = root; this.id = id; this.stage = root.resolve(id); this.current = current;
            this.previous = previous; this.key = key.clone(); this.parentPid = parentPid;
        }
        Instant now() { return Instant.now(); }
        Path target(String version) { return LauncherUpdate.nextTo(previous,version); }
        boolean awaitParent() throws Exception {
            var parent = ProcessHandle.of(parentPid);
            if (parent.isEmpty()) return true;
            try { parent.get().onExit().get(90, TimeUnit.SECONDS); }
            catch (java.util.concurrent.TimeoutException timeout) { return !parent.get().isAlive(); }
            return !parent.get().isAlive();
        }
        AutoCloseable acquireLock() throws Exception {
            var channel = FileChannel.open(root.resolve("update.lock"), CREATE, WRITE);
            try {
                var lock = channel.tryLock();
                if (lock == null) { channel.close(); return null; }
                return () -> { try { lock.release(); } finally { channel.close(); } };
            } catch (Exception failure) { channel.close(); throw failure; }
        }
        void state(String value) throws IOException { Files.writeString(stage.resolve("state"), value); }
        private Path destination;
        Process startInstaller(Path installer) throws IOException {
            return new ProcessBuilder(installer.toString(), "/quiet", "/norestart", "INSTALLDIR="+destination).start();
        }
        boolean awaitInstaller(Process setup) throws InterruptedException { return setup.waitFor(10, TimeUnit.MINUTES); }
        Process startCandidate(Path target) throws IOException {
            var launch = new ProcessBuilder(target.toString());
            launch.environment().put("COOKIECORE_UPDATE_HEALTH", id);
            launch.environment().remove("COOKIECORE_RETAINED_LAUNCH");
            return launch.start();
        }
        boolean awaitHealth(Process candidate, String version) throws Exception {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(90);
            while (candidate.isAlive() && System.nanoTime() < deadline
                    && !Files.exists(stage.resolve("healthy"))) Thread.sleep(250);
            return candidate.isAlive() && Files.exists(stage.resolve("healthy"))
                    && new String(Activation.read(stage.resolve("healthy"), 32), java.nio.charset.StandardCharsets.UTF_8).equals(version);
        }
        void activate() throws IOException { Activation.commit(root, id); }
        boolean stopCandidate(Process candidate) throws InterruptedException {
            if (!candidate.isAlive()) return true;
            candidate.destroy();
            return candidate.waitFor(10, TimeUnit.SECONDS);
        }
        void startPrevious() throws IOException {
            var launch = new ProcessBuilder(previous.toString());
            launch.environment().put("COOKIECORE_RETAINED_LAUNCH", "1");
            launch.environment().remove("COOKIECORE_UPDATE_HEALTH");
            launch.start();
        }
    }
}
