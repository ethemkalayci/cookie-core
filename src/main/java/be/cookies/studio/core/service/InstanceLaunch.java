package be.cookies.studio.core.service;

import be.cookies.studio.core.discord.DiscordPresenceService;
import be.cookies.studio.core.model.*;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public final class InstanceLaunch {
    private static final Set<String> ACTIVE = ConcurrentHashMap.newKeySet();

    public enum Result {
        CONNECT,
        INSTALLED,
        STARTED
    }

    public static boolean running(String id) {
        if (!id.matches("cookiecore-(official-[1-9][0-9]*|personal-[a-f0-9-]{36})")) return false;
        boolean unknown = false;
        try (var processes = ProcessHandle.allProcesses()) {
            for (var process : processes.toList()) {
                if (process.pid() == ProcessHandle.current().pid()) continue;
                var info = process.info();
                var command = info.command().orElse("").toLowerCase(Locale.ROOT);
                var args = info.arguments().orElse(new String[0]);
                if (args.length == 0
                        && (command.endsWith("java.exe") || command.endsWith("javaw.exe")))
                    unknown = true;
                if (InstanceOperationLock.isMinecraftJava(command, args)
                        && Arrays.stream(args)
                                .anyMatch(a -> a.matches(".*" + id + "(?![a-zA-Z0-9-]).*")))
                    return true;
            }
        }
        // Windows peut masquer les arguments à ProcessHandle. Seul un code de sortie est lu.
        if (!unknown || !System.getProperty("os.name").startsWith("Windows")) return false;
        try {
            String probe =
                    """
                    $ErrorActionPreference='Stop'
                    $jvms=Get-CimInstance Win32_Process -Filter "Name='java.exe' OR Name='javaw.exe'"
                    foreach($j in $jvms){
                      if($j.CommandLine -match '%s(?![a-zA-Z0-9-])' -and
                        $j.CommandLine -match '(--gameDir|org\\.(prismlauncher|multimc)\\.EntryPoint|net\\.minecraft\\.)'){exit 10}
                    }
                    exit 0
                    """
                            .formatted(id);
            var ps =
                    Path.of(
                            System.getenv("SystemRoot"),
                            "System32",
                            "WindowsPowerShell",
                            "v1.0",
                            "powershell.exe");
            var child =
                    new ProcessBuilder(
                                    ps.toString(),
                                    "-NoProfile",
                                    "-NonInteractive",
                                    "-WindowStyle",
                                    "Hidden",
                                    "-EncodedCommand",
                                    Base64.getEncoder()
                                            .encodeToString(
                                                    probe.getBytes(
                                                            java.nio.charset.StandardCharsets
                                                                    .UTF_16LE)))
                            .redirectErrorStream(true)
                            .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                            .start();
            try {
                if (child.waitFor(4, java.util.concurrent.TimeUnit.SECONDS))
                    return child.exitValue() == 10;
            } finally {
                if (child.isAlive()) child.destroyForcibly();
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (IOException unavailable) {
            /* Le verrou de modification conserve son propre contrôle strict. */
        }
        return false;
    }

    public static Result start(
            String id, OfficialInstance target, boolean install, InstanceFiles.Progress progress)
            throws Exception {
        if (!ACTIVE.add(id)) throw new IOException("Une opération est déjà en cours.");
        var presence = DiscordPresenceService.get();
        try {
            var manager = new InstanceManager();
            var prism = new PrismLauncherService();
            if (running(id)) throw new IOException("Cette instance est en jeu.");
            if (install) {
                if (target == null || !target.isDownloadAvailable())
                    throw new IOException("Archive indisponible");
                presence.operation(id, target, false);
                progress.report("Préparation de Prism", 0, -1);
                prism.prepareRuntime();
                Path zip = new ModpackDownloadService().downloadModpack(target, progress);
                try {
                    progress.report("Installation et vérification", 0, -1);
                    prism.installModpack(target, zip);
                } finally {
                    Files.deleteIfExists(zip);
                }
                return Result.INSTALLED;
            }
            if (new PrismAccountService(prism.getDataDirectory()).readSelected().isEmpty())
                return Result.CONNECT;
            manager.list();
            var local = manager.get(id);
            if (!InstancePolicy.of(local).personal()) {
                progress.report("Vérification du catalogue", 0, -1);
                OfficialInstance latest;
                try {
                    latest =
                            new OfficialInstanceService()
                                    .loadCatalog().instances().stream()
                                            .filter(i -> i.getId() == local.official().getId())
                                            .findFirst()
                                            .orElse(null);
                } catch (IOException offline) {
                    if (target != null) throw offline;
                    latest = null;
                }
                if (latest == null && target != null)
                    throw new IOException("Instance retirée du catalogue. Actualise la page.");
                var state = manager.status(local, latest);
                if (state.state() == InstanceManager.State.UPDATE_AVAILABLE) {
                    if (!latest.isDownloadAvailable())
                        throw new IOException("Mise à jour indisponible");
                    presence.operation(id, latest, true);
                    Path zip = new ModpackDownloadService().downloadModpack(latest, progress);
                    try {
                        update(manager, id, latest, zip, progress);
                    } finally {
                        Files.deleteIfExists(zip);
                    }
                } else if (state.state() != InstanceManager.State.INSTALLED)
                    throw new IOException(state.message());
            }
            presence.launching(id);
            try {
                prism.prepareRuntime();
                progress.report("Lancement avec Prism", 0, -1);
                manager.launch(id);
            } catch (Exception failure) {
                presence.launchFailed(id);
                throw failure;
            }
            // Prism accepted the request; the game itself is detected later.
            presence.launched(id);
            return Result.STARTED;
        } finally {
            presence.operationDone(id);
            ACTIVE.remove(id);
        }
    }

    static void update(
            InstanceManager manager,
            String id,
            OfficialInstance target,
            Path zip,
            InstanceFiles.Progress progress)
            throws Exception {
        var plan = manager.prepareUpdate(id, target, zip, progress);
        try {
            manager.finishUpdate(plan, InstanceManager.ConflictPolicy.AUTOMATIC, progress);
        } catch (Exception failure) {
            try {
                manager.abandon(plan.operation());
            } catch (Exception recovery) {
                failure.addSuppressed(recovery);
            }
            throw failure;
        }
    }
}
