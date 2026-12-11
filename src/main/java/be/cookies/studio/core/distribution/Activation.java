package be.cookies.studio.core.distribution;

import java.io.IOException;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import static java.nio.file.StandardOpenOption.CREATE_NEW;

/** The signed release authorizes durable local activation; COMMITTED + healthy
 * identify a completed local probe. These local files are not a sandbox against
 * an attacker already able to replace this user's installed executables. */
final class Activation {
    private Activation() { }
    static boolean validId(String id) {
        try { return UUID.fromString(id).toString().equals(id); }
        catch (IllegalArgumentException | NullPointerException e) { return false; }
    }
    static byte[] read(Path file, int limit) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Missing regular activation file");
        try (var in = Files.newInputStream(file)) {
            byte[] bytes = in.readNBytes(limit + 1);
            if (bytes.length > limit) throw new IOException("Activation file too large");
            return bytes;
        }
    }
    static Release selected(Path root, byte[] key, String current, Instant now) throws Exception {
        String id = new String(read(root.resolve("active"), 36), StandardCharsets.UTF_8);
        if (!validId(id)) throw new IOException("Invalid active stage");
        Path stage = root.resolve(id);
        if (Files.isSymbolicLink(stage)) throw new IOException("Linked activation stage");
        // Signature verification precedes interpretation, including activation policy.
        Release release = Release.verifyActivated(read(stage.resolve("release.json"), 16384),
                read(stage.resolve("release.sig"), 64), key, current, now);
        if (!new String(read(stage.resolve("state"), 32), StandardCharsets.UTF_8).equals("COMMITTED")
                || !new String(read(stage.resolve("healthy"), 32), StandardCharsets.UTF_8).equals(release.version()))
            throw new IOException("Activation was not committed and health validated");
        return release;
    }
    static void commit(Path root, String id) throws IOException {
        if (!validId(id)) throw new IOException("Invalid active stage");
        Path temporary = root.resolve("active-" + id);
        Files.writeString(temporary, id, CREATE_NEW);
        Files.move(temporary, root.resolve("active"), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }
}
