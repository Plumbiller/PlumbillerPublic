package com.Plumbiller.publicaddon.ui;

import com.Plumbiller.publicaddon.modules.CapeArt;
import com.Plumbiller.publicaddon.modules.CustomCapes;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;
import javax.imageio.stream.FileImageInputStream;
import javax.imageio.metadata.IIOMetadataNode;

final class CapeGif {
    private static IIOMetadataNode node(IIOMetadataNode root, String name) {
        return (IIOMetadataNode)root.getElementsByTagName(name).item(0);
    }

    static CapeArt.Track read(Path path, int part, int face, CapeArt.Track base) throws IOException {
        if (Files.size(path) > 8388608) throw new IOException("GIF exceeds 8 MB");
        var reader = ImageIO.getImageReadersByFormatName("gif").next();
        try (var input = new FileImageInputStream(path.toFile())) {
            reader.setInput(input);
            var meta = reader.getStreamMetadata();
            var screen = node((IIOMetadataNode)meta.getAsTree(meta.getNativeMetadataFormatName()), "LogicalScreenDescriptor");
            int width = Integer.parseInt(screen.getAttribute("logicalScreenWidth"));
            int height = Integer.parseInt(screen.getAttribute("logicalScreenHeight"));
            if (width < 1 || height < 1 || width > 1024 || height > 1024) throw new IOException("GIF exceeds 1024px");
            int w = CapeArt.width(part, face), h = CapeArt.height(part, face);
            int count = reader.getNumImages(true);
            if (count < 1 || count > CapeArt.LIMIT) throw new IOException("Use 1-32 frames");
            CapeArt.Track result = new CapeArt.Track(base.size);
            result.palette = base.palette;
            result.frames.clear();
            int delay = 0;
            byte[] canvas = new byte[w * h];
            for (int i = 0; i < count; i++) {
                var info = reader.getImageMetadata(i);
                var root = (IIOMetadataNode)info.getAsTree(info.getNativeMetadataFormatName());
                var desc = node(root, "ImageDescriptor");
                int left = Integer.parseInt(desc.getAttribute("imageLeftPosition"));
                int top = Integer.parseInt(desc.getAttribute("imageTopPosition"));
                if (left + reader.getWidth(i) > width || top + reader.getHeight(i) > height) throw new IOException("Invalid frame");
                var control = node(root, "GraphicControlExtension");
                String disposal = control == null ? "" : control.getAttribute("disposalMethod");
                delay += control == null ? 10 : Integer.parseInt(control.getAttribute("delayTime"));
                var image = reader.read(i);
                byte[] next = canvas.clone();
                for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                    int sx = (2 * x + 1) * width / (2 * w) - left, sy = (2 * y + 1) * height / (2 * h) - top;
                    if (sx < 0 || sy < 0 || sx >= image.getWidth() || sy >= image.getHeight()) continue;
                    int rgb = image.getRGB(sx, sy);
                    if ((rgb >>> 24) != 0) next[y * w + x] = nearest(rgb);
                    if (disposal.equals("restoreToBackgroundColor")) canvas[y * w + x] = 0;
                }
                byte[] frame = base.frames.get(i % base.frames.size()).clone();
                for (int y = 0; y < h; y++) for (int x = 0; x < w; x++)
                    frame[CapeArt.editorPixel(part, face, x, y)] = next[y * w + x];
                result.frames.add(frame);
                if (!disposal.startsWith("restore")) canvas = next;
            }
            result.fps = delay == 0 ? 10 : Math.clamp(Math.round(100f * count / delay), 1, 30);
            return result;
        } finally {
            reader.dispose();
        }
    }

    static byte nearest(int rgb) {
        int best = Integer.MAX_VALUE;
        byte index = 1;
        for (byte i = 1; i < CustomCapes.COLORS.length; i++) {
            int color = CustomCapes.COLORS[i], distance = 0;
            for (int shift = 0; shift < 24; shift += 8) {
                int diff = (rgb >> shift & 255) - (color >> shift & 255);
                distance += diff * diff;
            }
            if (distance < best) {
                best = distance;
                index = i;
            }
        }
        return index;
    }
}
