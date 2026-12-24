import java.nio.file.*;
import java.security.KeyPairGenerator;

/** Private material stays outside the checkout. Never use for production. */
class NewLabKey {
    public static void main(String[] args) throws Exception {
        Path dir = Path.of(args[0]).toAbsolutePath().normalize();
        if (dir.getParent().toRealPath().startsWith(Path.of("").toRealPath()))
            throw new IllegalArgumentException("Use an external lab directory");
        Files.createDirectory(dir);
        var pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        Files.writeString(dir.resolve("DO-NOT-PUBLISH.txt"), "EPHEMERAL TEST KEYS AND CANDIDATES ONLY.");
        Files.write(dir.resolve("a-public.der"),pair.getPublic().getEncoded());
        Files.write(dir.resolve("ephemeral-test-private.der"),pair.getPrivate().getEncoded());
    }
}
