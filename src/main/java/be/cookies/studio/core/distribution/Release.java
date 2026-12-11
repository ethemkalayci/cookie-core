package be.cookies.studio.core.distribution;

import com.google.gson.JsonParser;
import java.net.URI;
import java.security.*;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.util.*;

/** Signed bytes are verified before any metadata is interpreted. No remote keys. */
public record Release(String version, URI url, long size, String sha256) {
    public static final String REPOSITORY = "https://github.com/ethemkalayci/cookie-core";
    public static final String DURABLE_ACTIVATION = "durable-after-health-v1";
    public static final long MAX_SIZE = 1024L * 1024 * 1024;
    public static int compare(String a, String b) {
        int[] x = numbers(a), y = numbers(b);
        for (int i=0;i<3;i++) { int c=Integer.compare(x[i],y[i]); if(c!=0)return c; }
        return 0;
    }
    private static int[] numbers(String v) {
        if(v == null || !v.matches("[1-9][0-9]{0,2}\\.(0|[1-9][0-9]{0,2})\\.(0|[1-9][0-9]{0,4})"))
            throw new IllegalArgumentException("Invalid stable Windows version");
        int[] n=Arrays.stream(v.split("\\.")).mapToInt(Integer::parseInt).toArray();
        if(n[0]>255||n[1]>255||n[2]>65535)throw new IllegalArgumentException("Windows version overflow");
        return n;
    }
    public static Release verify(byte[] bytes, byte[] signature, byte[] key, String current, Instant now) throws Exception {
        return verify(bytes, signature, key, current, now, false);
    }
    static Release verifyActivated(byte[] bytes, byte[] signature, byte[] key, String current, Instant now) throws Exception {
        return verify(bytes, signature, key, current, now, true);
    }
    private static Release verify(byte[] bytes, byte[] signature, byte[] key, String current, Instant now, boolean activated) throws Exception {
        if(bytes.length>16384 || signature.length!=64)throw new SecurityException("Metadata size");
        var verifier=Signature.getInstance("Ed25519");
        verifier.initVerify(KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(key)));
        verifier.update(bytes);
        if(!verifier.verify(signature))throw new SecurityException("Release signature rejected");
        var j=JsonParser.parseString(new String(bytes,java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
        String version=j.get("version").getAsString();
        if(j.get("schema").getAsInt()!=1 || !j.get("channel").getAsString().equals("stable")
                || !j.get("platform").getAsString().equals("windows-x64")
                || compare(version,current)<=0 || compare(current,j.get("minimumVersion").getAsString())<0)
            throw new SecurityException("Incompatible release or downgrade");
        Instant issued=Instant.parse(j.get("issuedAt").getAsString()), expires=Instant.parse(j.get("expiresAt").getAsString());
        boolean durable = j.has("activationPolicy") && DURABLE_ACTIVATION.equals(j.get("activationPolicy").getAsString());
        if(j.has("activationPolicy") && !durable)throw new SecurityException("Unknown activation policy");
        // Only a signed, explicit policy permits a previously committed local activation
        // to outlive discovery expiry. New downloads always enforce expiresAt.
        if(issued.isAfter(now.plusSeconds(300)) || (!(activated && durable) && !expires.isAfter(now)) || !expires.isAfter(issued)
                || expires.isAfter(issued.plusSeconds(120L*86400)))throw new SecurityException("Expired/invalid release validity");
        String expected=REPOSITORY+"/releases/download/v"+version+"/CookieCore-Setup-"+version+"-x64.exe";
        if(!expected.equals(j.get("url").getAsString()))throw new SecurityException("Unexpected release URL");
        long size=j.get("size").getAsLong(); String hash=j.get("sha256").getAsString();
        if(size<1 || size>MAX_SIZE || !hash.matches("[a-f0-9]{64}"))throw new SecurityException("Invalid payload bounds");
        return new Release(version,URI.create(expected),size,hash);
    }
    public void verifyFile(java.nio.file.Path file) throws Exception {
        if(java.nio.file.Files.size(file)!=size)throw new SecurityException("Installer size mismatch");
        var digest=MessageDigest.getInstance("SHA-256");
        try(var in=java.nio.file.Files.newInputStream(file)) { byte[] b=new byte[65536]; int n; while((n=in.read(b))!=-1)digest.update(b,0,n); }
        if(!HexFormat.of().formatHex(digest.digest()).equals(sha256))throw new SecurityException("Installer digest mismatch");
    }
}
