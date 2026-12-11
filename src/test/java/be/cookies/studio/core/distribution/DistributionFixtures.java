package be.cookies.studio.core.distribution;

import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.time.Instant;
import java.util.HexFormat;

final class DistributionFixtures {
    static final Instant NOW = Instant.parse("2026-11-27T12:00:00Z");
    static final String ID = "1c256320-0140-4ac2-bd63-747f1c878f09";
    final KeyPair pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
    final byte[] payload = {1, 2, 3};
    DistributionFixtures() throws Exception { }
    byte[] manifest() throws Exception {
        return ("""
            {"schema":1,"version":"1.0.193","minimumVersion":"1.0.0","platform":"windows-x64","channel":"stable",
            "activationPolicy":"durable-after-health-v1","issuedAt":"2026-11-27T00:00:00Z","expiresAt":"2027-02-25T00:00:00Z",
            "size":3,"sha256":"%s","url":"https://github.com/ethemkalayci/cookie-core/releases/download/v1.0.193/CookieCore-Setup-1.0.193-x64.exe"}
            """).formatted(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(payload))).getBytes(StandardCharsets.UTF_8);
    }
    byte[] sign(byte[] data) throws Exception {
        var signer = Signature.getInstance("Ed25519"); signer.initSign(pair.getPrivate()); signer.update(data); return signer.sign();
    }
    Path stage(Path root) throws Exception {
        Path stage = Files.createDirectory(root.resolve(ID));
        byte[] bytes = manifest();
        Files.write(stage.resolve("release.json"), bytes); Files.write(stage.resolve("release.sig"), sign(bytes));
        Files.write(stage.resolve("installer.exe"), payload);
        return stage;
    }
}
