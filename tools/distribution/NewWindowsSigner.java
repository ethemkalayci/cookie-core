import java.nio.file.*;
import java.security.*;
import java.util.Arrays;

/** Provision once. Only the public key and a Windows CurrentUser DPAPI blob reach disk. */
class NewWindowsSigner {
    public static void main(String[] args) throws Exception {
        if (args.length != 1 || !args[0].equals("--initialize-production"))
            throw new IllegalArgumentException("Explicit production initialization required");
        Path home = Path.of(System.getenv("LOCALAPPDATA"), "CookiesStudio", "CookieCore-Signing");
        Files.createDirectories(home.getParent());
        Files.createDirectory(home);
        var pair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        byte[] key = pair.getPrivate().getEncoded();
        try {
            String command = """
                $ErrorActionPreference='Stop'
                Add-Type -AssemblyName System.Security
                $stream=New-Object IO.MemoryStream
                [Console]::OpenStandardInput().CopyTo($stream)
                $raw=$stream.ToArray()
                try {
                    $enc=[Security.Cryptography.ProtectedData]::Protect($raw,$null,'CurrentUser')
                    $test=[Security.Cryptography.ProtectedData]::Unprotect($enc,$null,'CurrentUser')
                    if (![Linq.Enumerable]::SequenceEqual([byte[]]$test,[byte[]]$raw)) { throw 'DPAPI check failed' }
                    $file=[IO.File]::Open('private.dpapi','CreateNew')
                    try { $file.Write($enc,0,$enc.Length) } finally { $file.Dispose() }
                } finally { [Array]::Clear($raw,0,$raw.Length); $stream.Dispose() }
                """;
            var child = new ProcessBuilder(Path.of(System.getenv("SystemRoot"),"System32","WindowsPowerShell",
                    "v1.0","powershell.exe").toString(), "-NoProfile", "-NonInteractive", "-Command", command)
                    .directory(home.toFile()).redirectError(ProcessBuilder.Redirect.INHERIT).start();
            try (var pipe = child.getOutputStream()) { pipe.write(key); }
            if (child.waitFor()!=0 || Files.size(home.resolve("private.dpapi"))==0)
                throw new GeneralSecurityException("Key protection failed");
            Files.write(home.resolve("public.der"),pair.getPublic().getEncoded(),StandardOpenOption.CREATE_NEW);
        } finally { Arrays.fill(key, (byte)0); }
    }
}
