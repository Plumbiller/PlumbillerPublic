package com.Plumbiller.publicaddon.mapart;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.mapart.MapRelationUtils.RelatedMapsData;
import com.Plumbiller.publicaddon.modules.MapartHelper;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.Plumbiller.publicaddon.util.inv.ClickUtils;
import com.Plumbiller.publicaddon.util.inv.ClickUtils.ActionType;
import com.Plumbiller.publicaddon.util.inv.ClickUtils.InvAction;
import com.Plumbiller.publicaddon.util.inv.InvUtils;
import com.Plumbiller.publicaddon.util.inv.InventoryTransferPlanner;
import org.apache.commons.lang3.ArrayUtils;
import org.apache.commons.lang3.math.Fraction;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.OptionalInt;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CartographyTableScreen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

public final class MapGuiActions {
    private static final long WAIT_FOR_STATE_UPDATE = 101L;
    private static final long STATE_LOAD_TIMEOUT = 5_000L;

    private static long lastLoad;
    private static long lastCopy;
    private static long lastBundleOp;
    private static long stateUpdateWaitStart;
    private static long stateLoadWaitStart;
    private static int clickIndex;
    private static long textureUpdateRequestClickIndex = -1;

    public enum BundleSelectPrio {
        FIRST("First"),
        LAST("Last"),
        FULLEST("Fullest"),
        FULLEST_NOT_FULL("Fullest (not full)"),
        EMPTIEST("Emptiest"),
        EMPTIEST_NOT_EMPTY("Emptiest (not empty)");

        private final String title;

        BundleSelectPrio(String title) {
            this.title = title;
        }

        @Override
        public String toString() {
            return title;
        }
    }

    private record ConstFields(int result, int inputStart, int inputEnd, int invStart, int invEnd, int hotbarStart,
            int hotbarEnd) {
    }

    private static final ConstFields INV = new ConstFields(0, 1, 5, 9, 36, 36, 45);
    private static final ConstFields CRAFTER = new ConstFields(0, 1, 10, 10, 37, 37, 46);
    private static final ConstFields CARTO = new ConstFields(2, 0, 2, 3, 30, 30, 39);

    private record PrioAndSlot(int p, int slot) implements Comparable<PrioAndSlot> {
        @Override
        public int compareTo(PrioAndSlot o) {
            return p != o.p ? p - o.p : slot - o.slot;
        }
    }

    private MapGuiActions() {
    }

    private static boolean isUnloadedMapArt(Level world, ItemStack stack) {
        if (!stack.is(Items.FILLED_MAP))
            return false;
        MapItemSavedData state = MapItem.getSavedData(stack.get(DataComponents.MAP_ID), world);
        return state == null || state.colors == null || state.colors.length != 128 * 128
                || !MapStateCacher.isConfirmedState(stack.get(DataComponents.MAP_ID), state);
    }

    private static boolean isLoadedMapArt(Level world, ItemStack stack) {
        if (!stack.is(Items.FILLED_MAP))
            return false;
        MapItemSavedData state = MapItem.getSavedData(stack.get(DataComponents.MAP_ID), world);
        return state != null && state.colors != null && state.colors.length == 128 * 128
                && MapStateCacher.isConfirmedState(stack.get(DataComponents.MAP_ID), state);
    }

    private static void requestTextureUpdate(Minecraft mc, ItemStack stack) {
        if (mc.level == null || stack == null || !stack.is(Items.FILLED_MAP))
            return;
        MapId mapId = stack.get(DataComponents.MAP_ID);
        if (mapId == null)
            return;
        MapItemSavedData state = mc.level.getMapData(mapId);
        if (state == null)
            return;
        mc.getMapTextureManager().prepareMapTexture(mapId, state);
        if (MapStateCacher.isConfirmedState(mapId, state)) {
            MapStateTracker.recordObservedMap(stack, state);
            if (stack.get(DataComponents.CUSTOM_NAME) != null) {
                MapStateCacher.addMapStateByName(stack, state);
            }
        }
    }

    private static void bundleLoadMessage(Minecraft mc, String text) {
        MultiVersionCompat.displayClientMessage(mc.player, Component.literal("BundleLoad: " + text), true);
    }

    private static void cacheLoadedScreenMaps(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null || mc.player.containerMenu == null)
            return;
        for (Slot slot : mc.player.containerMenu.slots) {
            InvUtils.getAllNestedItems(slot.getItem())
                    .filter(s -> s.is(Items.FILLED_MAP))
                    .forEach(s -> {
                        MapId id = s.get(DataComponents.MAP_ID);
                        MapItemSavedData state = id == null ? null : mc.level.getMapData(id);
                        if (MapStateCacher.isConfirmedState(id, state)) {
                            MapStateTracker.recordObservedMap(s, state);
                            if (s.get(DataComponents.CUSTOM_NAME) != null) {
                                MapStateCacher.addMapStateByName(s, state);
                            }
                        }
                    });
        }
        MapStateCacher.saveAllDirty();
    }

    private static boolean isShulkerBox(ItemStack stack) {
        return !stack.isEmpty() && BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().endsWith("shulker_box");
    }

    private static boolean isUsableForSwap(ItemStack stack) {
        return !isShulkerBox(stack) && stack.get(DataComponents.BUNDLE_CONTENTS) == null;
    }

    private static int[] getUsableHotbarButtons(Minecraft mc) {
        NonNullList<ItemStack> main = MultiVersionCompat.getMainStacks(mc.player.getInventory());
        return IntStream.range(0, 9).filter(hb -> isUsableForSwap(main.get(hb))).toArray();
    }

    public static void loadMapArtFromContainer(MapartHelper cfg) {
        if (ClickUtils.hasOngoingClicks())
            return;
        Minecraft mc = Minecraft.getInstance();
        if (!(MultiVersionCompat.getScreen(mc) instanceof AbstractContainerScreen<?> hs) || mc.player == null
                || mc.level == null)
            return;

        long ts = System.currentTimeMillis();
        if (ts - lastLoad < 500L)
            return;
        lastLoad = ts;

        if (hs instanceof InventoryScreen) {
            loadMapArtFromBundles(cfg);
            return;
        }

        // Maps that are already loaded may carry a new name.
        cacheLoadedScreenMaps(mc);
        NonNullList<Slot> slots = hs.getMenu().slots;
        if (slots.stream().noneMatch(s -> isUnloadedMapArt(mc.level, s.getItem()))) {
            MultiVersionCompat.displayClientMessage(mc.player,
                    Component.literal("MapLoad: all maps in this screen are already loaded."), true);
            return;
        }
        int[] hbButtons = getUsableHotbarButtons(mc);
        if (hbButtons.length == 0) {
            MultiVersionCompat.displayClientMessage(mc.player,
                    Component.literal("MapLoad: need at least one non-map hotbar slot."), true);
            return;
        }

        int[] putBackSlots = new int[hbButtons.length];
        ArrayDeque<InvAction> clicks = new ArrayDeque<>();
        HashSet<Integer> mapIdsToLoad = new HashSet<>();
        int batchSize = Math.min(hbButtons.length, Math.max(1, ClickUtils.getMaxClicks() / 2));

        int hbi = 0;
        for (int i = 0; i < slots.size(); ++i) {
            ItemStack st = slots.get(i).getItem();
            if (!isUnloadedMapArt(mc.level, st))
                continue;
            MapId id = st.get(DataComponents.MAP_ID);
            if (id == null || !mapIdsToLoad.add(id.id()))
                continue;
            clicks.add(new InvAction(i, hbButtons[hbi], ActionType.HOTBAR_SWAP));
            putBackSlots[hbi] = i;
            if (++hbi == hbButtons.length) {
                hbi = 0;
                for (int j = 0; j < hbButtons.length; ++j) {
                    clicks.add(new InvAction(putBackSlots[j], hbButtons[j], ActionType.HOTBAR_SWAP));
                }
            }
        }
        int extraPutBackIndex = clicks.size();
        for (int j = 0; j < hbi; ++j) {
            clicks.add(new InvAction(putBackSlots[j], hbButtons[j], ActionType.HOTBAR_SWAP));
        }

        clickIndex = 0;
        textureUpdateRequestClickIndex = -1;
        stateLoadWaitStart = stateUpdateWaitStart = 0;
        NonNullList<ItemStack> main = MultiVersionCompat.getMainStacks(mc.player.getInventory());
        ClickUtils.executeClicks(ignored -> {
            if (mc.player == null || mc.level == null)
                return true;
            int inBatch = clickIndex / hbButtons.length;
            if (((inBatch & 1) == 0 || inBatch * hbButtons.length != clickIndex) && clickIndex != extraPutBackIndex) {
                ++clickIndex;
                return true;
            }
            if (textureUpdateRequestClickIndex != clickIndex) {
                textureUpdateRequestClickIndex = clickIndex;
                Arrays.stream(hbButtons).mapToObj(i -> main.get(i)).forEach(s -> requestTextureUpdate(mc, s));
            }
            if (ClickUtils.calcAvailableClicks() < batchSize)
                return false;

            if (Arrays.stream(hbButtons).anyMatch(i -> isUnloadedMapArt(mc.level, main.get(i)))) {
                if (stateLoadWaitStart == 0)
                    stateLoadWaitStart = System.currentTimeMillis();
                if (System.currentTimeMillis() - stateLoadWaitStart < STATE_LOAD_TIMEOUT)
                    return false;
                stateUpdateWaitStart = stateLoadWaitStart = 0;
                ++clickIndex;
                return true;
            } else if (stateUpdateWaitStart == 0) {
                Arrays.stream(hbButtons).mapToObj(i -> main.get(i)).forEach(s -> requestTextureUpdate(mc, s));
                stateUpdateWaitStart = System.currentTimeMillis();
                return false;
            } else if (System.currentTimeMillis() - stateUpdateWaitStart < WAIT_FOR_STATE_UPDATE) {
                return false;
            }
            stateUpdateWaitStart = stateLoadWaitStart = 0;
            ++clickIndex;
            return true;
        }, () -> {
            clickIndex = 0;
            cacheLoadedScreenMaps(mc);
        }, clicks);
    }

    public static void loadMapArtFromBundles(MapartHelper cfg) {
        if (ClickUtils.hasOngoingClicks())
            return;
        Minecraft mc = Minecraft.getInstance();
        if (!(MultiVersionCompat.getScreen(mc) instanceof AbstractContainerScreen<?> hs) || mc.player == null
                || mc.level == null)
            return;

        // Maps that are already loaded may carry a new name.
        cacheLoadedScreenMaps(mc);

        AbstractContainerMenu handler = hs.getMenu();
        ItemStack[] slots = handler.slots.stream().map(Slot::getItem).toArray(ItemStack[]::new);
        int invStart = hs instanceof InventoryScreen ? 9 : Math.max(0, slots.length - 36);
        int invEnd = hs instanceof InventoryScreen ? 45 : slots.length;
        int scanStart = hs instanceof InventoryScreen ? 9 : 0;

        int[] slotsWithMapArtBundles = IntStream.range(scanStart, invEnd).filter(i -> {
            BundleContents content = slots[i].get(DataComponents.BUNDLE_CONTENTS);
            return content != null && !content.isEmpty()
                    && InvUtils.bundleItems(content).anyMatch(s -> s.is(Items.FILLED_MAP));
        }).toArray();
        if (slotsWithMapArtBundles.length == 0) {
            bundleLoadMessage(mc, "no bundles of maps in this screen.");
            return;
        }

        int emptyBundleSlot = -1;
        boolean useBundlePacket = cfg.useBundlePacket.get();
        if (!useBundlePacket) {
            OptionalInt opt = IntStream.range(scanStart, invEnd).filter(i -> {
                BundleContents c = slots[i].get(DataComponents.BUNDLE_CONTENTS);
                return c != null && c.isEmpty();
            }).findAny();
            if (opt.isEmpty()) {
                bundleLoadMessage(mc, "need an empty bundle, or turn on use-bundle-packet.");
                return;
            }
            emptyBundleSlot = opt.getAsInt();
        }

        int[] emptySlots = IntStream.range(invStart, invEnd - (hs instanceof InventoryScreen ? 1 : 0))
                .filter(i -> slots[i].isEmpty()).toArray();
        if (emptySlots.length == 0) {
            boolean allLoaded = Arrays.stream(slotsWithMapArtBundles)
                    .mapToObj(i -> slots[i].get(DataComponents.BUNDLE_CONTENTS))
                    .allMatch(c -> InvUtils.bundleItems(c).noneMatch(s -> isUnloadedMapArt(mc.level, s)));
            bundleLoadMessage(mc, allLoaded ? "all maps in these bundles are already loaded."
                    : "need at least one empty inventory slot.");
            return;
        }

        boolean bundlesReversed = cfg.bundlesAreReversed.get();
        ArrayDeque<InvAction> clicks = new ArrayDeque<>();
        IdentityHashMap<InvAction, Integer> ableToSkipClicks = new IdentityHashMap<>();
        IdentityHashMap<InvAction, Object> waitForMapLoadClicks = new IdentityHashMap<>();

        for (int i : slotsWithMapArtBundles) {
            BundleContents contents = slots[i].get(DataComponents.BUNDLE_CONTENTS);
            if (contents == null || contents.isEmpty())
                continue;
            int numToLoad = (int) InvUtils.bundleItems(contents).filter(s -> isUnloadedMapArt(mc.level, s)).count();
            if (numToLoad == 0)
                continue;

            int j = 0;
            for (; j < contents.size() && !isUnloadedMapArt(mc.level,
                    MultiVersionCompat.getBundleItem(contents, bundlesReversed ? j : contents.size() - 1 - j)); ++j) {
            }
            int depthToLoad = contents.size() - j;
            if (depthToLoad <= 0)
                continue;

            InvAction takeFromBundle = new InvAction(i, 1, ActionType.CLICK);
            InvAction stowIntoBundle = new InvAction(i, 0, ActionType.CLICK);
            ArrayList<InvAction> subClicks = new ArrayList<>();

            if (depthToLoad <= emptySlots.length) {
                subClicks.add(new InvAction(i, 0, ActionType.CLICK));
                int k;
                for (k = 0; k < depthToLoad; ++k) {
                    subClicks.add(new InvAction(emptySlots[emptySlots.length - 1 - k], 1, ActionType.CLICK));
                }
                for (--k; k >= 0; --k) {
                    subClicks.add(new InvAction(emptySlots[emptySlots.length - 1 - k], 0, ActionType.CLICK));
                    if (k + 1 == depthToLoad)
                        waitForMapLoadClicks.put(subClicks.getLast(), Boolean.TRUE);
                }
                subClicks.add(new InvAction(i, 0, ActionType.CLICK));
            } else if (emptyBundleSlot == -1) {
                // Every round takes the bundle's bottom items and stows the batch back on top.
                // Selecting a fixed
                // index re-took the batch that had just been stowed, so maps deeper than the
                // number of empty
                // slots never loaded. After all rounds the bundle has been rotated once: every
                // map was loaded
                // and the bundle keeps its original order.
                int total = contents.size();
                int idx = 0;
                while (idx < total) {
                    int k;
                    for (k = 0; k < emptySlots.length && idx < total; ++k, ++idx) {
                        int bottom = bundlesReversed ? 0 : total - 1 - k;
                        subClicks.add(new InvAction(i, bottom, ActionType.BUNDLE_SELECT));
                        subClicks.add(takeFromBundle);
                        subClicks.add(new InvAction(emptySlots[k], 0, ActionType.CLICK));
                    }
                    for (int h = 0; h < k; ++h) {
                        subClicks.add(new InvAction(emptySlots[h], 0, ActionType.CLICK));
                        if (h == 0)
                            waitForMapLoadClicks.put(subClicks.getLast(), Boolean.TRUE);
                        subClicks.add(stowIntoBundle);
                    }
                }
            } else {
                InvAction stowIntoTemp = new InvAction(emptyBundleSlot, 0, ActionType.CLICK);
                InvAction takeFromTemp = new InvAction(emptyBundleSlot, 1, ActionType.CLICK);
                int idx = 0;
                while (idx < depthToLoad) {
                    int k;
                    for (k = 0; k < emptySlots.length && idx < depthToLoad; ++k, ++idx) {
                        subClicks.add(takeFromBundle);
                        subClicks.add(new InvAction(emptySlots[emptySlots.length - 1 - k], 0, ActionType.CLICK));
                    }
                    for (int h = 0; h < k; ++h) {
                        subClicks.add(new InvAction(emptySlots[emptySlots.length - 1 - h], 0, ActionType.CLICK));
                        if (h == 0)
                            waitForMapLoadClicks.put(subClicks.getLast(), Boolean.TRUE);
                        subClicks.add(stowIntoTemp);
                    }
                }
                for (idx = 0; idx < depthToLoad; ++idx) {
                    subClicks.add(takeFromTemp);
                    subClicks.add(stowIntoBundle);
                }
            }
            subClicks.set(0, subClicks.get(0).copy());
            ableToSkipClicks.put(subClicks.get(0), subClicks.size());
            clicks.addAll(subClicks);
        }

        if (clicks.isEmpty()) {
            bundleLoadMessage(mc, "all maps in these bundles are already loaded.");
            return;
        }

        stateLoadWaitStart = stateUpdateWaitStart = 0;
        ClickUtils.executeClicks(c -> {
            if (mc.player == null || mc.level == null)
                return true;
            Integer skipIfLoaded = ableToSkipClicks.get(c);
            if (skipIfLoaded != null) {
                BundleContents contents = mc.player.containerMenu.slots.get(c.slot()).getItem()
                        .get(DataComponents.BUNDLE_CONTENTS);
                if (contents != null && InvUtils.bundleItems(contents).allMatch(s -> isLoadedMapArt(mc.level, s))) {
                    for (int k = 0; k < skipIfLoaded; ++k)
                        clicks.remove();
                    return false;
                }
            }
            if (!waitForMapLoadClicks.containsKey(c))
                return true;
            if (Arrays.stream(emptySlots)
                    .anyMatch(slotIdx -> isUnloadedMapArt(mc.level,
                            mc.player.containerMenu.slots.get(slotIdx).getItem()))) {
                if (stateLoadWaitStart == 0)
                    stateLoadWaitStart = System.currentTimeMillis();
                if (System.currentTimeMillis() - stateLoadWaitStart < STATE_LOAD_TIMEOUT)
                    return false;
                stateUpdateWaitStart = stateLoadWaitStart = 0;
                return true;
            } else if (stateUpdateWaitStart == 0) {
                Arrays.stream(emptySlots).mapToObj(slotIdx -> mc.player.containerMenu.slots.get(slotIdx).getItem())
                        .forEach(s -> requestTextureUpdate(mc, s));
                stateUpdateWaitStart = System.currentTimeMillis();
                return false;
            } else if (System.currentTimeMillis() - stateUpdateWaitStart < WAIT_FOR_STATE_UPDATE) {
                return false;
            }
            stateUpdateWaitStart = stateLoadWaitStart = 0;
            return true;
        }, () -> cacheLoadedScreenMaps(mc), clicks);
    }

    static boolean isFillerMap(ItemStack[] slots, ItemStack stack, Level world, MapartHelper cfg) {
        MapId mapId = stack.get(DataComponents.MAP_ID);
        MapItemSavedData state = mapId == null ? null : world.getMapData(mapId);
        if (state == null)
            return cfg.skipNullMaps.get() && mapId != null && MapGroupUtils.isConfirmedNull(mapId.id());
        if (!cfg.skipVoidMaps.get())
            return false;
        if (!MapColorUtils.isFullyTransparent(state.colors))
            return false;
        if (stack.get(DataComponents.CUSTOM_NAME) == null)
            return true;
        RelatedMapsData data = MapRelationUtils.getRelatedMapsByName(
                Arrays.asList(slots), stack.getHoverName().getString(), stack.getCount(), state.locked, world);
        return data.slots().stream()
                .map(i -> MapItem.getSavedData(slots[i], world))
                .allMatch(s -> s != null && MapColorUtils.isFullyTransparent(s.colors));
    }

    public static void moveMapArtToFromContainer(MapartHelper cfg) {
        moveMapArtToFromContainer(cfg, MultiVersionCompat.isShiftDown());
    }

    public static void moveMapArtToFromContainer(MapartHelper cfg, boolean moveAll) {
        if (ClickUtils.hasOngoingClicks())
            return;
        Minecraft mc = Minecraft.getInstance();
        if (!(MultiVersionCompat.getScreen(mc) instanceof AbstractContainerScreen<?> hs) || mc.player == null
                || mc.level == null)
            return;
        if (!hs.getMenu().getCarried().isEmpty())
            return;
        int totalSlots = hs.getMenu().slots.size();
        if (totalSlots < 63)
            return;
        int containerSlots = totalSlots - 36;
        if (containerSlots != 27 && containerSlots != 54)
            return;

        ItemStack[] slots = hs.getMenu().slots.stream().map(Slot::getItem).toArray(ItemStack[]::new);
        int numInInv = 0, emptySlotsInv = 0;
        TreeSet<Integer> countsInInv = new TreeSet<>();
        HashMap<ItemStack, Integer> invCapacity = new HashMap<>();

        for (int i = containerSlots; i < totalSlots; ++i) {
            ItemStack stack = slots[i];
            if (stack.isEmpty())
                ++emptySlotsInv;
            else if (stack.is(Items.FILLED_MAP)) {
                if (isFillerMap(slots, stack, mc.level, cfg))
                    continue;
                MapId mapId = stack.get(DataComponents.MAP_ID);
                if (mapId != null) {
                    if (mc.level.getMapData(mapId) == null)
                        MapGroupUtils.markMapMissing(mapId.id());
                    else
                        MapGroupUtils.markMapAvailable(mapId.id());
                }
                ++numInInv;
                int count = stack.getCount();
                countsInInv.add(count);
                invCapacity.put(stack, invCapacity.getOrDefault(stack, 0) + (stack.getMaxStackSize() - count));
            }
        }

        int cantMergeIntoInv = 0;
        int numInCont = 0, emptySlotsCont = 0;
        TreeSet<Integer> countsInCont = new TreeSet<>();
        HashMap<ItemStack, Integer> contCapacity = new HashMap<>();
        boolean smallerSlotsAtStart = true;
        boolean allowAirPockets = cfg.ignoreAirPockets.get();

        for (int i = 0; i < containerSlots; ++i) {
            ItemStack stack = slots[i];
            if (stack.isEmpty())
                ++emptySlotsCont;
            else if (stack.is(Items.FILLED_MAP)) {
                if (isFillerMap(slots, stack, mc.level, cfg))
                    continue;
                if (!allowAirPockets && emptySlotsCont != 0 && numInInv != 0) {
                    MultiVersionCompat.displayClientMessage(mc.player,
                            Component.literal("MapMove: Air gap in container blocked"), true);
                    return;
                }
                ++numInCont;
                int count = stack.getCount();
                countsInCont.add(count);
                if (count < countsInCont.last())
                    smallerSlotsAtStart = false;
                contCapacity.put(stack, contCapacity.getOrDefault(stack, 0) + (stack.getMaxStackSize() - count));

                int space = findCapacityMatch(invCapacity, stack);
                if (count > space)
                    ++cantMergeIntoInv;
                else
                    consumeCapacity(invCapacity, stack, count);
            }
        }

        int cantMergeIntoCont = 0;
        for (int i = containerSlots; i < totalSlots; ++i) {
            ItemStack s = slots[i];
            if (!s.is(Items.FILLED_MAP) || isFillerMap(slots, s, mc.level, cfg))
                continue;
            int space = findCapacityMatch(contCapacity, s);
            if (s.getCount() <= space) {
                consumeCapacity(contCapacity, s, s.getCount());
                ++cantMergeIntoCont;
            }
        }

        if (numInCont == 0 && numInInv == 0)
            return;
        if (cantMergeIntoCont != 0 && cantMergeIntoInv != 0)
            return;
        if (numInInv == 0 && cantMergeIntoInv > emptySlotsInv)
            return;
        if (numInCont == 0 && cantMergeIntoCont > emptySlotsCont)
            return;

        boolean moveToCont = numInCont == 0 || cantMergeIntoInv > emptySlotsInv
                || (numInInv == numInCont && cantMergeIntoCont == 0);
        boolean selectiveMove = !moveAll && (moveToCont
                ? (countsInInv.size() == 2 && cantMergeIntoCont == 0)
                : (countsInCont.size() == 2 && smallerSlotsAtStart && (cantMergeIntoInv == 0 || numInInv == 0)));

        ArrayDeque<InvAction> clicks = new ArrayDeque<>();
        IdentityHashMap<InvAction, Integer> reserveClicks = new IdentityHashMap<>();

        if (moveToCont) {
            for (int i = containerSlots, j = 0; i < totalSlots; ++i) {
                if (!slots[i].is(Items.FILLED_MAP) || isFillerMap(slots, slots[i], mc.level, cfg))
                    continue;
                int count = slots[i].getCount();
                if (selectiveMove && count != countsInInv.last())
                    continue;
                if (numInCont == 0) {
                    while (j < containerSlots && !slots[j].isEmpty())
                        ++j;
                    if (j >= containerSlots)
                        break;
                }
                if (count == 1 || moveAll) {
                    clicks.add(new InvAction(i, 0, ActionType.SHIFT_CLICK));
                } else {
                    int clicksAtStart = clicks.size();
                    InvAction firstClick;
                    if (count == 2 && numInCont == 0) {
                        firstClick = InventoryTransferPlanner.pickupAmount(clicks, i, count, 1);
                        clicks.add(new InvAction(j, 0, ActionType.CLICK));
                    } else {
                        firstClick = InventoryTransferPlanner.quickMoveAmount(clicks, i, count, 1);
                    }
                    int clicksUsed = clicks.size() - clicksAtStart;
                    if (ClickUtils.getMaxClicks() >= clicksUsed)
                        reserveClicks.put(firstClick, clicksUsed);
                }
                if (numInCont == 0)
                    ++j;
            }
        } else {
            for (int i = containerSlots - 1, j = totalSlots - 1; i >= 0; --i) {
                if (!slots[i].is(Items.FILLED_MAP) || isFillerMap(slots, slots[i], mc.level, cfg))
                    continue;
                int count = slots[i].getCount();
                if (selectiveMove && count != countsInCont.last())
                    continue;
                if (numInInv == 0) {
                    while (j >= containerSlots && !slots[j].isEmpty())
                        --j;
                    if (j < containerSlots)
                        break;
                }
                if (count == 1 || moveAll) {
                    clicks.add(new InvAction(i, 0, ActionType.SHIFT_CLICK));
                } else {
                    int clicksAtStart = clicks.size();
                    InvAction firstClick;
                    if (count == 2 && numInInv == 0) {
                        firstClick = InventoryTransferPlanner.pickupAmount(clicks, i, count, 1);
                        clicks.add(new InvAction(j, 0, ActionType.CLICK));
                    } else {
                        firstClick = InventoryTransferPlanner.quickMoveAmount(clicks, i, count, 1);
                    }
                    int clicksUsed = clicks.size() - clicksAtStart;
                    if (ClickUtils.getMaxClicks() >= clicksUsed)
                        reserveClicks.put(firstClick, clicksUsed);
                }
                if (numInInv == 0)
                    --j;
            }
        }

        ClickUtils.executeClicks(c -> {
            Integer needed = reserveClicks.get(c);
            return needed == null || needed <= ClickUtils.calcAvailableClicks();
        }, () -> {
        }, clicks);
    }

    private static int findCapacityMatch(HashMap<ItemStack, Integer> map, ItemStack target) {
        for (var e : map.entrySet()) {
            if (ItemStack.isSameItemSameComponents(e.getKey(), target))
                return e.getValue();
        }
        return 0;
    }

    private static void consumeCapacity(HashMap<ItemStack, Integer> map, ItemStack target, int amount) {
        for (var e : map.entrySet()) {
            if (ItemStack.isSameItemSameComponents(e.getKey(), target)) {
                e.setValue(e.getValue() - amount);
                return;
            }
        }
    }

    public static void moveMapArtToFromBundle(MapartHelper cfg, boolean reverse) {
        moveMapArtToFromBundle(cfg, null, reverse, false);
    }

    public static void moveMapArtToFromBundle(MapartHelper cfg, Boolean forceStow, boolean reverse, boolean moveAll) {
        if (ClickUtils.hasOngoingClicks())
            return;
        Minecraft mc = Minecraft.getInstance();
        if (!(MultiVersionCompat.getScreen(mc) instanceof AbstractContainerScreen<?> hs) || mc.player == null || mc.level == null)
            return;

        long ts = System.currentTimeMillis();
        if (ts - lastBundleOp < 250L)
            return;
        lastBundleOp = ts;

        ItemStack[] slots = hs.getMenu().slots.stream().map(Slot::getItem).toArray(ItemStack[]::new);
        int slotStart = hs instanceof InventoryScreen ? 9 : hs instanceof CraftingScreen ? 10 : 0;
        int slotEnd = hs instanceof ShulkerBoxScreen ? 27
                : hs.getMenu() instanceof ChestMenu gcsh ? gcsh.getRowCount() * 9
                        : slots.length;
        int bundleSlotStart = slotEnd < slots.length ? slotEnd : slotStart;

        int[] slotsWithMapArt = IntStream.range(slotStart, slotEnd)
                .filter(i -> slots[i].is(Items.FILLED_MAP) && !isFillerMap(slots, slots[i], mc.level, cfg))
                .toArray();
        if (forceStow == Boolean.TRUE && slotsWithMapArt.length == 0 && bundleSlotStart > slotStart) {
            slotsWithMapArt = IntStream.range(bundleSlotStart, slots.length)
                    .filter(i -> slots[i].is(Items.FILLED_MAP) && !isFillerMap(slots, slots[i], mc.level, cfg))
                    .toArray();
        }
        int[] slotsWithBundles = IntStream.range(bundleSlotStart, slots.length).filter(i -> {
            BundleContents contents = slots[i].get(DataComponents.BUNDLE_CONTENTS);
            return contents != null;
        }).toArray();
        if (slotsWithBundles.length == 0 && bundleSlotStart > slotStart) {
            slotsWithBundles = IntStream.range(slotStart, slotEnd).filter(i -> {
                BundleContents contents = slots[i].get(DataComponents.BUNDLE_CONTENTS);
                return contents != null;
            }).toArray();
        }
        BundleContents[] bundles = Arrays.stream(slotsWithBundles)
                .mapToObj(i -> slots[i].get(DataComponents.BUNDLE_CONTENTS))
                .toArray(BundleContents[]::new);

        ItemStack cursorStack = hs.getMenu().getCarried();
        BundleContents cursorBundleContents = cursorStack.get(DataComponents.BUNDLE_CONTENTS);
        boolean cursorIsUsableBundle = cursorBundleContents != null;
        boolean cursorBundleHasMaps = cursorIsUsableBundle
                && InvUtils.bundleItems(cursorBundleContents).anyMatch(s -> s.is(Items.FILLED_MAP));
        boolean anyBundleWithMaps = cursorBundleHasMaps
                || Arrays.stream(bundles).anyMatch(b -> InvUtils.bundleItems(b).anyMatch(s -> s.is(Items.FILLED_MAP)));

        if (slotsWithMapArt.length == 0 && !anyBundleWithMaps)
            return;

        boolean cursorBundleHasSpace = cursorIsUsableBundle && MultiVersionCompat.getBundleWeight(cursorBundleContents).intValue() != 1;
        boolean anyBundleWithSpace = cursorBundleHasSpace
                || Arrays.stream(bundles).anyMatch(b -> MultiVersionCompat.getBundleWeight(b).intValue() != 1);
        boolean doStow = forceStow != null ? forceStow
                : slotsWithMapArt.length > 0 && anyBundleWithSpace
                        && (cfg.bundlePreferStow.get() || !anyBundleWithMaps);

        if (doStow && (slotsWithMapArt.length == 0 || !anyBundleWithSpace))
            return;
        if (!doStow && !anyBundleWithMaps)
            return;

        long numMapsWithCount2 = -1;
        boolean pickup1of2 = doStow && !moveAll
                && Arrays.stream(slotsWithMapArt).allMatch(i -> slots[i].getCount() <= 2)
                && (numMapsWithCount2 = Arrays.stream(slotsWithMapArt).filter(i -> slots[i].getCount() == 2)
                        .count()) > 0;
        boolean stowOnlySingle = !cfg.bundleStowNonSingleMaps.get();
        int[] stowableSlots = !doStow ? new int[0]
                : Arrays.stream(slotsWithMapArt)
                        .filter(i -> pickup1of2 ? slots[i].getCount() == 2
                                : (!stowOnlySingle || slots[i].getCount() == 1))
                        .toArray();
        if (doStow && stowableSlots.length == 0)
            return;
        long numToStow = !doStow ? 0 : pickup1of2 ? numMapsWithCount2 : stowableSlots.length;

        ArrayDeque<InvAction> bodyClicks = new ArrayDeque<>();
        int bundleSlot;
        int stored;
        int bundleStacks;
        boolean pickedUpBundle;

        if (cursorIsUsableBundle) {
            if (pickup1of2)
                return;
            bundleSlot = -1;
            pickedUpBundle = true;
            stored = getNumStored(MultiVersionCompat.getBundleWeight(cursorBundleContents));
            bundleStacks = cursorBundleContents.size();
        } else if (!cursorStack.isEmpty()) {
            return;
        } else {
            BundleSelectPrio pickBy = doStow ? cfg.bundleSelectPrioStow.get() : cfg.bundleSelectPrioTake.get();
            int bestBundleSlot = -1;
            int bestStored = switch (pickBy) {
                case FIRST, LAST, FULLEST, FULLEST_NOT_FULL -> -1;
                case EMPTIEST, EMPTIEST_NOT_EMPTY -> Integer.MAX_VALUE;
            };
            int bestStacks = 0;
            for (int i : slotsWithBundles) {
                BundleContents contents = slots[i].get(DataComponents.BUNDLE_CONTENTS);
                if (contents == null)
                    continue;
                Fraction occ = MultiVersionCompat.getBundleWeight(contents);
                if (doStow ? occ.intValue() == 1 : !InvUtils.bundleItems(contents).anyMatch(s -> s.is(Items.FILLED_MAP)))
                    continue;
                int storedI = getNumStored(occ);
                boolean better = switch (pickBy) {
                    case FIRST, LAST -> true;
                    case FULLEST -> storedI > bestStored;
                    case FULLEST_NOT_FULL -> storedI > bestStored && occ.intValue() != 1;
                    case EMPTIEST -> storedI < bestStored;
                    case EMPTIEST_NOT_EMPTY -> storedI < bestStored && occ.getNumerator() != 0;
                };
                if (better) {
                    bestStored = storedI;
                    bestStacks = contents.size();
                    bestBundleSlot = i;
                    if (pickBy == BundleSelectPrio.FIRST)
                        break;
                }
            }
            if (bestBundleSlot == -1)
                return;
            bundleSlot = bestBundleSlot;
            stored = bestStored;
            bundleStacks = bestStacks;
            pickedUpBundle = !pickup1of2 && (doStow ? numToStow : Math.min(cfg.bundleTakeMax.get(), bundleStacks)) > 2;
        }

        if (doStow) {
            int space = 64 - stored;
            int suckedUp = 0;
            if (reverse)
                ArrayUtils.reverse(stowableSlots);
            for (int i : stowableSlots) {
                int itemCount = pickup1of2 ? 1 : slots[i].getCount();
                int toInsert = Math.min(itemCount, space - suckedUp);
                if (toInsert <= 0)
                    break;
                if (pickedUpBundle) {
                    bodyClicks.add(new InvAction(i, 0, ActionType.CLICK));
                } else {
                    bodyClicks.add(new InvAction(i, pickup1of2 ? 1 : 0, ActionType.CLICK));
                    bodyClicks.add(new InvAction(bundleSlot, 0, ActionType.CLICK));
                    if (!pickup1of2 && itemCount > toInsert) {
                        bodyClicks.add(new InvAction(i, 0, ActionType.CLICK));
                    }
                }
                suckedUp += toInsert;
                if (suckedUp >= space)
                    break;
            }
        } else {
            int withdrawable = Math.min(cfg.bundleTakeMax.get(), bundleStacks);
            int withdrawn = 0;
            int skipLast = hs instanceof InventoryScreen ? 1 : 0;
            if (reverse) {
                for (int i = slotStart; i < slotEnd - skipLast && withdrawn < withdrawable; ++i) {
                    if (!slots[i].isEmpty())
                        continue;
                    if (pickedUpBundle) {
                        bodyClicks.add(new InvAction(i, 1, ActionType.CLICK));
                    } else {
                        bodyClicks.add(new InvAction(bundleSlot, 1, ActionType.CLICK));
                        bodyClicks.add(new InvAction(i, 0, ActionType.CLICK));
                    }
                    ++withdrawn;
                }
            } else {
                int emptySlots = (int) IntStream.range(slotStart, slotEnd - skipLast).filter(i -> slots[i].isEmpty())
                        .count();
                int i = slotEnd - 1 - skipLast;
                for (; emptySlots > withdrawable; --i) {
                    if (slots[i].isEmpty())
                        --emptySlots;
                }
                for (; i >= slotStart && withdrawn < withdrawable; --i) {
                    if (!slots[i].isEmpty())
                        continue;
                    if (pickedUpBundle) {
                        bodyClicks.add(new InvAction(i, 1, ActionType.CLICK));
                    } else {
                        bodyClicks.add(new InvAction(bundleSlot, 1, ActionType.CLICK));
                        bodyClicks.add(new InvAction(i, 0, ActionType.CLICK));
                    }
                    ++withdrawn;
                }
            }
        }

        if (bodyClicks.isEmpty())
            return;

        ArrayDeque<InvAction> clicks = new ArrayDeque<>();
        if (pickedUpBundle && bundleSlot != -1) {
            clicks.add(new InvAction(bundleSlot, 0, ActionType.CLICK));
        }
        clicks.addAll(bodyClicks);
        if (pickedUpBundle && bundleSlot != -1) {
            clicks.add(new InvAction(bundleSlot, 0, ActionType.CLICK));
        }
        ClickUtils.executeClicks(c -> true, () -> {}, clicks);
    }

    private static int getNumStored(Fraction fraction) {
        return (64 / fraction.getDenominator()) * fraction.getNumerator();
    }

    private static void swap(ItemStack[] slots, int i, int j) {
        ItemStack t = slots[i];
        slots[i] = slots[j];
        slots[j] = t;
    }

    private static boolean simShiftClick(ItemStack[] slots, int i, ConstFields f) {
        if (slots[i].isEmpty())
            return true;
        if (i == f.result) {
            for (int j = f.hotbarEnd - 1; j >= f.invStart; --j) {
                if (slots[j].isEmpty()) {
                    swap(slots, i, j);
                    return true;
                }
            }
            return false;
        }
        int start = -1;
        int end = -1;
        if (i >= f.inputStart && i < f.inputEnd) {
            start = f.invStart;
            end = f.hotbarEnd;
        } else if (f == CRAFTER && i >= f.invStart && i < f.hotbarEnd) {
            start = f.inputStart;
            end = f.inputEnd;
        } else if (f == CARTO && i >= f.invStart && i < f.hotbarEnd) {
            if (slots[i].is(Items.FILLED_MAP)) {
                start = 0;
                end = 1;
            } else if (slots[i].is(Items.MAP) || slots[i].is(Items.GLASS_PANE)) {
                start = 1;
                end = 2;
            }
        }
        if (f != CRAFTER && start == -1 && i >= f.invStart && i < f.invEnd) {
            start = f.hotbarStart;
            end = f.hotbarEnd;
        }
        if (f != CRAFTER && start == -1 && i >= f.hotbarStart && i < f.hotbarEnd) {
            start = f.invStart;
            end = f.invEnd;
        }
        if (start == -1)
            return false;
        for (int j = start; j < end; ++j) {
            if (slots[j].isEmpty()) {
                swap(slots, i, j);
                return true;
            }
            if (f == CARTO && ItemStack.isSameItemSameComponents(slots[i], slots[j])) {
                int sum = slots[j].getCount() + slots[i].getCount();
                if (sum <= slots[j].getMaxStackSize()) {
                    slots[j].setCount(sum);
                    slots[i] = ItemStack.EMPTY;
                } else {
                    slots[j].setCount(slots[j].getMaxStackSize());
                    slots[i].setCount(sum - slots[j].getMaxStackSize());
                }
                return true;
            }
        }
        return false;
    }

    private static int getEmptyMapsIntoInput(ArrayDeque<InvAction> clicks, ItemStack[] slots, ConstFields f,
            int amtNeeded, int amtInGrid, int dontLeaveEmptySlotsAfter) {
        for (int j = f.invStart; j < f.hotbarEnd && amtInGrid < amtNeeded; ++j) {
            if (!slots[j].is(Items.MAP))
                continue;
            boolean leaveOne = j > dontLeaveEmptySlotsAfter;
            if (leaveOne && slots[j].getCount() == 1)
                continue;

            int combinedCnt = slots[j].getCount() + amtInGrid;
            int combinedHalfCnt = (slots[j].getCount() + 1) / 2 + amtInGrid;

            if (j >= f.hotbarStart && (!leaveOne || amtInGrid > 0) && slots[j].getCount() >= amtNeeded) {
                clicks.add(new InvAction(f.inputStart + 1, j - f.hotbarStart, ActionType.HOTBAR_SWAP));
                amtInGrid = slots[j].getCount();
                slots[j].setCount(combinedCnt - amtInGrid);
                break;
            } else if (f == CRAFTER && !leaveOne && combinedCnt <= 64) {
                clicks.add(new InvAction(j, 0, ActionType.SHIFT_CLICK));
                slots[j] = ItemStack.EMPTY;
                amtInGrid = combinedCnt;
            } else if (f == CARTO && (!leaveOne || combinedCnt > 64)) {
                clicks.add(new InvAction(j, 0, ActionType.SHIFT_CLICK));
                if (combinedCnt <= 64)
                    slots[j] = ItemStack.EMPTY;
                else
                    slots[j].setCount(combinedCnt - 64);
                amtInGrid = Math.min(combinedCnt, 64);
            } else {
                int sourceCount = slots[j].getCount();
                int amount;
                if (!leaveOne && combinedCnt <= 64)
                    amount = sourceCount;
                else if (sourceCount > 1 && combinedHalfCnt >= amtNeeded && combinedHalfCnt <= 64)
                    amount = Math.ceilDiv(sourceCount, 2);
                else if (!leaveOne || combinedCnt > 64)
                    amount = 64 - amtInGrid;
                else
                    amount = sourceCount - 1;
                InventoryTransferPlanner.transferAmount(clicks, j, f.inputStart + 1, sourceCount, amtInGrid, 64, amount,
                        j >= f.hotbarStart ? j - f.hotbarStart : -1, -1, List.of());
                if (amount == sourceCount)
                    slots[j] = ItemStack.EMPTY;
                else
                    slots[j].setCount(sourceCount - amount);
                amtInGrid += amount;
            }
        }
        return amtInGrid;
    }

    private static int lastEmptySlot(ItemStack[] slots, int end, int start) {
        for (int i = end - 1; i >= start; --i) {
            if (slots[i].isEmpty())
                return i;
        }
        return -1;
    }

    private static String getCustomNameOrNull(ItemStack stack) {
        Component text = stack.get(DataComponents.CUSTOM_NAME);
        return text == null ? null : text.getString();
    }

    private static boolean isMapArtBundle(ItemStack stack) {
        BundleContents contents = stack.get(DataComponents.BUNDLE_CONTENTS);
        return contents != null && !contents.isEmpty()
                && InvUtils.bundleItems(contents).allMatch(s -> s.is(Items.FILLED_MAP));
    }

    public static void copyMapArtInInventory(MapartHelper cfg, boolean forceBundlesOnly) {
        copyMapArtInInventory(cfg, forceBundlesOnly, false);
    }

    public static void copyMapArtInInventory(MapartHelper cfg, boolean forceBundlesOnly, boolean copyMax) {
        if (ClickUtils.hasOngoingClicks())
            return;
        Minecraft mc = Minecraft.getInstance();
        net.minecraft.client.gui.screens.Screen curScreen = MultiVersionCompat.getScreen(mc);
        boolean isCrafter = curScreen instanceof CraftingScreen;
        boolean isCarto = curScreen instanceof CartographyTableScreen;
        if (!(curScreen instanceof InventoryScreen || isCrafter || isCarto))
            return;
        if (mc.player == null)
            return;

        long ts = System.currentTimeMillis();
        if (ts - lastCopy < 250L)
            return;
        lastCopy = ts;

        AbstractContainerMenu handler = ((AbstractContainerScreen<?>) curScreen).getMenu();
        ItemStack[] slots = handler.slots.stream().map(Slot::getItem).toArray(ItemStack[]::new);
        ArrayDeque<InvAction> clicks = new ArrayDeque<>();

        if (!handler.getCarried().isEmpty()) {
            OptionalInt emptySlot = IntStream.range(0, slots.length).filter(i -> slots[i].isEmpty()).findAny();
            if (emptySlot.isEmpty())
                return;
            clicks.add(new InvAction(emptySlot.getAsInt(), 0, ActionType.CLICK));
            slots[emptySlot.getAsInt()] = handler.getCarried();
        }

        ConstFields f = isCrafter ? CRAFTER : isCarto ? CARTO : INV;

        int numEmptyMapsInGrid = 0;
        for (int i = f.inputStart; i < f.inputEnd; ++i) {
            if (slots[i].isEmpty())
                continue;
            if (!slots[i].is(Items.MAP)) {
                if (!simShiftClick(slots, i, f))
                    return;
                clicks.add(new InvAction(i, 0, ActionType.SHIFT_CLICK));
            } else if (i != f.inputStart + 1) {
                if (!simShiftClick(slots, i, f))
                    return;
                clicks.add(new InvAction(i, 0, ActionType.SHIFT_CLICK));
            } else {
                numEmptyMapsInGrid = slots[i].getCount();
            }
        }

        int lastEmptyMapSlot = -1;
        for (int i = f.hotbarEnd - 1; i >= f.invStart; --i) {
            if (slots[i].is(Items.MAP)) {
                lastEmptyMapSlot = i;
                break;
            }
        }
        int totalEmptyMaps = numEmptyMapsInGrid + (lastEmptyMapSlot == -1 ? 0
                : IntStream.rangeClosed(f.invStart, lastEmptyMapSlot)
                        .filter(i -> slots[i].is(Items.MAP)).map(i -> slots[i].getCount()).sum());
        if (totalEmptyMaps == 0) {
            MultiVersionCompat.displayClientMessage(mc.player, Component.literal("MapCopy: No empty maps found"), true);
            return;
        }

        if (forceBundlesOnly) {
            if (Arrays.stream(slots).anyMatch(MapGuiActions::isMapArtBundle)) {
                copyMapArtInBundles(cfg, clicks, slots, f, numEmptyMapsInGrid, totalEmptyMaps, copyMax);
            }
            return;
        }

        int minMapCount = 65;
        int secondMinMapCount = 65;
        for (int i = f.invStart; i < f.hotbarEnd; ++i) {
            if (!slots[i].is(Items.FILLED_MAP))
                continue;
            if (slots[i].getCount() < minMapCount) {
                secondMinMapCount = minMapCount;
                minMapCount = slots[i].getCount();
            }
        }

        if (minMapCount >= 64) {
            if (minMapCount == 65 && Arrays.stream(slots).anyMatch(MapGuiActions::isMapArtBundle)) {
                copyMapArtInBundles(cfg, clicks, slots, f, numEmptyMapsInGrid, totalEmptyMaps, copyMax);
            }
            return;
        }

        secondMinMapCount = Math.min(secondMinMapCount, minMapCount * 2);
        int numSlotsToCopy = 0;
        for (int i = f.invStart; i < f.hotbarEnd; ++i) {
            if (slots[i].is(Items.FILLED_MAP) && slots[i].getCount() == minMapCount)
                ++numSlotsToCopy;
        }
        int emptyMapsPerCopy = secondMinMapCount - minMapCount;
        if (totalEmptyMaps < numSlotsToCopy * emptyMapsPerCopy) {
            MultiVersionCompat.displayClientMessage(mc.player, Component.literal("Insufficient empty maps"), true);
            return;
        }

        boolean copyAll = minMapCount == emptyMapsPerCopy;
        boolean pickupHalf = minMapCount > 1 && (minMapCount + 1) / 2 >= emptyMapsPerCopy;
        int amtPickedUp = pickupHalf ? (minMapCount + 1) / 2 : minMapCount;
        boolean moveExactToCrafter = amtPickedUp == emptyMapsPerCopy
                || (amtPickedUp - emptyMapsPerCopy <= emptyMapsPerCopy);
        boolean leftoversInSlot = moveExactToCrafter && minMapCount > emptyMapsPerCopy;

        IdentityHashMap<InvAction, Integer> reserveClicks = new IdentityHashMap<>();
        for (int i = f.hotbarEnd - 1; i >= f.invStart; --i) {
            if (!slots[i].is(Items.FILLED_MAP) || slots[i].getCount() != minMapCount)
                continue;
            int clicksAtStart = clicks.size();
            InvAction firstClick;
            if (copyAll && i >= f.hotbarStart) {
                clicks.add(firstClick = new InvAction(f.inputStart, i - f.hotbarStart, ActionType.HOTBAR_SWAP));
            } else if (copyAll && f != INV) {
                clicks.add(firstClick = new InvAction(i, 0, ActionType.SHIFT_CLICK));
            } else {
                firstClick = InventoryTransferPlanner.pickupAmount(clicks, i, minMapCount,
                        moveExactToCrafter ? emptyMapsPerCopy : amtPickedUp);
                clicks.add(new InvAction(f.inputStart, 0, ActionType.CLICK));
            }

            if (numEmptyMapsInGrid < emptyMapsPerCopy) {
                numEmptyMapsInGrid = getEmptyMapsIntoInput(clicks, slots, f, emptyMapsPerCopy, numEmptyMapsInGrid,
                        f.hotbarEnd);
            }
            numEmptyMapsInGrid -= emptyMapsPerCopy;

            if (leftoversInSlot || (moveExactToCrafter && lastEmptySlot(slots, f.hotbarEnd, f.invStart) < i)) {
                clicks.add(new InvAction(f.result, 0, ActionType.SHIFT_CLICK));
            } else if (moveExactToCrafter) {
                if (i >= f.hotbarStart) {
                    clicks.add(new InvAction(f.result, i - f.hotbarStart, ActionType.HOTBAR_SWAP));
                } else {
                    clicks.add(new InvAction(f.result, 0, ActionType.CLICK));
                    clicks.add(new InvAction(i, 0, ActionType.CLICK));
                }
                if (minMapCount > 1)
                    clicks.add(new InvAction(f.result, 0, ActionType.SHIFT_CLICK));
            } else {
                for (int j = 0; j < emptyMapsPerCopy; ++j)
                    clicks.add(new InvAction(f.result, 0, ActionType.CLICK));
                clicks.add(new InvAction(i, 0, ActionType.CLICK));
                clicks.add(new InvAction(f.inputStart, 0, ActionType.SHIFT_CLICK));
            }
            int clicksUsed = clicks.size() - clicksAtStart;
            if (clicksUsed <= ClickUtils.getMaxClicks())
                reserveClicks.put(firstClick, clicksUsed);
        }

        if (numEmptyMapsInGrid > 0)
            clicks.add(new InvAction(f.inputStart + 1, 0, ActionType.SHIFT_CLICK));

        ClickUtils.executeClicks(c -> {
            Integer needed = reserveClicks.get(c);
            return needed == null || needed <= ClickUtils.calcAvailableClicks();
        }, () -> {
        }, clicks);
    }

    private static void copyMapArtInBundles(MapartHelper cfg, ArrayDeque<InvAction> clicks, ItemStack[] slots,
            ConstFields f, int numEmptyMapsInGrid, int totalEmptyMaps, boolean copyAll) {
        int[] slotsWithBundles = IntStream.range(f.invStart, f.hotbarEnd).filter(i -> {
            BundleContents contents = slots[i].get(DataComponents.BUNDLE_CONTENTS);
            return contents != null
                    && (contents.isEmpty() || InvUtils.bundleItems(contents).anyMatch(s -> s.is(Items.FILLED_MAP)));
        }).toArray();
        BundleContents[] bundles = Arrays.stream(slotsWithBundles)
                .mapToObj(i -> slots[i].get(DataComponents.BUNDLE_CONTENTS))
                .toArray(BundleContents[]::new);
        int srcBundles = (int) Arrays.stream(bundles).filter(Predicate.not(BundleContents::isEmpty)).count();
        if (srcBundles <= 0)
            return;
        boolean useTempBundle = !cfg.useBundlePacket.get();
        int usableEmptyBundles = bundles.length - srcBundles - (useTempBundle ? 1 : 0);
        if (usableEmptyBundles <= 0) {
            MultiVersionCompat.displayClientMessage(Minecraft.getInstance().player,
                    Component.literal("MapCopy: No empty bundles found"), true);
            return;
        }

        int mapsPerRound = 0;
        int minMapsInSrc = Integer.MAX_VALUE;
        for (BundleContents bc : bundles) {
            if (!bc.isEmpty()) {
                int mapCount = (int) InvUtils.bundleItems(bc).filter(s -> s.is(Items.FILLED_MAP)).count();
                mapsPerRound += mapCount;
                minMapsInSrc = Math.min(minMapsInSrc, mapCount);
            }
        }
        if (mapsPerRound <= 0)
            return;
        if (totalEmptyMaps < minMapsInSrc) {
            MultiVersionCompat.displayClientMessage(Minecraft.getInstance().player,
                    Component.literal("Insufficient empty maps"), true);
            return;
        }

        int destsPerSrc;
        if (copyAll) {
            int maxRoundsByBundles = Math.max(1, usableEmptyBundles / srcBundles);
            int maxRoundsByMaps = totalEmptyMaps / mapsPerRound;
            destsPerSrc = Math.max(1, Math.min(maxRoundsByBundles, Math.max(1, maxRoundsByMaps)));
        } else {
            destsPerSrc = 1;
        }

        TreeMap<Integer, List<Integer>> bundlesToCopy = new TreeMap<>();
        HashSet<Integer> usedDests = new HashSet<>();
        HashSet<Item> srcBundleTypes = new HashSet<>();
        HashSet<Item> dstBundleTypes = new HashSet<>();
        int remainingEmptyMaps = totalEmptyMaps;

        for (int i = 0; i < slotsWithBundles.length; ++i) {
            int s1 = slotsWithBundles[i];
            if (bundles[i].isEmpty())
                continue;
            int mapsInSrc = (int) InvUtils.bundleItems(bundles[i]).filter(s -> s.is(Items.FILLED_MAP)).count();
            int targetDests = Math.min(destsPerSrc, remainingEmptyMaps / mapsInSrc);
            if (targetDests <= 0)
                continue;

            srcBundleTypes.add(slots[s1].getItem());
            ArrayList<Integer> copyDests = new ArrayList<>();
            String name1 = getCustomNameOrNull(slots[s1]);

            if (name1 != null) {
                for (int j = 0; j < slotsWithBundles.length && usedDests.size() < usableEmptyBundles
                        && copyDests.size() < targetDests; ++j) {
                    if (bundles[j].isEmpty() && name1.equals(getCustomNameOrNull(slots[slotsWithBundles[j]]))
                            && usedDests.add(j)) {
                        copyDests.add(j);
                    }
                }
            }
            if (copyDests.size() < targetDests && slots[s1].getItem() != Items.BUNDLE) {
                for (int j = 0; j < slotsWithBundles.length && usedDests.size() < usableEmptyBundles
                        && copyDests.size() < targetDests; ++j) {
                    if (bundles[j].isEmpty() && slots[s1].getItem() == slots[slotsWithBundles[j]].getItem()
                            && (name1 == null || getCustomNameOrNull(slots[slotsWithBundles[j]]) == null)
                            && usedDests.add(j)) {
                        copyDests.add(j);
                    }
                }
            }
            if (copyDests.size() < targetDests) {
                for (int j = 0; j < slotsWithBundles.length && usedDests.size() < usableEmptyBundles
                        && copyDests.size() < targetDests; ++j) {
                    int s2 = slotsWithBundles[j];
                    if (!bundles[j].isEmpty())
                        continue;
                    if (name1 != null && getCustomNameOrNull(slots[s2]) != null
                            && !name1.equals(getCustomNameOrNull(slots[s2])))
                        continue;
                    if (!usedDests.add(j))
                        continue;
                    copyDests.add(j);
                }
            }
            if (copyDests.isEmpty())
                continue;
            remainingEmptyMaps -= copyDests.size() * mapsInSrc;
            for (int j : copyDests)
                dstBundleTypes.add(slots[slotsWithBundles[j]].getItem());
            bundlesToCopy.put(i, copyDests);
        }

        if (bundlesToCopy.isEmpty()) {
            MultiVersionCompat.displayClientMessage(Minecraft.getInstance().player,
                    Component.literal("MapCopy: No matching empty bundles found"), true);
            return;
        }

        int totalCopiesUnit = bundlesToCopy.entrySet().stream()
                .mapToInt(e -> (int) InvUtils.bundleItems(bundles[e.getKey()]).filter(s -> s.is(Items.FILLED_MAP)).count()
                        * e.getValue().size())
                .sum();
        if (totalCopiesUnit == 0)
            return;
        if (totalEmptyMaps < totalCopiesUnit) {
            MultiVersionCompat.displayClientMessage(Minecraft.getInstance().player, Component.literal("Insufficient empty maps"), true);
            return;
        }

        int tempBundleSlot = -1;
        if (useTempBundle) {
            HashSet<Integer> unusedBundles = new HashSet<>(slotsWithBundles.length);
            for (int i = 0; i < slotsWithBundles.length; ++i)
                unusedBundles.add(i);
            for (var e : bundlesToCopy.entrySet()) {
                unusedBundles.remove(e.getKey());
                unusedBundles.removeAll(e.getValue());
            }
            int[] unusedSlots = unusedBundles.stream().mapToInt(Integer::intValue).map(idx -> slotsWithBundles[idx])
                    .toArray();
            boolean anyUnnamedDst = bundlesToCopy.values().stream()
                    .anyMatch(d -> d.stream().anyMatch(idx -> slots[slotsWithBundles[idx]].get(DataComponents.CUSTOM_NAME) == null));
            tempBundleSlot = Arrays.stream(unusedSlots).mapToObj(i -> new PrioAndSlot(
                    (!anyUnnamedDst && slots[i].get(DataComponents.CUSTOM_NAME) != null ? 4 : 0)
                            + (srcBundleTypes.contains(slots[i].getItem()) ? 2 : 0)
                            + (dstBundleTypes.contains(slots[i].getItem()) ? 1 : 0),
                    i)).min(Comparator.naturalOrder()).get().slot;
        }

        boolean reversed = cfg.bundlesAreReversed.get();
        int delayBetweenBundlesMs = (int) Math.round(cfg.bundleCopyDelay.get() * 1000.0);
        int totalDestBundles = bundlesToCopy.values().stream().mapToInt(List::size).sum();
        int completedDestBundles = 0;

        for (var entry : bundlesToCopy.entrySet()) {
            int srcSlot = slotsWithBundles[entry.getKey()];
            BundleContents content = bundles[entry.getKey()];
            for (int d : entry.getValue()) {
                int dstSlot = slotsWithBundles[d];
                if (useTempBundle) {
                    for (int k = 0; k < content.size(); ++k) {
                        clicks.add(new InvAction(srcSlot, 1, ActionType.CLICK));
                        clicks.add(new InvAction(tempBundleSlot, 0, ActionType.CLICK));
                    }
                } else {
                    // Ensure selectedItem starts cleared (-1) so BUNDLE_SELECT(innerSlot) does not toggle off
                    clicks.add(new InvAction(srcSlot, -1, ActionType.BUNDLE_SELECT));
                }
                for (int i = 0; i < content.size(); ++i) {
                    if (useTempBundle) {
                        clicks.add(new InvAction(tempBundleSlot, 1, ActionType.CLICK));
                    } else {
                        int innerSlot = reversed ? 0 : content.size() - 1;
                        clicks.add(new InvAction(srcSlot, innerSlot, ActionType.BUNDLE_SELECT));
                        clicks.add(new InvAction(srcSlot, 1, ActionType.CLICK));
                    }
                    ItemStack item = MultiVersionCompat.getBundleItem(content, reversed ? i : content.size() - 1 - i);
                    if (item.is(Items.FILLED_MAP)) {
                        clicks.add(new InvAction(f.inputStart, 0, ActionType.CLICK));

                        if (numEmptyMapsInGrid < 1) {
                            numEmptyMapsInGrid = getEmptyMapsIntoInput(clicks, slots, f, 1, numEmptyMapsInGrid, 99);
                        }
                        numEmptyMapsInGrid -= 1;
                        clicks.add(new InvAction(f.result, 0, ActionType.CLICK));
                        clicks.add(new InvAction(f.inputStart, 1, ActionType.CLICK));
                        clicks.add(new InvAction(dstSlot, 0, ActionType.CLICK));

                        clicks.add(new InvAction(f.inputStart, 0, ActionType.CLICK));
                        clicks.add(new InvAction(srcSlot, 0, ActionType.CLICK));
                    } else {
                        clicks.add(new InvAction(srcSlot, 0, ActionType.CLICK));
                    }
                }
                ++completedDestBundles;
                if (delayBetweenBundlesMs > 0 && completedDestBundles < totalDestBundles) {
                    clicks.add(new InvAction(delayBetweenBundlesMs, 0, ActionType.WAIT));
                }
            }
        }
        if (numEmptyMapsInGrid > 0)
            clicks.add(new InvAction(f.inputStart + 1, 0, ActionType.SHIFT_CLICK));

        ClickUtils.executeClicks(c -> true, () -> {}, clicks);
    }
}
