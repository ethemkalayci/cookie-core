package be.cookies.studio.core.distribution;

import be.cookies.studio.core.service.ApplicationStorage;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Réinstallation MSI de la même version. Le processus externe survit à la fermeture de JavaFX. */
public final class ApplicationMove {
    private ApplicationMove(){}
    public static Path defaultFolder(){return ApplicationStorage.local().resolve("Launcher");}
    public static Path currentFolder(){
        String exe=System.getProperty("jpackage.app-path");
        if(exe==null)return defaultFolder();
        Path folder=Path.of(exe).getParent();
        return folder.getParent()==null?folder:folder.getParent();
    }
    public static Path destination(String value){
        Path path=value.isBlank()?defaultFolder():Path.of(value.trim());
        if(!path.isAbsolute())throw new IllegalArgumentException("Choisis un dossier avec une lettre de disque.");
        path=path.normalize();
        return path.getParent()==null?path.resolve("Cookie Core"):path;
    }
    static void validate(Path base,Path program,Path data,Path next) throws IOException {
        if(program.getParent()==null || base.startsWith(program)||base.startsWith(data)||program.startsWith(next)||data.startsWith(next)
                ||base.startsWith(LauncherUpdate.root())||base.toString().startsWith("\\\\"))
            throw new IOException("Dossier incompatible. Choisis un autre emplacement local.");
        if(Files.exists(next,LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Une installation existe déjà dans ce dossier.");
    }
    private static String script() throws IOException {
        try(var in=Objects.requireNonNull(ApplicationMove.class.getResourceAsStream("/migration.ps1"))){
            return new String(in.readAllBytes(),StandardCharsets.UTF_8);
        }
    }
    private static ProcessBuilder helper(Path stage,Path old,Path next,Path data,Path target,int ram,String version,boolean probe)throws IOException{
        var ps=Path.of(System.getenv("SystemRoot"),"System32","WindowsPowerShell","v1.0","powershell.exe");
        var builder=new ProcessBuilder(ps.toString(),"-NoProfile","-NonInteractive","-WindowStyle","Hidden",
                "-EncodedCommand",Base64.getEncoder().encodeToString(script().getBytes(StandardCharsets.UTF_16LE)));
        var env=builder.environment();
        env.put("CC_STAGE",stage.toString());
        env.put("CC_OLD",old.toString());
        env.put("CC_NEW",next.toString());
        env.put("CC_SOURCE",data.toString());
        env.put("CC_DATA",target.toString());
        env.put("CC_RAM",String.valueOf(ram));
        env.put("CC_VERSION",version);
        env.put("CC_PID",String.valueOf(ProcessHandle.current().pid()));
        env.put("CC_POINTER",ApplicationStorage.pointer().toString());
        env.put("CC_CHECK",probe?"1":"0");
        env.remove("COOKIECORE_UPDATE_HEALTH");
        env.remove("COOKIECORE_MOVE_HEALTH");
        env.remove("COOKIECORE_RETAINED_LAUNCH");
        return builder.directory(stage.toFile()).redirectErrorStream(true)
                .redirectOutput(stage.resolve(probe?"preflight.log":"migration.log").toFile());
    }
    public static void begin(Path requested,int ram)throws Exception {
        if(!LauncherUpdate.packaged())throw new IOException("La migration nécessite la version Windows installée de Cookie Core.");
        String version=LauncherUpdate.version();
        Path old=LauncherUpdate.installed(version).getParent().toRealPath();
        Path data=ApplicationStorage.root().toRealPath();
        ApplicationStorage.checkIdle(data);
        UpdateInstaller.requireNoInstaller(LauncherUpdate.root());
        if(old.getParent()==null)throw new IOException("Installation à la racine du disque non prise en charge.");
        validate(requested,old,data,requested.resolve(old.getFileName()));
        Files.createDirectories(requested);
        Path base=requested.toRealPath();
        Path next=base.resolve("CookieCore-"+version);
        validate(base,old,data,next);
        String id=UUID.randomUUID().toString();
        Path target=base.resolve("CookieCore-Data");
        if(Files.exists(target,LinkOption.NOFOLLOW_LINKS))target=base.resolve("CookieCore-Data-"+id);
        Path stage=Files.createDirectories(LauncherUpdate.root().resolve(id));
        var probe=helper(stage,old,next,data,target,ram,version,true).start();
        if(!probe.waitFor(30,TimeUnit.SECONDS)||probe.exitValue()!=0)
            throw new IOException("Installation MSI non reconnue ou disque incompatible. L’installation actuelle reste intacte.");
        var client=new ReleaseClient();
        String url=Release.REPOSITORY+"/releases/download/v"+version+"/";
        Release release;
        try{
            release=Release.forMigration(client.metadata(URI.create(url+"release.json")),
                    client.metadata(URI.create(url+"release.sig")),LauncherUpdate.key(),version,Instant.now());
            client.download(release,stage,p->{});
        }catch(Exception e){throw new IOException("Installeur signé "+version+" indisponible. Vérifie la connexion et les mises à jour. Aucun déplacement effectué.",e);}
        var process=helper(stage,old,next,data,target,ram,version,false);
        process.environment().put("CC_HASH",release.sha256());
        var child=process.start();
        for(int i=0;i<150 && child.isAlive();i++){
            if(Files.exists(stage.resolve("ready")))return;
            Thread.sleep(100);
        }
        throw new IOException("L’assistant de migration ne s’est pas lancé. Ancienne installation conservée.");
    }
    /** Lancé par l’assistant avant toute désinstallation. */
    public static void main(String[] args)throws Exception {
        Path source=ApplicationStorage.root().toRealPath();
        if(!source.equals(Path.of(System.getenv("CC_SOURCE"))))throw new IOException("Les données ont changé.");
        Path target=Path.of(System.getenv("CC_DATA"));
        var next=new long[]{0};
        ApplicationStorage.transfer(source,target,Integer.parseInt(System.getenv("CC_RAM")),(msg,done,total)->{
            if(done>=next[0]||done==total){
                Files.writeString(Path.of(System.getenv("CC_STAGE"),"progress"),done+" / "+total);
                next[0]=done+16*1024*1024;
            }
        });
    }
}
