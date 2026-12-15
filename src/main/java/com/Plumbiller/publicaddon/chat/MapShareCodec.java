package com.Plumbiller.publicaddon.chat;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.mapart.MapColorUtils;
import com.Plumbiller.publicaddon.mapart.MapColorUtils.MapColorData;
import com.Plumbiller.publicaddon.mapart.MapColorUtils.Palette;
import com.Plumbiller.publicaddon.mapart.MapGroupUtils;
import com.Plumbiller.publicaddon.mapart.MapStateCacher;
import com.Plumbiller.publicaddon.mapart.MapStateTracker;
import com.Plumbiller.publicaddon.mapart.MapTagManager;
import com.Plumbiller.publicaddon.mapart.MapTagManager.MapTag;
import com.Plumbiller.publicaddon.mapart.studio.MapGridAutoArranger;
import com.Plumbiller.publicaddon.mapart.studio.MapGridAutoArranger.ArrangeResult;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioCatalog;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.GridCell;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.GroupInfo;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.LayoutCellDto;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.StudioLayoutDto;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.StudioMapEntry;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.WallInfo;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioRenderUtils;
import com.Plumbiller.publicaddon.modules.MapartHelper;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.Plumbiller.publicaddon.util.inv.InvUtils;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import com.Plumbiller.publicaddon.compat.CompatGraphics;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;


public final class MapShareCodec {
    private static final Gson GSON = new GsonBuilder().create();
    private static final int MAX_PARSED_CACHE = 256;
    private static final int MAX_SHARE_SIDE = 512;
    private static final int MAX_SHARE_TILES = 16_384;
    private static final int MAX_SHARE_TEXTURES = 4096;

    private static final Map<String, MapSharePayload> parsedCache = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, MapSharePayload> eldest) {
            return size() > MAX_PARSED_CACHE;
        }
    };
    private static final Map<String, ShareTextureEntry> tileTextureCache = new LinkedHashMap<>(128, 0.75f, true);
    private static final List<Identifier> pendingTextureReleases = new ArrayList<>();
    private static long nextShareTextureId = 1L;

    private record ShareTextureEntry(Identifier textureId, DynamicTexture texture) {
    }

    public static final class MapSharePayload {
        public int version = 1;
        public String kind = "SINGLE";
        public String title = "MapArt";
        public int width = 1;
        public int height = 1;
        public List<SharedMapTile> tiles = new ArrayList<>();
        public List<SharedGridCell> cells = new ArrayList<>();

        public boolean isGroup() {
            return "GROUP".equalsIgnoreCase(kind) || tiles.size() > 1 || width > 1 || height > 1;
        }

        public SharedMapTile findTile(String uuid) {
            if (uuid == null)
                return null;
            for (SharedMapTile t : tiles) {
                if (uuid.equals(t.uuid))
                    return t;
            }
            return null;
        }

        public SharedGridCell findCell(int col, int row) {
            for (SharedGridCell c : cells) {
                if (c.col == col && c.row == row)
                    return c;
            }
            return null;
        }
    }

    public static final class SharedMapTile {
        public String uuid;
        public String name;
        public Integer mapId;
        public boolean locked;
        public byte scale;
        public String dimension;
        public List<String> tags = new ArrayList<>();
        public String colorsGzipB64;
        public SharedMapMeta meta = new SharedMapMeta();
    }

    public static final class SharedMapMeta {
        public String stateText;
        public String palette;
        public String geometry;
        public String colors;
        public String water;
        public String transparent;
        public String voidShadow;
        public String flags;
    }

    public static final class SharedGridCell {
        public int col;
        public int row;
        public String uuid;
        public int rotSteps;
    }

    private MapShareCodec() {
    }

    public static String toJson(MapSharePayload payload) {
        return payload == null ? null : GSON.toJson(payload);
    }

    public static MapSharePayload fromJson(String json) {
        if (json == null || json.isBlank())
            return null;
        synchronized (parsedCache) {
            MapSharePayload cached = parsedCache.get(json);
            if (cached != null)
                return cached;
        }
        try {
            MapSharePayload parsed = GSON.fromJson(json, MapSharePayload.class);
            if (parsed != null && clean(parsed)) {
                synchronized (parsedCache) {
                    parsedCache.put(json, parsed);
                }
                return parsed;
            }
        } catch (Exception e) {
            Main.LOG.debug("MapShareCodec: Failed parsing mapShareJson: {}", e.getMessage());
        }
        return null;
    }

    /** Repairs a received share. False when it has no maps or is larger than Studio's biggest grid. */
    private static boolean clean(MapSharePayload p) {
        if (p.tiles == null || p.tiles.size() > MAX_SHARE_TILES || p.width > MAX_SHARE_SIDE
                || p.height > MAX_SHARE_SIDE)
            return false;
        p.width = Math.max(1, p.width);
        p.height = Math.max(1, p.height);
        if (p.cells == null)
            p.cells = new ArrayList<>();
        if (p.cells.size() > p.width * p.height)
            return false;
        p.tiles.removeIf(t -> t == null || t.uuid == null);
        p.cells.removeIf(c -> c == null || c.col < 0 || c.row < 0 || c.col >= p.width || c.row >= p.height);
        p.title = p.title == null || p.title.isBlank() ? "MapArt" : ChatSafety.line(p.title);
        for (SharedMapTile t : p.tiles) {
            if (t.meta == null)
                t.meta = new SharedMapMeta();
        }
        return !p.tiles.isEmpty();
    }

    public static MapSharePayload buildSingle(StudioMapEntry entry) {
        if (entry == null || entry.state == null || entry.state.colors == null)
            return null;
        MapSharePayload p = new MapSharePayload();
        p.version = 1;
        p.kind = "SINGLE";
        p.title = entry.getPrimaryName();
        p.width = 1;
        p.height = 1;

        SharedMapTile tile = buildTile(entry);
        p.tiles.add(tile);

        SharedGridCell cell = new SharedGridCell();
        cell.col = 0;
        cell.row = 0;
        cell.uuid = tile.uuid;
        cell.rotSteps = 0;
        p.cells.add(cell);
        return p;
    }

    public static MapSharePayload buildFromGrid(String title, int width, int height, GridCell[][] grid,
            Map<UUID, StudioMapEntry> lookup) {
        if (grid == null || lookup == null || width <= 0 || height <= 0)
            return null;


        int minC = width, maxC = -1, minR = height, maxR = -1;
        for (int r = 0; r < Math.min(height, grid.length); ++r) {
            if (grid[r] == null)
                continue;
            for (int c = 0; c < Math.min(width, grid[r].length); ++c) {
                GridCell gc = grid[r][c];
                if (gc != null && gc.colorsId() != null && lookup.containsKey(gc.colorsId())) {
                    minC = Math.min(minC, c);
                    maxC = Math.max(maxC, c);
                    minR = Math.min(minR, r);
                    maxR = Math.max(maxR, r);
                }
            }
        }
        if (maxC < minC || maxR < minR)
            return null;

        int nw = maxC - minC + 1;
        int nh = maxR - minR + 1;
        MapSharePayload p = new MapSharePayload();
        p.version = 1;
        p.width = nw;
        p.height = nh;
        p.kind = (nw == 1 && nh == 1) ? "SINGLE" : "GROUP";

        Map<UUID, SharedMapTile> unique = new LinkedHashMap<>();
        String firstTitle = null;
        for (int r = minR; r <= maxR; ++r) {
            for (int c = minC; c <= maxC; ++c) {
                GridCell gc = grid[r][c];
                if (gc == null || gc.colorsId() == null)
                    continue;
                StudioMapEntry entry = lookup.get(gc.colorsId());
                if (entry == null || entry.state == null || entry.state.colors == null)
                    continue;
                if (firstTitle == null)
                    firstTitle = entry.getPrimaryName();
                SharedMapTile tile = unique.computeIfAbsent(entry.colorsId, k -> buildTile(entry));
                SharedGridCell cell = new SharedGridCell();
                cell.col = c - minC;
                cell.row = r - minR;
                cell.uuid = tile.uuid;
                cell.rotSteps = Math.floorMod(gc.rotSteps(), 4);
                p.cells.add(cell);
            }
        }
        if (unique.isEmpty())
            return null;
        p.tiles.addAll(unique.values());
        if (title != null && !title.isBlank()) {
            p.title = title.trim();
        } else if (firstTitle != null) {
            p.title = nw == 1 && nh == 1 ? firstTitle : (firstTitle + " (" + nw + "x" + nh + ")");
        } else {
            p.title = nw + "x" + nh + " MapArt";
        }
        if (p.tiles.size() == 1 && p.width == 1 && p.height == 1) {
            p.kind = "SINGLE";
        } else {
            p.kind = "GROUP";
        }
        return p;
    }

    private static boolean belongsToGroup(UUID uuid, Set<UUID> groupUuids) {
        if (uuid == null || groupUuids == null || groupUuids.isEmpty())
            return false;
        if (groupUuids.contains(uuid))
            return true;
        if (MapGroupUtils.getUnlockedHandling() != MapGroupUtils.UnlockedMapHandling.UNIQUE) {
            UUID toggled = new UUID(InvUtils.toggleLsb(uuid.getMostSignificantBits()), uuid.getLeastSignificantBits());
            return groupUuids.contains(toggled);
        }
        return false;
    }

    public static MapSharePayload buildFromGroup(GroupInfo group, MapStudioCatalog catalog) {
        if (group == null || catalog == null || group.resolved().isEmpty())
            return null;

        Set<UUID> allowedUuids = group.uuids();
        try {
            StudioLayoutDto dto = MapStudioRenderUtils.loadLayout(group.name());
            boolean groupMatchesDto = dto != null && dto.cells != null && !dto.cells.isEmpty()
                    && (dto.linkedGroup == null || dto.linkedGroup.isBlank()
                            || dto.linkedGroup.equalsIgnoreCase(group.name()));
            if (groupMatchesDto) {
                int w = Math.max(1, dto.width);
                int h = Math.max(1, dto.height);
                GridCell[][] g = new GridCell[h][w];
                Set<UUID> matchedInLayout = new HashSet<>();
                for (LayoutCellDto lc : dto.cells) {
                    if (lc.col >= 0 && lc.col < w && lc.row >= 0 && lc.row < h && lc.uuid != null) {
                        UUID id = UUID.fromString(lc.uuid);
                        StudioMapEntry resolved = catalog.findEntryForGroupUuid(id);
                        if (resolved != null && (belongsToGroup(id, allowedUuids)
                                || belongsToGroup(resolved.colorsId, allowedUuids))) {
                            g[lc.row][lc.col] = new GridCell(resolved.colorsId, lc.rotSteps, lc.hintName, lc.hintMapId);
                            matchedInLayout.add(resolved.colorsId);
                        }
                    }
                }
                int minRequired = Math.max(1, (int) Math.ceil(group.resolved().size() * 0.5));
                if (matchedInLayout.size() >= minRequired) {
                    MapSharePayload fromLayout = buildFromGrid(group.name(), w, h, g, catalog.byUuid);
                    if (fromLayout != null) {
                        fromLayout.kind = "GROUP";
                        return fromLayout;
                    }
                } else {
                    Main.LOG.warn(
                            "MapShareCodec: Ignoring stale or mismatched layout '{}' ({} matched vs {} resolved in group)",
                            group.name(), matchedInLayout.size(), group.resolved().size());
                }
            }
        } catch (Exception ignored) {
        }


        for (WallInfo wall : catalog.walls) {
            int minC = wall.width(), maxC = -1, minR = wall.height(), maxR = -1;
            Set<UUID> matchedUnique = new HashSet<>();
            for (int r = 0; r < wall.height(); ++r) {
                for (int c = 0; c < wall.width(); ++c) {
                    int idx = r * wall.width() + c;
                    if (idx >= wall.cells().size())
                        continue;
                    GridCell cell = wall.cells().get(idx);
                    if (cell != null && cell.colorsId() != null && belongsToGroup(cell.colorsId(), allowedUuids)) {
                        matchedUnique.add(cell.colorsId());
                        minC = Math.min(minC, c);
                        maxC = Math.max(maxC, c);
                        minR = Math.min(minR, r);
                        maxR = Math.max(maxR, r);
                    }
                }
            }
            int wallReq = Math.min(group.resolved().size(), Math.max(2, (int) Math.ceil(allowedUuids.size() * 0.6)));
            if (matchedUnique.size() >= wallReq) {
                int cw = maxC - minC + 1;
                int ch = maxR - minR + 1;
                GridCell[][] g = new GridCell[ch][cw];
                for (int r = minR; r <= maxR; ++r) {
                    for (int c = minC; c <= maxC; ++c) {
                        int idx = r * wall.width() + c;
                        GridCell cell = idx < wall.cells().size() ? wall.cells().get(idx) : null;
                        if (cell != null && belongsToGroup(cell.colorsId(), allowedUuids)) {
                            g[r - minR][c - minC] = cell;
                        }
                    }
                }
                MapSharePayload fromWall = buildFromGrid(group.name(), cw, ch, g, catalog.byUuid);
                if (fromWall != null) {
                    fromWall.kind = "GROUP";
                    return fromWall;
                }
            }
        }


        List<StudioMapEntry> entries = group.resolved();
        if (entries.size() == 1) {
            MapSharePayload single = buildSingle(entries.getFirst());
            if (single != null) {
                single.title = group.name();
            }
            return single;
        }
        if (entries.size() <= 16) {
            ArrangeResult res = MapGridAutoArranger.solveByPixelContinuity(entries, null, null);
            MapSharePayload solved = buildFromGrid(group.name(), res.width(), res.height(), res.grid(), catalog.byUuid);
            if (solved != null) {
                solved.kind = "GROUP";
                return solved;
            }
        }

        int cols = Math.max(1, (int) Math.ceil(Math.sqrt(entries.size())));
        int rows = Math.max(1, (entries.size() + cols - 1) / cols);
        GridCell[][] g = new GridCell[rows][cols];
        for (int i = 0; i < entries.size(); ++i) {
            StudioMapEntry e = entries.get(i);
            g[i / cols][i % cols] = new GridCell(e.colorsId, 0, e.getPrimaryName(), e.getPrimaryMapId());
        }
        MapSharePayload packed = buildFromGrid(group.name(), cols, rows, g, catalog.byUuid);
        if (packed != null)
            packed.kind = "GROUP";
        return packed;
    }

    public static MapSharePayload buildFromEntries(String title, List<StudioMapEntry> entries) {
        if (entries == null || entries.isEmpty())
            return null;
        if (entries.size() == 1) {
            return buildSingle(entries.getFirst());
        }
        Map<UUID, StudioMapEntry> lookup = new HashMap<>();
        for (StudioMapEntry e : entries) {
            if (e != null)
                lookup.put(e.colorsId, e);
        }
        if (entries.size() <= 16) {
            ArrangeResult res = MapGridAutoArranger.solveByPixelContinuity(entries, null, null);
            MapSharePayload solved = buildFromGrid(title, res.width(), res.height(), res.grid(), lookup);
            if (solved != null)
                return solved;
        }
        int cols = Math.max(1, (int) Math.ceil(Math.sqrt(entries.size())));
        int rows = Math.max(1, (entries.size() + cols - 1) / cols);
        GridCell[][] g = new GridCell[rows][cols];
        for (int i = 0; i < entries.size(); ++i) {
            StudioMapEntry e = entries.get(i);
            g[i / cols][i % cols] = new GridCell(e.colorsId, 0, e.getPrimaryName(), e.getPrimaryMapId());
        }
        return buildFromGrid(title, cols, rows, g, lookup);
    }

    private static SharedMapTile buildTile(StudioMapEntry entry) {
        SharedMapTile t = new SharedMapTile();
        t.uuid = entry.colorsId.toString();
        t.name = entry.getPrimaryName();
        t.mapId = entry.getPrimaryMapId();
        t.locked = entry.isLocked();
        t.scale = entry.state != null ? entry.state.scale : 0;
        t.dimension = (entry.state != null && entry.state.dimension != null)
                ? entry.state.dimension.identifier().toString()
                : "minecraft:overworld";
        t.tags = MapTagManager.getTagLabels(entry.colorsId);
        t.colorsGzipB64 = Base64.getEncoder().encodeToString(gzipBytes(entry.state.colors));

        MapColorData data = entry.getColorData();
        SharedMapMeta m = new SharedMapMeta();
        m.stateText = (entry.isLocked() ? "Locked" : "UNLOCKED") + " | Scale 1:" + (1 << t.scale);
        if (data != null) {
            int nonTrans = Math.max(0, 16384 - data.numTransparent());
            String pal = data.palette().name().toLowerCase(Locale.ROOT).replace('_', '-');
            if (data.numCarpet() > 0 && nonTrans > 0) {
                pal += " (" + Math.ceilDiv(data.numCarpet() * 100, nonTrans) + "% carpet)";
            }
            m.palette = pal;
            m.geometry = data.height() == 0
                    ? "Flat (0)"
                    : String.format("Staircased h=%d (%d%%)", data.height(),
                            nonTrans > 0 ? Math.ceilDiv(data.numStaircase() * 100, nonTrans) : 0);
            m.colors = data.uniqueColors() + " shades (" + data.uniqueColorIds() + " blocks)";
            if (data.waterLevels() > 0) {
                m.water = data.waterLevels() + " depths (" + data.numWet() + " px)";
            }
            if (data.numTransparent() > 0) {
                m.transparent = data.numTransparent() + " px (" + (data.numTransparent() * 100 / 16384) + "%)";
            }
            if (data.numSuppressed() > 0) {
                m.voidShadow = data.numSuppressed() + " px";
            }
            if (data.noobline() || entry.isMonoColor) {
                m.flags = ((data.noobline() ? "Noobline " : "") + (entry.isMonoColor ? "Mono-Color" : "")).trim();
            }
        }
        t.meta = m;
        return t;
    }

    public static boolean isNsfw(MapSharePayload payload) {
        if (payload == null)
            return false;
        for (SharedMapTile t : payload.tiles) {
            if (t.tags != null && t.tags.stream().anyMatch(s -> "NSFW".equalsIgnoreCase(s))) {
                return true;
            }
            try {
                if (t.uuid != null && MapTagManager.hasTag(UUID.fromString(t.uuid), MapTag.NSFW)) {
                    return true;
                }
            } catch (Exception ignored) {
            }
        }
        return false;
    }

    public static List<String> collectAllTags(MapSharePayload payload) {
        Set<String> tags = new LinkedHashSet<>();
        if (payload == null)
            return List.of();
        for (SharedMapTile t : payload.tiles) {
            if (t.tags != null)
                tags.addAll(t.tags);
            try {
                if (t.uuid != null) {
                    tags.addAll(MapTagManager.getTagLabels(UUID.fromString(t.uuid)));
                }
            } catch (Exception ignored) {
            }
        }
        return new ArrayList<>(tags);
    }

    public static final int MAX_GUNZIP_TILE_BYTES = 128 * 128;
    public static final int MAX_GUNZIP_DEFAULT_BYTES = 32 * 1024 * 1024;

    public static byte[] decodeTileColors(SharedMapTile tile) {
        if (tile == null || tile.colorsGzipB64 == null)
            return null;
        try {
            byte[] gz = Base64.getDecoder().decode(tile.colorsGzipB64);
            byte[] raw = gunzipBytes(gz, MAX_GUNZIP_TILE_BYTES);
            return raw.length == MAX_GUNZIP_TILE_BYTES ? raw : null;
        } catch (Exception e) {
            return null;
        }
    }

    public static MapItemSavedData buildMapStateForTile(SharedMapTile tile, int rotSteps, boolean forceBlur) {
        byte[] raw = decodeTileColors(tile);
        if (raw == null)
            return null;
        byte[] finalColors = Math.floorMod(rotSteps, 4) == 0 ? raw : MapStudioRenderUtils.rotatedCopy(raw, rotSteps);
        if (forceBlur) {
            finalColors = MapTagManager.createBlurredColors(finalColors);
        }
        ResourceKey<Level> dimKey = null;
        if (tile.dimension != null && !tile.dimension.isBlank()) {
            Identifier id = Identifier.tryParse(tile.dimension);
            if (id != null) {
                dimKey = ResourceKey.create(Registries.DIMENSION, id);
            }
        }
        if (dimKey == null) {
            dimKey = ResourceKey.create(Registries.DIMENSION, Identifier.withDefaultNamespace("overworld"));
        }
        MapItemSavedData ms = MapItemSavedData.createForClient(tile.scale, tile.locked, dimKey);
        ms.colors = finalColors;
        return ms;
    }

    public static Identifier getOrCreateTileTexture(Minecraft mc, SharedMapTile tile, int rotSteps,
            boolean forceBlur) {
        if (mc == null || tile == null || tile.colorsGzipB64 == null)
            return null;
        int rot = Math.floorMod(rotSteps, 4);
        int blurKey = forceBlur ? MapartHelper.getBlurNsfwStrength() : 0;
        String key = (tile.uuid != null ? tile.uuid : tile.name) + ":"
                + Integer.toHexString(tile.colorsGzipB64.hashCode()) + "_" + tile.colorsGzipB64.length()
                + ":" + rot + ":" + blurKey;
        synchronized (tileTextureCache) {
            ShareTextureEntry existing = tileTextureCache.get(key);
            if (existing != null && existing.texture().getPixels() != null) {
                return existing.textureId();
            }
            byte[] raw = decodeTileColors(tile);
            if (raw == null)
                return null;
            return registerOrReplaceShareTextureLocked(mc, key, raw, rot, forceBlur);
        }
    }

    public static void flushPendingTextureReleases(Minecraft mc) {
        if (mc == null || mc.getTextureManager() == null)
            return;
        List<Identifier> toRelease;
        synchronized (tileTextureCache) {
            if (pendingTextureReleases.isEmpty())
                return;
            toRelease = new ArrayList<>(pendingTextureReleases);
            pendingTextureReleases.clear();
        }
        for (Identifier id : toRelease) {
            try {
                mc.getTextureManager().release(id);
            } catch (Exception ignored) {
            }
        }
    }

    public static Identifier getOrCreatePreviewTexture(Minecraft mc, UUID colorsId, byte[] rawColors, int rotSteps,
            boolean forceBlur) {
        if (mc == null || rawColors == null || rawColors.length != 128 * 128)
            return null;
        int rot = Math.floorMod(rotSteps, 4);
        int blurKey = forceBlur ? MapartHelper.getBlurNsfwStrength() : 0;
        String key = (colorsId != null ? colorsId.toString() : ("raw_" + java.util.Arrays.hashCode(rawColors)))
                + ":" + rot + ":" + blurKey;
        synchronized (tileTextureCache) {
            ShareTextureEntry existing = tileTextureCache.get(key);
            if (existing != null && existing.texture().getPixels() != null) {
                return existing.textureId();
            }
            return registerOrReplaceShareTextureLocked(mc, key, rawColors, rot, forceBlur);
        }
    }

    private static Identifier registerOrReplaceShareTextureLocked(Minecraft mc, String key, byte[] rawColors, int rot,
            boolean forceBlur) {
        if (mc.getTextureManager() == null)
            return null;
        byte[] finalColors = rot == 0 ? rawColors : MapStudioRenderUtils.rotatedCopy(rawColors, rot);
        if (forceBlur) {
            finalColors = MapTagManager.createBlurredColors(finalColors);
        }
        if (finalColors == null || finalColors.length != 128 * 128)
            return null;

        NativeImage img = new NativeImage(128, 128, false);
        for (int y = 0; y < 128; ++y) {
            int rowOff = y * 128;
            for (int x = 0; x < 128; ++x) {
                img.setPixel(x, y, MapColor.getColorFromPackedId(finalColors[rowOff + x] & 0xFF));
            }
        }
        Identifier texId = Identifier.fromNamespaceAndPath("publicaddon", "map_share/" + (nextShareTextureId++));
        DynamicTexture dynTex = new DynamicTexture(texId::toString, img);
        mc.getTextureManager().register(texId, dynTex);

        ShareTextureEntry prev = tileTextureCache.put(key, new ShareTextureEntry(texId, dynTex));
        if (prev != null && !prev.textureId().equals(texId)) {
            pendingTextureReleases.add(prev.textureId());
        }
        while (tileTextureCache.size() > MAX_SHARE_TEXTURES) {
            var it = tileTextureCache.entrySet().iterator();
            if (!it.hasNext())
                break;
            var eldest = it.next();
            if (eldest.getKey().equals(key))
                break;
            it.remove();
            pendingTextureReleases.add(eldest.getValue().textureId());
        }
        return texId;
    }

    public static void drawPayloadPreview(Minecraft mc, CompatGraphics ctx, MapSharePayload payload,
            int boxX, int boxY, int boxW, int boxH) {
        if (mc == null || payload == null || payload.tiles.isEmpty())
            return;
        boolean blur = isNsfw(payload) && MapartHelper.isBlurNsfwActive();

        int cols = Math.max(1, payload.width);
        int rows = Math.max(1, payload.height);
        double scale = Math.min((double) boxW / cols, (double) boxH / rows);
        int tilePx = Math.max(1, (int) Math.floor(scale));
        int drawW = Math.min(boxW, tilePx * cols);
        int drawH = Math.min(boxH, tilePx * rows);
        int ox = boxX + (boxW - drawW) / 2;
        int oy = boxY + (boxH - drawH) / 2;

        ctx.fill(ox - 1, oy - 1, ox + drawW + 1, oy + drawH + 1, 0xFF0E1016);
        for (SharedGridCell cell : payload.cells) {
            SharedMapTile tile = payload.findTile(cell.uuid);
            if (tile == null && payload.tiles.size() == 1)
                tile = payload.tiles.getFirst();
            if (tile == null)
                continue;
            Identifier tex = getOrCreateTileTexture(mc, tile, cell.rotSteps, blur);
            if (tex != null) {
                int tx = ox + cell.col * tilePx;
                int ty = oy + cell.row * tilePx;
                if (tx + tilePx <= ox + drawW && ty + tilePx <= oy + drawH) {
                    MultiVersionCompat.drawTexture(ctx, tex, tx, ty, tilePx, tilePx, false);
                }
            }
        }
        MapStudioRenderUtils.drawBorder(ctx, ox - 1, oy - 1, ox + drawW + 1, oy + drawH + 1, 0xFF334155, 1);
    }


    public static String saveToLocalCollection(MapSharePayload payload) {
        if (payload == null || payload.tiles.isEmpty())
            return "Nothing to save.";

        Set<UUID> groupUuids = new LinkedHashSet<>();
        int savedTiles = 0;
        for (SharedMapTile tile : payload.tiles) {
            MapItemSavedData ms = buildMapStateForTile(tile, 0, false);
            if (ms == null)
                continue;
            String tileName = (tile.name != null && !tile.name.isBlank()) ? tile.name : payload.title;
            MapStateCacher.addImportedMapState(tileName, ms);
            UUID cid = MapGroupUtils.getIdForMapState(ms, true);
            if (cid != null) {
                groupUuids.add(cid);
                if (tile.tags != null && !tile.tags.isEmpty()) {
                    MapTagManager.addTags(cid, tile.tags);
                }
            }
            savedTiles++;
        }

        if (payload.isGroup() && !groupUuids.isEmpty()) {
            String grpName = freeGroupName(MapStudioRenderUtils.sanitizeFileName(payload.title), groupUuids);
            MapGroupUtils.saveGroupBytes(grpName, MapGroupUtils.encodeGroupSet(groupUuids));

            GridCell[][] grid = new GridCell[payload.height][payload.width];
            for (SharedGridCell cell : payload.cells) {
                if (cell.col < 0 || cell.col >= payload.width || cell.row < 0 || cell.row >= payload.height)
                    continue;
                SharedMapTile tile = payload.findTile(cell.uuid);
                if (tile == null)
                    continue;
                try {
                    UUID cid = UUID.fromString(tile.uuid);
                    grid[cell.row][cell.col] = new GridCell(cid, cell.rotSteps, tile.name, tile.mapId);
                } catch (Exception ignored) {
                }
            }
            try {
                MapStudioRenderUtils.saveLayout(grpName, payload.width, payload.height, grid, grpName);
            } catch (Exception ignored) {
            }
            MapStateTracker.invalidateHighlightCaches();
            return "Saved group '" + grpName + "' (" + savedTiles + " maps) to Studio!";
        }
        return "Saved '" + payload.title + "' (" + savedTiles + " map) to Studio cache!";
    }

    /** A share never replaces a saved group of the same name that holds other maps. */
    private static String freeGroupName(String name, Set<UUID> uuids) {
        String free = name;
        for (int i = 2; i < 1000; ++i) {
            byte[] saved = MapGroupUtils.loadGroupBytes(free);
            if (saved == null || uuids.equals(MapGroupUtils.decodeGroupBytes(saved)))
                return free;
            free = name + "_" + i;
        }
        return free;
    }

    public static byte[] gzipBytes(byte[] raw) {
        if (raw == null)
            return new byte[0];
        ByteArrayOutputStream baos = new ByteArrayOutputStream(4096);
        try (GZIPOutputStream gz = new GZIPOutputStream(baos) {
            {
                def.setLevel(java.util.zip.Deflater.BEST_COMPRESSION);
            }
        }) {
            gz.write(raw);
        } catch (IOException e) {
            return raw;
        }
        return baos.toByteArray();
    }

    public static byte[] gunzipBytes(byte[] gz) throws IOException {
        return gunzipBytes(gz, MAX_GUNZIP_DEFAULT_BYTES);
    }

    public static byte[] gunzipBytes(byte[] gz, int maxBytes) throws IOException {
        if (maxBytes < 0) {
            throw new IllegalArgumentException("maxBytes must be >= 0");
        }
        int initialCapacity = Math.max(1, Math.min(16384, maxBytes));
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(gz));
                ByteArrayOutputStream out = new ByteArrayOutputStream(initialCapacity)) {
            byte[] buf = new byte[4096];
            int total = 0;
            int n;
            while ((n = in.read(buf)) >= 0) {
                if (n > maxBytes - total) {
                    throw new IOException("GZIP payload exceeds maximum allowed size of " + maxBytes + " bytes");
                }
                out.write(buf, 0, n);
                total += n;
            }
            return out.toByteArray();
        }
    }

    public static String gzipToB64(String text) {
        return Base64.getEncoder().encodeToString(gzipBytes(text.getBytes(StandardCharsets.UTF_8)));
    }

    public static String gunzipFromB64(String b64) throws IOException {
        return gunzipFromB64(b64, MAX_GUNZIP_DEFAULT_BYTES);
    }

    public static String gunzipFromB64(String b64, int maxBytes) throws IOException {
        byte[] raw = gunzipBytes(Base64.getDecoder().decode(b64), maxBytes);
        return new String(raw, StandardCharsets.UTF_8);
    }
}
