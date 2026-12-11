package be.cookies.studio.core.distribution;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.time.*;
import static org.junit.jupiter.api.Assertions.*;

class ActivationTest {
    @TempDir Path root;
    DistributionFixtures fixture;
    Path stage;
    @BeforeEach void prepare() throws Exception {
        fixture=new DistributionFixtures();stage=fixture.stage(root);
        Files.writeString(stage.resolve("state"),"COMMITTED");Files.writeString(stage.resolve("healthy"),"1.0.193");
        Activation.commit(root,DistributionFixtures.ID);
    }
    Release selected(Instant now) throws Exception {return Activation.selected(root,fixture.pair.getPublic().getEncoded(),"1.0.192",now);}
    void replaceSigned(String json) throws Exception {
        byte[] bytes=json.getBytes(StandardCharsets.UTF_8);Files.write(stage.resolve("release.json"),bytes);Files.write(stage.resolve("release.sig"),fixture.sign(bytes));
    }
    @Test void committedSignedActivationSurvivesExpiryWithoutNetwork() throws Exception {
        assertEquals("1.0.193",selected(DistributionFixtures.NOW.plus(Duration.ofDays(400))).version());
    }
    @Test void sameSignedManifestStillExpiresForNewDownload() throws Exception {
        assertThrows(SecurityException.class,()->Release.verify(fixture.manifest(),fixture.sign(fixture.manifest()),fixture.pair.getPublic().getEncoded(),"1.0.192",DistributionFixtures.NOW.plus(Duration.ofDays(400))));
    }
    @Test void expiryBoundaryRejectsNewAcceptanceButPermitsCommittedActivation() throws Exception {
        Instant expires=Instant.parse("2027-02-25T00:00:00Z");byte[] bytes=fixture.manifest(),sig=fixture.sign(bytes);
        Release.verify(bytes,sig,fixture.pair.getPublic().getEncoded(),"1.0.192",expires.minusNanos(1));
        assertThrows(SecurityException.class,()->Release.verify(bytes,sig,fixture.pair.getPublic().getEncoded(),"1.0.192",expires));
        assertEquals("1.0.193",selected(expires).version());
    }
    @Test void legacyManifestDoesNotGainUnsignedDurability() throws Exception {
        replaceSigned(new String(fixture.manifest(),StandardCharsets.UTF_8).replace("\"activationPolicy\":\"durable-after-health-v1\",",""));
        selected(DistributionFixtures.NOW);
        assertThrows(SecurityException.class,()->selected(DistributionFixtures.NOW.plus(Duration.ofDays(400))));
    }
    @Test void alteringSignedPolicyOrJsonIsRejectedBeforeParsing() throws Exception {
        Files.writeString(stage.resolve("release.json"),"not json");
        assertThrows(SecurityException.class,()->selected(DistributionFixtures.NOW));
    }
    @Test void alteredSignatureIsRejected() throws Exception {
        byte[] signature=Files.readAllBytes(stage.resolve("release.sig"));signature[0]^=1;Files.write(stage.resolve("release.sig"),signature);
        Exception rejection=assertThrows(Exception.class,()->selected(DistributionFixtures.NOW));
        assertTrue(rejection instanceof SecurityException || rejection instanceof java.security.GeneralSecurityException);
    }
    @Test void unknownSignedPolicyIsRejected() throws Exception {
        replaceSigned(new String(fixture.manifest(),StandardCharsets.UTF_8).replace("durable-after-health-v1","ignore-all-expiry"));
        assertThrows(SecurityException.class,()->selected(DistributionFixtures.NOW));
    }
    @Test void malformedSignedValidityRemainsRejectedAfterActivation() throws Exception {
        replaceSigned(new String(fixture.manifest(),StandardCharsets.UTF_8).replace("2027-02-25","2028-02-25"));
        assertThrows(SecurityException.class,()->selected(DistributionFixtures.NOW.plus(Duration.ofDays(800))));
    }
    @Test void uncommittedOrUnhealthyStageIsNeverSelected() throws Exception {
        Files.writeString(stage.resolve("state"),"PROBING");assertThrows(Exception.class,()->selected(DistributionFixtures.NOW));
        Files.writeString(stage.resolve("state"),"COMMITTED");Files.writeString(stage.resolve("healthy"),"1.0.192");
        assertThrows(Exception.class,()->selected(DistributionFixtures.NOW));
    }
    @Test void pointerCannotEscapeRootOrGrowUnbounded() throws Exception {
        for(String value:new String[]{"../../elsewhere","a".repeat(10000),"------------------------------------"}) {
            Files.writeString(root.resolve("active"),value);assertThrows(Exception.class,()->selected(DistributionFixtures.NOW));
        }
    }
    @Test void signedActivationCannotDowngradeCurrent() {
        assertThrows(SecurityException.class,()->Activation.selected(root,fixture.pair.getPublic().getEncoded(),"1.0.194",DistributionFixtures.NOW));
    }
}
