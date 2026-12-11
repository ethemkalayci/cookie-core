import be.cookies.studio.core.distribution.Release;
import java.nio.file.*;
import java.time.Instant;

/** Uses the shipped verifier; needs the packaged app jars on the classpath. No private key. */
class VerifyRelease {
 public static void main(String[] args) throws Exception {
  if(args.length!=5)throw new IllegalArgumentException("CURRENT_VERSION EXPECTED_VERSION EXE PUBLIC_X509 METADATA_DIRECTORY");
  Path exe=Path.of(args[2]), directory=Path.of(args[4]);
  var release=Release.verify(Files.readAllBytes(directory.resolve("release.json")),Files.readAllBytes(directory.resolve("release.sig")),Files.readAllBytes(Path.of(args[3])),args[0],Instant.now());
  if(!release.version().equals(args[1]) || !exe.getFileName().toString().equals("CookieCore-Setup-"+args[1]+"-x64.exe"))throw new SecurityException("Unexpected version or installer name");
  release.verifyFile(exe);
  String expected=release.sha256()+"  "+exe.getFileName()+"\n";
  if(!Files.readString(directory.resolve(exe.getFileName()+".sha256")).equals(expected))throw new SecurityException("Checksum asset mismatch");
  System.out.println("PASS: signature, policy, version, payload size/hash and checksum asset; not installation acceptance");
 }
}
