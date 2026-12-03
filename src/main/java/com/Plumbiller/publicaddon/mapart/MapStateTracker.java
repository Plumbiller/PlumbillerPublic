package com.Plumbiller.publicaddon.mapart;

import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.Plumbiller.publicaddon.util.inv.InvUtils;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.client.gui.screens.inventory.CartographyTableScreen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.Vec3;

public final class MapStateTracker {
    public enum FrameHighlight {
        INV_OR_NESTED_INV,
        NOT_IN_CURR_GROUP,
        CENSORED,
        MULTI_HUNG,
        UNLOCKED_OR_UNNAMED
    }

    private record Xyzd(int x, int y, int z, int d, int w) {
    }

    private record ScannedFrame(ItemStack stack, MapId mapId, MapItemSavedData state, boolean tracked, UUID colorsId) {
    }

    private static final HashSet<String> seenMapNames = new HashSet<>();
    private static final HashMap<Integer, String> observedNamesByMapId = new HashMap<>();
    private static final HashMap<UUID, LinkedHashSet<String>> observedNamesByColorsId = new HashMap<>();

    private static final HashSet<UUID> inventoryMapGroup = new HashSet<>();
    private static final HashSet<UUID> nestedInventoryMapGroup = new HashSet<>();
    private static volatile ItemStack currentlyBeingPlacedIntoItemFrame;
    private static UUID currentlyBeingPlacedColorsId;
    private static ItemFrame currentlyBeingPlacedTarget;
    private static int slotUsedForCurrentlyBeingPlacedItem;
    private static int placementWaitTicks;
    private static int mapsInInvHash;

    private static final HashSet<UUID> duplicatesInContainer = new HashSet<>();
    private static final HashSet<UUID> inContainerAndInInv = new HashSet<>();
    private static int mapsInContainerRevision;
    private static int lastContainerStateHash = -1;
    private static int lastContainerSlotHash;
    private static AbstractContainerMenu lastContainerMenu;
    private static boolean hasNestedContainerMaps;
    private static final List<ItemStack> containerMapItems = new ArrayList<>();
    private static MutableComponent customContainerTitle;

    private static final HashMap<Xyzd, UUID> hangLocsReverse = new HashMap<>();
    private static final HashMap<UUID, HashSet<Xyzd>> iFrameMapGroup = new HashMap<>();
    private static final Int2ObjectOpenHashMap<ScannedFrame> scannedFrames = new Int2ObjectOpenHashMap<>();
    private static final HashMap<Integer, FrameHighlight> highlightedIFrames = new HashMap<>();
    private static final HashMap<Integer, Boolean> hasLabelCache = new HashMap<>();
    private static final HashMap<Integer, Component> displayNameCache = new HashMap<>();
    private static ClientLevel lastFrameWorld;
    private static int lastFrameGroupInvHash;
    private static int numLoadedIfes;

    private static long lastNewMapNotify;
    private static int lastNewMapIfeId;
    private static long lastNewMapColorsId;

    private MapStateTracker() {
    }

    public static void addSeenMapName(String name) {
        if (name != null && !name.isEmpty())
            seenMapNames.add(name);
    }

    public static void collectSeenMapNames(ItemStack stack) {
        if (stack == null || stack.isEmpty())
            return;
        if (stack.is(Items.FILLED_MAP)) {
            Component name = stack.get(DataComponents.CUSTOM_NAME);
            if (name != null) {
                String nameStr = name.getString();
                addSeenMapName(nameStr);
                MapId mapId = stack.get(DataComponents.MAP_ID);
                if (mapId != null && nameStr != null && !nameStr.isEmpty()) {
                    synchronized (observedNamesByMapId) {
                        observedNamesByMapId.put(mapId.id(), nameStr);
                    }
                }
            }
        } else {
            BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
            if (bundle != null) {
                InvUtils.getAllNestedItems(InvUtils.bundleItems(bundle))
                        .forEach(MapStateTracker::collectSeenMapNames);
            } else {
                ItemContainerContents container = stack.get(DataComponents.CONTAINER);
                if (container != null) {
                    InvUtils.getAllNestedItems(InvUtils.containerNonEmptyItems(container))
                            .forEach(MapStateTracker::collectSeenMapNames);
                }
            }
        }
    }

    public static void recordObservedMap(ItemStack stack, MapItemSavedData state) {
        if (stack == null || stack.isEmpty() || !stack.is(Items.FILLED_MAP))
            return;
        Component name = stack.get(DataComponents.CUSTOM_NAME);
        if (name == null)
            return;
        String nameStr = name.getString();
        if (nameStr == null || nameStr.isEmpty())
            return;
        addSeenMapName(nameStr);
        MapId mapId = stack.get(DataComponents.MAP_ID);
        if (mapId != null) {
            synchronized (observedNamesByMapId) {
                observedNamesByMapId.put(mapId.id(), nameStr);
            }
        }
        if (state != null && state.colors != null && !MapStateCacher.hasCacheMarker(state)) {
            UUID colorsId = MapGroupUtils.getIdForMapState(state, false);
            if (colorsId != null) {
                synchronized (observedNamesByColorsId) {
                    observedNamesByColorsId.computeIfAbsent(colorsId, k -> new LinkedHashSet<>()).add(nameStr);
                }
            }
        }
    }

    public static Map<Integer, String> getObservedNamesByMapIdSnapshot() {
        synchronized (observedNamesByMapId) {
            return new HashMap<>(observedNamesByMapId);
        }
    }

    public static Map<UUID, Set<String>> getObservedNamesByColorsIdSnapshot() {
        synchronized (observedNamesByColorsId) {
            Map<UUID, Set<String>> out = new HashMap<>(observedNamesByColorsId.size());
            for (var e : observedNamesByColorsId.entrySet()) {
                out.put(e.getKey(), Set.copyOf(e.getValue()));
            }
            return out;
        }
    }

    public static void forgetMap(UUID colorsId, Set<Integer> mapIds, Set<String> names) {
        if (mapIds != null && !mapIds.isEmpty()) {
            synchronized (observedNamesByMapId) {
                for (Integer mid : mapIds) {
                    observedNamesByMapId.remove(mid);
                }
            }
        }
        if (colorsId != null) {
            UUID toggled = new UUID(InvUtils.toggleLsb(colorsId.getMostSignificantBits()),
                    colorsId.getLeastSignificantBits());
            synchronized (observedNamesByColorsId) {
                observedNamesByColorsId.remove(colorsId);
                observedNamesByColorsId.remove(toggled);
            }
            inventoryMapGroup.remove(colorsId);
            inventoryMapGroup.remove(toggled);
            nestedInventoryMapGroup.remove(colorsId);
            nestedInventoryMapGroup.remove(toggled);
            duplicatesInContainer.remove(colorsId);
            inContainerAndInInv.remove(colorsId);
        }
        if (names != null && !names.isEmpty()) {
            seenMapNames.removeAll(names);
        }
    }

    public static Set<String> getSeenMapNames() {
        return Set.copyOf(seenMapNames);
    }

    public static void clearSessionState() {
        seenMapNames.clear();
        synchronized (observedNamesByMapId) {
            observedNamesByMapId.clear();
        }
        synchronized (observedNamesByColorsId) {
            observedNamesByColorsId.clear();
        }
        inventoryMapGroup.clear();
        nestedInventoryMapGroup.clear();
        currentlyBeingPlacedIntoItemFrame = null;
        duplicatesInContainer.clear();
        inContainerAndInInv.clear();
        customContainerTitle = null;
        hangLocsReverse.clear();
        iFrameMapGroup.clear();
        scannedFrames.clear();
        highlightedIFrames.clear();
        hasLabelCache.clear();
        displayNameCache.clear();
        lastFrameWorld = null;
        MapGroupUtils.forgetSessionIds();
    }

    public static int getMapsInInvHash() {
        return mapsInInvHash;
    }

    public static int getMapsInContainerRevision() {
        return mapsInContainerRevision;
    }

    public static boolean isInInventory(UUID colorsId) {
        return colorsId != null && inventoryMapGroup.contains(colorsId);
    }

    public static boolean isNestedInInventory(UUID colorsId) {
        return colorsId != null && nestedInventoryMapGroup.contains(colorsId);
    }

    public static boolean hasDuplicateInContainer(UUID colorsId) {
        return colorsId != null && duplicatesInContainer.contains(colorsId);
    }

    public static boolean isInInvAndContainer(UUID colorsId) {
        return colorsId != null && inContainerAndInInv.contains(colorsId);
    }

    public static MutableComponent getCustomContainerTitle() {
        return customContainerTitle;
    }

    public static boolean isCensored(MapItemSavedData state) {
        if (!MapStateCacher.hasCacheMarker(state))
            return false;
        UUID colorsId = MapGroupUtils.getIdForMapState(state);
        return isInInventory(colorsId) || isInItemFrame(colorsId);
    }

    public static boolean hasCurrentlyBeingPlacedMapArt() {
        return currentlyBeingPlacedIntoItemFrame != null;
    }

    public static void setCurrentlyBeingPlacedMapArt(ItemStack stack, int slot, ItemFrame target) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null)
            return;
        MapItemSavedData state = MapItem.getSavedData(stack, mc.level);
        currentlyBeingPlacedColorsId = state == null ? null : MapGroupUtils.getIdForMapState(state);
        currentlyBeingPlacedIntoItemFrame = stack.copy();
        currentlyBeingPlacedTarget = target;
        slotUsedForCurrentlyBeingPlacedItem = slot;
        placementWaitTicks = 0;
    }

    private static boolean isPlacingMap(ItemStack stack, Level world) {
        if (currentlyBeingPlacedIntoItemFrame == null)
            return false;
        MapId mapId = stack.get(DataComponents.MAP_ID);
        if (mapId != null && mapId.equals(currentlyBeingPlacedIntoItemFrame.get(DataComponents.MAP_ID)))
            return true;
        MapItemSavedData state = MapItem.getSavedData(stack, world);
        return state != null && Objects.equals(MapGroupUtils.getIdForMapState(state), currentlyBeingPlacedColorsId);
    }

    public static boolean isHungMultiplePlaces(UUID colorsId) {
        HashSet<Xyzd> locs = iFrameMapGroup.get(colorsId);
        return locs != null && locs.size() > 1;
    }

    public static boolean isInItemFrame(UUID colorsId) {
        HashSet<Xyzd> locs = iFrameMapGroup.get(colorsId);
        return locs != null && !locs.isEmpty();
    }

    public static boolean mixedOnDisplayAndNotOnDisplay(List<UUID> colorIds) {
        return !iFrameMapGroup.isEmpty()
                && colorIds.stream().anyMatch(MapStateTracker::isInItemFrame)
                && colorIds.stream().anyMatch(Predicate.not(MapStateTracker::isInItemFrame));
    }

    public static FrameHighlight getFrameHighlight(int entityId) {
        return highlightedIFrames.get(entityId);
    }

    public static Boolean getCachedHasLabel(int entityId) {
        return hasLabelCache.get(entityId);
    }

    public static void putCachedHasLabel(int entityId, Boolean val) {
        hasLabelCache.put(entityId, val);
    }

    public static Component getCachedDisplayName(int entityId) {
        return displayNameCache.get(entityId);
    }

    public static void putCachedDisplayName(int entityId, Component text) {
        displayNameCache.put(entityId, text);
    }

    public static void invalidateHighlightCaches() {
        highlightedIFrames.clear();
        hasLabelCache.clear();
        displayNameCache.clear();
        lastFrameGroupInvHash = 0;
        lastContainerStateHash = -1;
    }

    public static void tickInventory(Minecraft mc, boolean includeBundlesInInv) {
        Player player = mc.player;
        if (player == null || mc.level == null || !player.isAlive()) {
            currentlyBeingPlacedIntoItemFrame = null;
            return;
        }

        MapItemSavedData heldState = MapItem.getSavedData(player.getMainHandItem(), mc.level);
        if (heldState != null && !heldState.locked) {
            MapGroupUtils.getIdForMapState(heldState, true);
        }

        if (currentlyBeingPlacedIntoItemFrame != null) {
            ItemStack slotStack = player.getInventory().getItem(slotUsedForCurrentlyBeingPlacedItem);
            if (++placementWaitTicks > 60
                    || slotStack.getCount() != currentlyBeingPlacedIntoItemFrame.getCount()
                    || !isPlacingMap(slotStack, mc.level)) {
                currentlyBeingPlacedIntoItemFrame = null;
            }
        }

        inventoryMapGroup.clear();
        nestedInventoryMapGroup.clear();
        AbstractContainerMenu sh = player.containerMenu;
        int placingSlot = currentlyBeingPlacedIntoItemFrame != null
                && currentlyBeingPlacedIntoItemFrame.getCount() == 1
                && !player.getAbilities().instabuild
                && currentlyBeingPlacedTarget != null
                && isPlacingMap(currentlyBeingPlacedTarget.getItem(), mc.level)
                        ? slotUsedForCurrentlyBeingPlacedItem
                        : -1;

        for (int i = 0; i < 41; ++i) {
            if (i == placingSlot)
                continue;
            ItemStack stack = player.getInventory().getItem(i);
            addInvStackIds(stack, mc.level, includeBundlesInInv);
            collectSeenMapNames(stack);
        }
        if (sh != null) {
            addInvStackIds(sh.getCarried(), mc.level, includeBundlesInInv);
        }

        int syncId = sh == null ? 0 : sh.containerId;
        mapsInInvHash = syncId + inventoryMapGroup.hashCode() + nestedInventoryMapGroup.hashCode();
    }

    private static void addInvStackIds(ItemStack stack, ClientLevel world, boolean includeBundles) {
        if (stack == null || stack.isEmpty())
            return;
        if (stack.is(Items.FILLED_MAP)) {
            MapId mapId = stack.get(DataComponents.MAP_ID);
            if (mapId == null)
                return;
            MapItemSavedData state = world.getMapData(mapId);
            if (state == null && MapStateCacher.loadMapStateByName(stack, world)) {
                state = world.getMapData(mapId);
            }
            if (state != null) {
                MapGroupUtils.markMapAvailable(mapId.id());
                MapGroupUtils.markIfCensored(mapId.id(), state);
                recordObservedMap(stack, state);
                if (stack.get(DataComponents.CUSTOM_NAME) != null) {
                    MapStateCacher.addMapStateByName(stack, state);
                }
                UUID id = MapGroupUtils.getIdForMapState(state);
                if (id != null)
                    inventoryMapGroup.add(id);
            } else {
                MapGroupUtils.markMapMissing(mapId.id());
            }
            return;
        }
        Stream<ItemStack> nested = includeBundles
                ? InvUtils.getAllNestedItems(stack)
                : InvUtils.getAllNestedItemsExcludingBundles(stack);
        nested.forEach(s -> {
            if (!s.is(Items.FILLED_MAP))
                return;
            MapId id = s.get(DataComponents.MAP_ID);
            if (id == null)
                return;
            MapItemSavedData state = world.getMapData(id);
            if (state == null && MapStateCacher.loadMapStateByName(s, world)) {
                state = world.getMapData(id);
            }
            if (state != null) {
                recordObservedMap(s, state);
                if (s.get(DataComponents.CUSTOM_NAME) != null) {
                    MapStateCacher.addMapStateByName(s, state);
                }
                UUID colorsId = MapGroupUtils.getIdForMapState(state);
                if (colorsId != null)
                    nestedInventoryMapGroup.add(colorsId);
            }
        });
    }

    private static void collectContainerMaps(ItemStack stack, boolean nested) {
        if (stack == null || stack.isEmpty())
            return;
        BundleContents bundle = stack.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null) {
            for (ItemStack item : MultiVersionCompat.bundleItemsList(bundle))
                collectContainerMaps(item, true);
            return;
        }
        ItemContainerContents container = stack.get(DataComponents.CONTAINER);
        if (container != null) {
            for (ItemStack item : InvUtils.containerNonEmptyItems(container).toList())
                collectContainerMaps(item, true);
            return;
        }
        if (stack.get(DataComponents.MAP_ID) != null) {
            hasNestedContainerMaps |= nested;
            containerMapItems.add(stack);
            collectSeenMapNames(stack);
        }
    }

    public static void tickContainer(Minecraft mc, boolean highlightContainerTitle, boolean highlightTooltip,
            boolean skipNullMaps, boolean skipVoidMaps, boolean skipMonoColorMaps,
            int colorInInv, int colorNotInGroup, int colorCensored, int colorFromCache,
            int colorUnlocked, int colorUnloaded, int colorInIframe, int colorMultiContainer, int colorUnnamed) {
        if (mc.player == null || mc.level == null || !mc.player.isAlive()
                || !(MultiVersionCompat.getScreen(mc) instanceof AbstractContainerScreen<?> hs)
                || hs.getMenu().containerId == 0
                || hs instanceof AnvilScreen
                || hs instanceof CraftingScreen
                || hs instanceof CartographyTableScreen) {
            customContainerTitle = null;
            if (lastContainerMenu != null) {
                ++mapsInContainerRevision;
                lastContainerMenu = null;
                containerMapItems.clear();
            }
            inContainerAndInInv.clear();
            duplicatesInContainer.clear();
            return;
        }

        boolean hadNested = hasNestedContainerMaps;
        containerMapItems.clear();
        hasNestedContainerMaps = false;
        List<net.minecraft.world.inventory.Slot> slots = hs.getMenu().slots;
        for (int i = 0; i < slots.size() - 36; ++i) {
            collectContainerMaps(slots.get(i).getItem(), false);
        }

        int containerHash = hasNestedContainerMaps ? 0 : containerMapItems.hashCode();
        if (hasNestedContainerMaps || hadNested || lastContainerMenu != hs.getMenu()
                || lastContainerSlotHash != containerHash) {
            ++mapsInContainerRevision;
        }
        lastContainerSlotHash = containerHash;
        lastContainerMenu = hs.getMenu();

        if (!highlightContainerTitle && !highlightTooltip)
            return;

        int hash = mapsInInvHash + mapsInContainerRevision + MapGroupUtils.getCurrentGroupHash()
                + MapStateCacher.getCachedStatesReplaced();
        if (lastContainerStateHash == hash)
            return;
        lastContainerStateHash = hash;

        inContainerAndInInv.clear();
        duplicatesInContainer.clear();
        customContainerTitle = null;
        if (containerMapItems.isEmpty())
            return;

        for (ItemStack s : containerMapItems) {
            MapItemSavedData st = MapItem.getSavedData(s, mc.level);
            if (st == null && MapStateCacher.loadMapStateByName(s, mc.level)) {
                st = MapItem.getSavedData(s, mc.level);
            }
            if (st != null && !MapStateCacher.hasCacheMarker(st)) {
                recordObservedMap(s, st);
                if (s.get(DataComponents.CUSTOM_NAME) != null) {
                    MapStateCacher.addMapStateByName(s, st);
                }
            }
        }

        List<MapItemSavedData> states = containerMapItems.stream()
                .map(i -> MapItem.getSavedData(i.get(DataComponents.MAP_ID), mc.level))
                .filter(Objects::nonNull)
                .toList();

        Stream<UUID> colorIdStream = states.stream().map(MapGroupUtils::getIdForMapState).filter(Objects::nonNull);
        if (skipVoidMaps) {
            colorIdStream = colorIdStream.filter(id -> !MapColorUtils.FULLY_TRANSPARENT_COLORS_ID.equals(id));
        }
        List<UUID> colorIds = colorIdStream.toList();
        colorIds.stream().filter(MapStateTracker::isInInventory).forEach(inContainerAndInInv::add);

        HashSet<UUID> uniqueMapIds = new HashSet<>();
        Stream<UUID> uniqueIdsStream = skipMonoColorMaps
                ? states.stream().filter(s -> !MapColorUtils.isMonoColor(s.colors)).map(MapGroupUtils::getIdForMapState)
                        .filter(Objects::nonNull)
                : colorIds.stream();
        uniqueIdsStream.filter(Predicate.not(uniqueMapIds::add)).forEach(duplicatesInContainer::add);

        if (highlightContainerTitle) {
            List<Integer> asterisks = new ArrayList<>(8);
            if (!inContainerAndInInv.isEmpty())
                asterisks.add(colorInInv);
            if (states.stream().anyMatch(MapGroupUtils::shouldHighlightNotInCurrentGroup))
                asterisks.add(colorNotInGroup);
            if (states.stream().anyMatch(MapStateTracker::isCensored))
                asterisks.add(colorCensored);
            if (states.stream().anyMatch(s -> MapStateCacher.hasCacheMarker(s) && !isCensored(s)))
                asterisks.add(colorFromCache);
            if (states.stream().anyMatch(s -> !s.locked))
                asterisks.add(colorUnlocked);
            long confirmedNullSkipped = !skipNullMaps ? 0
                    : containerMapItems.stream()
                            .filter(stack -> stack.get(DataComponents.MAP_ID) != null
                                    && MapGroupUtils.isConfirmedNull(stack.get(DataComponents.MAP_ID).id()))
                            .count();
            if (containerMapItems.size() > states.size() + confirmedNullSkipped) {
                asterisks.add(colorUnloaded);
            } else if (mixedOnDisplayAndNotOnDisplay(colorIds)) {
                asterisks.add(colorInIframe);
            }
            if (!duplicatesInContainer.isEmpty())
                asterisks.add(colorMultiContainer);
            if (containerMapItems.stream().anyMatch(i -> i.get(DataComponents.CUSTOM_NAME) == null))
                asterisks.add(colorUnnamed);

            if (!asterisks.isEmpty()) {
                customContainerTitle = hs.getTitle().copy();
                asterisks.stream().distinct()
                        .forEach(color -> customContainerTitle
                                .append(Component.literal("*").withColor(color).withStyle(ChatFormatting.BOLD)));
            }
        }
    }

    public static void tickItemFrames(Minecraft mc, int trackingDist, boolean notifyNewMaps,
            int notInGroupColor) {
        if (mc.level == null || mc.player == null) {
            lastFrameWorld = null;
            return;
        }
        if (mc.level != lastFrameWorld) {
            lastFrameWorld = mc.level;
            hangLocsReverse.clear();
            iFrameMapGroup.clear();
            highlightedIFrames.clear();
            hasLabelCache.clear();
            displayNameCache.clear();
            scannedFrames.clear();
        }

        List<ItemFrame> ifes = mc.level.getEntitiesOfClass(
                ItemFrame.class, mc.player.getBoundingBox().inflate(200, 200, 200), e -> true);

        double trackingDistSq = (double) trackingDist * trackingDist;
        Vec3 playerPos = new Vec3(mc.player.getX(), mc.player.getY(), mc.player.getZ());
        boolean anyMapGroupUpdate = false;

        if (trackingDistSq > 0 && (ifes.size() != numLoadedIfes || trackingDist < 6)) {
            for (var it = iFrameMapGroup.entrySet().iterator(); it.hasNext();) {
                var e = it.next();
                anyMapGroupUpdate |= e.getValue()
                        .removeIf(xyzd -> mc.player.distanceToSqr(xyzd.x, xyzd.y, xyzd.z) > trackingDistSq);
                if (e.getValue().isEmpty())
                    it.remove();
            }
        }

        if (scannedFrames.size() > 2 * ifes.size() + 64) {
            IntOpenHashSet loaded = new IntOpenHashSet(ifes.size());
            ifes.forEach(ife -> loaded.add(ife.getId()));
            scannedFrames.keySet().retainAll(loaded);
        }

        for (ItemFrame ife : ifes) {
            ItemStack stack = ife.getItem();
            if (stack != null && !stack.isEmpty())
                collectSeenMapNames(stack);
            ScannedFrame last = scannedFrames.get(ife.getId());
            MapId mapId = last != null && last.stack == stack ? last.mapId
                    : (stack == null ? null : stack.get(DataComponents.MAP_ID));
            MapItemSavedData state = mapId == null ? null : mc.level.getMapData(mapId);
            if (state == null && stack != null && stack.is(Items.FILLED_MAP)
                    && MapStateCacher.loadMapStateByName(stack, mc.level)) {
                state = mc.level.getMapData(mapId);
            }
            boolean tracked = trackingDistSq == 0 || playerPos.distanceToSqr(
                    ife.getBlockX(), ife.getBlockY(), ife.getBlockZ()) <= trackingDistSq;

            if (last != null && last.stack == stack && last.state == state && last.tracked == tracked
                    && (state == null || (state.locked && last.colorsId == MapGroupUtils.getCachedIdForMapStateOrNull(state)))) {
                continue;
            }
            if (mapId != null) {
                if (state == null)
                    MapGroupUtils.markMapMissing(mapId.id());
                else {
                    MapGroupUtils.markMapAvailable(mapId.id());
                    MapGroupUtils.markIfCensored(mapId.id(), state);
                    recordObservedMap(stack, state);
                    if (stack.get(DataComponents.CUSTOM_NAME) != null) {
                        MapStateCacher.addMapStateByName(stack, state);
                    }
                }
            }
            UUID colorsId = state == null ? null : MapGroupUtils.getIdForMapState(state);
            scannedFrames.put(ife.getId(), new ScannedFrame(stack, mapId, state, tracked, colorsId));
            Xyzd xyzd = new Xyzd(ife.getBlockX(), ife.getBlockY(), ife.getBlockZ(),
                    ife.getDirection().ordinal(), mc.level.hashCode());
            UUID oldColorsId = colorsId != null ? hangLocsReverse.put(xyzd, colorsId) : hangLocsReverse.remove(xyzd);
            if (colorsId != null && tracked) {
                anyMapGroupUpdate |= iFrameMapGroup.computeIfAbsent(colorsId, k -> new HashSet<>()).add(xyzd);
            }
            if (oldColorsId != null && !oldColorsId.equals(colorsId)) {
                anyMapGroupUpdate = true;
                HashSet<Xyzd> oldLocs = iFrameMapGroup.get(oldColorsId);
                if (oldLocs != null && oldLocs.remove(xyzd) && oldLocs.isEmpty())
                    iFrameMapGroup.remove(oldColorsId);
            }
        }

        int currGroupInvHash = MapGroupUtils.getCurrentGroupHash() + mapsInInvHash
                + MapStateCacher.getCachedStatesReplaced();
        if (!anyMapGroupUpdate && currGroupInvHash == lastFrameGroupInvHash) {
            numLoadedIfes = ifes.size();
            return;
        }
        lastFrameGroupInvHash = currGroupInvHash;
        numLoadedIfes = ifes.size();

        boolean anyHighlightUpdate = false;
        for (ItemFrame ife : ifes) {
            Xyzd xyzd = new Xyzd(ife.getBlockX(), ife.getBlockY(), ife.getBlockZ(),
                    ife.getDirection().ordinal(), mc.level.hashCode());
            UUID colorsId = hangLocsReverse.get(xyzd);
            if (colorsId == null)
                continue;
            ItemStack stack = ife.getItem();
            MapItemSavedData state = MapItem.getSavedData(stack, mc.level);
            if (state == null)
                continue;

            FrameHighlight highlight;
            if (isInInventory(colorsId) || isNestedInInventory(colorsId)) {
                highlight = FrameHighlight.INV_OR_NESTED_INV;
            } else if (MapGroupUtils.shouldHighlightNotInCurrentGroup(state)) {
                highlight = FrameHighlight.NOT_IN_CURR_GROUP;
                if (notifyNewMaps && !isInInventory(colorsId)) {
                    notifyNewMap(mc, ife, colorsId, notInGroupColor);
                }
            } else if (MapStateCacher.hasCacheMarker(state)) {
                highlight = FrameHighlight.CENSORED;
            } else if (isHungMultiplePlaces(colorsId)) {
                highlight = FrameHighlight.MULTI_HUNG;
            } else if (!state.locked || stack.get(DataComponents.CUSTOM_NAME) == null) {
                highlight = FrameHighlight.UNLOCKED_OR_UNNAMED;
            } else {
                anyHighlightUpdate |= (highlightedIFrames.remove(ife.getId()) != null);
                continue;
            }
            anyHighlightUpdate |= (highlightedIFrames.put(ife.getId(), highlight) != highlight);
        }

        if (anyHighlightUpdate) {
            hasLabelCache.clear();
            displayNameCache.clear();
        }
    }

    private static void notifyNewMap(Minecraft mc, ItemFrame ife, UUID colorsId, int color) {
        if (mc.player == null)
            return;
        if (ife.getId() != lastNewMapIfeId && colorsId.getMostSignificantBits() == lastNewMapColorsId)
            return;
        if (System.currentTimeMillis() - lastNewMapNotify < 5000L)
            return;

        boolean isFar = ife.blockPosition().distToLowCornerSqr(0, 0, 0) > 20_000.0 * 20_000.0;
        int x = ife.getBlockX();
        int y = ife.getBlockY();
        int z = ife.getBlockZ();
        String pos = (isFar ? ".." + Math.abs(x % 1000) : x) + " " + y + " "
                + (isFar ? ".." + Math.abs(z % 1000) : z);

        MultiVersionCompat.displayClientMessage(mc.player, Component.literal("New mapart: " + pos).withColor(color), true);
        if (colorsId.getMostSignificantBits() != lastNewMapColorsId) {
            String itemName = ife.getItem().getHoverName().getString();
            MutableComponent msg = Component.literal("New mapart: " + pos + " (" + itemName + ") \u2398 ").withColor(color);
            var click = MultiVersionCompat.copyToClipboard(x + " " + y + " " + z);
            var hover = MultiVersionCompat.showText(Component.literal("Click to copy coordinates: " + x + " " + y + " " + z));
            msg = msg.withStyle(s -> {
                if (click != null)
                    s = s.withClickEvent(click);
                if (hover != null)
                    s = s.withHoverEvent(hover);
                return s;
            });
            MultiVersionCompat.displayClientMessage(mc.player, msg, false);
        }
        lastNewMapNotify = System.currentTimeMillis();
        lastNewMapColorsId = colorsId.getMostSignificantBits();
        lastNewMapIfeId = ife.getId();
    }
}
