package be.cookies.studio.core.distribution;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.io.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

/** Real temporary journal/activation files, simulated process/clock boundary. No MSI installation. */
class UpdateInstallerTest {
    @TempDir Path root;
    DistributionFixtures fixture;
    FakeEnvironment env;
    @BeforeEach void prepare() throws Exception {
        fixture = new DistributionFixtures(); fixture.stage(root);
        Files.writeString(root.resolve("active"), "retained-activation");
        env = new FakeEnvironment();
    }
    class FakeEnvironment extends UpdateInstaller.Environment {
        boolean parentExited=true, lockAvailable=true, health=true, installerFinished=true, stops=true;
        boolean journalFails, commitJournalFails, activateFails, installerStartFails, candidateStartFails, previousStartFails;
        boolean lockHeld, recoveryUnderLock;
        int previousStarts, installerStarts, candidateStarts;
        FakeProcess setup=new FakeProcess(false), candidate=new FakeProcess(true);
        FakeEnvironment() { super(UpdateInstallerTest.this.root, DistributionFixtures.ID, "1.0.192", UpdateInstallerTest.this.root.resolve("old.exe"), fixture.pair.getPublic().getEncoded(), 123); }
        Instant now() { return DistributionFixtures.NOW; }
        Path target(String version) { return root.resolve(version).resolve("launcher.exe"); }
        boolean awaitParent() { return parentExited; }
        AutoCloseable acquireLock() throws Exception { if(!lockAvailable)return null; lockHeld=true; return ()->lockHeld=false; }
        void state(String value) throws IOException {
            if(journalFails || (commitJournalFails && value.equals("COMMITTED")))throw new IOException("synthetic full disk");
            super.state(value);
        }
        Process startInstaller(Path path) throws IOException {
            installerStarts++; if(installerStartFails)throw new IOException("installer denied"); return setup;
        }
        boolean awaitInstaller(Process process) { return installerFinished; }
        Process startCandidate(Path path) throws IOException {
            candidateStarts++; if(candidateStartFails)throw new IOException("candidate denied"); return candidate;
        }
        boolean awaitHealth(Process process, String version) throws Exception {
            if(health)Files.writeString(stage.resolve("healthy"),version); return health;
        }
        void activate() throws IOException { if(activateFails)throw new IOException("atomic move denied"); super.activate(); }
        boolean stopCandidate(Process process) { process.destroy(); candidate.alive=!stops; return stops; }
        void startPrevious() throws IOException {
            previousStarts++; recoveryUnderLock=lockHeld; if(previousStartFails)throw new IOException("previous denied");
        }
    }
    static class FakeProcess extends Process {
        boolean alive, destroyed; int code;
        FakeProcess(boolean alive) { this.alive=alive; }
        public OutputStream getOutputStream(){return OutputStream.nullOutputStream();}
        public InputStream getInputStream(){return InputStream.nullInputStream();}
        public InputStream getErrorStream(){return InputStream.nullInputStream();}
        public int waitFor(){return code;}
        public boolean waitFor(long timeout,TimeUnit unit){return !alive;}
        public int exitValue(){if(alive)throw new IllegalThreadStateException();return code;}
        public void destroy(){destroyed=true;alive=false;}
        public boolean isAlive(){return alive;}
    }
    void retained() throws Exception { assertEquals("retained-activation",Files.readString(root.resolve("active"))); }
    Exception fails() { return assertThrows(Exception.class,()->UpdateInstaller.run(env)); }

    @Test void customVolumeAndCommitGate() throws Exception {
        Path custom=root.resolve("Mes jeux").resolve("Launcher").resolve("CookieCore-1.0.192.exe");
        assertEquals(root.resolve("Mes jeux/CookieCore-1.0.193/CookieCore-1.0.193.exe"),LauncherUpdate.nextTo(custom,"1.0.193"));
        env.activateFails=true;
        fails();
        assertFalse(PreviousInstallation.committed(root,DistributionFixtures.ID,"1.0.193"));
    }

    @Test void commitsOnlyAfterHealthAndRetainsPreviousFiles() throws Exception {
        Files.writeString(env.previous,"old binary sentinel");
        UpdateInstaller.run(env);
        assertEquals(DistributionFixtures.ID,Files.readString(root.resolve("active")));
        assertEquals("COMMITTED",Files.readString(env.stage.resolve("state")));
        assertTrue(PreviousInstallation.committed(root,DistributionFixtures.ID,"1.0.193"));
        assertEquals("old binary sentinel",Files.readString(env.previous));
        assertEquals("1.0.193",Activation.selected(root,env.key,env.current,DistributionFixtures.NOW).version());
        assertEquals(0,env.previousStarts);assertFalse(env.candidate.destroyed);assertFalse(env.lockHeld);
        assertFalse(Files.exists(root.resolve("installer-transaction")));
        assertFalse(Files.exists(env.stage.resolve("installer.exe")));
    }
    @Test void parentTimeoutDoesNotStartSecondLauncher() throws Exception {
        env.parentExited=false;fails();retained();assertEquals(0,env.previousStarts);assertEquals(0,env.installerStarts);
        assertTrue(Files.readString(env.stage.resolve("state")).startsWith("RECOVERY:"));
    }
    @Test void contendedLockDoesNotStartCompetingRecovery() throws Exception {
        env.lockAvailable=false;fails();retained();assertEquals(0,env.previousStarts);assertEquals(0,env.installerStarts);
    }
    @Test void journalFailureCannotPreventRetainedLaunch() throws Exception {
        env.journalFails=true;Exception failure=fails();retained();assertEquals(1,env.previousStarts);
        assertTrue(env.recoveryUnderLock);assertTrue(failure.getSuppressed().length>0);assertEquals(0,env.installerStarts);
    }
    @Test void finalJournalFailureLeavesOldActive() throws Exception {
        env.commitJournalFails=true;fails();retained();assertTrue(env.candidate.destroyed);assertEquals(1,env.previousStarts);
    }
    @Test void atomicActivationFailureLeavesOldActive() throws Exception {
        env.activateFails=true;fails();retained();assertTrue(env.candidate.destroyed);assertEquals(1,env.previousStarts);
        assertTrue(Files.readString(env.stage.resolve("state")).startsWith("RECOVERY:"));
    }
    @Test void partialTargetIsNeverOverwritten() throws Exception {
        Path target=env.target("1.0.193");Files.createDirectories(target.getParent());Files.writeString(target,"unknown");
        fails();retained();assertEquals("unknown",Files.readString(target));assertEquals(0,env.installerStarts);
        assertFalse(Files.exists(env.stage.resolve("installer.exe")));
    }
    @Test void installerTimeoutRetainsCrashInterlockAndNeverKillsInstaller() throws Exception {
        env.installerFinished=false;env.setup.alive=true;fails();retained();
        assertTrue(Files.exists(env.stage.resolve("installer.exe")));
        assertFalse(env.setup.destroyed);assertTrue(env.setup.alive);assertEquals(0,env.candidateStarts);assertEquals(1,env.previousStarts);
        assertEquals(DistributionFixtures.ID,Files.readString(root.resolve("installer-transaction")));
        assertThrows(IOException.class,()->UpdateInstaller.requireNoInstaller(root));
    }
    @Test void crashedHelperTransactionBlocksFurtherInstaller() throws Exception {
        Files.writeString(root.resolve("installer-transaction"),"prior interrupted attempt");fails();retained();
        assertEquals(0,env.installerStarts);assertEquals("prior interrupted attempt",Files.readString(root.resolve("installer-transaction")));
    }
    @Test void failedInstallerLaunchReleasesOnlyItsInterlock() throws Exception {
        env.installerStartFails=true;fails();retained();
        assertFalse(Files.exists(env.stage.resolve("installer.exe")));assertFalse(Files.exists(root.resolve("installer-transaction")));
        assertEquals(1,env.previousStarts);
    }
    @Test void nonzeroInstallerExitDoesNotProbeCandidate() throws Exception {
        env.setup.code=1603;Exception failure=fails();retained();assertTrue(failure.getMessage().contains("1603"));
        assertEquals(0,env.candidateStarts);assertEquals(1,env.previousStarts);
    }
    @Test void missingHealthStopsOnlyCandidateBeforeRecovery() throws Exception {
        env.health=false;fails();retained();assertTrue(env.candidate.destroyed);assertFalse(env.setup.destroyed);
        assertEquals(1,env.previousStarts);assertTrue(env.recoveryUnderLock);
    }
    @Test void uncooperativeCandidatePreventsConcurrentRetainedLaunch() throws Exception {
        env.health=false;env.stops=false;Exception failure=fails();retained();assertTrue(env.candidate.alive);
        assertEquals(0,env.previousStarts);assertTrue(failure.getSuppressed().length>0);
    }
    @Test void candidateLaunchFailureRecoversPrevious() throws Exception {
        env.candidateStartFails=true;fails();retained();assertEquals(1,env.previousStarts);
    }
    @Test void recoveryLaunchFailurePreservesOriginalFailure() {
        env.candidateStartFails=true;env.previousStartFails=true;Exception failure=fails();
        assertEquals("candidate denied",failure.getMessage());assertEquals("previous denied",failure.getSuppressed()[0].getMessage());
    }
    @Test void staleHealthCannotBeReused() throws Exception {
        Files.writeString(env.stage.resolve("healthy"),"1.0.193");fails();retained();assertEquals(0,env.installerStarts);
    }
    @Test void alteredPayloadIsNeverExecuted() throws Exception {
        Files.write(env.stage.resolve("installer.exe"),new byte[]{1,2,4});fails();retained();assertEquals(0,env.installerStarts);
    }
    @Test void expiredManifestCannotStartInstallation() throws Exception {
        byte[] bytes=new String(fixture.manifest(),java.nio.charset.StandardCharsets.UTF_8)
                .replace("2027-02-25T00:00:00Z","2026-11-27T01:00:00Z").getBytes(java.nio.charset.StandardCharsets.UTF_8);
        Files.write(env.stage.resolve("release.json"),bytes);Files.write(env.stage.resolve("release.sig"),fixture.sign(bytes));
        fails();retained();assertEquals(0,env.installerStarts);
    }
    @Test void concurrentRequestsCannotLaunchTwoInstallers() throws Exception {
        var entered = new java.util.concurrent.CountDownLatch(1);
        var finish = new java.util.concurrent.CountDownLatch(1);
        var real = new UpdateInstaller.Environment(root,env.id,env.current,env.previous,env.key,123);
        var first = new FakeEnvironment() {
            @Override AutoCloseable acquireLock() throws Exception { return real.acquireLock(); }
            @Override boolean awaitInstaller(Process process) {
                entered.countDown();
                try { return finish.await(10,TimeUnit.SECONDS); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
            }
        };
        String otherId = java.util.UUID.randomUUID().toString();
        Path other = Files.createDirectory(root.resolve(otherId));
        for (String file : new String[]{"release.json","release.sig","installer.exe"})
            Files.copy(first.stage.resolve(file),other.resolve(file));
        var second = new UpdateInstaller.Environment(root,otherId,env.current,env.previous,env.key,123) {
            @Override boolean awaitParent() { return true; }
            @Override Instant now() { return DistributionFixtures.NOW; }
            @Override Path target(String version) { return first.target(version); }
            @Override Process startInstaller(Path installer) { throw new AssertionError("Concurrent installer"); }
            @Override void startPrevious() { throw new AssertionError("Concurrent recovery"); }
        };
        try(var pool=java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var task=pool.submit(()->{UpdateInstaller.run(first);return true;});
            try {
                assertTrue(entered.await(5,TimeUnit.SECONDS));
                assertThrows(java.nio.channels.OverlappingFileLockException.class,()->UpdateInstaller.run(second));
                assertEquals(first.id, Files.readString(root.resolve("installer-transaction")));
            } finally { finish.countDown(); }
            assertTrue(task.get(5,TimeUnit.SECONDS));
        }
        assertEquals(1,first.installerStarts);
        assertEquals(first.id,Files.readString(root.resolve("active")));
        assertTrue(Files.readString(other.resolve("state")).startsWith("RECOVERY:"));
    }
    @Test void actualFileLockContentionIsRejected() throws Exception {
        var real=new UpdateInstaller.Environment(root,env.id,env.current,env.previous,env.key,123);
        try(var held=real.acquireLock()) {
            assertNotNull(held);assertThrows(java.nio.channels.OverlappingFileLockException.class,real::acquireLock);
        }
        try(var released=real.acquireLock()){assertNotNull(released);}
    }
}
