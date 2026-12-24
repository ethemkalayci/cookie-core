package be.cookies.studio.core.service;

import com.google.gson.*;

import java.io.*;
import java.nio.charset.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.ZipFile;

/** Un éditeur par opération. Les clés étrangères et fins de lignes restent intactes. */
final class PackSettings {
    private final Path game;
    private final boolean legacy;
    private static final Gson JSON = new GsonBuilder().disableHtmlEscaping().create();

    PackSettings(Path game, String minecraft) {
        this.game = game;
        legacy = minecraft.matches("1\\.(?:[6-9]|1[0-2])(?:\\..*)?");
    }

    private static String read(Path file, Charset encoding) throws IOException {
        if (!InstanceFiles.exists(file)) return "";
        InstanceFiles.ordinary(file);
        if (Files.size(file) > 4194304)
            throw new IOException("Fichier de préférences trop volumineux");
        return Files.readString(file, encoding);
    }

    private static void write(
            Path file,
            String original,
            Charset encoding,
            Map<String, String> changes,
            boolean properties)
            throws IOException {
        String result = original, newline = result.contains("\r\n") ? "\r\n" : "\n";
        for (var change : changes.entrySet()) {
            String key = change.getKey(), value = change.getValue();
            String line = key + (properties ? "=" : ":") + value;
            var match =
                    Pattern.compile(
                                    "(?m)^\\h*"
                                            + key
                                            + (properties ? "(?:\\h*[:=]|\\h+)" : ":")
                                            + "[^\\r\\n]*")
                            .matcher(result);
            if (match.find()) result = match.replaceAll(Matcher.quoteReplacement(line));
            else
                result +=
                        (result.isEmpty() || result.endsWith("\n") ? "" : newline) + line + newline;
        }
        if (original.equals(result)) return;
        Files.createDirectories(file.getParent());
        Path tmp = Files.createTempFile(file.getParent(), ".preferences-", ".tmp");
        try {
            Files.writeString(tmp, result, encoding);
            if (!original.equals(read(file, encoding)))
                throw new IOException("Préférences modifiées en parallèle");
            Files.move(
                    tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private List<String> array(String text, String key) throws IOException {
        var match = Pattern.compile("(?m)^" + key + ":(.*)$").matcher(text);
        if (!match.find()) return new ArrayList<>();
        try {
            var names = new ArrayList<String>();
            for (var e : JsonParser.parseString(match.group(1)).getAsJsonArray()) {
                if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString())
                    throw new IllegalArgumentException();
                names.add(e.getAsString());
            }
            if (match.find()) throw new IllegalArgumentException();
            return names;
        } catch (RuntimeException ex) {
            throw new IOException("options.txt illisible, original conservé", ex);
        }
    }

    List<String> resources() throws IOException {
        return array(read(game.resolve("options.txt"), StandardCharsets.UTF_8), "resourcePacks");
    }

    String key(String file) {
        return legacy ? file : "file/" + file;
    }

    void resource(String file, boolean active, int direction, boolean incompatible)
            throws IOException {
        Path path = game.resolve("options.txt");
        String text = read(path, StandardCharsets.UTF_8), key = key(file);
        var list = array(text, "resourcePacks");
        var exceptions = array(text, "incompatibleResourcePacks");
        int pos = list.indexOf(key);
        if (direction != 0) {
            int next = pos + Integer.signum(direction);
            while (pos >= 0 && next >= 0 && next < list.size()) {
                if (legacy || list.get(next).startsWith("file/")) {
                    Collections.swap(list, pos, next);
                    break;
                }
                next += Integer.signum(direction);
            }
        } else if (active) {
            if (pos < 0) list.add(key);
            if (incompatible && !exceptions.contains(key)) exceptions.add(key);
        } else {
            if (!list.contains(key) && !exceptions.contains(key)) return;
            list.removeIf(key::equals);
            exceptions.removeIf(key::equals);
        }
        var changes = new LinkedHashMap<String, String>();
        changes.put("resourcePacks", JSON.toJson(list));
        if (!exceptions.equals(array(text, "incompatibleResourcePacks")))
            changes.put("incompatibleResourcePacks", JSON.toJson(exceptions));
        write(path, text, StandardCharsets.UTF_8, changes, false);
    }

    enum Engine {
        IRIS("config/iris.properties"),
        OCULUS("config/oculus.properties"),
        OPTIFINE("optionsshaders.txt");
        final String path;

        Engine(String path) {
            this.path = path;
        }
    }

    Engine engine() throws IOException {
        Path mods = game.resolve("mods");
        if (!Files.isDirectory(mods)) return null;
        InstanceFiles.ordinary(mods);
        var engines = EnumSet.noneOf(Engine.class);
        try (var stream = Files.list(mods)) {
            for (Path file :
                    stream.filter(f -> f.toString().toLowerCase(Locale.ROOT).endsWith(".jar"))
                            .toList()) {
                InstanceFiles.ordinary(file);
                try (var jar = new ZipFile(file.toFile())) {
                    if (jar.getEntry("net/irisshaders/iris/Iris.class") != null
                            || jar.getEntry("net/coderbot/iris/Iris.class") != null) {
                        boolean oculus = jar.getEntry("META-INF/mods.toml") != null;
                        engines.add(oculus ? Engine.OCULUS : Engine.IRIS);
                    } else if (jar.getEntry("optifine/OptiFineClassTransformer.class") != null
                            || jar.getEntry("optifine/Installer.class") != null)
                        engines.add(Engine.OPTIFINE);
                    else {
                        String id = InstanceContentService.modId(jar);
                        if (id.equals("iris")) engines.add(Engine.IRIS);
                        if (id.equals("oculus")) engines.add(Engine.OCULUS);
                        if (id.equals("optifine")) engines.add(Engine.OPTIFINE);
                    }
                } catch (IOException | RuntimeException invalid) {
                    /* JAR illisible, signalé dans Mods. */
                }
            }
        }
        return engines.size() == 1 ? engines.iterator().next() : null;
    }

    private Path config(Engine engine) throws IOException {
        Path path = game.resolve(engine.path);
        if (InstanceFiles.exists(path.getParent())) InstanceFiles.ordinary(path.getParent());
        return path;
    }

    String selected(Engine engine) throws IOException {
        if (engine == null) return "";
        var props = new Properties();
        props.load(new StringReader(read(config(engine), StandardCharsets.ISO_8859_1)));
        return engine == Engine.OPTIFINE
                        || Boolean.parseBoolean(props.getProperty("enableShaders", "true"))
                ? props.getProperty("shaderPack", "")
                : "";
    }

    void shader(String file, boolean active) throws IOException {
        Engine engine = engine();
        if (engine == null)
            throw new IOException("Aucun moteur unique détecté (Iris, Oculus ou OptiFine).");
        if (!active && !selected(engine).equals(file)) return;
        var path = config(engine);
        var values = new LinkedHashMap<String, String>();
        if (engine != Engine.OPTIFINE) values.put("enableShaders", Boolean.toString(active));
        var escaped = new StringBuilder();
        for (char ch : file.toCharArray())
            if (ch < 33 || ch > 126 || ch == '\\')
                escaped.append(String.format("\\u%04x", (int) ch));
            else escaped.append(ch);
        values.put(
                "shaderPack", active ? escaped.toString() : engine == Engine.OPTIFINE ? "OFF" : "");
        write(
                path,
                read(path, StandardCharsets.ISO_8859_1),
                StandardCharsets.ISO_8859_1,
                values,
                true);
    }
}
