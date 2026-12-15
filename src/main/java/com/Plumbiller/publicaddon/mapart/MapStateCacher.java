package com.Plumbiller.publicaddon.mapart;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.modules.MapartHelper;
import com.Plumbiller.publicaddon.util.FileManager;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.Plumbiller.publicaddon.util.inv.InvUtils;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.ObjectInputFilter;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import net.minecraft.world.level.saveddata.maps.MapDecorationTypes;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

public final class MapStateCacher {
    public enum CacheMode {
        OFF("Off"),
        MEMORY("Memory"),
        MEMORY_AND_DISK("Memory & Disk");

        private final String title;

        CacheMode(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    public static final String BY_ID = "map_ids";
    public static final String BY_NAME = "item_names";
    public static final String BY_PLAYER_INV = "player_invs";
    public static final String BY_PLAYER_EC = "player_ecs";
    public static final String BY_CONTAINER = "containers";
    private static final ObjectInputFilter CACHE_FILTER = ObjectInputFilter.Config.createFilter(
            "maxdepth=20;java.util.HashMap;java.util.Map$Entry;java.util.ArrayList;java.util.Arrays$ArrayList;"
                    + "java.util.ImmutableCollections$*;java.util.CollSer;java.util.Collections$*;java.util.UUID;"
                    + "java.lang.Object;java.lang.String;java.lang.Integer;java.lang.Number;java.lang.Record;"
                    + MapStateCacher.class.getName() + "$MapStateSerializable;!*");

    private static volatile CacheMode cacheMode = CacheMode.OFF;
    private static volatile boolean cacheUnlocked = false;
    private static volatile boolean cacheById = false;
    private static volatile boolean cacheByName = false;
    private static volatile boolean cacheByInvPos = false;
    private static volatile boolean cacheByEcPos = false;
    private static volatile boolean cacheByContainerPos = false;

    private static volatile UUID lastClickedBlockHash = new UUID(0, 0);

    private static HashMap<String, HashMap<Integer, MapStateSerializable>> byId;
    private static HashMap<String, HashMap<String, MapStateSerializable>> byName;
    private static HashMap<String, HashSet<String>> unusableNames;
    private static HashMap<String, HashMap<UUID, List<MapStateSerializable>>> bySlot;
    private static boolean namesCacheUpdated;
    private static boolean idCacheUpdated;
    private static final HashSet<String> unreadableFiles = new HashSet<>();

    private static int cachedStatesReplaced;

    private static final MapDecoration CACHED_MARKER_DECORATION = new MapDecoration(
            MapDecorationTypes.BLUE_MARKER, (byte) -1, (byte) -1, (byte) -1, Optional.empty());

    private static final ConcurrentHashMap<String, HashMap<?, ?>> pendingWrites = new ConcurrentHashMap<>();
    private static final Object MEM_CACHE_LOCK = new Object();
    private static final ExecutorService fileWriter = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Plumbiller map cache writer");
        thread.setDaemon(true);
        return thread;
    });

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(MapStateCacher::finishWrites, "Plumbiller map cache flush"));
    }

    private MapStateCacher() {
    }

    public static void configure(CacheMode mode, boolean unlocked, boolean id, boolean name,
            boolean invPos, boolean ecPos, boolean containerPos) {
        if (!MapartHelper.isModuleActive()) {
            disableCaching();
            return;
        }
        cacheMode = mode != null ? mode : CacheMode.OFF;
        cacheUnlocked = unlocked;
        cacheById = id;
        cacheByName = name;
        cacheByInvPos = invPos;
        cacheByEcPos = ecPos;
        cacheByContainerPos = containerPos;
    }

    public static void disableCaching() {
        cacheMode = CacheMode.OFF;
        cacheUnlocked = false;
        cacheById = false;
        cacheByName = false;
        cacheByInvPos = false;
        cacheByEcPos = false;
        cacheByContainerPos = false;
    }

    public static void flushAndDisableCaching() {
        synchronized (MEM_CACHE_LOCK) {
            if (cacheMode == CacheMode.MEMORY_AND_DISK) {
                if (idCacheUpdated && saveCacheFile(InvUtils.getServerKey(), BY_ID)) {
                    idCacheUpdated = false;
                }
                if (namesCacheUpdated && saveCacheFile(InvUtils.getServerKey(), BY_NAME)) {
                    namesCacheUpdated = false;
                }
            }
        }
        disableCaching();
    }

    public static boolean isAutoCachingAllowed() {
        return cacheMode != CacheMode.OFF && MapartHelper.isModuleActive();
    }

    public static CacheMode getCacheMode() {
        return isAutoCachingAllowed() ? cacheMode : CacheMode.OFF;
    }

    public static boolean isByIdEnabled() {
        return isAutoCachingAllowed() && cacheById;
    }

    public static boolean isByNameEnabled() {
        return isAutoCachingAllowed() && cacheByName;
    }

    public static boolean isByInvPosEnabled() {
        return isAutoCachingAllowed() && cacheByInvPos;
    }

    public static boolean isByEcPosEnabled() {
        return isAutoCachingAllowed() && cacheByEcPos;
    }

    public static boolean isByContainerPosEnabled() {
        return isAutoCachingAllowed() && cacheByContainerPos;
    }

    public static void recordClickedBlock(Level world, BlockPos pos) {
        if (pos == null)
            return;
        String dim = MultiVersionCompat.getWorldDimensionId(world);
        long hi = (((long) pos.getX() * 73428767L) ^ ((long) pos.getZ() * 912931L)) ^ dim.hashCode();
        long lo = (((long) pos.getY() * 42317L) ^ ((long) pos.getX() << 20) ^ (pos.getZ() & 0xFFFFFL));
        lastClickedBlockHash = new UUID(hi, lo);
    }

    public static boolean hasCacheMarker(MapItemSavedData state) {
        if (state == null)
            return false;
        Iterator<MapDecoration> iter = state.getDecorations().iterator();
        return iter.hasNext() && iter.next() == CACHED_MARKER_DECORATION && !iter.hasNext();
    }

    public static int getCachedStatesReplaced() {
        return cachedStatesReplaced;
    }

    public static void markCachedStateReplaced() {
        ++cachedStatesReplaced;
    }

    public record CachedMapRecord(byte scale, boolean locked, String dimRegistry, String dimValue,
            byte[] colors, MapItemSavedData state) {
    }

    private record MapStateSerializable(byte scale, boolean locked, String dimRegistry, String dimValue,
            byte[] colors) implements Serializable {
        private static final long serialVersionUID = 2713495820097984925L;

        public CachedMapRecord toRecord() {
            return new CachedMapRecord(scale, locked, dimRegistry, dimValue, colors, toMapState());
        }

        public static MapStateSerializable fromMapState(MapItemSavedData ms) {
            if (ms == null || ms.colors == null)
                return null;
            return new MapStateSerializable(
                    ms.scale,
                    ms.locked,
                    ms.dimension == null ? null : ms.dimension.registry().toString(),
                    ms.dimension == null ? null : ms.dimension.identifier().toString(),
                    ms.locked ? ms.colors : ms.colors.clone());
        }

        public MapItemSavedData toMapState() {
            ResourceKey<Level> dimension = null;
            if (dimRegistry != null && dimValue != null) {
                Identifier regId = Identifier.tryParse(dimRegistry);
                Identifier valId = Identifier.tryParse(dimValue);
                if (regId != null && valId != null) {
                    dimension = ResourceKey.create(ResourceKey.createRegistryKey(regId), valId);
                }
            }
            if (dimension == null) {
                dimension = ResourceKey.create(Registries.DIMENSION, Identifier.withDefaultNamespace("overworld"));
            }
            MapItemSavedData ms = MapItemSavedData.createForClient(scale, locked, dimension);
            ms.colors = colors;
            ms.addClientSideDecorations(List.of(CACHED_MARKER_DECORATION));
            return ms;
        }

        @Override
        public boolean equals(Object o) {
            return o instanceof MapStateSerializable mss
                    && mss.scale == scale
                    && mss.locked == locked
                    && Objects.equals(mss.dimRegistry, dimRegistry)
                    && Objects.equals(mss.dimValue, dimValue)
                    && Arrays.equals(mss.colors, colors);
        }
    }

    private static UUID getIdForPlayer(boolean invOrEc) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null)
            return null;
        UUID uuid = mc.player.getUUID();
        return new UUID(InvUtils.setLsb(uuid.getMostSignificantBits(), !invOrEc), uuid.getLeastSignificantBits());
    }

    private static String slotKey(String server, String cache) {
        return server + "/" + cache;
    }

    private static HashMap<?, ?> getInMemCachePerServer(String server, String cache) {
        return switch (cache) {
            case BY_ID -> byId == null ? null : byId.get(server);
            case BY_NAME -> byName == null ? null : byName.get(server);
            case BY_PLAYER_INV, BY_PLAYER_EC, BY_CONTAINER -> bySlot == null ? null : bySlot.get(slotKey(server, cache));
            default -> null;
        };
    }

    private static Object getInMemCacheSpecific(String server, String cache) {
        HashMap<UUID, List<MapStateSerializable>> subCache;
        return switch (cache) {
            case BY_ID -> byId == null ? null : byId.get(server);
            case BY_NAME -> byName == null ? null : byName.get(server);
            case BY_PLAYER_INV ->
                bySlot == null ? null : (subCache = bySlot.get(slotKey(server, cache))) == null ? null : subCache.get(getIdForPlayer(true));
            case BY_PLAYER_EC ->
                bySlot == null ? null : (subCache = bySlot.get(slotKey(server, cache))) == null ? null : subCache.get(getIdForPlayer(false));
            case BY_CONTAINER ->
                bySlot == null ? null : (subCache = bySlot.get(slotKey(server, cache))) == null ? null : subCache.get(lastClickedBlockHash);
            default -> null;
        };
    }

    private static File cacheFile(String server, String cache) {
        return FileManager.getMapCacheDir().resolve(server).resolve(cache + ".cache").toFile();
    }

    private static boolean writeCacheFile(String server, String cache, HashMap<?, ?> data, BooleanSupplier superseded) {
        File file = cacheFile(server, cache);
        if (data.isEmpty())
            return !file.exists() || file.delete();
        if (file.getParentFile() != null && !file.getParentFile().isDirectory()) {
            file.getParentFile().mkdirs();
        }
        File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
        try (FileOutputStream fos = new FileOutputStream(tmp);
                ObjectOutputStream oos = new ObjectOutputStream(new BufferedOutputStream(fos) {
                    @Override
                    public void write(byte[] bytes, int off, int len) throws IOException {
                        if (superseded.getAsBoolean())
                            throw new InterruptedIOException();
                        super.write(bytes, off, len);
                    }
                })) {
            oos.writeObject(data);
        } catch (InterruptedIOException e) {
            tmp.delete();
            return false;
        } catch (IOException e) {
            Main.LOG.error("MapStateCacher: Failed to write {}", tmp, e);
            return false;
        }
        try {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            try {
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ex) {
                Main.LOG.error("MapStateCacher: Failed to replace {}", file, ex);
                return false;
            }
        }
        return true;
    }

    private static boolean saveCacheFile(String server, String cache) {
        if (unreadableFiles.contains(slotKey(server, cache)))
            return false;
        HashMap<?, ?> perServerCache = getInMemCachePerServer(server, cache);
        if (perServerCache == null)
            return false;
        return writeCacheFile(server, cache, perServerCache, () -> false);
    }

    /** A cache file can come from somebody else: only the classes a cache is made of are loaded from it. */
    private static ObjectInputStream openCache(File file) throws IOException {
        ObjectInputStream in = new ObjectInputStream(new BufferedInputStream(new FileInputStream(file)));
        in.setObjectInputFilter(CACHE_FILTER);
        return in;
    }

    @SuppressWarnings("unchecked")
    private static HashMap<?, ?> createInMemCacheFromFile(String server, String cache) {
        File file = cacheFile(server, cache);
        HashMap<?, ?> loadedCache = null;
        if (file.exists() && file.length() > 0) {
            try (ObjectInputStream ois = openCache(file)) {
                Object obj = ois.readObject();
                if (obj instanceof HashMap<?, ?> map) {
                    loadedCache = map;
                }
            } catch (Exception e) {
                Main.LOG.error("MapStateCacher: Could not read {}; leaving untouched", file, e);
                unreadableFiles.add(slotKey(server, cache));
            }
        }
        switch (cache) {
            case BY_ID -> {
                if (byId == null)
                    byId = new HashMap<>();
                if (loadedCache == null)
                    loadedCache = new HashMap<Integer, MapStateSerializable>();
                byId.put(server, (HashMap<Integer, MapStateSerializable>) loadedCache);
                return loadedCache;
            }
            case BY_NAME -> {
                if (byName == null)
                    byName = new HashMap<>();
                if (loadedCache == null)
                    loadedCache = new HashMap<String, MapStateSerializable>();
                byName.put(server, (HashMap<String, MapStateSerializable>) loadedCache);
                return loadedCache;
            }
            case BY_PLAYER_INV, BY_PLAYER_EC, BY_CONTAINER -> {
                if (bySlot == null)
                    bySlot = new HashMap<>();
                if (loadedCache == null)
                    loadedCache = new HashMap<UUID, List<MapStateSerializable>>();
                bySlot.put(slotKey(server, cache), (HashMap<UUID, List<MapStateSerializable>>) loadedCache);
                return loadedCache;
            }
            default -> throw new IllegalArgumentException("Unknown cache type: " + cache);
        }
    }

    private static void writeNewest(String server, String cache, String key) {
        synchronized (pendingWrites) {
            HashMap<?, ?> newest = pendingWrites.remove(key);
            if (newest != null) {
                writeCacheFile(server, cache, newest, () -> pendingWrites.containsKey(key));
            }
        }
    }

    private static void finishWrites() {
        fileWriter.shutdown();
        try {
            if (!fileWriter.awaitTermination(30, TimeUnit.SECONDS)) {
                Main.LOG.error("MapStateCacher: Timed out waiting for cache flush");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        synchronized (pendingWrites) {
        }
    }

    private static void saveCacheFileInBackground(String server, String cache) {
        String key = slotKey(server, cache);
        if (unreadableFiles.contains(key))
            return;
        HashMap<?, ?> perServerCache = getInMemCachePerServer(server, cache);
        if (perServerCache == null)
            return;
        if (pendingWrites.put(key, new HashMap<>(perServerCache)) != null)
            return;
        try {
            fileWriter.execute(() -> writeNewest(server, cache, key));
        } catch (RejectedExecutionException e) {
            writeNewest(server, cache, key);
        }
    }

    private static Object commonCacheLoad(String cache) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null)
            return null;
        String server = InvUtils.getServerKey();
        Object specificCache = getInMemCacheSpecific(server, cache);
        if (specificCache == null && getInMemCachePerServer(server, cache) == null) {
            if (cacheMode == CacheMode.MEMORY_AND_DISK && !createInMemCacheFromFile(server, cache).isEmpty()) {
                return getInMemCacheSpecific(server, cache);
            }
            switch (cache) {
                case BY_ID -> {
                    if (byId == null)
                        byId = new HashMap<>();
                    byId.put(server, new HashMap<>());
                    return byId.get(server);
                }
                case BY_NAME -> {
                    if (byName == null)
                        byName = new HashMap<>();
                    byName.put(server, new HashMap<>());
                    return byName.get(server);
                }
                case BY_PLAYER_INV, BY_PLAYER_EC, BY_CONTAINER -> {
                    if (bySlot == null)
                        bySlot = new HashMap<>();
                    bySlot.put(slotKey(server, cache), new HashMap<>());
                    UUID key = switch (cache) {
                        case BY_PLAYER_INV -> getIdForPlayer(true);
                        case BY_PLAYER_EC -> getIdForPlayer(false);
                        case BY_CONTAINER -> lastClickedBlockHash;
                        default -> null;
                    };
                    return bySlot.get(slotKey(server, cache)).get(key);
                }
            }
        }
        return specificCache;
    }

    @SuppressWarnings("unchecked")
    public static boolean saveMapStatesByPos(Stream<ItemStack> items, String cache) {
        if (!isAutoCachingAllowed())
            return false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null)
            return false;
        Stream<MapItemSavedData> states = InvUtils.getAllNestedItems(items)
                .sequential()
                .filter(s -> s.is(Items.FILLED_MAP))
                .map(s -> MapItem.getSavedData(s.get(DataComponents.MAP_ID), mc.level));
        if (!cacheUnlocked) {
            states = states.map(s -> s == null || s.locked ? s : null);
        }
        List<MapStateSerializable> serialStates = states.map(MapStateSerializable::fromMapState)
                .collect(Collectors.toCollection(ArrayList::new));
        boolean deleteCache = serialStates.isEmpty() || serialStates.stream().allMatch(Objects::isNull);

        String server = InvUtils.getServerKey();
        HashMap<UUID, List<MapStateSerializable>> bySlotPerServer = (HashMap<UUID, List<MapStateSerializable>>) getInMemCachePerServer(
                server, cache);
        List<MapStateSerializable> oldCache = (List<MapStateSerializable>) getInMemCacheSpecific(server, cache);
        if (oldCache == null) {
            if (deleteCache)
                return false;
            if (bySlotPerServer == null) {
                if (bySlot == null)
                    bySlot = new HashMap<>();
                if (cacheMode == CacheMode.MEMORY_AND_DISK) {
                    bySlotPerServer = (HashMap<UUID, List<MapStateSerializable>>) createInMemCacheFromFile(server,
                            cache);
                } else {
                    bySlotPerServer = new HashMap<>();
                    bySlot.put(slotKey(server, cache), bySlotPerServer);
                }
            }
        } else {
            if (oldCache.size() == serialStates.size()) {
                IntStream.range(0, serialStates.size())
                        .filter(i -> serialStates.get(i) == null)
                        .forEach(i -> serialStates.set(i, oldCache.get(i)));
            }
            if (oldCache.equals(serialStates))
                return false;
        }

        UUID key = switch (cache) {
            case BY_PLAYER_INV -> getIdForPlayer(true);
            case BY_PLAYER_EC -> getIdForPlayer(false);
            case BY_CONTAINER -> lastClickedBlockHash;
            default -> throw new IllegalArgumentException("Unknown cache type: " + cache);
        };
        if (key == null)
            return false;
        if (!deleteCache)
            bySlotPerServer.put(key, serialStates);
        else if (bySlotPerServer != null)
            bySlotPerServer.remove(key);

        if (cacheMode == CacheMode.MEMORY_AND_DISK) {
            saveCacheFileInBackground(server, cache);
        }
        return true;
    }

    @SuppressWarnings("unchecked")
    public static boolean loadMapStatesByPos(List<ItemStack> items, String type) {
        if (!isAutoCachingAllowed())
            return false;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel world = mc.level;
        if (world == null)
            return false;
        List<ItemStack> mapItems = InvUtils.getAllNestedItems(items.stream())
                .filter(s -> s.is(Items.FILLED_MAP))
                .toList();
        if (mapItems.isEmpty() || mapItems.stream().allMatch(s -> MapItem.getSavedData(s, world) != null))
            return false;

        List<MapStateSerializable> loadedCache = (List<MapStateSerializable>) commonCacheLoad(type);
        if (loadedCache == null || mapItems.size() != loadedCache.size())
            return false;

        int statesLoaded = 0;
        for (int i = 0; i < mapItems.size(); ++i) {
            MapStateSerializable entry = loadedCache.get(i);
            if (entry == null)
                continue;
            MapId mapId = mapItems.get(i).get(DataComponents.MAP_ID);
            if (mapId == null || world.getMapData(mapId) != null)
                continue;
            world.overrideMapData(mapId, entry.toMapState());
            ++statesLoaded;
        }
        return statesLoaded > 0;
    }

    @SuppressWarnings("unchecked")
    public static boolean addMapStateById(int id, MapItemSavedData state) {
        if (!isByIdEnabled() || state == null || state.colors == null)
            return false;
        if (!state.locked && !cacheUnlocked)
            return false;
        synchronized (MEM_CACHE_LOCK) {
            HashMap<Integer, MapStateSerializable> cache = (HashMap<Integer, MapStateSerializable>) commonCacheLoad(BY_ID);
            if (cache == null)
                return false;

            MapStateSerializable mss = MapStateSerializable.fromMapState(state);
            MapStateSerializable oldMss = cache.put(id, mss);
            if (mss.equals(oldMss))
                return false;
            if (oldMss != null && oldMss.locked && !MapColorUtils.sameMapExceptForMissingPixels(mss.colors, oldMss.colors)) {
                Main.LOG.warn("MapStateCacher: Different MapStates for same ID {}; skipping cache-by-id", id);
                cacheById = false;
                return false;
            }
            idCacheUpdated = true;
            return true;
        }
    }

    /**
     * Whether this picture really belongs to the map id: the server sent it, or it was cached under this id.
     * Pictures filled in by item name or container position are only a guess.
     */
    @SuppressWarnings("unchecked")
    public static boolean isConfirmedState(MapId mapId, MapItemSavedData state) {
        if (state == null || state.colors == null)
            return false;
        if (!hasCacheMarker(state))
            return true;
        if (mapId == null || !isByIdEnabled())
            return false;
        synchronized (MEM_CACHE_LOCK) {
            HashMap<Integer, MapStateSerializable> cache = (HashMap<Integer, MapStateSerializable>) commonCacheLoad(BY_ID);
            MapStateSerializable cached = cache == null ? null : cache.get(mapId.id());
            return cached != null && Arrays.equals(cached.colors(), state.colors);
        }
    }

    @SuppressWarnings("unchecked")
    public static boolean loadMapStatesById() {
        if (!isByIdEnabled())
            return false;
        HashMap<Integer, MapStateSerializable> cache = (HashMap<Integer, MapStateSerializable>) commonCacheLoad(BY_ID);
        ClientLevel world = Minecraft.getInstance().level;
        if (cache == null || world == null)
            return false;
        for (var e : cache.entrySet()) {
            MapId mapId = new MapId(e.getKey());
            if (world.getMapData(mapId) == null) {
                world.overrideMapData(mapId, e.getValue().toMapState());
            }
        }
        return !cache.isEmpty();
    }

    public static void saveMapStatesByIdToFile() {
        synchronized (MEM_CACHE_LOCK) {
            if (!idCacheUpdated || !isAutoCachingAllowed() || cacheMode != CacheMode.MEMORY_AND_DISK)
                return;
            if (saveCacheFile(InvUtils.getServerKey(), BY_ID)) {
                idCacheUpdated = false;
            }
        }
    }

    @SuppressWarnings("unchecked")
    public static boolean addMapStateByName(ItemStack stack, MapItemSavedData state) {
        if (!isByNameEnabled() || stack == null || !stack.is(Items.FILLED_MAP) || state == null
                || state.colors == null)
            return false;
        if (stack.get(DataComponents.CUSTOM_NAME) == null)
            return false;
        if (!isConfirmedState(stack.get(DataComponents.MAP_ID), state))
            return false;
        if (!state.locked && !cacheUnlocked)
            return false;

        String name = stack.get(DataComponents.CUSTOM_NAME).getString();
        String server = InvUtils.getServerKey();
        HashSet<String> unusable = unusableNames == null ? null : unusableNames.get(server);
        if (unusable != null && unusable.contains(name))
            return false;

        synchronized (MEM_CACHE_LOCK) {
            HashMap<String, MapStateSerializable> cache = (HashMap<String, MapStateSerializable>) commonCacheLoad(BY_NAME);
            if (cache == null)
                return false;

            MapStateSerializable mss = MapStateSerializable.fromMapState(state);
            MapStateSerializable oldMss = cache.get(name);
            if (mss.equals(oldMss))
                return false;
            if (oldMss != null && oldMss.locked) {
                if (unusableNames == null)
                    unusableNames = new HashMap<>();
                unusable = unusableNames.computeIfAbsent(server, k -> new HashSet<>());
                unusable.add(name);
                return false;
            }
            cache.put(name, mss);
            namesCacheUpdated = true;
            return true;
        }
    }

    @SuppressWarnings("unchecked")
    public static boolean loadMapStateByName(ItemStack stack, ClientLevel world) {
        if (!isByNameEnabled() || stack == null || !stack.is(Items.FILLED_MAP) || world == null)
            return false;
        if (stack.get(DataComponents.CUSTOM_NAME) == null)
            return false;
        MapId mapId = stack.get(DataComponents.MAP_ID);
        if (mapId == null || world.getMapData(mapId) != null)
            return false;

        String name = stack.get(DataComponents.CUSTOM_NAME).getString();
        HashSet<String> unusable = unusableNames == null ? null : unusableNames.get(InvUtils.getServerKey());
        if (unusable != null && unusable.contains(name))
            return false;

        HashMap<String, MapStateSerializable> cache = (HashMap<String, MapStateSerializable>) commonCacheLoad(BY_NAME);
        if (cache == null)
            return false;
        MapStateSerializable mss = cache.get(name);
        if (mss == null)
            return false;

        world.overrideMapData(mapId, mss.toMapState());
        return true;
    }

    public static void saveMapStatesByNameToFile() {
        synchronized (MEM_CACHE_LOCK) {
            if (!namesCacheUpdated || !isAutoCachingAllowed() || cacheMode != CacheMode.MEMORY_AND_DISK)
                return;
            if (saveCacheFile(InvUtils.getServerKey(), BY_NAME)) {
                namesCacheUpdated = false;
            }
        }
    }

    public static void saveAllDirty() {
        saveMapStatesByIdToFile();
        saveMapStatesByNameToFile();
    }

    @SuppressWarnings("unchecked")
    private static <K, V> HashMap<K, V> readCacheSnapshotMap(String server, String cache) {
        if (server == null || server.isBlank())
            return new HashMap<>();
        synchronized (MEM_CACHE_LOCK) {
            HashMap<?, ?> inMem = getInMemCachePerServer(server, cache);
            if (inMem != null) {
                return new HashMap<>((Map<K, V>) inMem);
            }
        }
        File file = cacheFile(server, cache);
        if (file.exists() && file.length() > 0) {
            try (ObjectInputStream ois = openCache(file)) {
                Object obj = ois.readObject();
                if (obj instanceof HashMap<?, ?> map) {
                    return new HashMap<>((Map<K, V>) map);
                }
            } catch (Exception e) {
                Main.LOG.warn("MapStateCacher: Could not read snapshot {}", file, e);
            }
        }
        return new HashMap<>();
    }

    public static Map<String, CachedMapRecord> readByNameSnapshot(String server) {
        HashMap<String, MapStateSerializable> raw = readCacheSnapshotMap(server, BY_NAME);
        Map<String, CachedMapRecord> out = new HashMap<>(raw.size());
        for (var entry : raw.entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null) {
                out.put(entry.getKey(), entry.getValue().toRecord());
            }
        }
        return out;
    }

    public static Map<Integer, CachedMapRecord> readByIdSnapshot(String server) {
        HashMap<Integer, MapStateSerializable> raw = readCacheSnapshotMap(server, BY_ID);
        Map<Integer, CachedMapRecord> out = new HashMap<>(raw.size());
        for (var entry : raw.entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null) {
                out.put(entry.getKey(), entry.getValue().toRecord());
            }
        }
        return out;
    }

    public static List<CachedMapRecord> readSlotCacheSnapshot(String server, String cacheType) {
        if (!BY_PLAYER_INV.equals(cacheType) && !BY_PLAYER_EC.equals(cacheType) && !BY_CONTAINER.equals(cacheType)) {
            return Collections.emptyList();
        }
        HashMap<UUID, List<MapStateSerializable>> raw = readCacheSnapshotMap(server, cacheType);
        List<CachedMapRecord> out = new ArrayList<>();
        for (List<MapStateSerializable> list : raw.values()) {
            if (list == null)
                continue;
            for (MapStateSerializable mss : list) {
                if (mss != null) {
                    out.add(mss.toRecord());
                }
            }
        }
        return out;
    }

    public static List<String> listCachedServers() {
        Path root = FileManager.getMapCacheDir();
        if (root == null || !Files.isDirectory(root))
            return Collections.emptyList();
        try (var stream = Files.list(root)) {
            return stream.filter(Files::isDirectory)
                    .map(p -> p.getFileName().toString())
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .toList();
        } catch (IOException e) {
            Main.LOG.error("MapStateCacher: Failed listing cached servers", e);
            return Collections.emptyList();
        }
    }


    public static void deleteFromMemory(String server, Set<Integer> mapIds, Set<String> names, byte[] matchColors) {
        if (server == null || server.isBlank())
            return;
        synchronized (MEM_CACHE_LOCK) {
            if (byId != null && mapIds != null && !mapIds.isEmpty()) {
                HashMap<Integer, MapStateSerializable> idMap = byId.get(server);
                if (idMap != null) {
                    for (Integer mid : mapIds) {
                        idMap.remove(mid);
                    }
                }
            }
            if (byName != null) {
                HashMap<String, MapStateSerializable> nameMap = byName.get(server);
                if (nameMap != null) {
                    if (names != null) {
                        for (String n : names) {
                            nameMap.remove(n);
                        }
                    }
                    if (matchColors != null) {
                        nameMap.entrySet().removeIf(e -> e.getValue() != null
                                && Arrays.equals(e.getValue().colors(), matchColors));
                    }
                }
            }
            if (bySlot != null && matchColors != null) {
                for (String cache : new String[] { BY_PLAYER_INV, BY_PLAYER_EC, BY_CONTAINER }) {
                    HashMap<UUID, List<MapStateSerializable>> slotMap = bySlot.get(slotKey(server, cache));
                    if (slotMap == null)
                        continue;
                    for (List<MapStateSerializable> list : slotMap.values()) {
                        if (list == null)
                            continue;
                        for (int i = 0; i < list.size(); ++i) {
                            MapStateSerializable mss = list.get(i);
                            if (mss != null && Arrays.equals(mss.colors(), matchColors)) {
                                list.set(i, null);
                            }
                        }
                    }
                }
            }
        }
    }


    @SuppressWarnings("unchecked")
    public static boolean addImportedMapState(String name, MapItemSavedData state) {
        if (name == null || name.isBlank() || state == null || state.colors == null)
            return false;
        String server = InvUtils.getServerKey();
        if (server == null || server.isBlank())
            return false;
        synchronized (MEM_CACHE_LOCK) {
            HashMap<String, MapStateSerializable> cache = (HashMap<String, MapStateSerializable>) getInMemCachePerServer(
                    server, BY_NAME);
            if (cache == null) {
                cache = (HashMap<String, MapStateSerializable>) createInMemCacheFromFile(server, BY_NAME);
            }
            MapStateSerializable mss = MapStateSerializable.fromMapState(state);
            if (mss == null)
                return false;
            cache.put(name, mss);
            namesCacheUpdated = true;
            saveCacheFileInBackground(server, BY_NAME);
            return true;
        }
    }
}
