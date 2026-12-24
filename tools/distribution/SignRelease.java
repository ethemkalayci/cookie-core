import java.nio.file.*;
import java.security.*;
import java.security.spec.*;
import java.time.Instant;
import java.util.HexFormat;

/** java tools/distribution/SignRelease.java VERSION SETUP PRIVATE_PKCS8 PUBLIC_X509 OUTPUT_DIR */
class SignRelease {
    public static void main(String[] args) throws Exception {
        if(args.length!=5)throw new IllegalArgumentException("VERSION SETUP PRIVATE_PKCS8 PUBLIC_X509 OUTPUT_DIR");
        String version=args[0];
        if(!version.matches("[1-9][0-9]{0,2}\\.(0|[1-9][0-9]{0,2})\\.(0|[1-9][0-9]{0,4})"))throw new IllegalArgumentException("Stable version required");
        int[] parts=java.util.Arrays.stream(version.split("\\.")).mapToInt(Integer::parseInt).toArray();
        if(parts[0]>255||parts[1]>255||parts[2]>65535)throw new IllegalArgumentException("Windows version overflow");
        Path exe=Path.of(args[1]), output=Path.of(args[4]);
        if(Files.size(exe)<1 || Files.size(exe)>1024L*1024*1024)throw new IllegalArgumentException("Installer size out of bounds");
        for(String name:new String[]{"release.json","release.sig",exe.getFileName()+".sha256"})
            if(Files.exists(output.resolve(name)))throw new FileAlreadyExistsException(output.resolve(name).toString());
        if(!exe.getFileName().toString().equals("CookieCore-Setup-"+version+"-x64.exe"))throw new IllegalArgumentException("Unexpected installer name");
        var digest=MessageDigest.getInstance("SHA-256");
        try(var in=Files.newInputStream(exe)) { byte[] b=new byte[65536]; int n;while((n=in.read(b))!=-1)digest.update(b,0,n); }
        String hash=HexFormat.of().formatHex(digest.digest());
        Instant issued=Instant.now();
        String json="""
            {"schema":1,"version":"%s","minimumVersion":"1.0.0","channel":"stable","platform":"windows-x64",
            "activationPolicy":"durable-after-health-v1","issuedAt":"%s","expiresAt":"%s","size":%d,"sha256":"%s",
            "url":"https://github.com/ethemkalayci/cookie-core/releases/download/v%s/CookieCore-Setup-%s-x64.exe"}
            """.formatted(version,issued,issued.plusSeconds(90L*86400),Files.size(exe),hash,version,version);
        byte[] bytes=json.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        var factory=KeyFactory.getInstance("Ed25519");var signer=Signature.getInstance("Ed25519");
        byte[] raw = args[2].equals("--stdin") ? System.in.readNBytes(1025) : Files.readAllBytes(Path.of(args[2]));
        try {
            if (raw.length > 1024) throw new InvalidKeyException("Oversized signing key");
            signer.initSign(factory.generatePrivate(new PKCS8EncodedKeySpec(raw)));
        } finally { java.util.Arrays.fill(raw, (byte)0); }
        signer.update(bytes);byte[] signature=signer.sign();
        signer.initVerify(factory.generatePublic(new X509EncodedKeySpec(Files.readAllBytes(Path.of(args[3])))));
        signer.update(bytes);if(!signer.verify(signature))throw new SecurityException("Public key does not match signer");
        Files.createDirectories(output);
        Files.write(output.resolve("release.json"),bytes,StandardOpenOption.CREATE_NEW);
        Files.write(output.resolve("release.sig"),signature,StandardOpenOption.CREATE_NEW);
        Files.writeString(output.resolve(exe.getFileName()+".sha256"),hash+"  "+exe.getFileName()+"\n",StandardOpenOption.CREATE_NEW);
    }
}
