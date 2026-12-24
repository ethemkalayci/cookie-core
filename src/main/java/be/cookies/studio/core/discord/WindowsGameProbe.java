package be.cookies.studio.core.discord;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/** Finds the Minecraft processes started by Cookie Core's Prism among the Windows processes. */
final class WindowsGameProbe implements MinecraftSessionTracker.Probe {
    private record Key(long pid, Instant started) {}

    private static final Pattern GAME =
            Pattern.compile(
                    "([0-9]{1,10}) (cookiecore-(?:official-[1-9][0-9]*|personal-[a-f0-9-]{36}))");

    /**
     * Windows hides arguments from ProcessHandle. A game's command line can hold an access token, so
     * PowerShell only prints the process number and the instance identifier.
     */
    private static final String SCRIPT =
            """
            $ErrorActionPreference='Stop'
            foreach($j in Get-CimInstance Win32_Process -Filter "Name='java.exe' OR Name='javaw.exe'"){
              if($j.CommandLine -match '(--gameDir|org\\.(prismlauncher|multimc)\\.EntryPoint|net\\.minecraft\\.)' -and
                $j.CommandLine -match '[\\\\/](cookiecore-(official-[1-9][0-9]*|personal-[a-f0-9-]{36}))(?![a-zA-Z0-9-])'){
                [Console]::Out.WriteLine("$($j.ProcessId) $($Matches[1])")
              }
            }
            exit 0
            """;

    private Set<Key> examined = new HashSet<>();

    @Override
    public List<MinecraftSessionTracker.Running> newGames()
            throws IOException, InterruptedException {
        var candidates = new HashMap<Key, ProcessHandle>();
        try (var processes = ProcessHandle.allProcesses()) {
            for (var process : processes.toList()) {
                if (!executable(process, "java.exe") && !executable(process, "javaw.exe")) continue;
                // Leaves IDE, Gradle and other launchers alone. A game may outlive its Prism.
                var parent = process.parent();
                if (parent.isPresent() && !executable(parent.get(), "prismlauncher.exe")) continue;
                var started = process.info().startInstant();
                if (started.isPresent())
                    candidates.put(new Key(process.pid(), started.get()), process);
            }
        }
        examined.retainAll(candidates.keySet());
        if (examined.containsAll(candidates.keySet())) return List.of();
        var games = query();
        var result = new ArrayList<MinecraftSessionTracker.Running>();
        for (var candidate : candidates.entrySet()) {
            var key = candidate.getKey();
            if (!examined.add(key) || !games.containsKey(key.pid())) continue;
            result.add(
                    new MinecraftSessionTracker.Running(
                            key.pid(),
                            games.get(key.pid()),
                            key.started(),
                            candidate.getValue().onExit()));
        }
        return result;
    }

    @Override
    public boolean prismRunning() {
        try (var processes = ProcessHandle.allProcesses()) {
            return processes.anyMatch(process -> executable(process, "prismlauncher.exe"));
        }
    }

    private static boolean executable(ProcessHandle process, String name) {
        String command = process.info().command().orElse("").toLowerCase(Locale.ROOT);
        return command.endsWith("\\" + name);
    }

    private static Map<Long, String> query() throws IOException, InterruptedException {
        var powershell =
                Path.of(
                        System.getenv("SystemRoot"),
                        "System32",
                        "WindowsPowerShell",
                        "v1.0",
                        "powershell.exe");
        var process =
                new ProcessBuilder(
                                powershell.toString(),
                                "-NoProfile",
                                "-NonInteractive",
                                "-WindowStyle",
                                "Hidden",
                                "-EncodedCommand",
                                Base64.getEncoder()
                                        .encodeToString(SCRIPT.getBytes(StandardCharsets.UTF_16LE)))
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .start();
        try {
            process.getOutputStream().close();
            if (!process.waitFor(15, TimeUnit.SECONDS) || process.exitValue() != 0)
                throw new IOException("Liste des jeux indisponible");
            return parse(new String(process.getInputStream().readAllBytes(), StandardCharsets.US_ASCII));
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }

    static Map<Long, String> parse(String output) {
        var games = new HashMap<Long, String>();
        output.lines()
                .forEach(
                        line -> {
                            var match = GAME.matcher(line.strip());
                            if (match.matches())
                                games.put(Long.parseLong(match.group(1)), match.group(2));
                        });
        return games;
    }
}
