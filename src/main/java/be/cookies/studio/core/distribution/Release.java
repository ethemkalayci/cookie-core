package be.cookies.studio.core.distribution;

import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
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
    // Never coerce decimal numbers, arrays or strings into a schema number or byte count.
    private static Map<String,String> parseManifest(byte[] bytes) throws Exception {
        var fields = new HashMap<String,String>();
        String json = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        try (var reader = new JsonReader(new StringReader(json))) {
            reader.setStrictness(Strictness.STRICT);
            reader.beginObject();
            while (reader.hasNext()) {
                String name = reader.nextName();
                boolean numeric = name.equals("schema") || name.equals("size");
                if (fields.containsKey(name) || reader.peek() != (numeric ? JsonToken.NUMBER : JsonToken.STRING))
                    throw new SecurityException("Duplicate field or invalid type");
                String value = reader.nextString();
                if (numeric && !value.matches("[0-9]{1,10}")) throw new SecurityException("Invalid integer");
                fields.put(name, value);
            }
            reader.endObject();
            if (reader.peek() != JsonToken.END_DOCUMENT || !fields.keySet().containsAll(Set.of("schema", "version",
                    "minimumVersion", "platform", "channel", "issuedAt", "expiresAt", "size", "sha256", "url")))
                throw new SecurityException("Incomplete release");
        }
        return fields;
    }
    public static Release verify(byte[] bytes, byte[] signature, byte[] key, String current, Instant now) throws Exception {
        return verify(bytes, signature, key, current, now, false, false);
    }
    static Release verifyActivated(byte[] bytes, byte[] signature, byte[] key, String current, Instant now) throws Exception {
        return verify(bytes, signature, key, current, now, true, false);
    }
    static Release forMigration(byte[] bytes, byte[] signature, byte[] key, String current, Instant now) throws Exception {
        return verify(bytes, signature, key, current, now, false, true);
    }
    private static Release verify(byte[] bytes, byte[] signature, byte[] key, String current, Instant now, boolean activated, boolean migration) throws Exception {
        if(bytes.length>16384 || signature.length!=64)throw new SecurityException("Metadata size");
        var verifier=Signature.getInstance("Ed25519");
        verifier.initVerify(KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(key)));
        verifier.update(bytes);
        if(!verifier.verify(signature))throw new SecurityException("Release signature rejected");
        var j=parseManifest(bytes);
        String version=j.get("version");
        if(!"1".equals(j.get("schema")) || !j.get("channel").equals("stable")
                || !j.get("platform").equals("windows-x64")
                || (migration ? compare(version,current)!=0 : compare(version,current)<=0) || compare(current,j.get("minimumVersion"))<0)
            throw new SecurityException("Incompatible release or downgrade");
        Instant issued=Instant.parse(j.get("issuedAt")), expires=Instant.parse(j.get("expiresAt"));
        boolean durable = j.containsKey("activationPolicy") && DURABLE_ACTIVATION.equals(j.get("activationPolicy"));
        if(j.containsKey("activationPolicy") && !durable)throw new SecurityException("Unknown activation policy");
        // Only a signed, explicit policy permits a previously committed local activation
        // to outlive discovery expiry. New downloads always enforce expiresAt.
        if(issued.isAfter(now.plusSeconds(300)) || (!(activated && durable) && !expires.isAfter(now)) || !expires.isAfter(issued)
                || expires.isAfter(issued.plusSeconds(120L*86400)))throw new SecurityException("Expired/invalid release validity");
        String expected=REPOSITORY+"/releases/download/v"+version+"/CookieCore-Setup-"+version+"-x64.exe";
        if(!expected.equals(j.get("url")))throw new SecurityException("Unexpected release URL");
        long size=Long.parseLong(j.get("size")); String hash=j.get("sha256");
        if(size<1 || size>MAX_SIZE || !hash.matches("[a-f0-9]{64}"))throw new SecurityException("Invalid payload bounds");
        return new Release(version,URI.create(expected),size,hash);
    }
    public void verifyFile(java.nio.file.Path file) throws Exception {
        if(!java.nio.file.Files.isRegularFile(file,java.nio.file.LinkOption.NOFOLLOW_LINKS) || java.nio.file.Files.size(file)!=size)throw new SecurityException("Installer size mismatch");
        var digest=MessageDigest.getInstance("SHA-256");
        try(var in=java.nio.file.Files.newInputStream(file)) { byte[] b=new byte[65536]; int n; while((n=in.read(b))!=-1)digest.update(b,0,n); }
        if(!HexFormat.of().formatHex(digest.digest()).equals(sha256))throw new SecurityException("Installer digest mismatch");
    }
}
