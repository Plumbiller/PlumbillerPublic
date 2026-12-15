package com.Plumbiller.publicaddon.chat;

import com.Plumbiller.publicaddon.compat.CompatGraphics;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import net.minecraft.client.gui.Font;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;


public final class AvatarCache {
    private static final int MAX_AVATAR_BYTES = 64 * 1024;
    private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(2);
    private static final Map<String, int[][]> CACHE = new ConcurrentHashMap<>();
    private static final Set<String> IN_FLIGHT = ConcurrentHashMap.newKeySet();
    private static final Set<String> FAILED = ConcurrentHashMap.newKeySet();

    private AvatarCache() {
    }

    public static void drawAvatar(
            CompatGraphics ctx,
            Font textRenderer,
            String username,
            int x,
            int y,
            int size,
            int fallbackBg,
            boolean useSkinHead
    ) {
        drawAvatar(ctx, textRenderer, username, "MC_SKIN", null, x, y, size, fallbackBg, useSkinHead);
    }

    public static void drawAvatar(
            CompatGraphics ctx,
            Font textRenderer,
            String displayOrUsername,
            String avatarMode,
            String avatarValue,
            int x,
            int y,
            int size,
            int fallbackBg,
            boolean useSkinHead
    ) {
        String mode = avatarMode != null ? avatarMode : "MC_SKIN";

        if ("MONOGRAM".equalsIgnoreCase(mode)) {
            int bg = parseHexColor(avatarValue, fallbackBg);
            drawMonogram(ctx, textRenderer, displayOrUsername, x, y, size, bg);
            return;
        }

        String skinLookup = displayOrUsername;
        if ("CUSTOM_IGN".equalsIgnoreCase(mode) && avatarValue != null && !avatarValue.isBlank()) {
            skinLookup = avatarValue.trim();
        }

        if (useSkinHead && skinLookup != null && ChatSafety.isSkinName(skinLookup.trim())) {
            String key = skinLookup.trim().toLowerCase(Locale.ROOT);
            int[][] pixels = CACHE.get(key);
            if (pixels != null) {
                int dim = pixels.length;
                for (int py = 0; py < dim; py++) {
                    int y1 = y + (py * size) / dim;
                    int y2 = y + ((py + 1) * size) / dim;
                    for (int px = 0; px < dim; px++) {
                        int x1 = x + (px * size) / dim;
                        int x2 = x + ((px + 1) * size) / dim;
                        ctx.fill(x1, y1, x2, y2, pixels[py][px]);
                    }
                }
                return;
            }
            if (!FAILED.contains(key) && IN_FLIGHT.add(key)) {
                fetchAsync(skinLookup.trim(), key);
            }
        }

        drawMonogram(ctx, textRenderer, displayOrUsername, x, y, size, fallbackBg);
    }

    private static void drawMonogram(CompatGraphics ctx, Font textRenderer, String name, int x, int y, int size, int bg) {
        ctx.fill(x, y, x + size, y + size, bg);
        String initial = (name != null && !name.isBlank())
                ? name.trim().substring(0, 1).toUpperCase(Locale.ROOT)
                : "?";
        int tw = textRenderer.width(initial);
        ctx.drawString(textRenderer, initial, x + (size - tw) / 2, y + (size - 8) / 2, 0xFFFFFFFF, false);
    }

    public static int parseHexColor(String hex, int fallbackArgb) {
        if (hex == null || hex.isBlank()) return fallbackArgb;
        try {
            String s = hex.trim();
            if (s.startsWith("#")) s = s.substring(1);
            if (s.startsWith("0x") || s.startsWith("0X")) s = s.substring(2);
            if (s.length() == 6) {
                return 0xFF000000 | Integer.parseInt(s, 16);
            }
            if (s.length() == 8) {
                return (int) Long.parseLong(s, 16);
            }
        } catch (Exception ignored) {
        }
        return fallbackArgb;
    }

    /** Reads the size before the pixels: only square pictures of 8 to 64 pixels are decoded. */
    static BufferedImage readSmallImage(byte[] data) throws IOException {
        if (data.length > MAX_AVATAR_BYTES)
            return null;
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext())
                return null;
            ImageReader reader = readers.next();
            try {
                reader.setInput(in);
                int w = reader.getWidth(0);
                return w >= 8 && w <= 64 && w == reader.getHeight(0) ? reader.read(0) : null;
            } finally {
                reader.dispose();
            }
        }
    }

    private static void fetchAsync(String username, String key) {
        EXECUTOR.submit(() -> {
            try {
                URL url = URI.create("https://mc-heads.net/avatar/" + username + "/16").toURL();
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setConnectTimeout(4000);
                conn.setReadTimeout(4000);
                conn.setRequestProperty("User-Agent", "PlumbillerPublic-PlumbillerChat");
                if (conn.getResponseCode() == 200) {
                    try (InputStream is = conn.getInputStream()) {
                        BufferedImage img = readSmallImage(is.readNBytes(MAX_AVATAR_BYTES + 1));
                        if (img != null) {
                            int dim = img.getWidth();
                            int[][] grid = new int[dim][dim];
                            for (int py = 0; py < dim; py++) {
                                for (int px = 0; px < dim; px++) {
                                    grid[py][px] = img.getRGB(px, py);
                                }
                            }
                            CACHE.put(key, grid);
                            return;
                        }
                    }
                }
                FAILED.add(key);
            } catch (Exception e) {
                FAILED.add(key);
            } finally {
                IN_FLIGHT.remove(key);
            }
        });
    }
}
