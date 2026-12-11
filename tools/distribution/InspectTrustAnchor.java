import java.nio.file.*;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.util.*;
import java.util.jar.JarFile;

/** Inspect the packaged jar, never a private key. Optional expected public key. */
class InspectTrustAnchor {
 public static void main(String[] args) throws Exception {
  if(args.length<1 || args.length>2) throw new IllegalArgumentException("JAR [EXPECTED_PUBLIC_X509]");
  try(var jar=new JarFile(args[0])) {
   var entry=jar.getJarEntry("distribution-key.der");
   if(entry==null) {
    if(args.length==2) throw new SecurityException("Packaged trust anchor missing");
    System.out.println("ABSENT"); return;
   }
   byte[] bytes;
   try(var in=jar.getInputStream(entry)){bytes=in.readNBytes(1025);}
   if(bytes.length>1024) throw new SecurityException("Oversized public key");
   var key=KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(bytes));
   Signature.getInstance("Ed25519").initVerify(key);
   if(!Arrays.equals(bytes,key.getEncoded())) throw new SecurityException("Noncanonical public key");
   if(args.length==2 && !Arrays.equals(bytes,Files.readAllBytes(Path.of(args[1])))) throw new SecurityException("Packaged public key differs from expected key");
   System.out.println(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)));
  }
 }
}
