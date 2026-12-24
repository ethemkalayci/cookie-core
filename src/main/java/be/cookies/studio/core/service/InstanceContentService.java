package be.cookies.studio.core.service;

import be.cookies.studio.core.model.*;

import com.google.gson.*;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

public final class InstanceContentService {
    public enum Kind {
        MODS("mods"),
        RESOURCE_PACKS("resourcepacks"),
        SHADERS("shaderpacks");
        final String folder;

        Kind(String folder) {
            this.folder = folder;
        }
    }

    public record Item(
            String file,
            String name,
            String version,
            String modId,
            boolean disabled,
            String origin,
            String warning,
            byte[] image,
            String author,
            String description,
            int priority) {
        @Override
        public String toString() {
            return (disabled ? "[Désactivé] " : "")
                    + name
                    + " · "
                    + version
                    + " — "
                    + origin
                    + (warning.isBlank() ? "" : " ⚠ " + warning);
        }
    }

    private final InstanceManager manager;

    public Path ensureFolder(String id, Kind kind) throws IOException {
        InstancePolicy.of(manager.get(id)).requireWrite(kind);
        Path path = directory(id, kind);
        if (!Files.isDirectory(path))
            try (var lock = new InstanceOperationLock(manager.root)) {
                manager.requireIdle();
                manager.noPending(id);
                Files.createDirectories(directory(id, kind));
            }
        return path;
    }

    public InstanceContentService(InstanceManager manager) {
        this.manager = manager;
    }

    public Path directory(String id, Kind kind) throws IOException {
        Path root = manager.folder(id);
        Path game = PrismLauncherService.gameDirectory(root);
        if (InstanceFiles.exists(game)) InstanceFiles.ordinary(game);
        Path result = game.resolve(kind.folder);
        if (InstanceFiles.exists(result)) InstanceFiles.ordinary(result);
        return result;
    }

    public int count(String id, Kind kind) throws IOException {
        var dir = directory(id, kind);
        if (!Files.isDirectory(dir)) return 0;
        try (var stream = Files.list(dir)) {
            return (int)
                    stream.filter(
                                    path -> {
                                        String name =
                                                path.getFileName()
                                                        .toString()
                                                        .toLowerCase(Locale.ROOT);
                                        if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS))
                                            return switch (kind) {
                                                case MODS -> false;
                                                case RESOURCE_PACKS ->
                                                        Files.isRegularFile(
                                                                path.resolve("pack.mcmeta"),
                                                                LinkOption.NOFOLLOW_LINKS);
                                                case SHADERS ->
                                                        Files.isDirectory(
                                                                path.resolve("shaders"),
                                                                LinkOption.NOFOLLOW_LINKS);
                                            };
                                        return kind == Kind.MODS
                                                ? name.endsWith(".jar")
                                                        || name.endsWith(".jar.disabled")
                                                : name.endsWith(".zip");
                                    })
                            .count();
        }
    }

    public List<Item> list(String id, Kind kind) throws IOException {
        var local = manager.get(id);
        Path folder = directory(id, kind);
        if (!Files.isDirectory(folder)) return List.of();
        var prefs = new PackSettings(folder.getParent(), local.minecraft());
        var resources = kind == Kind.RESOURCE_PACKS ? prefs.resources() : List.<String>of();
        String shader = kind == Kind.SHADERS ? prefs.selected(prefs.engine()) : "";
        var managed = PackManifest.read(local.folder());
        boolean legacy =
                local.official() != null
                        && !Files.exists(local.folder().resolve(PackManifest.FILE));
        var result = new ArrayList<Item>();
        int remainingIconBytes = 24 * 1024 * 1024;
        try (var files = Files.list(folder)) {
            for (var file : files.sorted().toList()) {
                InstanceFiles.ordinary(file);
                String name = file.getFileName().toString();
                if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException();
                if (kind == Kind.MODS && Files.isDirectory(file)) continue;
                if (kind == Kind.SHADERS
                        && Files.isDirectory(file)
                        && !Files.isDirectory(file.resolve("shaders"))) continue;
                if (kind == Kind.RESOURCE_PACKS
                        && Files.isDirectory(file)
                        && !Files.isRegularFile(file.resolve("pack.mcmeta"))) continue;
                if (kind == Kind.MODS
                        && !name.toLowerCase(Locale.ROOT).matches(".*\\.jar(\\.disabled)?"))
                    continue;
                if (kind != Kind.MODS
                        && !Files.isDirectory(file)
                        && !name.toLowerCase(Locale.ROOT).endsWith(".zip")) continue;
                String key = local.folder().relativize(file).toString().replace('\\', '/');
                if (key.endsWith(".disabled")) key = key.substring(0, key.length() - 9);
                String expected = managed.get(key);
                String origin =
                        expected == null
                                ? (legacy ? "Origine inconnue (ancien pack)" : "Personnel")
                                : "Pack";
                var item = inspect(file, kind, local, origin);
                if (item.image() != null) {
                    if (item.image().length > remainingIconBytes)
                        item =
                                new Item(
                                        item.file(),
                                        item.name(),
                                        item.version(),
                                        item.modId(),
                                        item.disabled(),
                                        origin,
                                        item.warning(),
                                        null,
                                        item.author(),
                                        item.description(),
                                        item.priority());
                    else remainingIconBytes -= item.image().length;
                }
                if (kind != Kind.MODS) {
                    int pos =
                            kind == Kind.SHADERS
                                    ? (name.equals(shader) ? 0 : -1)
                                    : resources.indexOf(prefs.key(name));
                    item =
                            new Item(
                                    name,
                                    item.name(),
                                    item.version(),
                                    "",
                                    pos < 0,
                                    origin,
                                    item.warning(),
                                    item.image(),
                                    item.author(),
                                    item.description(),
                                    pos);
                }
                result.add(item);
            }
        }
        result.sort(Comparator.comparingInt(Item::priority).reversed());
        Map<String, Long> counts =
                result.stream()
                        .filter(i -> !i.modId().isBlank() && !i.disabled())
                        .collect(
                                java.util.stream.Collectors.groupingBy(
                                        Item::modId, java.util.stream.Collectors.counting()));
        return result.stream()
                .map(
                        i ->
                                counts.getOrDefault(i.modId(), 0L) > 1
                                        ? new Item(
                                                i.file(),
                                                i.name(),
                                                i.version(),
                                                i.modId(),
                                                i.disabled(),
                                                i.origin(),
                                                i.warning() + " Doublon d'identifiant de mod",
                                                i.image(),
                                                i.author(),
                                                i.description(),
                                                i.priority())
                                        : i)
                .toList();
    }

    private static String string(JsonObject object, String key, String fallback) {
        return object.has(key) && object.get(key).isJsonPrimitive()
                ? object.get(key).getAsString()
                : fallback;
    }

    private static byte[] entry(ZipFile zip, String name, int limit) throws IOException {
        var e = zip.getEntry(name);
        if (e == null) return null;
        if (e.isDirectory() || e.getSize() > limit)
            throw new IOException("Métadonnées trop volumineuses");
        try (var in = zip.getInputStream(e)) {
            byte[] b = in.readNBytes(limit + 1);
            if (b.length > limit) throw new IOException("Métadonnées trop volumineuses");
            return b;
        }
    }

    private static String text(ZipFile zip, String name) throws IOException {
        byte[] data = entry(zip, name, 262144);
        return data == null ? null : new String(data, java.nio.charset.StandardCharsets.UTF_8);
    }

    private static String toml(String text, String key) {
        var m =
                Pattern.compile("(?m)^\\s*" + Pattern.quote(key) + "\\s*=\\s*[\"']([^\"']+)")
                        .matcher(text);
        return m.find() ? m.group(1) : "";
    }

    static String modId(ZipFile jar) throws IOException {
        var fabric = text(jar, "fabric.mod.json");
        if (fabric != null)
            return string(JsonParser.parseString(fabric).getAsJsonObject(), "id", "");
        String data = text(jar, "META-INF/mods.toml");
        return data == null ? "" : toml(data, "modId");
    }

    private static String display(JsonElement value) {
        if (value == null || value.isJsonNull()) return "";
        if (value.isJsonPrimitive()) return value.getAsString();
        if (value.isJsonArray()) {
            var names = new StringJoiner(", ");
            for (var e : value.getAsJsonArray()) names.add(display(e));
            return names.toString();
        }
        var obj = value.getAsJsonObject();
        return string(obj, "name", string(obj, "text", string(obj, "translate", "")))
                + display(obj.get("extra"));
    }

    private static byte[] readEntry(Path folder, ZipFile zip, String name) throws IOException {
        if (zip != null) return entry(zip, name, 512000);
        Path file = folder.resolve(name);
        if (!InstanceFiles.exists(file)) return null;
        InstanceFiles.ordinary(file);
        if (Files.size(file) > 512000) throw new IOException("Métadonnées trop volumineuses");
        return Files.readAllBytes(file);
    }

    private static Item pack(Path file, Kind kind, String mc, String origin) {
        String name = file.getFileName().toString(),
                version = "",
                description = "",
                author = "",
                warning = "";
        byte[] image = null;
        try (var zip = Files.isDirectory(file) ? null : new ZipFile(file.toFile())) {
            if (kind == Kind.SHADERS
                    && (zip == null
                            ? !Files.isDirectory(file.resolve("shaders"))
                            : zip.stream().noneMatch(e -> e.getName().startsWith("shaders/"))))
                throw new IOException("Dossier shaders/ absent");
            var bytes = readEntry(file, zip, "pack.mcmeta");
            if (bytes == null && kind == Kind.RESOURCE_PACKS)
                throw new IOException("pack.mcmeta absent");
            if (bytes != null) {
                var root =
                        JsonParser.parseString(
                                        new String(bytes, java.nio.charset.StandardCharsets.UTF_8))
                                .getAsJsonObject();
                var meta = root.getAsJsonObject("pack");
                description = display(meta.get("description")).replaceAll("§.", "");
                author =
                        string(
                                meta,
                                "author",
                                string(root, "author", display(meta.get("authors"))));
                version = string(meta, "version", string(root, "version", ""));
                if (meta.has("pack_format")) {
                    int format = meta.get("pack_format").getAsInt();
                    version += (version.isBlank() ? "" : " · ") + "Format " + format;
                    int expected =
                            switch (mc) {
                                case "1.16.2", "1.16.3", "1.16.4", "1.16.5" -> 6;
                                case "1.17", "1.17.1" -> 7;
                                case "1.18", "1.18.1", "1.18.2" -> 8;
                                case "1.19", "1.19.1", "1.19.2" -> 9;
                                case "1.19.3" -> 12;
                                case "1.19.4" -> 13;
                                case "1.20", "1.20.1" -> 15;
                                case "1.20.2" -> 18;
                                case "1.20.3", "1.20.4" -> 22;
                                case "1.20.5", "1.20.6" -> 32;
                                case "1.21", "1.21.1" -> 34;
                                case "1.21.2", "1.21.3" -> 42;
                                case "1.21.4" -> 46;
                                case "1.21.5" -> 55;
                                case "1.21.6" -> 63;
                                case "1.21.7", "1.21.8" -> 64;
                                default -> format;
                            };
                    if (kind == Kind.RESOURCE_PACKS
                            && format != expected
                            && !meta.has("supported_formats")
                            && !meta.has("min_format"))
                        warning = "Format potentiellement incompatible avec " + mc;
                } else if (kind == Kind.RESOURCE_PACKS && !meta.has("min_format"))
                    throw new IOException("Format du pack absent");
            }
            image = readEntry(file, zip, "pack.png");
        } catch (Exception e) {
            warning = "Illisible : " + e.getMessage();
        }
        return new Item(
                name, name, version, "", false, origin, warning, image, author, description, -1);
    }

    public String engine(String id) throws IOException {
        var e = settings(id).engine();
        return e == null ? "" : e.name();
    }

    private PackSettings settings(String id) throws IOException {
        return new PackSettings(
                directory(id, Kind.RESOURCE_PACKS).getParent(), manager.get(id).minecraft());
    }

    public void activate(String id, Kind kind, String name, boolean active, int direction)
            throws IOException {
        try (var lock = new InstanceOperationLock(manager.root)) {
            manager.requireIdle();
            manager.noPending(id);
            var local = manager.get(id);
            InstancePolicy.of(local).requireWrite(kind);
            if (kind == Kind.MODS) throw new IOException("Utiliser la commande de mod");
            if (kind == Kind.RESOURCE_PACKS && local.minecraft().matches("1\\.[0-5](\\..*)?"))
                throw new IOException(
                        "Cette version précède les packs de ressources de Minecraft 1.6.");
            var file = selected(id, kind, name);
            var info = pack(file, kind, local.minecraft(), "");
            if (active && info.warning().startsWith("Illisible"))
                throw new IOException(info.warning());
            if (kind == Kind.SHADERS) settings(id).shader(name, active);
            else settings(id).resource(name, active, direction, !info.warning().isBlank());
        }
    }

    static Item inspect(Path file, Kind kind, LocalInstance instance, String origin)
            throws IOException {
        String name = file.getFileName().toString(),
                version = "Version non renseignée",
                modId = "",
                warning = "";
        byte[] image = null;
        String author = "", description = "";
        if (kind != Kind.MODS) return pack(file, kind, instance.minecraft(), origin);
        if (Files.isDirectory(file))
            return new Item(name, name, "Dossier", "", false, origin, "Dossier", null, "", "", -1);
        try (var zip = new ZipFile(file.toFile())) {
            if (kind == Kind.MODS) {
                String fabric = text(zip, "fabric.mod.json");
                String forge = text(zip, "META-INF/mods.toml"),
                        neo = text(zip, "META-INF/neoforge.mods.toml");
                String quilt = text(zip, "quilt.mod.json");
                if (quilt != null) {
                    var loader =
                            JsonParser.parseString(quilt)
                                    .getAsJsonObject()
                                    .getAsJsonObject("quilt_loader");
                    modId = string(loader, "id", "");
                    version = string(loader, "version", version);
                    var meta = loader.getAsJsonObject("metadata");
                    if (meta != null) {
                        name = string(meta, "name", name);
                        description = string(meta, "description", "");
                        if (meta.has("contributors"))
                            author =
                                    String.join(
                                            ", ", meta.getAsJsonObject("contributors").keySet());
                        image = entry(zip, string(meta, "icon", "icon.png"), 512000);
                    }
                } else if (fabric != null) {
                    var json = JsonParser.parseString(fabric).getAsJsonObject();
                    modId = string(json, "id", "");
                    name = string(json, "name", modId);
                    version = string(json, "version", version);
                    description = string(json, "description", "");
                    author = display(json.get("authors"));
                    if (instance.loader() != ModLoader.FABRIC
                            && instance.loader() != ModLoader.QUILT)
                        warning = "Mod Fabric dans une instance " + instance.loader();
                    var depends = json.getAsJsonObject("depends");
                    if (depends != null
                            && depends.has("minecraft")
                            && depends.get("minecraft").isJsonPrimitive()) {
                        String required = depends.get("minecraft").getAsString();
                        if (required.matches("[0-9]+(\\.[0-9]+)+")
                                && !required.equals(instance.minecraft()))
                            warning += " Minecraft attendu : " + required;
                    }
                    String icon = string(json, "icon", "");
                    if (json.has("icon") && json.get("icon").isJsonObject()) {
                        var icons = json.getAsJsonObject("icon");
                        icon =
                                icons.keySet().stream()
                                        .filter(k -> k.matches("[0-9]{1,6}"))
                                        .min(
                                                Comparator.comparingInt(
                                                        k -> Math.abs(Integer.parseInt(k) - 64)))
                                        .map(k -> string(icons, k, ""))
                                        .orElse("");
                    }
                    if (!icon.isBlank()) image = entry(zip, icon, 512000);
                } else if (forge != null || neo != null) {
                    String data = neo != null ? neo : forge;
                    modId = toml(data, "modId");
                    name = toml(data, "displayName");
                    if (name.isBlank()) name = file.getFileName().toString();
                    version = toml(data, "version");
                    if (version.contains("file.jarVersion")) {
                        var manifest = entry(zip, "META-INF/MANIFEST.MF", 262144);
                        version =
                                manifest == null
                                        ? ""
                                        : Objects.toString(
                                                new java.util.jar.Manifest(
                                                                new ByteArrayInputStream(manifest))
                                                        .getMainAttributes()
                                                        .getValue("Implementation-Version"),
                                                "");
                    }
                    if (neo != null && instance.loader() != ModLoader.NEOFORGE
                            || neo == null && instance.loader() != ModLoader.FORGE)
                        warning = "Chargeur du mod à vérifier (Forge/NeoForge)";
                    author = toml(data, "authors");
                    description = toml(data, "description");
                    if (description.isBlank()) {
                        var block =
                                Pattern.compile("(?s)description\\s*=\\s*['\"]{3}(.*?)['\"]{3}")
                                        .matcher(data);
                        if (block.find()) description = block.group(1).strip();
                    }
                    String logo = toml(data, "logoFile");
                    if (!logo.isBlank()) image = entry(zip, logo, 512000);
                } else warning = "Métadonnées absentes : compatibilité inconnue";
            }
        } catch (RuntimeException | IOException e) {
            warning = "Archive ou métadonnées illisibles : " + e.getMessage();
        }
        if (name.length() > 300) name = name.substring(0, 300);
        return new Item(
                file.getFileName().toString(),
                name,
                version,
                modId,
                file.getFileName().toString().endsWith(".disabled"),
                origin,
                warning,
                image,
                author,
                description,
                -1);
    }

    public void add(String id, Kind kind, List<Path> files, InstanceFiles.Progress progress)
            throws IOException {
        try (var lock = new InstanceOperationLock(manager.root)) {
            manager.requireIdle();
            manager.noPending(id);
            var local = manager.get(id);
            InstancePolicy.of(local).requireWrite(kind);
            Path folder = directory(id, kind);
            Files.createDirectories(folder);
            var names = new HashSet<String>();
            for (Path source : files) {
                InstanceFiles.ordinary(source);
                String name = source.getFileName().toString();
                if (!names.add(name.toLowerCase(Locale.ROOT))
                        || InstanceFiles.exists(folder.resolve(name)))
                    throw new IOException("Un contenu de ce nom existe déjà : " + name);
                if (kind != Kind.MODS) {
                    var info = pack(source, kind, local.minecraft(), "");
                    if (info.warning().startsWith("Illisible"))
                        throw new IOException(info.warning());
                    if (kind == Kind.RESOURCE_PACKS && Files.isDirectory(source)) {
                        if (folder.toRealPath().startsWith(source.toRealPath()))
                            throw new IOException("Destination dans le dossier source");
                        continue;
                    }
                }
                if (Files.isDirectory(source))
                    throw new IOException("Dossier incompatible : " + name);
                if (kind == Kind.MODS && !name.toLowerCase(Locale.ROOT).endsWith(".jar")
                        || kind != Kind.MODS && !name.toLowerCase(Locale.ROOT).endsWith(".zip"))
                    throw new IOException("Extension incompatible : " + name);
                try (var zip = new ZipFile(source.toFile())) {
                    if (zip.size() == 0) throw new IOException("Archive vide");
                    if (kind == Kind.RESOURCE_PACKS && zip.getEntry("pack.mcmeta") == null)
                        throw new IOException("pack.mcmeta absent");
                    if (kind == Kind.SHADERS
                            && zip.stream().noneMatch(e -> e.getName().startsWith("shaders/")))
                        throw new IOException("Archive de shaders invalide");
                }
            }
            var added = new ArrayList<Path>();
            try {
                for (Path source : files) {
                    Path target = folder.resolve(source.getFileName());
                    if (Files.isDirectory(source)) {
                        var staged = Files.createTempDirectory(folder, ".adding-");
                        try {
                            InstanceFiles.copyTree(source, staged, progress);
                            Files.move(staged, target);
                            added.add(target);
                        } finally {
                            InstanceFiles.deleteTree(staged);
                        }
                        continue;
                    }
                    Path tmp = Files.createTempFile(folder, ".adding-", ".tmp");
                    try {
                        Files.copy(source, tmp, StandardCopyOption.REPLACE_EXISTING);
                        if (!InstanceFiles.hash(source).equals(InstanceFiles.hash(tmp)))
                            throw new IOException("Copie incomplète");
                        progress.report("Ajout des contenus", added.size(), files.size());
                        Files.move(tmp, target);
                        added.add(target);
                    } finally {
                        Files.deleteIfExists(tmp);
                    }
                }
            } catch (IOException e) {
                for (var file : added) InstanceFiles.deleteTree(file);
                throw e;
            }
        }
    }

    private Path selected(String id, Kind kind, String name) throws IOException {
        if (name.isBlank()
                || name.contains("/")
                || name.contains("\\")
                || name.contains(":")
                || name.equals(".")
                || name.equals("..")) throw new IOException("Nom de fichier invalide");
        Path p = directory(id, kind).resolve(name);
        InstanceFiles.ordinary(p);
        return p;
    }

    public void toggle(String id, String name) throws IOException {
        try (var lock = new InstanceOperationLock(manager.root)) {
            manager.requireIdle();
            manager.noPending(id);
            InstancePolicy.of(manager.get(id)).requirePersonal();
            Path source = selected(id, Kind.MODS, name);
            if (!name.toLowerCase(Locale.ROOT).endsWith(".jar")
                    && !name.toLowerCase(Locale.ROOT).endsWith(".jar.disabled"))
                throw new IOException("Seuls les mods JAR peuvent être activés ou désactivés");
            Path target =
                    source.resolveSibling(
                            name.endsWith(".disabled")
                                    ? name.substring(0, name.length() - 9)
                                    : name + ".disabled");
            if (InstanceFiles.exists(target))
                throw new IOException("La version activée/désactivée existe déjà");
            Files.move(source, target);
        }
    }

    public void remove(String id, Kind kind, String name) throws IOException {
        try (var lock = new InstanceOperationLock(manager.root)) {
            manager.requireIdle();
            manager.noPending(id);
            InstancePolicy.of(manager.get(id)).requireWrite(kind);
            Path source = selected(id, kind, name);
            if (Files.isDirectory(source)) InstanceFiles.manifest(source, InstanceFiles.QUIET);
            var backups = manager.folder(id).resolve(".cookiecore-content-backups");
            if (InstanceFiles.exists(backups)) InstanceFiles.ordinary(backups);
            var backup =
                    Files.createDirectories(backups.resolve(UUID.randomUUID().toString()))
                            .resolve(name);
            Files.move(source, backup);
            try {
                if (kind == Kind.RESOURCE_PACKS) settings(id).resource(name, false, 0, false);
                if (kind == Kind.SHADERS && settings(id).engine() != null)
                    settings(id).shader(name, false);
            } catch (IOException | RuntimeException error) {
                try {
                    Files.move(backup, source);
                } catch (IOException recovery) {
                    error.addSuppressed(recovery);
                }
                throw error;
            }
        }
    }
}
