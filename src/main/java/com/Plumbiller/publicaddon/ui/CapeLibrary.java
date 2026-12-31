package com.Plumbiller.publicaddon.ui;

import com.Plumbiller.publicaddon.modules.CapeArt;
import com.Plumbiller.publicaddon.util.FileManager;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class CapeLibrary {
    private static final class NetworkCatalog {
        static final java.util.Map<String, Preset> designs = new java.util.HashMap<>();
        static {
            var all = new ArrayList<>(builtins());
            try { all.addAll(bundled()); }
            catch (IOException e) { com.Plumbiller.publicaddon.Main.LOG.warn("Cape catalog unavailable", e); }
            for (Preset preset : all) {
                byte[] pixels = preset.art().encode();
                designs.put(id(pixels), preset);
            }
        }

        static String id(byte[] pixels) {
            try {
                return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(pixels));
            } catch (java.security.NoSuchAlgorithmException e) { throw new AssertionError(e); }
        }
    }

    public static byte[] pack(byte[] pixels) throws IOException {
        String id = NetworkCatalog.id(pixels);
        if (NetworkCatalog.designs.containsKey(id)) return java.util.HexFormat.of().parseHex(id);
        var bytes = new java.io.ByteArrayOutputStream();
        try (var out = new java.util.zip.GZIPOutputStream(bytes)) { out.write(pixels); }
        // A 32-byte packet is reserved for a catalog ID.
        return bytes.size() == 32 || bytes.size() >= pixels.length ? pixels : bytes.toByteArray();
    }

    public static CapeArt unpack(byte[] bytes) throws IOException {
        if (bytes.length == 32) {
            Preset preset = NetworkCatalog.designs.get(java.util.HexFormat.of().formatHex(bytes));
            return preset == null ? null : preset.art().copy();
        } else if (bytes.length > 0 && bytes[0] == 31) {
            try (var in = new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(bytes))) {
                bytes = in.readNBytes(CapeArt.MAX + 1);
            }
        }
        var data = java.nio.ByteBuffer.wrap(bytes);
        CapeArt art = CapeArt.read(data);
        if (data.hasRemaining()) throw new IOException("Trailing cape data");
        return art;
    }

    private static List<Preset> minecraftPresets;

    static synchronized List<Preset> bundled() throws IOException {
        if (minecraftPresets != null) return minecraftPresets;
        String root = "/assets/publicaddon/capes/";
        List<Preset> result = new ArrayList<>();
        try (var input = CapeLibrary.class.getResourceAsStream(root + "index.tsv")) {
            if (input == null) throw new IOException("Missing cape index");
            for (String line : new String(input.readAllBytes(), StandardCharsets.UTF_8).lines().toList()) {
                String[] fields = line.split("\t");
                try (var png = CapeLibrary.class.getResourceAsStream(root + fields[0])) {
                    if (png == null) throw new IOException("Missing cape " + fields[0]);
                    var image = javax.imageio.ImageIO.read(png);
                    result.add(new Preset(fields[1] + " / " + fields[2], CapePng.texture(image), null));
                }
            }
        }
        minecraftPresets = List.copyOf(result);
        return minecraftPresets;
    }

    static final class Preset {
        private final String name, genre;
        private final Path file;
        private final java.util.function.Supplier<CapeArt> factory;
        private volatile CapeArt design;

        Preset(String name, CapeArt art, Path file) {
            this.name = name;
            this.file = file;
            genre = "";
            factory = null;
            design = art;
        }

        Preset(String name, String genre, java.util.function.Supplier<CapeArt> factory) {
            this.name = name;
            this.genre = genre;
            this.factory = factory;
            file = null;
        }

        String name() { return name; }
        String genre() { return genre; }
        Path file() { return file; }
        CapeArt art() {
            if (design == null) synchronized (this) {
                if (design == null) design = factory.get();
            }
            return design;
        }
    }

    static List<Preset> builtins() {
        return CapeCollection.DESIGNS;
    }

    static List<Path> saved() throws IOException {
        try (var files = Files.list(FileManager.getSubDir("cape-presets"))) {
            return files.filter(p -> p.getFileName().toString().matches("[0-9]+[.]pixels"))
                    .sorted(Comparator.reverseOrder()).toList();
        }
    }

    static Preset load(Path path, int number) throws IOException {
        try (var input = Files.newInputStream(path)) {
            var data = java.nio.ByteBuffer.wrap(input.readNBytes(CapeArt.MAX + 129));
            CapeArt art = CapeArt.read(data);
            if (data.remaining() > 128) throw new IOException("Invalid name");
            String name = StandardCharsets.UTF_8.decode(data).toString().strip();
            return new Preset(name.isEmpty() ? "Set " + number : name, art, path);
        }
    }

    static void export(Path selected, CapeArt art, String name) throws IOException {
        String filename = selected.getFileName().toString();
        boolean exact = filename.toLowerCase(java.util.Locale.ROOT).endsWith(".pixels");
        // The dialog can only confirm overwrites for the exact path selected.
        save(exact ? selected : selected.resolveSibling(filename + ".pixels"), art, name, exact);
    }

    static void save(Path file, CapeArt art, String name) throws IOException {
        save(file, art, name, true);
    }

    private static void save(Path file, CapeArt art, String name, boolean replace) throws IOException {
        byte[] pixels = art.encode();
        byte[] label = name.getBytes(StandardCharsets.UTF_8);
        byte[] data = Arrays.copyOf(pixels, pixels.length + label.length);
        System.arraycopy(label, 0, data, pixels.length, label.length);
        Path dir = file == null ? FileManager.getSubDir("cape-presets") : file.getParent();
        Path temp = Files.createTempFile(dir, "saving-", ".tmp");
        try {
            Files.write(temp, data);
            if (file == null) Files.move(temp, dir.resolve(System.currentTimeMillis() + ".pixels"));
            else if (replace) Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            else Files.move(temp, file);
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
