package be.cookies.studio.core.distribution;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import java.net.URI;
import java.security.*;
import java.time.*;
import java.util.*;

class ReleaseTest {
    @TempDir Path temp;
    KeyPair pair;
    Instant now=Instant.parse("2026-11-18T12:00:00Z");
    @BeforeEach void keys() throws Exception {pair=KeyPairGenerator.getInstance("Ed25519").generateKeyPair();}
    byte[] manifest(String version) {
        return ("""
          {"schema":1,"version":"%s","minimumVersion":"1.0.0","platform":"windows-x64","channel":"stable",
          "issuedAt":"2026-11-18T00:00:00Z","expiresAt":"2026-12-18T00:00:00Z",
          "size":3,"sha256":"%s","url":"https://github.com/ethemkalayci/cookie-core/releases/download/v%s/CookieCore-Setup-%s-x64.exe"}
          """).formatted(version,"0".repeat(64),version,version).getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }
    byte[] sign(byte[] data) throws Exception {var s=Signature.getInstance("Ed25519");s.initSign(pair.getPrivate());s.update(data);return s.sign();}
    Release verify(byte[] data) throws Exception {return Release.verify(data,sign(data),pair.getPublic().getEncoded(),"1.0.0",now);}
    @Test void acceptsAuthenticRelease() throws Exception {assertEquals("1.2.0",verify(manifest("1.2.0")).version());}
    @Test void comparesNumerically() {assertTrue(Release.compare("1.10.0","1.9.0")>0);assertTrue(Release.compare("2.0.0","1.99.99")>0);}
    @Test void rejectsInvalidVersions() {for(String v:List.of("0.1.0","1.0","1.0.0-beta","01.0.0","256.0.0","1.256.0","1.0.65536","../1.0.0"))assertThrows(IllegalArgumentException.class,()->Release.compare(v,"1.0.0"),v);}
    @Test void rejectsSameVersionAndDowngrade() {for(String v:List.of("1.0.0","1.1.0")){byte[] data=manifest(v);assertThrows(SecurityException.class,()->Release.verify(data,sign(data),pair.getPublic().getEncoded(),"1.1.0",now));}}
    @Test void rejectsTamperedBytes() throws Exception {byte[] data=manifest("1.2.0"),signature=sign(data);data[10]^=1;assertThrows(SecurityException.class,()->Release.verify(data,signature,pair.getPublic().getEncoded(),"1.0.0",now));}
    @Test void rejectsDifferentSigner() throws Exception {byte[] data=manifest("1.2.0"),signature=sign(data);byte[] other=KeyPairGenerator.getInstance("Ed25519").generateKeyPair().getPublic().getEncoded();assertThrows(SecurityException.class,()->Release.verify(data,signature,other,"1.0.0",now));}
    @Test void rejectsExpiredMetadata() throws Exception {byte[] data=manifest("1.2.0");assertThrows(SecurityException.class,()->Release.verify(data,sign(data),pair.getPublic().getEncoded(),"1.0.0",now.plus(Duration.ofDays(60))));}
    @Test void rejectsIncompatibleAndUnexpectedMetadata() {
        String json=new String(manifest("1.2.0"),java.nio.charset.StandardCharsets.UTF_8);
        for(String changed:List.of(json.replace("windows-x64","linux-x64"),json.replace("stable","beta"),json.replace("ethemkalayci","attacker"),json.replace("\"minimumVersion\":\"1.0.0\"","\"minimumVersion\":\"1.1.0\""),json.replace("\"size\":3","\"size\":1073741825"),json.replace("2026-12-18","2028-12-18")))
            assertThrows(SecurityException.class,()->verify(changed.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }
    @Test void boundsMetadataBeforeParsing() {assertThrows(SecurityException.class,()->Release.verify(new byte[16385],new byte[64],pair.getPublic().getEncoded(),"1.0.0",now));}
    @Test void downloadRedirectAllowlist() {
        for(String uri:List.of("http://github.com/a","https://github.com.evil.test/a","https://github.com:443/a","https://user@github.com/a","file:///tmp/a","https://github.com/a#b"))assertThrows(SecurityException.class,()->ReleaseClient.validate(URI.create(uri)));
        ReleaseClient.validate(URI.create("https://release-assets.githubusercontent.com/a?token=x"));
    }
    @Test void payloadHashAndLength() throws Exception {
        Path file=temp.resolve("setup.exe");Files.write(file,new byte[]{1,2,3});
        String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(new byte[]{1,2,3}));
        var release=new Release("1.2.0",URI.create("https://github.com"),3,hash);
        release.verifyFile(file); Files.write(file,new byte[]{1,2,4});assertThrows(SecurityException.class,()->release.verifyFile(file));
        Files.write(file,new byte[]{1});assertThrows(SecurityException.class,()->release.verifyFile(file));
    }
    @Test void updaterDisabledInGradle() {assertFalse(LauncherUpdate.packaged());}
    @Test void rejectsAmbiguousSignedFields() {
        String json = new String(manifest("1.2.0"), java.nio.charset.StandardCharsets.UTF_8);
        for (String replacement : List.of("3.9", "3e0", "\"3\"", "[3]", "4,\"size\":3", "18446744073709551619")) {
            var bytes = json.replace("\"size\":3", "\"size\":" + replacement).getBytes(java.nio.charset.StandardCharsets.UTF_8);
            assertThrows(SecurityException.class, () -> verify(bytes), replacement);
        }
    }

    @Test void migrationOnlyAcceptsCurrentSignedVersion()throws Exception{
        var bytes=manifest("1.0.199");
        var sig=sign(bytes);
        var key=pair.getPublic().getEncoded();
        assertEquals("1.0.199",Release.forMigration(bytes,sig,key,"1.0.199",now).version());
        assertThrows(SecurityException.class,()->Release.verify(bytes,sig,key,"1.0.199",now));
        for(String v:List.of("1.0.198","1.0.200"))
            assertThrows(SecurityException.class,()->Release.forMigration(bytes,sig,key,v,now));
        assertThrows(SecurityException.class,()->Release.forMigration(bytes,sig,key,"1.0.199",now.plusSeconds(86400*60L)));
        bytes[0]^=1;
        assertThrows(SecurityException.class,()->Release.forMigration(bytes,sig,key,"1.0.199",now));
    }
}
