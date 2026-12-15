package com.Plumbiller.publicaddon.mapart.studio;

import com.Plumbiller.publicaddon.mapart.MapFrameSelector;
import com.Plumbiller.publicaddon.mapart.MapGroupUtils;
import com.Plumbiller.publicaddon.mapart.MapRelationUtils;
import com.Plumbiller.publicaddon.mapart.MapRelationUtils.RelatedMapsData;
import com.Plumbiller.publicaddon.mapart.MapStateCacher;
import com.Plumbiller.publicaddon.mapart.MapStateCacher.CachedMapRecord;
import com.Plumbiller.publicaddon.mapart.MapStateTracker;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.ArtworkCluster;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.FrameRef;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.GridCell;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.GroupInfo;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.MapSource;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.StudioMapEntry;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.WallInfo;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.Plumbiller.publicaddon.util.inv.InvUtils;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;


public final class MapStudioCatalog {
    private static final ExecutorService CATALOG_EXECUTOR = Executors.newSingleThreadExecutor(task -> {
        Thread t = new Thread(task, "Plumbiller mapart studio loader");
        t.setDaemon(true);
        return t;
    });

    private static final Pattern BUCKET_STRIP_PATTERN = Pattern.compile(
            "(?:\\b(?:tl|tr|bl|br|ml|mr|mm|tm|bm|nw|ne|sw|se|of|by)\\b|[\\d┌┍┎┏╒╓╔╭⌈⌜⎡⸢┐┑┒┓╕╖╗╮⌉⌝⎤⸣└┕┖┗╘╙╚╰⌊⌞⎣⸤┘┙┚┛╛╜╝╯⌋⌟⎦⸥]+)",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern BUCKET_PUNCT_PATTERN = Pattern.compile("[^\\p{L}\\s]+");

    private record LiveMapInput(MapItemSavedData state, Integer mapId, String name, MapSource source, boolean censored,
            FrameRef frameRef) {
    }

    private record PendingSourceRef(int mapId, String name, MapSource source) {
    }

    private record LiveWorldSnapshot(String currentServer, List<LiveMapInput> liveInputs,
            List<LiveMapInput> frameInputs, List<PendingSourceRef> inventoryRefs,
            Map<Integer, String> observedByMapId,
            Map<UUID, Set<String>> observedByColorsId, WallInfo selectedWall) {
    }

    public final String serverKey;
    public final boolean isCurrentServer;
    public final Map<UUID, StudioMapEntry> byUuid = new LinkedHashMap<>();
    public final List<StudioMapEntry> allEntries = new ArrayList<>();
    public final List<GroupInfo> groups = new ArrayList<>();
    public final List<ArtworkCluster> clusters = new ArrayList<>();
    public final List<WallInfo> walls = new ArrayList<>();

    private MapStudioCatalog(String serverKey, boolean isCurrentServer) {
        this.serverKey = serverKey;
        this.isCurrentServer = isCurrentServer;
    }

    public static CompletableFuture<MapStudioCatalog> buildSnapshotAsync(Minecraft mc, String requestedServer) {
        LiveWorldSnapshot live = captureLiveSnapshot(mc);
        String server = (requestedServer == null || requestedServer.isBlank())
                ? live.currentServer()
                : requestedServer;
        boolean isCurrent = server.equals(live.currentServer());
        return CompletableFuture.supplyAsync(() -> {
            MapStudioCatalog catalog = new MapStudioCatalog(server, isCurrent);
            catalog.scanFromSnapshot(live);
            return catalog;
        }, CATALOG_EXECUTOR);
    }

    public static MapStudioCatalog buildSnapshot(Minecraft mc, String requestedServer) {
        LiveWorldSnapshot live = captureLiveSnapshot(mc);
        String server = (requestedServer == null || requestedServer.isBlank())
                ? live.currentServer()
                : requestedServer;
        boolean isCurrent = server.equals(live.currentServer());
        MapStudioCatalog catalog = new MapStudioCatalog(server, isCurrent);
        catalog.scanFromSnapshot(live);
        return catalog;
    }

    private static LiveWorldSnapshot captureLiveSnapshot(Minecraft mc) {
        String currentServer = InvUtils.getServerKey();
        List<LiveMapInput> liveInputs = new ArrayList<>();
        List<LiveMapInput> frameInputs = new ArrayList<>();
        List<PendingSourceRef> inventoryRefs = new ArrayList<>();
        Map<Integer, String> observedByMapId = MapStateTracker.getObservedNamesByMapIdSnapshot();
        Map<UUID, Set<String>> observedByColorsId = MapStateTracker.getObservedNamesByColorsIdSnapshot();
        if (mc == null || mc.level == null) {
            return new LiveWorldSnapshot(currentServer, liveInputs, frameInputs, inventoryRefs, observedByMapId,
                    observedByColorsId, null);
        }

        Set<Integer> censored = MapGroupUtils.getCensoredMapIdsSnapshot();
        for (int id : MapGroupUtils.getLoadedMapIdsSnapshot()) {
            MapItemSavedData state = mc.level.getMapData(new MapId(id));
            if (state != null) {
                liveInputs.add(new LiveMapInput(state, id, observedByMapId.get(id), MapSource.LIVE_WORLD,
                        censored.contains(id), null));
            }
        }
        for (int id : censored) {
            MapItemSavedData state = mc.level.getMapData(new MapId(id));
            if (state != null) {
                liveInputs.add(new LiveMapInput(state, id, observedByMapId.get(id), MapSource.LIVE_WORLD, true, null));
            }
        }

        if (mc.player != null) {
            int slotIndex = 0;
            for (ItemStack stack : MultiVersionCompat.getMainStacks(mc.player.getInventory())) {
                logIfShulkerDebug(mc, slotIndex, stack);
                captureItemStack(mc, stack, MapSource.INVENTORY, MapSource.NESTED_INVENTORY, liveInputs, inventoryRefs);
                slotIndex++;
            }
            logIfShulkerDebug(mc, 40, mc.player.getOffhandItem());
            captureItemStack(mc, mc.player.getOffhandItem(), MapSource.INVENTORY, MapSource.NESTED_INVENTORY,
                    liveInputs, inventoryRefs);
            AbstractContainerMenu sh = mc.player.containerMenu;
            if (sh != null) {
                captureItemStack(mc, sh.getCarried(), MapSource.INVENTORY, MapSource.NESTED_INVENTORY, liveInputs,
                        inventoryRefs);
                if (sh.containerId != 0) {
                    int containerSlots = Math.max(0, sh.slots.size() - 36);
                    for (int i = 0; i < containerSlots; ++i) {
                        captureItemStack(mc, sh.slots.get(i).getItem(), MapSource.OPEN_CONTAINER,
                                MapSource.OPEN_CONTAINER, liveInputs, inventoryRefs);
                    }
                }
            }
        }

        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof ItemFrame ife))
                continue;
            ItemStack stack = ife.getItem();
            if (stack == null || !stack.is(Items.FILLED_MAP))
                continue;
            MapId mapId = stack.get(DataComponents.MAP_ID);
            if (mapId == null)
                continue;
            MapItemSavedData state = MapItem.getSavedData(mapId, mc.level);
            if (state == null && MapStateCacher.loadMapStateByName(stack, mc.level)) {
                state = MapItem.getSavedData(mapId, mc.level);
            }
            if (state == null)
                continue;
            Component custom = stack.get(DataComponents.CUSTOM_NAME);
            FrameRef ref = new FrameRef(ife.blockPosition(), ife.getNearestViewDirection(), ife.getRotation());
            frameInputs.add(new LiveMapInput(state, mapId.id(), custom == null ? null : custom.getString(),
                    MapSource.ITEM_FRAME, false, ref));
        }

        WallInfo selectedWall = MapFrameSelector.extractWallInfo(mc);
        return new LiveWorldSnapshot(currentServer, liveInputs, frameInputs, inventoryRefs, observedByMapId,
                observedByColorsId, selectedWall);
    }

    private static void logIfShulkerDebug(Minecraft mc, int invSlot, ItemStack stack) {
        if (stack == null || stack.isEmpty())
            return;
        if (!(stack.getItem() instanceof net.minecraft.world.item.BlockItem bi
                && bi.getBlock() instanceof net.minecraft.world.level.block.ShulkerBoxBlock)) {
            return;
        }
        var container = stack.get(DataComponents.CONTAINER);
        String sName = stack.getHoverName().getString();
        if (container == null) {
            com.Plumbiller.publicaddon.Main.LOG.info(
                    "[StudioInvDebug] InvSlot {} shulker='{}': CONTAINER component is NULL", invSlot, sName);
            return;
        }
        List<ItemStack> direct = InvUtils.containerNonEmptyItems(container).toList();
        int bundles = 0;
        int directMaps = 0;
        int totalBundleItems = 0;
        int totalBundleMaps = 0;
        StringBuilder bundleSizes = new StringBuilder();
        for (ItemStack inner : direct) {
            var bc = inner.get(DataComponents.BUNDLE_CONTENTS);
            if (bc != null) {
                bundles++;
                int bCount = bc.size();
                totalBundleItems += bCount;
                int bMaps = (int) InvUtils.bundleItems(bc).filter(s -> s.is(Items.FILLED_MAP)).count();
                totalBundleMaps += bMaps;
                if (bundles <= 8) {
                    if (!bundleSizes.isEmpty())
                        bundleSizes.append(", ");
                    bundleSizes.append(bMaps).append("/").append(bCount);
                }
            } else if (inner.is(Items.FILLED_MAP)) {
                directMaps++;
            }
        }
        com.Plumbiller.publicaddon.Main.LOG.info(
                "[StudioInvDebug] InvSlot {} shulker='{}': directItems={}, bundles={}, directMaps={}, bundleMaps={} (totalBundleItems={}, firstBundles=[{}])",
                invSlot, sName, direct.size(), bundles, directMaps, totalBundleMaps, totalBundleItems, bundleSizes);
    }

    private static void captureItemStack(Minecraft mc, ItemStack root, MapSource directSource,
            MapSource nestedSource, List<LiveMapInput> out, List<PendingSourceRef> pendingRefs) {
        if (root == null || root.isEmpty())
            return;
        if (root.is(Items.FILLED_MAP)) {
            captureSingleStack(mc, root, directSource, out, pendingRefs);
            return;
        }
        InvUtils.getAllNestedItems(root)
                .filter(s -> s.is(Items.FILLED_MAP))
                .forEach(s -> captureSingleStack(mc, s, nestedSource, out, pendingRefs));
    }

    private static void captureSingleStack(Minecraft mc, ItemStack stack, MapSource source,
            List<LiveMapInput> out, List<PendingSourceRef> pendingRefs) {
        MapId mapId = stack.get(DataComponents.MAP_ID);
        if (mapId == null)
            return;
        Component custom = stack.get(DataComponents.CUSTOM_NAME);
        String customName = custom == null ? null : custom.getString();
        pendingRefs.add(new PendingSourceRef(mapId.id(), customName, source));

        MapItemSavedData state = MapItem.getSavedData(mapId, mc.level);
        if (state == null && MapStateCacher.loadMapStateByName(stack, mc.level)) {
            state = MapItem.getSavedData(mapId, mc.level);
        }
        if (state != null) {
            out.add(new LiveMapInput(state, mapId.id(), customName, source, false, null));
        }
    }

    private void scanFromSnapshot(LiveWorldSnapshot live) {
        if (isCurrentServer) {
            for (LiveMapInput in : live.liveInputs()) {
                StudioMapEntry e = registerState(in.state(), in.mapId(), in.name(), in.source(), true);
                if (e != null && in.censored()) {
                    e.isCensored = true;
                }
            }
            for (LiveMapInput in : live.frameInputs()) {
                StudioMapEntry e = registerState(in.state(), in.mapId(), in.name(), MapSource.ITEM_FRAME, true);
                if (e != null && in.frameRef() != null) {
                    e.itemFrames.add(in.frameRef());
                }
            }
            buildWalls(live.frameInputs());
            if (live.selectedWall() != null) {
                walls.addFirst(live.selectedWall());
            }
        }
        scanCaches();
        if (isCurrentServer) {
            Map<Integer, List<StudioMapEntry>> byMapId = new HashMap<>();
            Map<String, List<StudioMapEntry>> byName = new HashMap<>();
            for (StudioMapEntry entry : byUuid.values()) {
                Set<String> byColor = live.observedByColorsId().get(entry.colorsId);
                if (byColor != null) {
                    entry.knownNames.addAll(byColor);
                }
                for (Integer mid : entry.knownMapIds) {
                    String byIdName = live.observedByMapId().get(mid);
                    if (byIdName != null && !byIdName.isBlank()) {
                        entry.knownNames.add(byIdName);
                    }
                    byMapId.computeIfAbsent(mid, k -> new ArrayList<>()).add(entry);
                }
                for (String nm : entry.knownNames) {
                    if (nm != null && !nm.isBlank()) {
                        byName.computeIfAbsent(nm, k -> new ArrayList<>()).add(entry);
                    }
                }
            }
            // Tag maps currently inside player inventory / bundles / shulkers / open container
            // even when the server hasn't sent their live MapItemSavedData yet (loaded from disk cache).
            int matchedById = 0;
            int matchedByName = 0;
            int unmatched = 0;
            for (PendingSourceRef ref : live.inventoryRefs()) {
                List<StudioMapEntry> matched = byMapId.get(ref.mapId());
                if (matched != null && !matched.isEmpty()) {
                    matchedById++;
                } else if (ref.name() != null && !ref.name().isBlank()) {
                    matched = byName.get(ref.name());
                    if (matched != null && !matched.isEmpty()) {
                        matchedByName++;
                    }
                }
                if (matched != null && !matched.isEmpty()) {
                    for (StudioMapEntry entry : matched) {
                        entry.sources.add(ref.source());
                        entry.knownMapIds.add(ref.mapId());
                        if (ref.name() != null && !ref.name().isBlank()) {
                            entry.knownNames.add(ref.name());
                        }
                    }
                } else {
                    unmatched++;
                    if (unmatched <= 10) {
                        com.Plumbiller.publicaddon.Main.LOG.info(
                                "[StudioInvDebug] Unmatched inventory ref: mapId=#{} name='{}' source={} (no live state & not in disk cache)",
                                ref.mapId(), ref.name() == null ? "" : ref.name(), ref.source());
                    }
                }
            }
            com.Plumbiller.publicaddon.Main.LOG.info(
                    "[StudioInvDebug] Catalog inventoryRefs total={} -> matchedById={}, matchedByName={}, unmatched={} (catalog total entries={})",
                    live.inventoryRefs().size(), matchedById, matchedByName, unmatched, byUuid.size());
        }
        allEntries.addAll(byUuid.values());
        allEntries.sort(Comparator.comparing(StudioMapEntry::getPrimaryName, String.CASE_INSENSITIVE_ORDER));
        scanGroups();
        buildArtworkClusters();
    }

    public void removeEntry(UUID colorsId) {
        if (colorsId == null)
            return;
        StudioMapEntry removed = byUuid.remove(colorsId);
        allEntries.removeIf(e -> colorsId.equals(e.colorsId));
        if (removed != null) {
            clusters.removeIf(c -> c.entries().stream().allMatch(m -> colorsId.equals(m.colorsId)));
            for (int i = 0; i < clusters.size(); ++i) {
                ArtworkCluster c = clusters.get(i);
                if (c.entries().stream().anyMatch(m -> colorsId.equals(m.colorsId))) {
                    List<StudioMapEntry> remaining = c.entries().stream()
                            .filter(m -> !colorsId.equals(m.colorsId))
                            .toList();
                    clusters.set(i, new ArtworkCluster(c.title(), remaining));
                }
            }
            clusters.removeIf(c -> c.entries().size() < 2);
        }
    }

    private static UUID computeColorsIdThreadSafe(MapItemSavedData state) {
        if (state == null || state.colors == null)
            return null;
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
        return new UUID(InvUtils.setLsb(uuid.getMostSignificantBits(), state.locked), uuid.getLeastSignificantBits());
    }

    private StudioMapEntry registerState(MapItemSavedData state, Integer mapId, String name, MapSource source,
            boolean liveState) {
        if (state == null || state.colors == null || state.colors.length != 128 * 128)
            return null;
        UUID id = computeColorsIdThreadSafe(state);
        if (id == null || MapStudioSession.isDeleted(id))
            return null;

        StudioMapEntry entry = byUuid.get(id);
        boolean cachedPlaceholder = MapStateCacher.hasCacheMarker(state);
        if (entry == null) {
            entry = new StudioMapEntry(id, state);
            byUuid.put(id, entry);
        } else if (liveState && (!entry.hasLiveState || (entry.isCachedPlaceholder && !cachedPlaceholder))) {
            entry.state = state;
            entry.refreshFlags();
        }
        if (liveState) {
            entry.hasLiveState = true;
        }
        entry.isCachedPlaceholder |= cachedPlaceholder;
        if (cachedPlaceholder && source == MapSource.LIVE_WORLD) {
            entry.isCensored = true;
        }
        if (mapId != null) {
            entry.knownMapIds.add(mapId);
        }
        if (name != null && !name.isBlank()) {
            entry.knownNames.add(name);
        }
        if (source != null) {
            entry.sources.add(source);
        }
        return entry;
    }

    private void buildWalls(List<LiveMapInput> frames) {
        record WallPlane(Direction facing, int axisCoord) {
        }
        Map<WallPlane, Map<BlockPos, LiveMapInput>> planes = new LinkedHashMap<>();
        for (LiveMapInput in : frames) {
            if (in.frameRef() == null)
                continue;
            Direction facing = in.frameRef().facing();
            BlockPos bp = in.frameRef().pos();
            WallPlane wp = new WallPlane(facing, bp.get(facing.getAxis()));
            planes.computeIfAbsent(wp, k -> new HashMap<>()).putIfAbsent(bp, in);
        }
        for (var planeEntry : planes.entrySet()) {
            Direction facing = planeEntry.getKey().facing();
            Map<BlockPos, LiveMapInput> remaining = new HashMap<>(planeEntry.getValue());
            while (!remaining.isEmpty()) {
                BlockPos seed = remaining.keySet().iterator().next();
                List<BlockPos> component = collectConnected(remaining, facing.getAxis(), seed);
                component.forEach(remaining::remove);

                int minX = component.stream().mapToInt(BlockPos::getX).min().orElse(0);
                int maxX = component.stream().mapToInt(BlockPos::getX).max().orElse(0);
                int minY = component.stream().mapToInt(BlockPos::getY).min().orElse(0);
                int maxY = component.stream().mapToInt(BlockPos::getY).max().orElse(0);
                int minZ = component.stream().mapToInt(BlockPos::getZ).min().orElse(0);
                int maxZ = component.stream().mapToInt(BlockPos::getZ).max().orElse(0);

                List<BlockPos> ordered = new ArrayList<>();
                int w;
                switch (facing) {
                    case UP -> {
                        w = 1 + maxX - minX;
                        for (int z = minZ; z <= maxZ; ++z)
                            for (int x = minX; x <= maxX; ++x)
                                ordered.add(new BlockPos(x, minY, z));
                    }
                    case DOWN -> {
                        w = 1 + maxX - minX;
                        for (int z = maxZ; z >= minZ; --z)
                            for (int x = minX; x <= maxX; ++x)
                                ordered.add(new BlockPos(x, minY, z));
                    }
                    case NORTH -> {
                        w = 1 + maxX - minX;
                        for (int y = maxY; y >= minY; --y)
                            for (int x = maxX; x >= minX; --x)
                                ordered.add(new BlockPos(x, y, minZ));
                    }
                    case SOUTH -> {
                        w = 1 + maxX - minX;
                        for (int y = maxY; y >= minY; --y)
                            for (int x = minX; x <= maxX; ++x)
                                ordered.add(new BlockPos(x, y, minZ));
                    }
                    case EAST -> {
                        w = 1 + maxZ - minZ;
                        for (int y = maxY; y >= minY; --y)
                            for (int z = maxZ; z >= minZ; --z)
                                ordered.add(new BlockPos(minX, y, z));
                    }
                    case WEST -> {
                        w = 1 + maxZ - minZ;
                        for (int y = maxY; y >= minY; --y)
                            for (int z = minZ; z <= maxZ; ++z)
                                ordered.add(new BlockPos(minX, y, z));
                    }
                    default -> {
                        continue;
                    }
                }
                int h = ordered.size() / Math.max(1, w);
                List<GridCell> cells = new ArrayList<>(ordered.size());
                String firstName = null;
                for (BlockPos bp : ordered) {
                    LiveMapInput in = planeEntry.getValue().get(bp);
                    if (in == null || in.frameRef() == null) {
                        cells.add(null);
                        continue;
                    }
                    UUID cid = computeColorsIdThreadSafe(in.state());
                    if (firstName == null && in.name() != null) {
                        firstName = in.name();
                    }
                    cells.add(cid == null ? null
                            : new GridCell(cid, in.frameRef().rotation() % 4, in.name(), in.mapId()));
                }
                String title = firstName != null ? firstName : ("Wall " + facing.name());
                walls.add(new WallInfo(
                        String.format("%s (%dx%d)", title, w, h),
                        facing, w, h, ordered, cells));
            }
        }
    }

    private static List<BlockPos> collectConnected(Map<BlockPos, LiveMapInput> lookup, Axis axis, BlockPos seed) {
        List<BlockPos> result = new ArrayList<>();
        HashSet<BlockPos> visited = new HashSet<>();
        List<BlockPos> queue = new ArrayList<>();
        visited.add(seed);
        queue.add(seed);
        for (int i = 0; i < queue.size(); ++i) {
            BlockPos pos = queue.get(i);
            result.add(pos);
            for (Direction d : Direction.values()) {
                if (d.getAxis() == axis)
                    continue;
                BlockPos next = pos.relative(d);
                if (lookup.containsKey(next) && visited.add(next)) {
                    queue.add(next);
                }
            }
        }
        return result;
    }

    private void scanCaches() {
        Map<String, CachedMapRecord> byName = MapStateCacher.readByNameSnapshot(serverKey);
        for (var e : byName.entrySet()) {
            registerState(e.getValue().state(), null, e.getKey(), MapSource.CACHE_BY_NAME, false);
        }

        Map<Integer, CachedMapRecord> byId = MapStateCacher.readByIdSnapshot(serverKey);
        for (var e : byId.entrySet()) {
            registerState(e.getValue().state(), e.getKey(), null, MapSource.CACHE_BY_ID, false);
        }

        for (CachedMapRecord rec : MapStateCacher.readSlotCacheSnapshot(serverKey, MapStateCacher.BY_PLAYER_EC)) {
            registerState(rec.state(), null, null, MapSource.CACHE_EC, false);
        }
        for (CachedMapRecord rec : MapStateCacher.readSlotCacheSnapshot(serverKey, MapStateCacher.BY_PLAYER_INV)) {
            registerState(rec.state(), null, null, MapSource.CACHE_INV_SLOTS, false);
        }
        for (CachedMapRecord rec : MapStateCacher.readSlotCacheSnapshot(serverKey, MapStateCacher.BY_CONTAINER)) {
            registerState(rec.state(), null, null, MapSource.CACHE_CONTAINERS, false);
        }
    }

    private void scanGroups() {
        for (String groupName : MapGroupUtils.listSavedGroupNames()) {
            byte[] bytes = MapGroupUtils.loadGroupBytes(groupName);
            Set<UUID> uuids;
            if (bytes != null && bytes.length == 0) {
                uuids = Set.of();
            } else {
                HashSet<UUID> decoded = MapGroupUtils.decodeGroupBytes(bytes);
                if (decoded == null)
                    continue;
                uuids = decoded;
            }
            List<StudioMapEntry> resolved = new ArrayList<>();
            List<UUID> missing = new ArrayList<>();
            for (UUID u : uuids) {
                StudioMapEntry match = findEntryForGroupUuid(u);
                if (match != null) {
                    resolved.add(match);
                    match.memberOfGroups.add(groupName);
                } else {
                    missing.add(u);
                }
            }
            groups.add(new GroupInfo(groupName, uuids, resolved, missing));
        }
    }

    public StudioMapEntry findEntryForGroupUuid(UUID uuid) {
        if (uuid == null)
            return null;
        StudioMapEntry exact = byUuid.get(uuid);
        if (exact != null)
            return exact;
        if (MapGroupUtils.getUnlockedHandling() != MapGroupUtils.UnlockedMapHandling.UNIQUE) {
            UUID toggled = new UUID(InvUtils.toggleLsb(uuid.getMostSignificantBits()), uuid.getLeastSignificantBits());
            return byUuid.get(toggled);
        }
        return null;
    }

    private static String coarseClusterKey(String name) {
        String stripped = MapRelationUtils.removeByArtist(name);
        String noPos = BUCKET_STRIP_PATTERN.matcher(stripped).replaceAll(" ");
        String clean = BUCKET_PUNCT_PATTERN.matcher(noPos).replaceAll(" ").toLowerCase(Locale.ROOT).trim();
        if (clean.isEmpty())
            return stripped.toLowerCase(Locale.ROOT).trim();
        String[] words = clean.split("\\s+");
        StringBuilder key = new StringBuilder();
        for (String w : words) {
            if (w.length() <= 1)
                continue;
            if (key.length() > 0)
                key.append(' ');
            key.append(w);
        }
        return key.length() > 0 ? key.toString() : clean;
    }

    private void buildArtworkClusters() {
        // A picture used by several artworks (e.g. a plain black tile) is one entry with a name from each of them,
        // so it joins the bucket of every artwork it is named for, not just the one of its first name.
        record NamedEntry(StudioMapEntry entry, String name) {
        }
        Map<String, Map<UUID, NamedEntry>> buckets = new LinkedHashMap<>();
        for (StudioMapEntry e : allEntries) {
            for (String name : e.knownNames) {
                if (name == null || name.isBlank())
                    continue;
                buckets.computeIfAbsent(coarseClusterKey(name), k -> new LinkedHashMap<>())
                        .putIfAbsent(e.colorsId, new NamedEntry(e, name));
            }
        }

        for (Map<UUID, NamedEntry> byId : buckets.values()) {
            List<NamedEntry> bucket = new ArrayList<>(byId.values());
            if (bucket.size() < 2)
                continue;
            List<ItemStack> syntheticStacks = new ArrayList<>(bucket.size());
            for (NamedEntry e : bucket) {
                ItemStack st = new ItemStack(Items.FILLED_MAP);
                st.set(DataComponents.CUSTOM_NAME, Component.literal(e.name()));
                syntheticStacks.add(st);
            }

            boolean[] used = new boolean[bucket.size()];
            for (int i = 0; i < bucket.size(); ++i) {
                if (used[i])
                    continue;
                String sourceName = bucket.get(i).name();
                RelatedMapsData rel = MapRelationUtils.getRelatedMapsByName(syntheticStacks, sourceName, 1, null, null);
                List<Integer> matchedIndices = new ArrayList<>();
                for (int idx : rel.slots()) {
                    if (!used[idx]) {
                        matchedIndices.add(idx);
                    }
                }
                if (matchedIndices.size() > 1 && rel.prefixLen() != -1) {
                    List<StudioMapEntry> group = new ArrayList<>(matchedIndices.size());
                    for (int idx : matchedIndices) {
                        used[idx] = true;
                        group.add(bucket.get(idx).entry());
                    }
                    String title = MapRelationUtils.getCleanedName(sourceName, rel, false, true);
                    if (title == null || title.isBlank()) {
                        title = MapRelationUtils.removeByArtist(sourceName);
                    }
                    clusters.add(new ArtworkCluster(title, group));
                }
            }
        }
        clusters.sort(Comparator.comparing(ArtworkCluster::title, String.CASE_INSENSITIVE_ORDER));
    }
}
