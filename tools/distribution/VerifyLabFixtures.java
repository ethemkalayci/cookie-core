import be.cookies.studio.core.distribution.Release;
import java.nio.file.*;
import java.time.Instant;

/** Public key only, actual shipped release verifier. No Windows installation. */
class VerifyLabFixtures {
    public static void main(String[] args)throws Exception {
        Path fixtures=Path.of(args[0]),key=Path.of(args[1]),exe=Path.of(args[2]);int count=0;
        for(String scenario:new String[]{"normal","invalid-json","expired","downgrade","off-policy-url","hash-mismatch","bad-signature","wrong-key"}) {
            Path dir=fixtures.resolve(scenario);Exception rejected=null;
            try {
                var release=Release.verify(Files.readAllBytes(dir.resolve("release.json")),Files.readAllBytes(dir.resolve("release.sig")),Files.readAllBytes(key),args[3],Instant.now());
                release.verifyFile(exe);
            }catch(Exception failure){rejected=failure;}
            if(scenario.equals("normal") && rejected!=null)throw rejected;
            if(!scenario.equals("normal") && rejected==null)throw new AssertionError("Accepted "+scenario);
            System.out.println("PASS "+scenario+" expected="+(scenario.equals("normal")?"ACCEPT":"REJECT")+" observed="+(rejected==null?"ACCEPT":rejected.getClass().getSimpleName()));count++;
        }
        System.out.println("PASS: "+count+" fixture verification checks; not installed E2E");
    }
}
