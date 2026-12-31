package com.Plumbiller.publicaddon.ui;

import com.Plumbiller.publicaddon.modules.CapeArt;
import com.Plumbiller.publicaddon.modules.CustomCapes;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.Arrays;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;

// Run with assertions enabled on the test runtime classpath.
public final class CapeArtCheck {
    public static void main(String[] args) throws Exception {
        var player = java.util.UUID.randomUUID();
        var presence = CustomCapes.presenceId(player, 123);
        assert presence.equals(CustomCapes.presenceId(player, 123));
        assert !presence.equals(CustomCapes.presenceId(player, 124));
        assert !presence.equals(CustomCapes.presenceId(java.util.UUID.randomUUID(), 123));
        var bundled = CapeLibrary.bundled();
        assert bundled.size() == 91;
        assert bundled.stream().filter(p -> p.name().startsWith("Java / ")).count() == 54;
        assert bundled.stream().filter(p -> p.name().startsWith("Bedrock / ")).count() == 28;
        assert bundled.stream().filter(p -> p.name().startsWith("Dungeons II / ")).count() == 9;
        for (var preset : bundled) {
            byte[] bytes = preset.art().encode();
            assert CapeLibrary.pack(bytes).length == 32;
            assert Arrays.equals(bytes, CapeLibrary.unpack(CapeLibrary.pack(bytes)).encode());
            assert Arrays.equals(bytes, CapeArt.read(ByteBuffer.wrap(bytes)).encode());
            assert !Arrays.equals(preset.art().cape.frames.getFirst(), new byte[372]);
        }
        var custom = new CapeArt();
        custom.cape.frames.getFirst()[5] = 9;
        byte[] packed = CapeLibrary.pack(custom.encode());
        assert packed.length < custom.encode().length;
        assert Arrays.equals(custom.encode(), CapeLibrary.unpack(packed).encode());
        var skin = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        skin.setRGB(32, 20, CustomCapes.COLORS[7]);
        skin.setRGB(32, 36, CustomCapes.COLORS[5]);
        byte[] back = new byte[372];
        CapePng.paint(skin, CapePng.Layout.SKIN, back, 0, 0);
        assert back[169] == 5;
        for (int face = 0; face < 2; face++) {
            int base = CapeArt.editorOffset(0, face);
            for (int x = 0; x < 10; x++) assert CapeArt.editorPixel(0, face, x, 3) == base + 39 - x;
        }
        for (int wing : new int[]{160, 360}) {
            byte[] rectangle = new byte[1040];
            int x = wing == 160 ? 9 : 0;
            assert !CapeArt.onModel(wing, 0, x, 0);
            rectangle[CapeArt.editorPixel(wing, 0, x, 0)] = 7;
            CapeArt.fillSides(rectangle, wing);
            assert rectangle[CapeArt.editorPixel(wing, 1, 9 - x, 0)] == 7;
            CapeArt.mirror(rectangle, 520 - wing);
            assert rectangle[CapeArt.editorPixel(520 - wing, 0, 9 - x, 0)] == 7;
        }
        var texture = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 17; y++) for (int x = 0; x < 22; x++)
            texture.setRGB(x, y, CustomCapes.COLORS[x % 22 + 1]);
        CapePng.paint(texture, CapePng.Layout.CAPE, back, 0, 0);
        for (byte color : back) assert color != 0;
        assert back[160] == 11 && back[0] == 22;
        assert !CapePng.supports(skin, CapePng.Layout.CAPE);
        CapeArt test = new CapeArt();
        for (int part : new int[]{0,160,360}) {
            byte[] data = test.track(part).frames.getFirst();
            int outside = CapeArt.editorOffset(part, 0), inside = CapeArt.editorOffset(part, 1);
            data[outside + 83] = 6;
            assert !test.linked(part);
            CapeArt.fillSides(data, part);
            assert data[inside + 86] == 6 && test.linked(part);
            data[inside + 86] = 8;
            assert !test.linked(part);
            assert !CapeArt.read(ByteBuffer.wrap(test.encode())).linked(part);
        }
        CapeArt art = new CapeArt();
        for (int part : new int[]{0,160,360}) {
            var frame = art.track(part).frames.getFirst();
            for (int face = 0; face < 6; face++) {
                int start = CapeArt.offset(part, face);
                int end = start + CapeArt.width(part, face) * CapeArt.height(part, face);
                for (int i = start; i < end; i++) {
                    assert frame[i] == 0;
                    frame[i] = (byte)(face + 1);
                }
            }
        }
        assert CapeArt.editorOffset(0, 0) == 160;
        assert CapeArt.editorOffset(0, 1) == 0;
        for (int part : new int[]{0,160,360}) {
            for (int face = part == 0 ? 2 : 0; face < 6; face++)
                assert CapeArt.editorOffset(part, face) == CapeArt.offset(part, face);
        }
        byte[] wings = art.wings.frames.getFirst();
        Arrays.fill(wings, 520, 1040, (byte)0);
        CapeArt.mirror(wings, 360);
        assert wings[CapeArt.offset(360, 2)] == 4;
        assert wings[CapeArt.offset(360, 3)] == 3;
        art.cape.fps = 5;
        art.wings.fps = 15;
        art.cape.mode = 1;
        for (int i = 0; i < 3; i++) {
            art.cape.frames.add(new byte[372]);
            art.wings.frames.add(new byte[1040]);
        }
        assert art.index(0, 200000000L) == 1;
        assert art.index(160, 200000000L) == 3;
        assert art.index(0, 800000000L) == 2;
        art.sync = true;
        assert art.index(160, 200000000L) == 1;
        var exports = Files.createTempDirectory("cape-exports");
        try {
            CapeLibrary.export(exports.resolve("first"), art, "Test / Wings");
            CapeLibrary.export(exports.resolve("second.pixels"), art, "Test / Wings");
            try {
                CapeLibrary.export(exports.resolve("first"), new CapeArt(), "Other");
                throw new AssertionError("Appended extension must not overwrite");
            } catch (java.nio.file.FileAlreadyExistsException expected) {}
            assert Files.exists(exports.resolve("first.pixels"));
            assert Files.exists(exports.resolve("second.pixels"));
            try (var files = Files.list(exports)) {
                var paths = files.toList();
                assert paths.size() == 2;
                for (var file : paths) {
                    assert file.toString().endsWith(".pixels");
                    var imported = CapeLibrary.load(file, 1);
                    assert imported.name().equals("Test / Wings");
                    assert Arrays.equals(art.encode(), imported.art().encode());
                }
            }
        } finally {
            try (var files = Files.list(exports)) {
                for (var file : files.toList()) Files.delete(file);
            }
            Files.delete(exports);
        }
        assert CapeLibrary.builtins().size() == 456;
        assert CapeLibrary.builtins().stream().filter(p -> p.name().endsWith(" Animated")).count() == 232;
        assert CapeLibrary.builtins().stream().map(CapeLibrary.Preset::genre).filter(g -> !g.isEmpty()).distinct().count() == 20;
        var covers = new java.util.HashSet<ByteBuffer>();
        var wingCovers = new java.util.HashSet<ByteBuffer>();
        for (var preset : CapeLibrary.builtins()) {
            var design = preset.art();
            assert covers.add(ByteBuffer.wrap(design.cape.frames.getFirst())) : preset.name();
            assert design.wings.frames.size() == 12;
            assert wingCovers.add(ByteBuffer.wrap(design.wings.frames.getFirst(), 0, 200)) : preset.name();
            assert design.wings.frames.stream().map(ByteBuffer::wrap).distinct().count() > 1 : preset.name();
            for (var frame : design.wings.frames) {
                for (int y = 0; y < 20; y++) for (int x = 0; x < 10; x++) {
                    int left = frame[CapeArt.editorPixel(160, 0, x, y)];
                    assert (left != 0) == CapeArt.onModel(160, 0, x, y) : preset.name();
                    assert left == frame[CapeArt.editorPixel(360, 0, 9 - x, y)];
                }
            }
            assert (design.cape.frames.stream().map(ByteBuffer::wrap).distinct().count() > 1)
                    == preset.name().endsWith(" Animated") : preset.name();
            for (var pixels : design.cape.frames)
                for (int i = 0; i < 160; i++) assert pixels[i] != 0 : preset.name();
            byte[] bytes = preset.art().encode();
            assert CapeLibrary.pack(bytes).length == 32;
            assert Arrays.equals(bytes, CapeLibrary.unpack(CapeLibrary.pack(bytes)).encode());
            assert Arrays.equals(bytes, CapeArt.read(ByteBuffer.wrap(bytes)).encode());
        }
        var old = new byte[360];
        old[160 + 104] = 15;
        var restored = CapeArt.read(ByteBuffer.wrap(old)).wings.frames.getFirst();
        assert restored[105] == 15 && restored[520 + 104] == 15;
        var invalid = art.encode();
        invalid[5] = 33;
        try {
            CapeArt.read(ByteBuffer.wrap(invalid));
            throw new AssertionError("Oversized animation");
        } catch (IOException expected) {}
        var path = Files.createTempFile("cape-import", ".gif");
        var writer = ImageIO.getImageWritersByFormatName("gif").next();
        try {
            try (var output = ImageIO.createImageOutputStream(path.toFile())) {
                writer.setOutput(output);
                writer.prepareWriteSequence(null);
                for (int index : new int[]{5,7}) {
                    var image = new BufferedImage(10, 16, BufferedImage.TYPE_INT_RGB);
                    for (int i = 0; i < 160; i++) image.setRGB(i % 10, i / 10, CustomCapes.COLORS[index]);
                    writer.writeToSequence(new IIOImage(image, null, null), null);
                }
                writer.endWriteSequence();
            }
            var imported = CapeGif.read(path, 0, 0, art.cape);
            assert imported.frames.size() == 2;
            assert imported.frames.getFirst()[160] == 5 && imported.frames.getLast()[160] == 7;
            assert imported.frames.getFirst()[0] == 1 && imported.frames.getLast()[0] == 0;
        } finally {
            writer.dispose();
            Files.deleteIfExists(path);
        }
    }
}
