package be.cookies.studio.core.distribution;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import java.security.*;
import java.time.Instant;
import java.util.concurrent.TimeUnit;

class ReleaseSigningTest {
 @TempDir Path temporary;
 @Test void offlineSigningToolProducesVerifiableMetadata() throws Exception {
  var keys=KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
  Path privateKey=temporary.resolve("ephemeral-private.der"), publicKey=temporary.resolve("ephemeral-public.der");
  Path payload=temporary.resolve("CookieCore-Setup-1.0.1-x64.exe"), output=temporary.resolve("metadata");
  Files.write(privateKey,keys.getPrivate().getEncoded());Files.write(publicKey,keys.getPublic().getEncoded());
  Files.write(payload,new byte[]{1,2,3,4});
  var process=new ProcessBuilder(Path.of(System.getProperty("java.home"),"bin","java.exe").toString(),
    "tools/distribution/SignRelease.java","1.0.1",payload.toString(),privateKey.toString(),publicKey.toString(),output.toString())
    .redirectErrorStream(true).redirectOutput(temporary.resolve("sign.log").toFile()).start();
  assertTrue(process.waitFor(30,TimeUnit.SECONDS));
  assertEquals(0,process.exitValue(),()->{try{return Files.readString(temporary.resolve("sign.log"));}catch(Exception e){return e.toString();}});
  var release=Release.verify(Files.readAllBytes(output.resolve("release.json")),Files.readAllBytes(output.resolve("release.sig")),keys.getPublic().getEncoded(),"1.0.0",Instant.now());
  release.verifyFile(payload);
  assertEquals("1.0.1",release.version());
 }
}
