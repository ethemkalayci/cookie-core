package be.cookies.studio.core.service;

import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.zip.GZIPInputStream;

public final class InstanceFilesView {
    public enum Section {
        WORLDS("Mondes", "saves"),
        SERVERS("Serveurs", "servers.dat"),
        SHOTS("Captures", "screenshots"),
        LOGS("Logs", "logs");
        public final String title;
        final String path;

        Section(String title, String path) {
            this.title = title;
            this.path = path;
        }
    }

    public record Entry(String name, Path path) {
        @Override
        public String toString() {
            return name;
        }
    }

    public static String stats(Path root) throws IOException {
        var cfg = PrismConfig.read(root.resolve("instance.cfg"));
        var result = new StringJoiner("   ·   ");
        try {
            long seconds = Long.parseLong(cfg.getOrDefault("totalTimePlayed", "0"));
            if (seconds > 0) result.add(seconds / 3600 + " h " + seconds % 3600 / 60 + " min");
            long time = Long.parseLong(cfg.getOrDefault("lastLaunchTime", "0"));
            if (time > 0)
                result.add(
                        "Dernière session le "
                                + Instant.ofEpochMilli(time < 10000000000L ? time * 1000 : time)
                                        .atZone(ZoneId.systemDefault())
                                        .format(DateTimeFormatter.ofPattern("dd/MM/yyyy à HH:mm")));
        } catch (NumberFormatException ignored) {
        }
        return result.toString();
    }

    public static List<Entry> entries(Path root, Section section) throws IOException {
        var game = PrismLauncherService.gameDirectory(root);
        if (!InstanceFiles.exists(game)) return List.of();
        InstanceFiles.ordinary(game);
        var path = game.resolve(section.path);
        if (!InstanceFiles.exists(path)) return List.of();
        InstanceFiles.ordinary(path);
        if (section == Section.SERVERS) return servers(path);
        var result = new ArrayList<Entry>();
        try (var stream = Files.list(path)) {
            for (var p : stream.sorted(Comparator.reverseOrder()).toList()) {
                InstanceFiles.ordinary(p);
                String name = p.getFileName().toString();
                if (switch (section) {
                    case WORLDS ->
                            Files.isRegularFile(p.resolve("level.dat"), LinkOption.NOFOLLOW_LINKS);
                    case SHOTS -> name.toLowerCase(Locale.ROOT).endsWith(".png");
                    case LOGS -> name.endsWith(".log") || name.endsWith(".log.gz");
                    default -> false;
                }) result.add(new Entry(name, p));
            }
        }
        return result;
    }

    public static String log(Path file) throws IOException {
        InstanceFiles.ordinary(file);
        try (var source = Files.newInputStream(file);
                var in = file.toString().endsWith(".gz") ? new GZIPInputStream(source) : source) {
            if (in == source) in.skipNBytes(Math.max(0, Files.size(file) - 131072));
            byte[] data = in.readNBytes(131073);
            return new String(data, java.nio.charset.StandardCharsets.UTF_8)
                    + (data.length > 131072 ? "\n… extrait limité à 128 Kio" : "");
        }
    }

    private static List<Entry> servers(Path path) throws IOException {
        try (var input = new BufferedInputStream(Files.newInputStream(path))) {
            input.mark(2);
            boolean gzip = input.read() == 31;
            input.reset();
            try (var source = gzip ? new GZIPInputStream(input) : input) {
                byte[] bytes = source.readNBytes(4194305);
                if (bytes.length > 4194304)
                    throw new IOException("Liste de serveurs trop volumineuse");
                var reader = new DataInputStream(new ByteArrayInputStream(bytes));
                if (reader.readUnsignedByte() != 10) throw new IOException("servers.dat invalide");
                reader.readUTF();
                var result = new ArrayList<Entry>();
                tag(reader, 10, 0, result);
                return result;
            }
        }
    }

    private static void tag(DataInputStream in, int type, int depth, List<Entry> servers)
            throws IOException {
        if (depth > 32) throw new IOException("NBT trop profond");
        switch (type) {
            case 1, 2, 3, 4, 5, 6 -> in.skipNBytes(new int[] {0, 1, 2, 4, 8, 4, 8}[type]);
            case 7, 11, 12 -> {
                int count = in.readInt();
                if (count < 0) throw new IOException("Taille NBT invalide");
                in.skipNBytes((long) count * (type == 7 ? 1 : type == 11 ? 4 : 8));
            }
            case 8 -> in.readUTF();
            case 9 -> {
                int child = in.readUnsignedByte(), count = in.readInt();
                if (count < 0 || count > 100000) throw new IOException("Liste NBT invalide");
                for (int j = 0; j < count; j++) tag(in, child, depth + 1, servers);
            }
            case 10 -> {
                String name = "", ip = "";
                for (int child; (child = in.readUnsignedByte()) != 0; ) {
                    String key = in.readUTF();
                    if (child == 8 && key.equals("name")) name = in.readUTF();
                    else if (child == 8 && key.equals("ip")) ip = in.readUTF();
                    else tag(in, child, depth + 1, servers);
                }
                if (!ip.isBlank()) servers.add(new Entry(name + "   ·   " + ip, null));
            }
            default -> throw new IOException("Type NBT inconnu");
        }
    }
}
