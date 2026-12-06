package com.Plumbiller.publicaddon.mapart;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.modules.MapartHelper;
import com.Plumbiller.publicaddon.util.FileManager;
import com.Plumbiller.publicaddon.util.inv.InvUtils;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;


public final class MapTagManager {
    public enum MapTag {
        NSFW("NSFW", 0xFFEF4444, 0xFF7F1D1D),
        SFW("SFW", 0xFF22C55E, 0xFF14532D),
        ONE_BY_ONE("1x1", 0xFF38BDF8, 0xFF0C4A6E);

        public final String label;
        public final int accentColor;
        public final int bgColor;

        MapTag(String label, int accentColor, int bgColor) {
            this.label = label;
            this.accentColor = accentColor;
            this.bgColor = bgColor;
        }

        public static MapTag fromName(String raw) {
            if (raw == null || raw.isBlank())
                return null;
            String n = raw.trim().toUpperCase(Locale.ROOT);
            for (MapTag t : values()) {
                if (t.name().equals(n) || t.label.equalsIgnoreCase(n)) {
                    return t;
                }
            }
            return null;
        }
    }

    private record BlurEntry(MapId mapId, MapItemSavedData blurredState, byte[] sourceColorsRef, int strength) {
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final int BLUR_ID_BASE = -1_500_000;
    private static final Object LOCK = new Object();

    private static final int[] CUSTOM_ACCENTS = {
            0xFFC084FC, 0xFFF472B6, 0xFFFBBF24, 0xFF2DD4BF, 0xFF818CF8, 0xFFFB923C
    };
    private static final int[] CUSTOM_BGS = {
            0xFF4C1D95, 0xFF831843, 0xFF78350F, 0xFF134E4A, 0xFF312E81, 0xFF7C2D12
    };

    private static boolean loaded = false;
    private static final LinkedHashSet<String> customTagCatalog = new LinkedHashSet<>();
    private static final Map<UUID, LinkedHashSet<String>> tagsByUuid = new HashMap<>();
    private static final Set<MapItemSavedData> syntheticBlurStates = Collections.newSetFromMap(new IdentityHashMap<>());
    private static final Map<UUID, BlurEntry> blurCache = new HashMap<>();
    private static int nextBlurId = BLUR_ID_BASE;


    private static final int[] PALETTE_RGB = new int[256];
    private static final boolean[] PALETTE_VALID = new boolean[256];

    static {
        for (int i = 4; i < 256; ++i) {
            int abgr = MapColor.getColorFromPackedId(i);
            int a = (abgr >>> 24) & 0xFF;
            if (a > 0) {
                PALETTE_VALID[i] = true;
                PALETTE_RGB[i] = abgr;
            }
        }
    }

    private MapTagManager() {
    }

    private static Path getTagsFile() {
        return FileManager.getAddonFolder().resolve("map_tags.json");
    }

    public static String normalizeTagLabel(String raw) {
        if (raw == null)
            return null;
        String t = raw.trim();
        if (t.isEmpty())
            return null;
        MapTag builtIn = MapTag.fromName(t);
        if (builtIn != null)
            return builtIn.label;
        if (t.length() > 24)
            t = t.substring(0, 24).trim();
        return t;
    }

    private static String findExistingTagCaseInsensitiveLocked(String label) {
        for (MapTag mt : MapTag.values()) {
            if (mt.label.equalsIgnoreCase(label))
                return mt.label;
        }
        for (String ct : customTagCatalog) {
            if (ct.equalsIgnoreCase(label))
                return ct;
        }
        return label;
    }

    private static void ensureLoadedLocked() {
        if (loaded)
            return;
        loaded = true;
        Path file = getTagsFile();
        if (!Files.exists(file))
            return;
        try {
            String raw = Files.readString(file, StandardCharsets.UTF_8);
            JsonElement rootEl = JsonParser.parseString(raw);
            if (!rootEl.isJsonObject())
                return;
            JsonObject root = rootEl.getAsJsonObject();

            if (root.has("customTags") || root.has("mapTags")) {
                if (root.has("customTags") && root.get("customTags").isJsonArray()) {
                    for (JsonElement el : root.getAsJsonArray("customTags")) {
                        if (el.isJsonPrimitive()) {
                            String norm = normalizeTagLabel(el.getAsString());
                            if (norm != null && MapTag.fromName(norm) == null) {
                                customTagCatalog.add(norm);
                            }
                        }
                    }
                }
                if (root.has("mapTags") && root.get("mapTags").isJsonObject()) {
                    parseMapTagsObjectLocked(root.getAsJsonObject("mapTags"));
                }
            } else {

                parseMapTagsObjectLocked(root);
            }
        } catch (Exception e) {
            Main.LOG.error("MapTagManager: Failed reading map_tags.json", e);
        }
    }

    private static void parseMapTagsObjectLocked(JsonObject obj) {
        for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
            if (!entry.getValue().isJsonArray())
                continue;
            try {
                UUID uuid = UUID.fromString(entry.getKey());
                LinkedHashSet<String> set = new LinkedHashSet<>();
                for (JsonElement el : entry.getValue().getAsJsonArray()) {
                    if (!el.isJsonPrimitive())
                        continue;
                    String norm = normalizeTagLabel(el.getAsString());
                    if (norm != null) {
                        if (MapTag.fromName(norm) == null) {
                            customTagCatalog.add(findExistingTagCaseInsensitiveLocked(norm));
                        }
                        set.add(findExistingTagCaseInsensitiveLocked(norm));
                    }
                }
                if (!set.isEmpty()) {
                    tagsByUuid.put(normalizeKey(uuid), set);
                }
            } catch (Exception ignored) {
            }
        }
    }

    private static void saveLocked() {
        JsonObject root = new JsonObject();
        JsonArray customArr = new JsonArray();
        for (String ct : customTagCatalog) {
            customArr.add(ct);
        }
        root.add("customTags", customArr);

        JsonObject mapObj = new JsonObject();
        for (Map.Entry<UUID, LinkedHashSet<String>> entry : tagsByUuid.entrySet()) {
            if (entry.getValue() == null || entry.getValue().isEmpty())
                continue;
            JsonArray arr = new JsonArray();
            for (String tag : entry.getValue()) {
                arr.add(tag);
            }
            mapObj.add(entry.getKey().toString(), arr);
        }
        root.add("mapTags", mapObj);
        try {
            Files.writeString(getTagsFile(), GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (Exception e) {
            Main.LOG.error("MapTagManager: Failed saving map_tags.json", e);
        }
    }

    public static UUID normalizeKey(UUID colorsId) {
        if (colorsId == null)
            return null;
        return new UUID(InvUtils.setLsb(colorsId.getMostSignificantBits(), true), colorsId.getLeastSignificantBits());
    }

    public static List<String> getAllAvailableTags() {
        synchronized (LOCK) {
            ensureLoadedLocked();
            List<String> out = new ArrayList<>(MapTag.values().length + customTagCatalog.size());
            for (MapTag mt : MapTag.values()) {
                out.add(mt.label);
            }
            out.addAll(customTagCatalog);
            return out;
        }
    }

    public static String registerCustomTag(String rawName) {
        String norm = normalizeTagLabel(rawName);
        if (norm == null)
            return null;
        synchronized (LOCK) {
            ensureLoadedLocked();
            String canonical = findExistingTagCaseInsensitiveLocked(norm);
            if (MapTag.fromName(canonical) == null && customTagCatalog.add(canonical)) {
                saveLocked();
            }
            return canonical;
        }
    }

    public static List<String> getTagLabels(UUID colorsId) {
        if (colorsId == null)
            return List.of();
        synchronized (LOCK) {
            ensureLoadedLocked();
            LinkedHashSet<String> set = tagsByUuid.get(normalizeKey(colorsId));
            return set == null ? List.of() : new ArrayList<>(set);
        }
    }

    public static boolean hasTag(UUID colorsId, MapTag tag) {
        return tag != null && hasTag(colorsId, tag.label);
    }

    public static boolean hasTag(UUID colorsId, String tagName) {
        String norm = normalizeTagLabel(tagName);
        if (colorsId == null || norm == null)
            return false;
        synchronized (LOCK) {
            ensureLoadedLocked();
            LinkedHashSet<String> set = tagsByUuid.get(normalizeKey(colorsId));
            if (set == null)
                return false;
            for (String s : set) {
                if (s.equalsIgnoreCase(norm))
                    return true;
            }
            return false;
        }
    }

    public static boolean isNsfw(UUID colorsId) {
        return hasTag(colorsId, MapTag.NSFW);
    }

    public static boolean toggleTag(UUID colorsId, MapTag tag) {
        return tag != null && toggleTag(colorsId, tag.label);
    }

    public static boolean toggleTag(UUID colorsId, String rawTag) {
        String norm = normalizeTagLabel(rawTag);
        if (colorsId == null || norm == null)
            return false;
        UUID key = normalizeKey(colorsId);
        boolean added;
        synchronized (LOCK) {
            ensureLoadedLocked();
            String canonical = findExistingTagCaseInsensitiveLocked(norm);
            if (MapTag.fromName(canonical) == null) {
                customTagCatalog.add(canonical);
            }
            LinkedHashSet<String> set = tagsByUuid.computeIfAbsent(key, k -> new LinkedHashSet<>());
            String existingMatch = null;
            for (String s : set) {
                if (s.equalsIgnoreCase(canonical)) {
                    existingMatch = s;
                    break;
                }
            }
            if (existingMatch != null) {
                set.remove(existingMatch);
                added = false;
            } else {
                set.add(canonical);
                if (MapTag.NSFW.label.equalsIgnoreCase(canonical)) {
                    set.removeIf(s -> MapTag.SFW.label.equalsIgnoreCase(s));
                } else if (MapTag.SFW.label.equalsIgnoreCase(canonical)) {
                    set.removeIf(s -> MapTag.NSFW.label.equalsIgnoreCase(s));
                }
                added = true;
            }
            if (set.isEmpty()) {
                tagsByUuid.remove(key);
            }
            if (MapTag.NSFW.label.equalsIgnoreCase(canonical)) {
                blurCache.remove(key);
            }
            saveLocked();
        }
        return added;
    }


    public static boolean toggleTagForGroup(Collection<UUID> uuids, String rawTag) {
        String norm = normalizeTagLabel(rawTag);
        if (uuids == null || uuids.isEmpty() || norm == null)
            return false;
        synchronized (LOCK) {
            ensureLoadedLocked();
            String canonical = findExistingTagCaseInsensitiveLocked(norm);
            if (MapTag.fromName(canonical) == null) {
                customTagCatalog.add(canonical);
            }
            boolean allHave = true;
            for (UUID u : uuids) {
                if (!hasTag(u, canonical)) {
                    allHave = false;
                    break;
                }
            }
            boolean apply = !allHave;
            for (UUID u : uuids) {
                if (u == null)
                    continue;
                UUID key = normalizeKey(u);
                LinkedHashSet<String> set = tagsByUuid.computeIfAbsent(key, k -> new LinkedHashSet<>());
                if (apply) {
                    set.add(canonical);
                    if (MapTag.NSFW.label.equalsIgnoreCase(canonical)) {
                        set.removeIf(s -> MapTag.SFW.label.equalsIgnoreCase(s));
                    } else if (MapTag.SFW.label.equalsIgnoreCase(canonical)) {
                        set.removeIf(s -> MapTag.NSFW.label.equalsIgnoreCase(s));
                    }
                } else {
                    set.removeIf(s -> s.equalsIgnoreCase(canonical));
                }
                if (set.isEmpty()) {
                    tagsByUuid.remove(key);
                }
                if (MapTag.NSFW.label.equalsIgnoreCase(canonical)) {
                    blurCache.remove(key);
                }
            }
            saveLocked();
            return apply;
        }
    }

    public static void applyTagToGroup(Collection<UUID> uuids, String rawTag) {
        String norm = normalizeTagLabel(rawTag);
        if (uuids == null || uuids.isEmpty() || norm == null)
            return;
        synchronized (LOCK) {
            ensureLoadedLocked();
            String canonical = findExistingTagCaseInsensitiveLocked(norm);
            if (MapTag.fromName(canonical) == null) {
                customTagCatalog.add(canonical);
            }
            for (UUID u : uuids) {
                if (u == null)
                    continue;
                UUID key = normalizeKey(u);
                LinkedHashSet<String> set = tagsByUuid.computeIfAbsent(key, k -> new LinkedHashSet<>());
                set.add(canonical);
                if (MapTag.NSFW.label.equalsIgnoreCase(canonical)) {
                    set.removeIf(s -> MapTag.SFW.label.equalsIgnoreCase(s));
                    blurCache.remove(key);
                } else if (MapTag.SFW.label.equalsIgnoreCase(canonical)) {
                    set.removeIf(s -> MapTag.NSFW.label.equalsIgnoreCase(s));
                    blurCache.remove(key);
                }
            }
            saveLocked();
        }
    }

    public static void addTags(UUID colorsId, Collection<String> tagNames) {
        if (colorsId == null || tagNames == null || tagNames.isEmpty())
            return;
        UUID key = normalizeKey(colorsId);
        synchronized (LOCK) {
            ensureLoadedLocked();
            LinkedHashSet<String> set = tagsByUuid.computeIfAbsent(key, k -> new LinkedHashSet<>());
            boolean changed = false;
            for (String raw : tagNames) {
                String norm = normalizeTagLabel(raw);
                if (norm != null) {
                    String canonical = findExistingTagCaseInsensitiveLocked(norm);
                    if (MapTag.fromName(canonical) == null) {
                        customTagCatalog.add(canonical);
                    }
                    if (set.add(canonical)) {
                        changed = true;
                    }
                }
            }
            if (set.contains(MapTag.NSFW.label) && set.contains(MapTag.SFW.label)) {
                set.remove(MapTag.SFW.label);
            }
            if (changed) {
                blurCache.remove(key);
                saveLocked();
            }
        }
    }

    public static int getTagAccentColor(String tagName) {
        MapTag mt = MapTag.fromName(tagName);
        if (mt != null)
            return mt.accentColor;
        int idx = Math.floorMod(tagName == null ? 0 : tagName.toLowerCase(Locale.ROOT).hashCode(), CUSTOM_ACCENTS.length);
        return CUSTOM_ACCENTS[idx];
    }

    public static int getTagBgColor(String tagName) {
        MapTag mt = MapTag.fromName(tagName);
        if (mt != null)
            return mt.bgColor;
        int idx = Math.floorMod(tagName == null ? 0 : tagName.toLowerCase(Locale.ROOT).hashCode(), CUSTOM_BGS.length);
        return CUSTOM_BGS[idx];
    }

    public static boolean isNsfw(MapItemSavedData state) {
        if (state == null || state.colors == null || state.colors.length != 128 * 128)
            return false;
        if (isSyntheticBlur(state))
            return false;
        UUID id = computeColorsIdReadOnly(state);
        return id != null && isNsfw(id);
    }

    public static boolean isSyntheticBlur(MapItemSavedData state) {
        return state != null && syntheticBlurStates.contains(state);
    }

    private static UUID computeColorsIdReadOnly(MapItemSavedData state) {
        UUID cached = MapGroupUtils.getCachedIdForMapStateOrNull(state);
        if (cached != null)
            return cached;
        byte[] src = state.colors;
        byte[] buf = src;
        for (int i = 0; i < src.length; ++i) {
            if (1 <= src[i] && src[i] <= 3) {
                if (buf == src) {
                    buf = src.clone();
                }
                buf[i] = 0;
            }
        }
        UUID uuid = UUID.nameUUIDFromBytes(buf);
        return new UUID(InvUtils.setLsb(uuid.getMostSignificantBits(), true), uuid.getLeastSignificantBits());
    }

    public static void invalidateBlurCache() {
        synchronized (LOCK) {
            blurCache.clear();
        }
    }

    public static MapId getBlurredMapId(MapItemSavedData source) {
        BlurEntry entry = getOrCreateBlurEntry(source);
        return entry != null ? entry.mapId() : null;
    }

    public static MapItemSavedData getBlurredMapState(MapItemSavedData source) {
        BlurEntry entry = getOrCreateBlurEntry(source);
        return entry != null ? entry.blurredState() : null;
    }

    private static BlurEntry getOrCreateBlurEntry(MapItemSavedData source) {
        if (source == null || source.colors == null || source.colors.length != 128 * 128)
            return null;
        UUID key = normalizeKey(computeColorsIdReadOnly(source));
        if (key == null)
            return null;
        int strength = Math.clamp(MapartHelper.getBlurNsfwStrength(), 1, 10);
        synchronized (LOCK) {
            BlurEntry existing = blurCache.get(key);
            if (existing != null && existing.sourceColorsRef() == source.colors && existing.strength() == strength) {
                return existing;
            }
            byte[] blurred = createBlurredColors(source.colors, strength);
            MapItemSavedData copy = MapItemSavedData.createForClient(source.scale, source.locked,
                    source.dimension != null ? source.dimension
                            : net.minecraft.resources.ResourceKey.create(Registries.DIMENSION,
                                    Identifier.withDefaultNamespace("overworld")));
            copy.colors = blurred;
            syntheticBlurStates.add(copy);
            MapId syntheticId = new MapId(nextBlurId--);
            BlurEntry entry = new BlurEntry(syntheticId, copy, source.colors, strength);
            blurCache.put(key, entry);
            return entry;
        }
    }

    public static byte[] createBlurredColors(byte[] src) {
        return createBlurredColors(src, MapartHelper.getBlurNsfwStrength());
    }

    public static byte[] createBlurredColors(byte[] src, int strength) {
        if (src == null || src.length != 128 * 128)
            return src;
        int s = Math.clamp(strength, 1, 10);
        final int block = switch (s) {
            case 1, 2 -> 4;
            case 3, 4, 5 -> 8;
            case 6, 7, 8 -> 16;
            default -> 32;
        };
        final int passes = switch (s) {
            case 1, 3, 6 -> 1;
            case 2, 4, 7, 9 -> 2;
            default -> 3;
        };
        final int centerWeight = switch (s) {
            case 1 -> 6;
            case 2, 3, 4, 6 -> 4;
            case 7 -> 3;
            case 5, 8, 9 -> 2;
            default -> 1;
        };
        final double darkMix = switch (s) {
            case 1 -> 0.05;
            case 2 -> 0.08;
            case 3 -> 0.12;
            case 4 -> 0.16;
            case 5 -> 0.20;
            case 6 -> 0.25;
            case 7 -> 0.32;
            case 8 -> 0.40;
            case 9 -> 0.50;
            default -> 0.62;
        };
        final double keepMix = 1.0 - darkMix;

        final int grid = 128 / block;
        int[] blockR = new int[grid * grid];
        int[] blockG = new int[grid * grid];
        int[] blockB = new int[grid * grid];

        for (int by = 0; by < grid; ++by) {
            for (int bx = 0; bx < grid; ++bx) {
                long sumR = 0, sumG = 0, sumB = 0;
                int count = 0;
                for (int dy = 0; dy < block; ++dy) {
                    int rowOff = (by * block + dy) * 128 + bx * block;
                    for (int dx = 0; dx < block; ++dx) {
                        int raw = src[rowOff + dx] & 0xFF;
                        if (raw < 4)
                            continue;
                        int abgr = MapColor.getColorFromPackedId(raw);
                        sumR += abgr & 0xFF;
                        sumG += (abgr >>> 8) & 0xFF;
                        sumB += (abgr >>> 16) & 0xFF;
                        count++;
                    }
                }
                int idx = bx + by * grid;
                if (count > 0) {
                    blockR[idx] = (int) ((sumR / count) * keepMix + 24 * darkMix);
                    blockG[idx] = (int) ((sumG / count) * keepMix + 24 * darkMix);
                    blockB[idx] = (int) ((sumB / count) * keepMix + 30 * darkMix);
                } else {
                    blockR[idx] = 28;
                    blockG[idx] = 28;
                    blockB[idx] = 34;
                }
            }
        }

        int[] nextR = new int[grid * grid];
        int[] nextG = new int[grid * grid];
        int[] nextB = new int[grid * grid];
        for (int p = 0; p < passes; ++p) {
            for (int by = 0; by < grid; ++by) {
                for (int bx = 0; bx < grid; ++bx) {
                    int sr = 0, sg = 0, sb = 0, w = 0;
                    for (int oy = -1; oy <= 1; ++oy) {
                        int ny = by + oy;
                        if (ny < 0 || ny >= grid)
                            continue;
                        for (int ox = -1; ox <= 1; ++ox) {
                            int nx = bx + ox;
                            if (nx < 0 || nx >= grid)
                                continue;
                            int weight = (ox == 0 && oy == 0) ? centerWeight : 1;
                            int nIdx = nx + ny * grid;
                            sr += blockR[nIdx] * weight;
                            sg += blockG[nIdx] * weight;
                            sb += blockB[nIdx] * weight;
                            w += weight;
                        }
                    }
                    int idx = bx + by * grid;
                    nextR[idx] = sr / w;
                    nextG[idx] = sg / w;
                    nextB[idx] = sb / w;
                }
            }
            int[] tmpR = blockR; blockR = nextR; nextR = tmpR;
            int[] tmpG = blockG; blockG = nextG; nextG = tmpG;
            int[] tmpB = blockB; blockB = nextB; nextB = tmpB;
        }

        byte[] blockQuant = new byte[grid * grid];
        for (int i = 0; i < grid * grid; ++i) {
            blockQuant[i] = nearestMapColor(blockR[i], blockG[i], blockB[i]);
        }

        byte[] out = new byte[128 * 128];
        for (int y = 0; y < 128; ++y) {
            int by = y / block;
            for (int x = 0; x < 128; ++x) {
                out[x + y * 128] = blockQuant[(x / block) + by * grid];
            }
        }
        return out;
    }

    private static byte nearestMapColor(int r, int g, int b) {
        int bestIdx = 44;
        int bestDist = Integer.MAX_VALUE;
        for (int i = 4; i < 256; ++i) {
            if (!PALETTE_VALID[i])
                continue;
            int abgr = PALETTE_RGB[i];
            int pr = abgr & 0xFF;
            int pg = (abgr >>> 8) & 0xFF;
            int pb = (abgr >>> 16) & 0xFF;
            int dr = r - pr;
            int dg = g - pg;
            int db = b - pb;
            int dist = dr * dr + dg * dg + db * db;
            if (dist < bestDist) {
                bestDist = dist;
                bestIdx = i;
            }
        }
        return (byte) bestIdx;
    }
}
