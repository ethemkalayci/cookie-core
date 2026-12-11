package be.cookies.studio.core.distribution;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import java.io.*;
import java.net.*;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

class ReleaseClientTest {
    static final URI SOURCE=URI.create("https://github.com/ethemkalayci/cookie-core/releases/latest/download/release.json");
    static class Reply extends HttpURLConnection {
        int code=200; byte[] bytes={1,2,3};long length=-1;String redirect; boolean disconnected;IOException failure;
        Reply() throws Exception {super(SOURCE.toURL());}
        public int getResponseCode(){return code;}
        public long getContentLengthLong(){return length;}
        public String getHeaderField(String name){return redirect;}
        public InputStream getInputStream() throws IOException {if(failure!=null)throw failure;return new ByteArrayInputStream(bytes);}
        public void connect(){}public void disconnect(){disconnected=true;}public boolean usingProxy(){return false;}
    }
    long fetch(Reply reply,long limit,Duration timeout) throws Exception {
        return ReleaseClient.transfer(SOURCE,new ByteArrayOutputStream(),limit,timeout,p->{},u->reply);
    }
    @Test void readsBoundedBodyAndSetsTimeouts() throws Exception {
        var r=new Reply();assertEquals(3,fetch(r,10,Duration.ofSeconds(1)));
        assertEquals(10000,r.getConnectTimeout());assertEquals(15000,r.getReadTimeout());assertFalse(r.getInstanceFollowRedirects());assertTrue(r.disconnected);
    }
    @Test void rejectsNon200() throws Exception {var r=new Reply();r.code=404;assertThrows(IOException.class,()->fetch(r,10,Duration.ofSeconds(1)));assertTrue(r.disconnected);}
    @Test void boundsDeclaredLength() throws Exception {var r=new Reply();r.length=11;assertThrows(IOException.class,()->fetch(r,10,Duration.ofSeconds(1)));}
    @Test void boundsStreamingBody() throws Exception {var r=new Reply();assertThrows(IOException.class,()->fetch(r,2,Duration.ofSeconds(1)));}
    @Test void enforcesTotalDeadline() throws Exception {var r=new Reply();assertThrows(IOException.class,()->fetch(r,10,Duration.ZERO));}
    @Test void propagatesReadTimeoutAndDisconnects() throws Exception {var r=new Reply();r.failure=new SocketTimeoutException();assertThrows(SocketTimeoutException.class,()->fetch(r,10,Duration.ofSeconds(1)));assertTrue(r.disconnected);}
    @Test void rejectsRedirectBeforeOpeningUnexpectedHost() throws Exception {
        var r=new Reply();r.code=302;r.redirect="https://attacker.invalid/setup.exe";var calls=new AtomicInteger();
        assertThrows(SecurityException.class,()->ReleaseClient.transfer(SOURCE,new ByteArrayOutputStream(),10,Duration.ofSeconds(1),p->{},u->{calls.incrementAndGet();return r;}));assertEquals(1,calls.get());
    }
    @Test void expiredDeadlineDoesNotOpenConnection() throws Exception {
        var calls=new AtomicInteger(); var r=new Reply();
        assertThrows(IOException.class,()->ReleaseClient.transfer(SOURCE,new ByteArrayOutputStream(),10,Duration.ZERO,p->{},u->{calls.incrementAndGet();return r;}));
        assertEquals(0,calls.get());
    }
    @Test void emptyResponseCannotBypassDeadline() throws Exception {
        var r=new Reply(){public InputStream getInputStream(){return new InputStream(){public int read(){return -1;} public int read(byte[] b){try{Thread.sleep(50);}catch(InterruptedException e){Thread.currentThread().interrupt();}return -1;}};}};
        assertThrows(IOException.class,()->fetch(r,10,Duration.ofMillis(20))); assertTrue(r.disconnected);
    }
    @Test void boundsRedirectLoops() throws Exception {var r=new Reply();r.code=302;r.redirect=SOURCE.toString();assertThrows(IOException.class,()->fetch(r,10,Duration.ofSeconds(1)));}
}
