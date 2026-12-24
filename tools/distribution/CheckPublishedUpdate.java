import be.cookies.studio.core.distribution.Release;
import be.cookies.studio.core.distribution.ReleaseClient;
import java.nio.file.*;
import java.time.Instant;

/** Exercise the launcher's update channel without executing the downloaded file. */
class CheckPublishedUpdate {
    public static void main(String[] args) throws Exception {
        if (args.length != 3 && !(args.length == 4 && args[3].equals("--fresh")))
            throw new IllegalArgumentException("CURRENT EXPECTED PUBLIC_DER [--fresh]");
        String suffix = args.length == 4 ? "?check=" + Instant.now().getEpochSecond() : "";
        var client = new ReleaseClient();
        var release = Release.verify(client.metadata("release.json" + suffix), client.metadata("release.sig" + suffix),
                Files.readAllBytes(Path.of(args[2])), args[0], Instant.now());
        if (!release.version().equals(args[1])) throw new SecurityException("Unexpected release version");
        Path stage = Files.createTempDirectory("CookieCore-check-");
        try {
            client.download(release, stage, progress -> {});
            release.verifyFile(stage.resolve("installer.exe"));
            System.out.println((suffix.isEmpty() ? "PASS: " : "PASS (fresh request only): ") + args[0] + " -> " + release.version() + " SHA256 " + release.sha256());
        } finally {
            Files.deleteIfExists(stage.resolve("installer.exe"));
            Files.deleteIfExists(stage.resolve("installer.part"));
            Files.delete(stage);
        }
    }
}
