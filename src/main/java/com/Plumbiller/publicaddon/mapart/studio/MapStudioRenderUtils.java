package com.Plumbiller.publicaddon.mapart.studio;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.GridCell;
import com.Plumbiller.publicaddon.ui.studio.CanvasViewport;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.LayoutCellDto;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.StudioLayoutDto;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.StudioMapEntry;
import com.Plumbiller.publicaddon.util.FileManager;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.Plumbiller.publicaddon.compat.CompatGraphics;
import javax.imageio.ImageIO;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;


public final class MapStudioRenderUtils {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private record TextureKey(UUID colorsId, int rotSteps, boolean locked, boolean blur) {
    }

    // The Studio keeps its own 128x128 texture per map image instead of going through MapTextureManager.
    // With ImmediatelyFast's map atlas (map_atlas_generation) on, MapTextureManager returns the id of a shared
    // atlas texture; drawing that id with full UVs shows every loaded map (item frames included) as a mosaic.
    private final Map<TextureKey, Identifier> ownTextures = new HashMap<>();
    private static int nextOwnTextureId = 0;

    public void resetTextures() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getTextureManager() != null) {
            for (Identifier id : ownTextures.values()) {
                try {
                    mc.getTextureManager().release(id);
                } catch (Exception ignored) {
                }
            }
        }
        ownTextures.clear();
    }

    public Identifier getTextureId(Minecraft mc, StudioMapEntry entry, int rotSteps) {
        if (mc == null || entry == null || entry.state == null || entry.state.colors == null
                || entry.state.colors.length != 128 * 128 || mc.getTextureManager() == null)
            return null;
        int rot = Math.floorMod(rotSteps, 4);
        TextureKey key = new TextureKey(entry.colorsId, rot, entry.isLocked(), com.Plumbiller.publicaddon.modules.MapartHelper.isBlurNsfwActive());
        Identifier cached = ownTextures.get(key);
        if (cached != null)
            return cached;
        byte[] base = entry.state.colors;
        try {
            if (com.Plumbiller.publicaddon.modules.MapartHelper.isBlurNsfwActive()
                    && com.Plumbiller.publicaddon.mapart.MapTagManager.isNsfw(entry.state)) {
                MapItemSavedData blurred = com.Plumbiller.publicaddon.mapart.MapTagManager.getBlurredMapState(entry.state);
                if (blurred != null && blurred.colors != null && blurred.colors.length == 128 * 128)
                    base = blurred.colors;
            }
        } catch (Exception ignored) {
        }
        byte[] colors = rot == 0 ? base : rotatedCopy(base, rot);
        com.mojang.blaze3d.platform.NativeImage img = new com.mojang.blaze3d.platform.NativeImage(128, 128, false);
        for (int y = 0; y < 128; ++y) {
            int rowOff = y * 128;
            for (int x = 0; x < 128; ++x) {
                img.setPixel(x, y, MapColor.getColorFromPackedId(colors[rowOff + x] & 0xFF));
            }
        }
        Identifier texId = Identifier.fromNamespaceAndPath("publicaddon", "studio_map/" + (nextOwnTextureId++));
        net.minecraft.client.renderer.texture.DynamicTexture dyn =
                new net.minecraft.client.renderer.texture.DynamicTexture(texId::toString, img);
        mc.getTextureManager().register(texId, dyn);
        ownTextures.put(key, texId);
        return texId;
    }

    public static void drawMapEntry(Minecraft mc, MapStudioRenderUtils texCache, CompatGraphics context,
            StudioMapEntry entry, int rotSteps, int x, int y, int width, int height) {
        Identifier tex = texCache.getTextureId(mc, entry, rotSteps);
        if (tex != null) {
            MultiVersionCompat.drawTexture(context, tex, x, y, width, height, false);
        }
    }

    public static void drawCheckerboard(CompatGraphics ctx, int x, int y, int w, int h, int cellSize) {
        int cs = Math.max(2, cellSize);
        ctx.fill(x, y, x + w, y + h, 0xFF23262E);
        for (int cy = 0; cy < h; cy += cs) {
            int rowIdx = (cy / cs) & 1;
            int bh = Math.min(cs, h - cy);
            for (int cx = (rowIdx * cs); cx < w; cx += cs * 2) {
                int bw = Math.min(cs, w - cx);
                ctx.fill(x + cx, y + cy, x + cx + bw, y + cy + bh, 0xFF2E323D);
            }
        }
    }

    public static void drawBorder(CompatGraphics ctx, int x1, int y1, int x2, int y2, int color, int t) {
        if (x2 <= x1 || y2 <= y1 || t <= 0)
            return;
        ctx.fill(x1, y1, x2, y1 + t, color);
        ctx.fill(x1, y2 - t, x2, y2, color);
        ctx.fill(x1, y1, x1 + t, y2, color);
        ctx.fill(x2 - t, y1, x2, y2, color);
    }

    public static byte[] rotatedCopy(byte[] src, int rotSteps) {
        if (src == null || src.length != 128 * 128)
            return src;
        byte[] copy = src.clone();
        switch (Math.floorMod(rotSteps, 4)) {
            case 1 -> rotate90(copy);
            case 2 -> rotate180(copy);
            case 3 -> rotate270(copy);
            default -> {
            }
        }
        return copy;
    }

    public static void rotate90(byte[] matrix) {
        for (int i = 0; i < 128; ++i) {
            for (int j = i + 1; j < 128; ++j) {
                byte tmp = matrix[i * 128 + j];
                matrix[i * 128 + j] = matrix[j * 128 + i];
                matrix[j * 128 + i] = tmp;
            }
        }
        for (int i = 0; i < 128; ++i) {
            for (int j = 0; j < 64; ++j) {
                byte tmp = matrix[i * 128 + j];
                matrix[i * 128 + j] = matrix[i * 128 + 127 - j];
                matrix[i * 128 + 127 - j] = tmp;
            }
        }
    }

    public static void rotate180(byte[] matrix) {
        for (int i = 0; i < 64; ++i) {
            for (int j = 0; j < 128; ++j) {
                byte tmp = matrix[i * 128 + j];
                matrix[i * 128 + j] = matrix[128 * (127 - i) + j];
                matrix[128 * (127 - i) + j] = tmp;
            }
        }
        for (int i = 0; i < 128; ++i) {
            for (int j = 0; j < 64; ++j) {
                byte tmp = matrix[i * 128 + j];
                matrix[i * 128 + j] = matrix[i * 128 + 127 - j];
                matrix[i * 128 + 127 - j] = tmp;
            }
        }
    }

    public static void rotate270(byte[] matrix) {
        rotate90(matrix);
        rotate90(matrix);
        rotate90(matrix);
    }

    public static int abgrToArgb(int abgr) {
        int a = (abgr >>> 24) & 0xFF;
        int b = (abgr >>> 16) & 0xFF;
        int g = (abgr >>> 8) & 0xFF;
        int r = abgr & 0xFF;
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    public record ColorSwatch(int argb, int count, int colorId, int brightnessId) {
    }

    public static List<ColorSwatch> computeTopSwatches(byte[] colors, int maxSwatches) {
        if (colors == null || colors.length != 128 * 128)
            return Collections.emptyList();
        int[] counts = new int[256];
        for (byte b : colors) {
            counts[b & 0xFF]++;
        }
        List<ColorSwatch> list = new ArrayList<>();
        for (int i = 4; i < 256; ++i) {
            if (counts[i] == 0)
                continue;
            int abgr = MapColor.getColorFromPackedId(i);
            list.add(new ColorSwatch(abgrToArgb(abgr), counts[i], i / 4, i % 4));
        }
        list.sort((a, b) -> Integer.compare(b.count(), a.count()));
        return list.size() > maxSwatches ? list.subList(0, maxSwatches) : list;
    }

    public static Path exportGridPng(String baseName, int width, int height, GridCell[][] grid,
            Map<UUID, StudioMapEntry> lookup) throws IOException {
        BufferedImage img = new BufferedImage(128 * width, 128 * height, BufferedImage.TYPE_INT_ARGB);
        for (int r = 0; r < height; ++r) {
            for (int c = 0; c < width; ++c) {
                GridCell cell = grid[r][c];
                if (cell == null || cell.colorsId() == null)
                    continue;
                StudioMapEntry entry = lookup.get(cell.colorsId());
                if (entry == null || entry.state == null || entry.state.colors == null)
                    continue;
                byte[] colors = cell.rotSteps() == 0 ? entry.state.colors
                        : rotatedCopy(entry.state.colors, cell.rotSteps());
                int xo = c * 128;
                int yo = r * 128;
                for (int py = 0; py < 128; ++py) {
                    for (int px = 0; px < 128; ++px) {
                        img.setRGB(xo + px, yo + py, MapColor.getColorFromPackedId(colors[px + py * 128] & 0xFF));
                    }
                }
            }
        }
        Path dir = FileManager.getMapExportsDir();
        Files.createDirectories(dir);
        Path out = dir.resolve(sanitizeFileName(baseName) + ".png");
        ImageIO.write(img, "png", out.toFile());
        return out;
    }

    public static Path exportSinglePng(String baseName, StudioMapEntry entry, int rotSteps) throws IOException {
        GridCell[][] single = new GridCell[][] { { new GridCell(entry.colorsId, rotSteps, entry.getPrimaryName(), entry.getPrimaryMapId()) } };
        return exportGridPng(baseName, 1, 1, single, Map.of(entry.colorsId, entry));
    }

    public static List<String> listSavedLayouts() {
        Path dir = FileManager.getMapLayoutsDir();
        if (!Files.isDirectory(dir))
            return Collections.emptyList();
        try (var stream = Files.list(dir)) {
            return stream.filter(Files::isRegularFile)
                    .map(p -> p.getFileName().toString())
                    .filter(n -> n.endsWith(".json"))
                    .map(n -> n.substring(0, n.length() - 5))
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .toList();
        } catch (IOException e) {
            Main.LOG.error("Failed to list studio layouts", e);
            return Collections.emptyList();
        }
    }

    public static Path saveLayout(String name, int width, int height, GridCell[][] grid, String linkedGroup)
            throws IOException {
        StudioLayoutDto dto = new StudioLayoutDto();
        dto.width = width;
        dto.height = height;
        dto.linkedGroup = linkedGroup;
        for (int r = 0; r < height; ++r) {
            for (int c = 0; c < width; ++c) {
                GridCell cell = grid[r][c];
                if (cell == null || cell.colorsId() == null)
                    continue;
                LayoutCellDto lc = new LayoutCellDto();
                lc.col = c;
                lc.row = r;
                lc.uuid = cell.colorsId().toString();
                lc.rotSteps = cell.rotSteps();
                lc.hintName = cell.hintName();
                lc.hintMapId = cell.hintMapId();
                dto.cells.add(lc);
            }
        }
        Path dir = FileManager.getMapLayoutsDir();
        Files.createDirectories(dir);
        Path out = dir.resolve(sanitizeFileName(name) + ".json");
        Files.writeString(out, GSON.toJson(dto), StandardCharsets.UTF_8);
        return out;
    }

    public static StudioLayoutDto loadLayout(String name) throws IOException {
        Path file = FileManager.getMapLayoutsDir().resolve(sanitizeFileName(name) + ".json");
        if (!Files.isRegularFile(file))
            return null;
        StudioLayoutDto dto = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), StudioLayoutDto.class);
        if (dto != null && (dto.width > CanvasViewport.MAX_GRID_DIM || dto.height > CanvasViewport.MAX_GRID_DIM))
            throw new IOException("the layout is larger than " + CanvasViewport.MAX_GRID_DIM + " maps on a side");
        return dto;
    }

    public static boolean deleteLayout(String name) {
        Path file = FileManager.getMapLayoutsDir().resolve(sanitizeFileName(name) + ".json");
        try {
            return Files.deleteIfExists(file);
        } catch (IOException e) {
            return false;
        }
    }

    public static String sanitizeFileName(String name) {
        if (name == null || name.isBlank())
            return "studio_export";
        return name.trim().replaceAll("[.\\\\/<>:\"|?*$]", "_");
    }
}
