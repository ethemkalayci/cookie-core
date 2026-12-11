import java.nio.file.*;
import java.security.*;
import java.security.spec.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;

/** Ephemeral fixture generator only; refuses inputs outside a marked test-key directory. */
class CreateLabFaults {
    public static void main(String[] args)throws Exception {
        if(args.length!=3)throw new IllegalArgumentException("EPHEMERAL_TEST_DIRECTORY PREVIOUS_VERSION NEW_OUTPUT");
        Path test=Path.of(args[0]),out=Path.of(args[2]);
        if(!Files.readString(test.resolve("DO-NOT-PUBLISH.txt")).startsWith("EPHEMERAL TEST KEYS AND CANDIDATES ONLY."))throw new SecurityException("Test marker required");
        String previous=args[1];if(!previous.matches("[1-9][0-9]{0,2}\\.(0|[1-9][0-9]{0,2})\\.(0|[1-9][0-9]{0,4})"))throw new IllegalArgumentException("Previous version");
        var factory=KeyFactory.getInstance("Ed25519");
        var privateKey=factory.generatePrivate(new PKCS8EncodedKeySpec(Files.readAllBytes(test.resolve("ephemeral-test-private.der"))));
        var publicKey=factory.generatePublic(new X509EncodedKeySpec(Files.readAllBytes(test.resolve("a-public.der"))));
        byte[] normal=Files.readAllBytes(test.resolve("metadata/release.json"));
        var check=Signature.getInstance("Ed25519");check.initVerify(publicKey);check.update(normal);
        if(!check.verify(Files.readAllBytes(test.resolve("metadata/release.sig"))))throw new SecurityException("Fixture signature mismatch");
        String json=new String(normal,StandardCharsets.UTF_8);var variants=new LinkedHashMap<String,String>();
        variants.put("normal",json);
        variants.put("invalid-json","not-json");
        variants.put("expired",json.replaceFirst("\"issuedAt\":\"[^\"]+\"","\"issuedAt\":\""+Instant.now().minusSeconds(86400*30L)+"\"")
                .replaceFirst("\"expiresAt\":\"[^\"]+\"","\"expiresAt\":\""+Instant.now().minusSeconds(86400)+"\""));
        variants.put("downgrade",json.replaceFirst("\"version\":\"[^\"]+\"","\"version\":\""+previous+"\""));
        variants.put("off-policy-url",json.replace("github.com/ethemkalayci/cookie-core","unexpected.invalid/ethemkalayci/cookie-core"));
        variants.put("hash-mismatch",json.replaceFirst("\"sha256\":\"[a-f0-9]+\"","\"sha256\":\""+"0".repeat(64)+"\""));
        variants.put("bad-signature",json);variants.put("wrong-key",json);
        Files.createDirectory(out);
        for(var entry:variants.entrySet()){
            Path dir=Files.createDirectory(out.resolve(entry.getKey()));byte[] bytes=entry.getValue().getBytes(StandardCharsets.UTF_8);
            var signer=Signature.getInstance("Ed25519");
            signer.initSign(entry.getKey().equals("wrong-key")?KeyPairGenerator.getInstance("Ed25519").generateKeyPair().getPrivate():privateKey);
            signer.update(bytes);byte[] sig=signer.sign();if(entry.getKey().equals("bad-signature"))sig[0]^=1;
            Files.write(dir.resolve("release.json"),bytes);Files.write(dir.resolve("release.sig"),sig);
        }
        Files.writeString(out.resolve("LAB-ONLY.txt"),"Signed negative fixtures using ephemeral keys. Never publish. No installation acceptance.\n");
        System.out.println("Prepared "+variants.size()+" lab metadata variants; no private key copied to output");
    }
}
