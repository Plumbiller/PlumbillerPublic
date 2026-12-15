package com.Plumbiller.publicaddon.mapart;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioRenderUtils;
import com.Plumbiller.publicaddon.util.FileManager;
import com.Plumbiller.publicaddon.util.inv.InvUtils;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

public final class MapGroupUtils {
    public enum UnlockedMapHandling {
        SKIP("Skip"),
        MERGE("Merge"),
        UNIQUE("Unique");

        private final String title;

        UnlockedMapHandling(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    private static volatile UnlockedMapHandling unlockedHandling = UnlockedMapHandling.SKIP;
    private static int mapsInGroupHash;
    private static HashSet<UUID> currentMapGroup;
    private static String currentGroupName;

    private static final HashSet<Integer> loadedMapIds = new HashSet<>();
    private static final HashSet<Integer> nullMapIds = new HashSet<>();
    private static final HashSet<Integer> censoredMapIds = new HashSet<>();

    private static final HashMap<byte[], UUID> stateToIdCache = new HashMap<>();
    private static final HashMap<byte[], UUID> unlockedStateToIdCache = new HashMap<>();

    private MapGroupUtils() {
    }

    public static void setUnlockedHandling(UnlockedMapHandling handling) {
        unlockedHandling = handling != null ? handling : UnlockedMapHandling.SKIP;
    }

    public static UnlockedMapHandling getUnlockedHandling() {
        return unlockedHandling;
    }

    public static boolean markMapLoaded(int id) {
        return loadedMapIds.add(id);
    }

    public static void markMapMissing(int id) {
        nullMapIds.add(id);
    }

    public static void markMapAvailable(int id) {
        nullMapIds.remove(id);
    }

    public static boolean isConfirmedNull(int id) {
        return nullMapIds.contains(id);
    }

    public static void markIfCensored(int id, MapItemSavedData state) {
        if (state != null && MapStateCacher.hasCacheMarker(state)) {
            censoredMapIds.add(id);
        }
    }

    public static void forgetSessionIds() {
        loadedMapIds.clear();
        nullMapIds.clear();
        censoredMapIds.clear();
    }

    public static void forgetSessionEntries(Set<Integer> mapIds, UUID colorsId) {
        if (mapIds != null && !mapIds.isEmpty()) {
            loadedMapIds.removeAll(mapIds);
            nullMapIds.removeAll(mapIds);
            censoredMapIds.removeAll(mapIds);
        }
        if (colorsId != null) {
            UUID toggled = new UUID(InvUtils.toggleLsb(colorsId.getMostSignificantBits()),
                    colorsId.getLeastSignificantBits());
            stateToIdCache.entrySet().removeIf(e -> colorsId.equals(e.getValue()) || toggled.equals(e.getValue()));
            unlockedStateToIdCache.entrySet()
                    .removeIf(e -> colorsId.equals(e.getValue()) || toggled.equals(e.getValue()));
        }
    }

    public static Set<Integer> getLoadedMapIdsSnapshot() {
        return Set.copyOf(loadedMapIds);
    }

    public static Set<Integer> getCensoredMapIdsSnapshot() {
        return Set.copyOf(censoredMapIds);
    }

    public static Set<Integer> getNullMapIdsSnapshot() {
        return Set.copyOf(nullMapIds);
    }

    public static UUID getCachedIdForMapStateOrNull(MapItemSavedData state) {
        if (state == null || state.colors == null)
            return null;
        return (state.locked ? stateToIdCache : unlockedStateToIdCache).get(state.colors);
    }

    public static UUID getIdForMapState(MapItemSavedData state, boolean evict) {
        if (state == null || state.colors == null)
            return null;
        if (!evict) {
            UUID cached = getCachedIdForMapStateOrNull(state);
            if (cached != null)
                return cached;
        }

        for (int i = 0; i < state.colors.length; ++i) {
            if (1 <= state.colors[i] && state.colors[i] <= 3) {
                state.colors[i] = 0;
            }
        }

        UUID uuid = UUID.nameUUIDFromBytes(state.colors);
        uuid = new UUID(InvUtils.setLsb(uuid.getMostSignificantBits(), state.locked), uuid.getLeastSignificantBits());
        (state.locked ? stateToIdCache : unlockedStateToIdCache).put(state.colors, uuid);
        return uuid;
    }

    public static UUID getIdForMapState(MapItemSavedData state) {
        return getIdForMapState(state, false);
    }

    private static Set<UUID> getGroupableMaps(Set<Integer> mapIds, Level world, boolean cached) {
        if (world == null)
            return new HashSet<>();
        Stream<MapItemSavedData> states = mapIds.stream()
                .map(i -> world.getMapData(new MapId(i)))
                .filter(Objects::nonNull)
                .filter(s -> MapStateCacher.hasCacheMarker(s) == cached);
        if (unlockedHandling == UnlockedMapHandling.SKIP) {
            states = states.filter(s -> s.locked);
        }
        return states.map(MapGroupUtils::getIdForMapState).collect(Collectors.toCollection(HashSet::new));
    }

    public static Set<UUID> getLegitLoadedMaps(Level world) {
        return getGroupableMaps(loadedMapIds, world, false);
    }

    public static Set<UUID> getCensoredMaps(Level world) {
        return getGroupableMaps(censoredMapIds, world, true);
    }

    public static void setCurrentGroup(HashSet<UUID> newGroup, String name) {
        currentMapGroup = newGroup;
        currentGroupName = name;
        mapsInGroupHash = newGroup == null ? 0 : newGroup.hashCode();
    }

    public static HashSet<UUID> getCurrentGroup() {
        return currentMapGroup;
    }

    public static String getCurrentGroupName() {
        return currentGroupName;
    }

    public static int getCurrentGroupHash() {
        return mapsInGroupHash;
    }

    public static boolean shouldHighlightNotInCurrentGroup(MapItemSavedData state) {
        if (currentMapGroup == null || state == null)
            return false;
        if (!state.locked && unlockedHandling == UnlockedMapHandling.SKIP)
            return false;
        UUID uuid = getIdForMapState(state);
        if (uuid == null)
            return false;
        if (currentMapGroup.contains(uuid))
            return false;
        if (unlockedHandling == UnlockedMapHandling.UNIQUE)
            return true;
        UUID toggled = new UUID(InvUtils.toggleLsb(uuid.getMostSignificantBits()), uuid.getLeastSignificantBits());
        return !currentMapGroup.contains(toggled);
    }

    /** A group name can come from a shared config: it never leads out of the groups folder. */
    private static String cleanGroupName(String name) {
        String clean = name.replace('\\', '/').trim();
        Path dir = FileManager.getMapGroupsDir().toAbsolutePath().normalize();
        try {
            Path p = dir.resolve(clean).normalize();
            if (p.startsWith(dir) && !p.equals(dir))
                return clean;
        } catch (InvalidPathException ignored) {
        }
        return MapStudioRenderUtils.sanitizeFileName(clean);
    }

    public static Path resolveGroupPath(String name) {
        String clean = cleanGroupName(name);
        Path dir = FileManager.getMapGroupsDir();
        Path withExt = dir.resolve(clean.endsWith(".group") ? clean : clean + ".group");
        if (Files.exists(withExt))
            return withExt;
        Path raw = dir.resolve(clean);
        if (Files.exists(raw))
            return raw;
        return withExt;
    }

    public static byte[] loadGroupBytes(String name) {
        Path p = resolveGroupPath(name);
        if (!Files.exists(p))
            return null;
        try {
            return Files.readAllBytes(p);
        } catch (IOException e) {
            Main.LOG.error("Failed to read group file {}", p, e);
            return null;
        }
    }

    public static boolean saveGroupBytes(String name, byte[] data) {
        String clean = cleanGroupName(name);
        if (!clean.endsWith(".group"))
            clean += ".group";
        Path p = FileManager.getMapGroupsDir().resolve(clean);
        try {
            if (p.getParent() != null)
                Files.createDirectories(p.getParent());
            Files.write(p, data);
            return true;
        } catch (IOException e) {
            Main.LOG.error("Failed to write group file {}", p, e);
            return false;
        }
    }

    public static HashSet<UUID> decodeGroupBytes(byte[] data) {
        if (data == null || data.length == 0 || data.length % 16 != 0)
            return null;
        int n = data.length / 16;
        HashSet<UUID> set = new HashSet<>(n);
        ByteBuffer bb = ByteBuffer.wrap(data);
        for (int i = 0; i < n; ++i) {
            set.add(new UUID(bb.getLong(), bb.getLong()));
        }
        return set;
    }

    public static byte[] encodeGroupSet(Set<UUID> set) {
        ByteBuffer bb = ByteBuffer.allocate(set.size() * 16);
        for (UUID uuid : set) {
            bb.putLong(uuid.getMostSignificantBits()).putLong(uuid.getLeastSignificantBits());
        }
        return bb.array();
    }

    public static boolean loadAndSelectDefaultGroup(String groupSpec) {
        if (groupSpec == null || groupSpec.isBlank()) {
            setCurrentGroup(null, null);
            return false;
        }
        String[] parts = Arrays.stream(groupSpec.split("[,+]"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toArray(String[]::new);
        if (parts.length == 0)
            return false;
        HashSet<UUID> combined = new HashSet<>();
        for (String part : parts) {
            byte[] bytes = loadGroupBytes(part);
            HashSet<UUID> decoded = decodeGroupBytes(bytes);
            if (decoded == null)
                return false;
            combined.addAll(decoded);
        }
        setCurrentGroup(combined, String.join(",", parts));
        return true;
    }

    public static List<String> listSavedGroupNames() {
        Path dir = FileManager.getMapGroupsDir();
        if (dir == null || !Files.isDirectory(dir))
            return Collections.emptyList();
        try (var stream = Files.list(dir)) {
            return stream.filter(Files::isRegularFile)
                    .map(p -> p.getFileName().toString())
                    .map(n -> n.endsWith(".group") ? n.substring(0, n.length() - 6) : n)
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .toList();
        } catch (IOException e) {
            Main.LOG.error("Failed to list map groups", e);
            return Collections.emptyList();
        }
    }

    public static boolean deleteGroup(String name) {
        if (name == null || name.isBlank())
            return false;
        Path p = resolveGroupPath(name);
        try {
            boolean deleted = Files.deleteIfExists(p);
            if (deleted && name.equals(currentGroupName)) {
                setCurrentGroup(null, null);
            }
            return deleted;
        } catch (IOException e) {
            Main.LOG.error("Failed to delete group file {}", p, e);
            return false;
        }
    }
}
