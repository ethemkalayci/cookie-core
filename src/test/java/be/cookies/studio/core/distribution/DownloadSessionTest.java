package be.cookies.studio.core.distribution;

import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

class DownloadSessionTest {
    @Test void cancellationOrDialogCloseBeforeHandoffNeverStartsHelper() throws Exception {
        var session=new DownloadSession();var starts=new AtomicInteger();
        assertTrue(session.cancel());assertTrue(session.cancelled());
        assertFalse(session.handOff(starts::incrementAndGet));assertEquals(0,starts.get());
    }
    @Test void helperLaunchFailureLeavesLauncherOpenAndAllowsCancel() {
        var session=new DownloadSession();
        assertThrows(IOException.class,()->session.handOff(()->{throw new IOException("launch denied");}));
        assertTrue(session.cancel());
    }
    @Test void cancellationCannotRaceSuccessfulHelperHandoff() throws Exception {
        var session=new DownloadSession();var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
        try(var pool=Executors.newVirtualThreadPerTaskExecutor()) {
            Future<Boolean> started=pool.submit(()->session.handOff(()->{entered.countDown();assertTrue(release.await(5,TimeUnit.SECONDS));}));
            try {
                assertTrue(entered.await(5,TimeUnit.SECONDS));
                Future<Boolean> cancelled=pool.submit(session::cancel);
                release.countDown();assertTrue(started.get(5,TimeUnit.SECONDS));assertFalse(cancelled.get(5,TimeUnit.SECONDS));
                assertFalse(session.cancelled());
            } finally {release.countDown();}
        }
    }
    @Test void interruptedTransferNeverOpensNetworkConnection() {
        var opens=new AtomicInteger();Thread.currentThread().interrupt();
        try {
            assertThrows(IOException.class,()->ReleaseClient.transfer(ReleaseClientTest.SOURCE,new java.io.ByteArrayOutputStream(),10,java.time.Duration.ofSeconds(1),p->{},u->{opens.incrementAndGet();throw new IOException();}));
            assertEquals(0,opens.get());
        } finally {Thread.interrupted();}
    }
}
