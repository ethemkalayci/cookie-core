package be.cookies.studio.core.service;
import java.io.*;
import java.nio.channels.*;
import java.nio.file.*;
import java.util.*;

/** Cross-process lock shared by launch and all local mutations. */
final class InstanceOperationLock implements AutoCloseable {
    private final FileChannel channel;private final FileLock lock;
    InstanceOperationLock(Path root) throws IOException {
        Files.createDirectories(root);channel=FileChannel.open(root.resolve("instance-operations.lock"),StandardOpenOption.CREATE,StandardOpenOption.WRITE);
        FileLock value;
        try{value=channel.tryLock();}catch(OverlappingFileLockException e){channel.close();throw new IOException("Une opération sur les instances est déjà en cours.");}
        if(value==null){channel.close();throw new IOException("Une autre fenêtre Cookie Core travaille sur les instances.");}lock=value;
    }
    static void requireIdle(Path data) throws IOException {
        boolean unknown=false;
        for(var process:ProcessHandle.allProcesses().toList()){
            if(process.pid()==ProcessHandle.current().pid())continue;
            var info=process.info();
            String command=info.command().orElse("").toLowerCase(Locale.ROOT);
            if(command.endsWith("prismlauncher.exe")||command.endsWith("/prismlauncher"))
                throw new IOException("Ferme Prism et Minecraft avant de modifier les fichiers, puis réessaie.");
            String[] args=info.arguments().orElse(new String[0]);
            if(isMinecraftJava(command,args))throw gameRunning();
            if(javaExecutable(command) && args.length==0)unknown=true;
        }
        if(unknown && System.getProperty("os.name").startsWith("Windows")) {
            // Le JDK Windows omet souvent les arguments. Ne jamais exporter la ligne de commande
            // (elle peut contenir des identifiants) : Windows renvoie uniquement un code de sortie.
            String script="""
                $ErrorActionPreference='Stop'
                $jvms=Get-CimInstance Win32_Process -Filter "Name='java.exe' OR Name='javaw.exe'"
                foreach($j in $jvms) {
                  if($j.CommandLine -match '(?i)(org\\.(prismLauncher|multimc)\\.EntryPoint|net\\.(minecraft\\.|fabricmc\\.loader\\.|neoforged\\.bootstrap\\.|minecraftforge\\.bootstrap\\.)|org\\.quiltmc\\.loader\\.|cpw\\.mods\\.(modlauncher|bootstraplauncher)\\.|--gameDir\\b)'){exit 10}
                }
                exit 0
                """;
            var probe=new ProcessBuilder(Path.of(System.getenv("SystemRoot"),"System32","WindowsPowerShell","v1.0","powershell.exe").toString(),
                    "-NoProfile","-NonInteractive","-WindowStyle","Hidden","-EncodedCommand",
                    Base64.getEncoder().encodeToString(script.getBytes(java.nio.charset.StandardCharsets.UTF_16LE)))
                    .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            try {
                if(!probe.waitFor(12,java.util.concurrent.TimeUnit.SECONDS)){
                    probe.destroyForcibly();throw new IOException("Windows ne répond pas à la vérification de Minecraft. Réessaie.");
                }
                if(probe.exitValue()==10)throw gameRunning();
                if(probe.exitValue()!=0)throw new IOException("Windows n’a pas pu vérifier si Minecraft est ouvert.");
            } catch(InterruptedException e){Thread.currentThread().interrupt();throw new InterruptedIOException();}
        }
    }
    private static IOException gameRunning(){
        return new IOException("Minecraft est actif. Ferme le jeu avant de modifier les instances, puis réessaie.");
    }
    private static boolean javaExecutable(String command){
        String executable=command.replace('\\','/').toLowerCase(Locale.ROOT);
        return executable.endsWith("/java.exe")||executable.endsWith("/javaw.exe")||executable.endsWith("/java");
    }
    /** Classify the launch target, not every JVM (IDE, Gradle and tools also use Java). */
    static boolean isMinecraftJava(String command,String[] arguments) {
        if(!javaExecutable(command))return false;
        for(String argument:arguments) {
            String value=argument.toLowerCase(Locale.ROOT);
            if(value.equals("org.prismlauncher.entrypoint")||value.equals("org.multimc.entrypoint")
                    ||value.startsWith("net.minecraft.")||value.startsWith("net.fabricmc.loader.")
                    ||value.startsWith("org.quiltmc.loader.")||value.startsWith("cpw.mods.modlauncher.")
                    ||value.startsWith("cpw.mods.bootstraplauncher.")||value.startsWith("net.minecraftforge.bootstrap.")
                    ||value.startsWith("net.neoforged.bootstrap.")||value.equals("--gamedir"))return true;
        }
        return false;
    }
    public void close() throws IOException {try{lock.release();}finally{channel.close();}}
}
