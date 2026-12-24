import be.cookies.studio.core.distribution.*;
import java.net.*;
import java.nio.file.*;
import java.time.Instant;
import java.io.IOException;

/** Run only in a dedicated JVM with a private hosts file and a lab-only trust store. */
public class LabTransfer {
    public static void main(String[] args) throws Exception {
        Path tls=Path.of(args[0]), output=Path.of(args[1]), meta=Path.of(args[2]), setup=Path.of(args[3]);
        var address=InetAddress.getByName("github.com");
        if (!address.isLoopbackAddress()) throw new SecurityException("Expected loopback");
        var client = new ReleaseClient();
        String version = args[4];
        var key = LauncherUpdate.key();
        var previous = LauncherUpdate.version();
        for(String fault : new String[]{"normal","corrupt-exe","truncated-exe","disconnect","http-error","reconnected"}) {
            var stage=Files.createDirectory(output.resolve(fault));
            var server=LabHttpsServer.start(new InetSocketAddress(address,443),tls.resolve("server.p12"),
                    System.getenv("COOKIECORE_LAB_TLS_PASSWORD").toCharArray(),meta,version,setup,
                    stage.resolve("https.log"),fault.equals("reconnected")?"normal":fault);
            boolean valid=fault.equals("normal")||fault.equals("reconnected");
            try {
                var release=Release.verify(client.metadata("release.json"),client.metadata("release.sig"),
                        key,previous,Instant.now());
                if(!release.version().equals(version)) throw new AssertionError("Unexpected release");
                client.download(release,stage,p->{});
                if(!valid) throw new AssertionError("Accepted "+fault);
                release.verifyFile(stage.resolve("installer.exe"));
                Files.delete(stage.resolve("installer.exe"));
            } catch (IOException|SecurityException ex) {
                if(valid || Files.exists(stage.resolve("installer.exe"))) throw ex;
                if(fault.equals("corrupt-exe") && !"Installer digest mismatch".equals(ex.getMessage())) throw ex;
                if(fault.equals("truncated-exe") && !Files.exists(stage.resolve("https.log"))) throw ex;
                System.out.println("Rejected "+fault+" "+ex.getClass().getSimpleName());
            } finally {server.stop(0);}
            System.out.println("PASS "+previous+" -> "+version+" HTTPS "+fault+" (no execution)");
        }
    }
}
