package com.Plumbiller.publicaddon.ui;

import com.Plumbiller.publicaddon.modules.CapeArt;
import com.Plumbiller.publicaddon.modules.CustomCapes;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import javax.imageio.stream.FileImageInputStream;

final class CapePng {
    enum Layout { PICTURE, SKIN, CAPE }

    static BufferedImage read(Path path) throws IOException {
        if (Files.size(path) > 8388608) throw new IOException("PNG exceeds 8 MiB");
        var reader = ImageIO.getImageReadersByFormatName("png").next();
        try (var stream = new FileImageInputStream(path.toFile())) {
            reader.setInput(stream);
            if (reader.getWidth(0) > 2048 || reader.getHeight(0) > 2048) throw new IOException("PNG too large");
            return reader.read(0);
        } finally {
            reader.dispose();
        }
    }

    // The Dungeons II atlas stores the top and bottom vertically at columns 22 and 23.
    static CapeArt texture(BufferedImage image) throws IOException {
        boolean dungeons = image.getWidth() == 32 && image.getHeight() == 16;
        if (!dungeons && (image.getWidth() != 64 || image.getHeight() != 32)) throw new IOException("Unexpected cape size");
        CapeArt art = new CapeArt();
        for (int part : new int[]{0, 160}) {
            if (dungeons && part != 0) break;
            var track = art.track(part);
            byte[] frame = track.frames.getFirst();
            var colors = new java.util.ArrayList<Integer>();
            for (int color : CustomCapes.COLORS) colors.add(color);
            int d = part == 0 ? 1 : 2;
            for (int f = 0; f < 6; f++) {
                int w = CapeArt.width(part, f), h = CapeArt.height(part, f);
                int u = switch (f) {
                    case 0 -> 2 * d + 10;
                    case 1, 4 -> d;
                    case 2 -> part == 0 ? 0 : d + 10;
                    case 3 -> part == 0 ? d + 10 : 0;
                    default -> d + 10;
                };
                for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                    int sx = (part == 0 ? 0 : 22) + u + ((f >= 4 ? part == 160 : part == 0) ? w - 1 - x : x);
                    int sy = f < 4 && !dungeons ? d + y : y;
                    if (dungeons && f >= 4) { sx = 22 + f - 4; sy = x; }
                    int color = image.getRGB(sx, sy);
                    if ((color >>> 24) == 0) continue;
                    int index = colors.indexOf(color);
                    if (index < 0) {
                        index = colors.size();
                        if (index >= 256) throw new IOException("Too many cape colors");
                        colors.add(color);
                    }
                    frame[CapeArt.offset(part, f) + y * w + x] = (byte)index;
                }
            }
            track.palette = colors.stream().mapToInt(Integer::intValue).toArray();
        }
        CapeArt.mirror(art.wings.frames.getFirst(), 360);
        return art;
    }

    static boolean supports(BufferedImage image, Layout layout) {
        int w = image.getWidth(), h = image.getHeight();
        return switch (layout) {
            case PICTURE -> true;
            case SKIN -> w % 64 == 0 && (h == w || h * 2 == w);
            case CAPE -> (w % 64 == 0 && w == h * 2) || (w % 22 == 0 && h == w / 22 * 17);
        };
    }

    static void paint(BufferedImage image, Layout layout, byte[] frame, int part, int face) {
        if (!supports(image, layout)) throw new IllegalArgumentException("Invalid PNG layout");
        if (layout == Layout.CAPE) {
            int scale = image.getWidth() / (image.getWidth() == image.getHeight() * 2 ? 64 : 22);
            for (int f = 0; f < 6; f++) {
                int u = switch (f) { case 0, 4 -> 1; case 1 -> 12; case 2 -> 0; default -> 11; };
                int w = CapeArt.width(0, f), h = CapeArt.height(0, f);
                for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                    int sx = (u + w - 1 - x) * scale + scale / 2;
                    int sy = ((f < 4 ? 1 : 0) + y) * scale + scale / 2;
                    frame[CapeArt.editorOffset(0, f) + y * w + x] = pixel(image.getRGB(sx, sy));
                }
            }
            return;
        }
        if (layout == Layout.SKIN) {
            int scale = image.getWidth() / 64;
            BufferedImage back = new BufferedImage(8 * scale, 12 * scale, BufferedImage.TYPE_INT_ARGB);
            var g = back.createGraphics();
            try {
                for (int v : new int[]{20,36}) {
                    if (v * scale >= image.getHeight()) break;
                    g.drawImage(image.getSubimage(32 * scale, v * scale, 8 * scale, 12 * scale), 0, 0, null);
                }
            } finally {
                g.dispose();
            }
            image = back;
        }
        int w = CapeArt.width(part, face), h = CapeArt.height(part, face);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int rgb = image.getRGB((2 * x + 1) * image.getWidth() / (2 * w), (2 * y + 1) * image.getHeight() / (2 * h));
            frame[CapeArt.editorPixel(part, face, x, y)] = pixel(rgb);
        }
    }

    private static byte pixel(int rgb) {
        return (rgb >>> 24) < 128 ? 0 : CapeGif.nearest(rgb);
    }
}
