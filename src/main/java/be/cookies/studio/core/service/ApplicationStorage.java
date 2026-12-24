package be.cookies.studio.core.service;

import be.cookies.studio.core.model.LocalInstance;
import java.io.*;
import java.net.URI;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;

/** La référence locale ne change qu'après copie et contrôle des données. */
public final class ApplicationStorage {
    private ApplicationStorage() {}
    public static Path local() {
        String local=System.getenv("LOCALAPPDATA");
        return local==null || local.isBlank()?Path.of(System.getProperty("user.home"),".cookiecore"):Path.of(local,"CookiesStudio");
    }
    public static Path pointer(){return local().resolve("CookieCore-location.txt");}
    public static Path root(){
        Path file=pointer();
        if(Files.notExists(file,LinkOption.NOFOLLOW_LINKS))
            return System.getenv("LOCALAPPDATA")==null?local():local().resolve("CookieCore");
        try {
            InstanceFiles.ordinary(file);
            Path path=Path.of(Files.readString(file)).normalize();
            if(!path.isAbsolute() || !Files.isRegularFile(path.resolve(".cookiecore-data"),LinkOption.NOFOLLOW_LINKS))
                throw new IOException("Disque indisponible");
            InstanceFiles.ordinary(path);
            return path;
        } catch(Exception failure){
            throw new IllegalStateException("Données Cookie Core indisponibles. Rebranche le disque du launcher.",failure);
        }
    }
    public static void checkIdle(Path from) throws IOException {
        InstanceOperationLock.requireIdle(from.resolve("prism-data"));
    }
    private record FileItem(Path from,Path to,long size) {}
    private static void collect(Path source,Path dest,Set<Path> omit,List<FileItem> files,List<Path> dirs) throws IOException {
        Files.walkFileTree(source,new SimpleFileVisitor<>() {
            public FileVisitResult preVisitDirectory(Path p,BasicFileAttributes a)throws IOException {
                if(omit.contains(p))return FileVisitResult.SKIP_SUBTREE;
                InstanceFiles.ordinary(p);
                dirs.add(dest.resolve(source.relativize(p)));
                return FileVisitResult.CONTINUE;
            }
            public FileVisitResult visitFile(Path p,BasicFileAttributes a)throws IOException {
                if(!omit.contains(p)){
                    InstanceFiles.ordinary(p);
                    if(!a.isRegularFile())throw new IOException("Fichier spécial refusé : "+p);
                    files.add(new FileItem(p,dest.resolve(source.relativize(p)),a.size()));
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }
    static Path rebase(Path path,Path from,Path to){
        return path.startsWith(from)?to.resolve(from.relativize(path)):path;
    }
    public static void transfer(Path from,Path target,int ram,InstanceFiles.Progress progress)throws IOException {
        checkIdle(from);
        var manager=new InstanceManager(from);
        var items=manager.list();
        try(var session=LauncherSession.acquire(from,null);var lock=new InstanceOperationLock(from)) {
            copyLocked(manager,items,target,ram,progress);
            checkIdle(from);
        }
    }
    static void copyLocked(InstanceManager manager,List<LocalInstance> items,Path target,int ram,InstanceFiles.Progress progress)throws IOException {
        Path source=manager.root;
        if(!target.isAbsolute()||target.startsWith(source)||InstanceFiles.exists(target))
            throw new IOException("Choisis un dossier de destination libre, hors des données actuelles.");
        var omitted=new HashSet<Path>();
        omitted.add(source.resolve("launcher.lock"));
        omitted.add(source.resolve("instance-operations.lock"));
        var files=new ArrayList<FileItem>();
        var dirs=new ArrayList<Path>();
        var paths=new HashMap<Path,Path>();
        var journals=manager.operations();
        Path instances=target.resolve("prism-data/instances");
        for(var journal:journals){
            manager.validateJournal(journal);
            if(!Set.of("COMPLETE","RESTORED","ABANDONED").contains(journal.phase()))
                throw new IOException("Termine la récupération de "+journal.before().name()+" avant la migration.");
            if(!journal.backup().isEmpty() && journal.phase().equals("COMPLETE")){
                Path backup=Path.of(journal.backup());
                if(!InstanceFiles.exists(backup))throw new IOException("Sauvegarde inaccessible : "+backup);
                Path future=instances.resolve(backup.getFileName());
                if(!backup.startsWith(source)||!rebase(backup,source,target).equals(future)){
                    if(target.startsWith(backup))throw new IOException("Destination dans une sauvegarde.");
                    if(backup.startsWith(source))omitted.add(backup);
                    collect(backup,future,Set.of(),files,dirs);
                }
            }
        }
        for(var item:items) {
            Path folder=manager.inventory.verified(item);
            Path alias=manager.alias(item.id());
            if(!Files.isSameFile(alias,folder))throw new IOException("Répare le lien Prism de "+item.name());
            if(target.startsWith(folder)||source.startsWith(folder))throw new IOException("Destination imbriquée.");
            Path future=target.resolve(source.relativize(alias));
            if(!folder.equals(alias)){
                omitted.add(alias);
                if(folder.startsWith(source))omitted.add(folder);
                collect(folder,future,Set.of(),files,dirs);
            }
            paths.put(folder,future);
        }
        collect(source,target,omitted,files,dirs);
        long total=files.stream().mapToLong(FileItem::size).sum();
        if(Files.getFileStore(target.getParent()).getUsableSpace()<total+512L*1024*1024)
            throw new IOException("Espace libre insuffisant pour les données et le launcher.");
        Files.createDirectory(target);
        // Ne pas exposer les données Prism aux autres comptes du disque de destination.
        if(System.getProperty("os.name").startsWith("Windows")) {
            var acl=Files.getFileAttributeView(target,java.nio.file.attribute.AclFileAttributeView.class);
            var entry=java.nio.file.attribute.AclEntry.newBuilder()
                    .setType(java.nio.file.attribute.AclEntryType.ALLOW).setPrincipal(acl.getOwner())
                    .setPermissions(EnumSet.allOf(java.nio.file.attribute.AclEntryPermission.class))
                    .setFlags(java.nio.file.attribute.AclEntryFlag.DIRECTORY_INHERIT, java.nio.file.attribute.AclEntryFlag.FILE_INHERIT)
                    .build();
            acl.setAcl(List.of(entry));
        }
        for(Path dir:dirs)Files.createDirectories(dir);
        long done=0;
        for(var entry:files) {
            Files.copy(entry.from(),entry.to());
            Files.setLastModifiedTime(entry.to(),Files.getLastModifiedTime(entry.from()));
            if(!InstanceFiles.hash(entry.from()).equals(InstanceFiles.hash(entry.to())))
                throw new IOException("Copie incomplète. Les originaux sont conservés.");
            progress.report("Copie et vérification",done+=entry.size(),total);
        }
        var migrated=new InstanceManager(target);
        for(var item:items) {
            LocalInstance next=item.at(paths.get(item.folder()));
            InstanceInventory.stamp(next,next.folder());
            migrated.inventory.save(next);
            migrated.inventory.verified(next);
        }
        for(var j:journals) {
            var before=j.before().at(instances.resolve(j.before().id()));
            var after=j.after().at(instances.resolve(j.after().id()));
            String backup="";
            if(!j.backup().isEmpty() && j.phase().equals("COMPLETE")){
                Path copy=instances.resolve(Path.of(j.backup()).getFileName());
                var record=InstanceFiles.readJson(copy.resolve(InstanceInventory.RECORD),LocalInstance.class);
                if(!record.identity().equals(before.identity()))throw new IOException("Identité de sauvegarde incorrecte.");
                InstanceInventory.stamp(record.at(before.folder()),copy);
                backup=copy.toString();
            }
            migrated.journal(new InstanceManager.Journal(j.operation(),j.kind(),j.phase(),before,after,
                    backup,"",backup.isEmpty()?j.note():"Sauvegarde conservée : "+backup));
        }
        var settings=new SettingsService(target);
        if(!settings.warning().isBlank())throw new IOException(settings.warning());
        String image=settings.current().backgroundImage();
        if(image.startsWith("file:"))image=rebase(Path.of(URI.create(image)),source,target).toUri().toString();
        String background=image;
        settings.update(c->c.minecraft(ram,"").background(background));
        Files.writeString(target.resolve(".cookiecore-data"),"Cookie Core\n");
    }
}
