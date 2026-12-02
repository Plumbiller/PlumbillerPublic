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
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.CartographyTableScreen;
import net.minecraft.client.gui.screen.ingame.CraftingScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.gui.screen.ingame.ShulkerBoxScreen;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.BundleContentsComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.FilledMapItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.component.type.MapIdComponent;
import net.minecraft.item.map.MapState;
import net.minecraft.registry.Registries;
import net.minecraft.screen.GenericContainerScreenHandler;
import net.minecraft.screen.PlayerScreenHandler;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.text.Text;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.world.World;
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
    private static final ConstFields CARTO = new ConstFields(2, 0, 1, 3, 30, 30, 39);

    private record PrioAndSlot(int p, int slot) implements Comparable<PrioAndSlot> {
        @Override
        public int compareTo(PrioAndSlot o) {
            return p != o.p ? p - o.p : slot - o.slot;
        }
    }

    private MapGuiActions() {
    }

    private static boolean isUnloadedMapArt(World world, ItemStack stack) {
        if (!stack.isOf(Items.FILLED_MAP))
            return false;
        MapState state = FilledMapItem.getMapState(stack.get(DataComponentTypes.MAP_ID), world);
        return state == null || state.colors == null || state.colors.length != 128 * 128;
    }

    private static boolean isLoadedMapArt(World world, ItemStack stack) {
        if (!stack.isOf(Items.FILLED_MAP))
            return false;
        MapState state = FilledMapItem.getMapState(stack.get(DataComponentTypes.MAP_ID), world);
        return state != null && state.colors != null && state.colors.length == 128 * 128;
    }

    private static void requestTextureUpdate(MinecraftClient mc, ItemStack stack) {
        if (mc.world == null || stack == null || !stack.isOf(Items.FILLED_MAP))
            return;
        MapIdComponent mapId = stack.get(DataComponentTypes.MAP_ID);
        if (mapId == null)
            return;
        MapState state = mc.world.getMapState(mapId);
        if (state == null)
            return;
        mc.getMapTextureManager().getTextureId(mapId, state);
        if (!MapStateCacher.hasCacheMarker(state)) {
            MapStateTracker.recordObservedMap(stack, state);
            if (stack.get(DataComponentTypes.CUSTOM_NAME) != null) {
                MapStateCacher.addMapStateByName(stack, state);
            }
        }
    }

    private static void cacheLoadedScreenMaps(MinecraftClient mc) {
        if (mc == null || mc.player == null || mc.world == null || mc.player.currentScreenHandler == null)
            return;
        for (Slot slot : mc.player.currentScreenHandler.slots) {
            InvUtils.getAllNestedItems(slot.getStack())
                    .filter(s -> s.isOf(Items.FILLED_MAP))
                    .forEach(s -> {
                        MapIdComponent id = s.get(DataComponentTypes.MAP_ID);
                        MapState state = id == null ? null : mc.world.getMapState(id);
                        if (state != null && !MapStateCacher.hasCacheMarker(state)) {
                            MapStateTracker.recordObservedMap(s, state);
                            if (s.get(DataComponentTypes.CUSTOM_NAME) != null) {
                                MapStateCacher.addMapStateByName(s, state);
                            }
                        }
                    });
        }
        MapStateCacher.saveAllDirty();
    }

    private static boolean isShulkerBox(ItemStack stack) {
        return !stack.isEmpty() && Registries.ITEM.getId(stack.getItem()).getPath().endsWith("shulker_box");
    }

    private static boolean isUsableForSwap(ItemStack stack) {
        return !isShulkerBox(stack) && stack.get(DataComponentTypes.BUNDLE_CONTENTS) == null;
    }

    private static int[] getUsableHotbarButtons(MinecraftClient mc) {
        DefaultedList<ItemStack> main = MultiVersionCompat.getMainStacks(mc.player.getInventory());
        return IntStream.range(0, 9).filter(hb -> isUsableForSwap(main.get(hb))).toArray();
    }

    public static void loadMapArtFromContainer(MapartHelper cfg) {
        if (ClickUtils.hasOngoingClicks())
            return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!(mc.currentScreen instanceof HandledScreen<?> hs) || mc.player == null || mc.world == null)
            return;

        long ts = System.currentTimeMillis();
        if (ts - lastLoad < 500L)
            return;
        lastLoad = ts;

        if (hs instanceof InventoryScreen) {
            loadMapArtFromBundles(cfg);
            return;
        }

        DefaultedList<Slot> slots = hs.getScreenHandler().slots;
        if (slots.stream().noneMatch(s -> isUnloadedMapArt(mc.world, s.getStack()))) {
            mc.player.sendMessage(Text.literal("MapLoad: all maps in this screen are already loaded."), true);
            return;
        }
        int[] hbButtons = getUsableHotbarButtons(mc);
        if (hbButtons.length == 0) {
            mc.player.sendMessage(Text.literal("MapLoad: need at least one non-map hotbar slot."), true);
            return;
        }

        int[] putBackSlots = new int[hbButtons.length];
        ArrayDeque<InvAction> clicks = new ArrayDeque<>();
        HashSet<Integer> mapIdsToLoad = new HashSet<>();
        int batchSize = Math.min(hbButtons.length, Math.max(1, ClickUtils.getMaxClicks() / 2));

        int hbi = 0;
        for (int i = 0; i < slots.size(); ++i) {
            ItemStack st = slots.get(i).getStack();
            if (!isUnloadedMapArt(mc.world, st))
                continue;
            MapIdComponent id = st.get(DataComponentTypes.MAP_ID);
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
        DefaultedList<ItemStack> main = MultiVersionCompat.getMainStacks(mc.player.getInventory());
        ClickUtils.executeClicks(ignored -> {
            if (mc.player == null || mc.world == null)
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

            if (Arrays.stream(hbButtons).anyMatch(i -> isUnloadedMapArt(mc.world, main.get(i)))) {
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
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!(mc.currentScreen instanceof HandledScreen<?> hs) || mc.player == null || mc.world == null)
            return;

        ScreenHandler handler = hs.getScreenHandler();
        ItemStack[] slots = handler.slots.stream().map(Slot::getStack).toArray(ItemStack[]::new);
        int invStart = hs instanceof InventoryScreen ? 9 : Math.max(0, slots.length - 36);
        int invEnd = hs instanceof InventoryScreen ? 45 : slots.length;

        int[] slotsWithMapArtBundles = IntStream.range(invStart, invEnd).filter(i -> {
            BundleContentsComponent content = slots[i].get(DataComponentTypes.BUNDLE_CONTENTS);
            return content != null && !content.isEmpty() && InvUtils.bundleItems(content).allMatch(s -> s.isOf(Items.FILLED_MAP));
        }).toArray();
        if (slotsWithMapArtBundles.length == 0)
            return;

        int emptyBundleSlot = -1;
        boolean useBundlePacket = cfg.useBundlePacket.get();
        if (!useBundlePacket) {
            OptionalInt opt = IntStream.range(invStart, invEnd).filter(i -> {
                BundleContentsComponent c = slots[i].get(DataComponentTypes.BUNDLE_CONTENTS);
                return c != null && c.isEmpty();
            }).findAny();
            if (opt.isEmpty())
                return;
            emptyBundleSlot = opt.getAsInt();
        }

        int[] emptySlots = IntStream.range(invStart, invEnd - (hs instanceof InventoryScreen ? 1 : 0))
                .filter(i -> slots[i].isEmpty()).toArray();
        if (emptySlots.length == 0)
            return;

        boolean bundlesReversed = cfg.bundlesAreReversed.get();
        ArrayDeque<InvAction> clicks = new ArrayDeque<>();
        IdentityHashMap<InvAction, Integer> ableToSkipClicks = new IdentityHashMap<>();
        IdentityHashMap<InvAction, Object> waitForMapLoadClicks = new IdentityHashMap<>();

        for (int i : slotsWithMapArtBundles) {
            BundleContentsComponent contents = slots[i].get(DataComponentTypes.BUNDLE_CONTENTS);
            if (contents == null || contents.isEmpty())
                continue;
            int numToLoad = (int) InvUtils.bundleItems(contents).filter(s -> isUnloadedMapArt(mc.world, s)).count();
            if (numToLoad == 0)
                continue;

            int j = 0;
            for (; j < contents.size() && !isUnloadedMapArt(mc.world,
                    contents.get(bundlesReversed ? j : contents.size() - 1 - j)); ++j) {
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
                int idx = 0;
                int magic = bundlesReversed ? depthToLoad - 1 : contents.size() - depthToLoad;
                while (idx < depthToLoad) {
                    int k;
                    for (k = 0; k < emptySlots.length && idx < depthToLoad; ++k, ++idx) {
                        subClicks.add(new InvAction(i, bundlesReversed ? magic - k : magic, ActionType.BUNDLE_SELECT));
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

        if (clicks.isEmpty())
            return;

        stateLoadWaitStart = stateUpdateWaitStart = 0;
        ClickUtils.executeClicks(c -> {
            if (mc.player == null || mc.world == null)
                return true;
            Integer skipIfLoaded = ableToSkipClicks.get(c);
            if (skipIfLoaded != null) {
                BundleContentsComponent contents = mc.player.currentScreenHandler.slots.get(c.slot()).getStack()
                        .get(DataComponentTypes.BUNDLE_CONTENTS);
                if (contents != null && InvUtils.bundleItems(contents).allMatch(s -> isLoadedMapArt(mc.world, s))) {
                    for (int k = 0; k < skipIfLoaded; ++k)
                        clicks.remove();
                    return false;
                }
            }
            if (!waitForMapLoadClicks.containsKey(c))
                return true;
            if (Arrays.stream(emptySlots)
                    .anyMatch(slotIdx -> isUnloadedMapArt(mc.world,
                            mc.player.currentScreenHandler.slots.get(slotIdx).getStack()))) {
                if (stateLoadWaitStart == 0)
                    stateLoadWaitStart = System.currentTimeMillis();
                if (System.currentTimeMillis() - stateLoadWaitStart < STATE_LOAD_TIMEOUT)
                    return false;
                stateUpdateWaitStart = stateLoadWaitStart = 0;
                return true;
            } else if (stateUpdateWaitStart == 0) {
                Arrays.stream(emptySlots).mapToObj(slotIdx -> mc.player.currentScreenHandler.slots.get(slotIdx).getStack())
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

    static boolean isFillerMap(ItemStack[] slots, ItemStack stack, World world, MapartHelper cfg) {
        MapIdComponent mapId = stack.get(DataComponentTypes.MAP_ID);
        MapState state = mapId == null ? null : world.getMapState(mapId);
        if (state == null)
            return cfg.skipNullMaps.get() && mapId != null && MapGroupUtils.isConfirmedNull(mapId.id());
        if (!cfg.skipVoidMaps.get())
            return false;
        if (!MapColorUtils.isFullyTransparent(state.colors))
            return false;
        if (stack.get(DataComponentTypes.CUSTOM_NAME) == null)
            return true;
        RelatedMapsData data = MapRelationUtils.getRelatedMapsByName(
                Arrays.asList(slots), stack.getName().getString(), stack.getCount(), state.locked, world);
        return data.slots().stream()
                .map(i -> FilledMapItem.getMapState(slots[i], world))
                .allMatch(s -> s != null && MapColorUtils.isFullyTransparent(s.colors));
    }

    public static void moveMapArtToFromContainer(MapartHelper cfg) {
        moveMapArtToFromContainer(cfg, MultiVersionCompat.isShiftDown());
    }

    public static void moveMapArtToFromContainer(MapartHelper cfg, boolean moveAll) {
        if (ClickUtils.hasOngoingClicks())
            return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!(mc.currentScreen instanceof HandledScreen<?> hs) || mc.player == null || mc.world == null)
            return;
        if (!hs.getScreenHandler().getCursorStack().isEmpty())
            return;
        int totalSlots = hs.getScreenHandler().slots.size();
        if (totalSlots < 63)
            return;
        int containerSlots = totalSlots - 36;
        if (containerSlots != 27 && containerSlots != 54)
            return;

        ItemStack[] slots = hs.getScreenHandler().slots.stream().map(Slot::getStack).toArray(ItemStack[]::new);
        int numInInv = 0, emptySlotsInv = 0;
        TreeSet<Integer> countsInInv = new TreeSet<>();
        HashMap<ItemStack, Integer> invCapacity = new HashMap<>();

        for (int i = containerSlots; i < totalSlots; ++i) {
            ItemStack stack = slots[i];
            if (stack.isEmpty())
                ++emptySlotsInv;
            else if (stack.isOf(Items.FILLED_MAP)) {
                if (isFillerMap(slots, stack, mc.world, cfg))
                    continue;
                MapIdComponent mapId = stack.get(DataComponentTypes.MAP_ID);
                if (mapId != null) {
                    if (mc.world.getMapState(mapId) == null)
                        MapGroupUtils.markMapMissing(mapId.id());
                    else
                        MapGroupUtils.markMapAvailable(mapId.id());
                }
                ++numInInv;
                int count = stack.getCount();
                countsInInv.add(count);
                invCapacity.put(stack, invCapacity.getOrDefault(stack, 0) + (stack.getMaxCount() - count));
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
            else if (stack.isOf(Items.FILLED_MAP)) {
                if (isFillerMap(slots, stack, mc.world, cfg))
                    continue;
                if (!allowAirPockets && emptySlotsCont != 0 && numInInv != 0) {
                    mc.player.sendMessage(Text.literal("MapMove: Air gap in container blocked"), true);
                    return;
                }
                ++numInCont;
                int count = stack.getCount();
                countsInCont.add(count);
                if (count < countsInCont.last())
                    smallerSlotsAtStart = false;
                contCapacity.put(stack, contCapacity.getOrDefault(stack, 0) + (stack.getMaxCount() - count));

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
            if (!s.isOf(Items.FILLED_MAP) || isFillerMap(slots, s, mc.world, cfg))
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
                if (!slots[i].isOf(Items.FILLED_MAP) || isFillerMap(slots, slots[i], mc.world, cfg))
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
                if (!slots[i].isOf(Items.FILLED_MAP) || isFillerMap(slots, slots[i], mc.world, cfg))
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
        }, () -> {}, clicks);
    }

    private static int findCapacityMatch(HashMap<ItemStack, Integer> map, ItemStack target) {
        for (var e : map.entrySet()) {
            if (ItemStack.areItemsAndComponentsEqual(e.getKey(), target))
                return e.getValue();
        }
        return 0;
    }

    private static void consumeCapacity(HashMap<ItemStack, Integer> map, ItemStack target, int amount) {
        for (var e : map.entrySet()) {
            if (ItemStack.areItemsAndComponentsEqual(e.getKey(), target)) {
                e.setValue(e.getValue() - amount);
                return;
            }
        }
    }

    public static void moveMapArtToFromBundle(MapartHelper cfg, boolean reverse) {
        if (ClickUtils.hasOngoingClicks())
            return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!(mc.currentScreen instanceof HandledScreen<?> hs) || mc.player == null || mc.world == null)
            return;

        long ts = System.currentTimeMillis();
        if (ts - lastBundleOp < 250L)
            return;
        lastBundleOp = ts;

        ItemStack[] slots = hs.getScreenHandler().slots.stream().map(Slot::getStack).toArray(ItemStack[]::new);
        int slotStart = hs instanceof InventoryScreen ? 9 : hs instanceof CraftingScreen ? 10 : 0;
        int slotEnd = hs instanceof ShulkerBoxScreen ? 27
                : hs.getScreenHandler() instanceof GenericContainerScreenHandler gcsh ? gcsh.getRows() * 9
                        : slots.length;
        int bundleSlotStart = slotEnd < slots.length ? slotEnd : slotStart;

        int[] slotsWithMapArt = IntStream.range(slotStart, slotEnd)
                .filter(i -> slots[i].isOf(Items.FILLED_MAP) && !isFillerMap(slots, slots[i], mc.world, cfg))
                .toArray();
        int[] slotsWithBundles = IntStream.range(bundleSlotStart, slots.length).filter(i -> {
            BundleContentsComponent contents = slots[i].get(DataComponentTypes.BUNDLE_CONTENTS);
            return contents != null && InvUtils.bundleItems(contents).allMatch(s -> s.isOf(Items.FILLED_MAP));
        }).toArray();
        BundleContentsComponent[] bundles = Arrays.stream(slotsWithBundles)
                .mapToObj(i -> slots[i].get(DataComponentTypes.BUNDLE_CONTENTS))
                .toArray(BundleContentsComponent[]::new);

        ItemStack cursorStack = hs.getScreenHandler().getCursorStack();
        BundleContentsComponent cursorBundleContents = cursorStack.get(DataComponentTypes.BUNDLE_CONTENTS);
        boolean cursorIsUsableBundle = cursorBundleContents != null
                && InvUtils.bundleItems(cursorBundleContents).allMatch(s -> s.isOf(Items.FILLED_MAP));
        boolean cursorBundleHasMaps = cursorIsUsableBundle && !cursorBundleContents.isEmpty();
        boolean anyBundleWithMaps = cursorBundleHasMaps
                || !Arrays.stream(bundles).allMatch(BundleContentsComponent::isEmpty);

        if (slotsWithMapArt.length == 0 && !anyBundleWithMaps)
            return;

        boolean cursorBundleHasSpace = cursorIsUsableBundle && cursorBundleContents.getOccupancy().intValue() != 1;
        boolean anyBundleWithSpace = cursorBundleHasSpace
                || Arrays.stream(bundles).anyMatch(b -> b.getOccupancy().intValue() != 1);
        boolean doStow = slotsWithMapArt.length > 0 && anyBundleWithSpace
                && (cfg.bundlePreferStow.get() || !anyBundleWithMaps);

        long numMapsWithCount2 = -1;
        boolean pickup1of2 = doStow
                && Arrays.stream(slotsWithMapArt).allMatch(i -> slots[i].getCount() <= 2)
                && (numMapsWithCount2 = Arrays.stream(slotsWithMapArt).filter(i -> slots[i].getCount() == 2)
                        .count()) > 0;
        long numToStow = !doStow ? 0 : pickup1of2 ? numMapsWithCount2 : slotsWithMapArt.length;

        ArrayDeque<InvAction> clicks = new ArrayDeque<>();
        int bundleSlot;
        int stored;
        boolean pickedUpBundle;

        if (cursorIsUsableBundle) {
            if (pickup1of2)
                return;
            bundleSlot = -1;
            pickedUpBundle = true;
            stored = getNumStored(cursorBundleContents.getOccupancy());
        } else if (!cursorStack.isEmpty()) {
            return;
        } else {
            BundleSelectPrio pickBy = doStow ? cfg.bundleSelectPrioStow.get() : cfg.bundleSelectPrioTake.get();
            int bestBundleSlot = -1;
            int bestStored = switch (pickBy) {
                case FIRST, LAST, FULLEST, FULLEST_NOT_FULL -> -1;
                case EMPTIEST, EMPTIEST_NOT_EMPTY -> Integer.MAX_VALUE;
            };
            for (int i = 0; i < slots.length; ++i) {
                BundleContentsComponent contents = slots[i].get(DataComponentTypes.BUNDLE_CONTENTS);
                if (contents == null)
                    continue;
                Fraction occ = contents.getOccupancy();
                if (doStow ? occ.intValue() == 1 : occ.getNumerator() == 0)
                    continue;
                if (!InvUtils.bundleItems(contents).allMatch(s -> s.isOf(Items.FILLED_MAP)))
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
                    bestBundleSlot = i;
                    if (pickBy == BundleSelectPrio.FIRST)
                        break;
                }
            }
            if (bestBundleSlot == -1)
                return;
            bundleSlot = bestBundleSlot;
            stored = bestStored;
            pickedUpBundle = !pickup1of2 && (doStow ? numToStow : stored) > 2;
            if (pickedUpBundle) {
                clicks.add(new InvAction(bundleSlot, 0, ActionType.CLICK));
            }
        }

        if (doStow) {
            boolean stowOnlySingle = !cfg.bundleStowNonSingleMaps.get();
            int space = 64 - stored;
            int suckedUp = 0;
            if (reverse)
                ArrayUtils.reverse(slotsWithMapArt);
            for (int i : slotsWithMapArt) {
                if (!slots[i].isOf(Items.FILLED_MAP))
                    continue;
                if (pickup1of2 ? slots[i].getCount() != 2 : (stowOnlySingle && slots[i].getCount() != 1))
                    continue;
                if (pickedUpBundle) {
                    clicks.add(new InvAction(i, 0, ActionType.CLICK));
                } else {
                    clicks.add(new InvAction(i, pickup1of2 ? 1 : 0, ActionType.CLICK));
                    clicks.add(new InvAction(bundleSlot, 0, ActionType.CLICK));
                }
                if (++suckedUp == space)
                    break;
            }
        } else {
            int withdrawable = Math.min(cfg.bundleTakeMax.get(), stored);
            int withdrawn = 0;
            if (reverse) {
                for (int i = slotStart; i < slotEnd && withdrawn < withdrawable; ++i) {
                    if (!slots[i].isEmpty())
                        continue;
                    if (pickedUpBundle) {
                        clicks.add(new InvAction(i, 1, ActionType.CLICK));
                    } else {
                        clicks.add(new InvAction(bundleSlot, 1, ActionType.CLICK));
                        clicks.add(new InvAction(i, 0, ActionType.CLICK));
                    }
                    ++withdrawn;
                }
            } else {
                int skipLast = hs instanceof InventoryScreen ? 1 : 0;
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
                        clicks.add(new InvAction(i, 1, ActionType.CLICK));
                    } else {
                        clicks.add(new InvAction(bundleSlot, 1, ActionType.CLICK));
                        clicks.add(new InvAction(i, 0, ActionType.CLICK));
                    }
                    ++withdrawn;
                }
            }
        }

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
            if (slots[i].isOf(Items.FILLED_MAP)) {
                start = 0;
                end = 1;
            } else if (slots[i].isOf(Items.MAP) || slots[i].isOf(Items.GLASS_PANE)) {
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
            if (f == CARTO && ItemStack.areItemsAndComponentsEqual(slots[i], slots[j])) {
                int sum = slots[j].getCount() + slots[i].getCount();
                if (sum <= slots[j].getMaxCount()) {
                    slots[j].setCount(sum);
                    slots[i] = ItemStack.EMPTY;
                } else {
                    slots[j].setCount(slots[j].getMaxCount());
                    slots[i].setCount(sum - slots[j].getMaxCount());
                }
                return true;
            }
        }
        return false;
    }

    private static int getEmptyMapsIntoInput(ArrayDeque<InvAction> clicks, ItemStack[] slots, ConstFields f,
            int amtNeeded, int amtInGrid, int dontLeaveEmptySlotsAfter) {
        for (int j = f.invStart; j < f.hotbarEnd && amtInGrid < amtNeeded; ++j) {
            if (!slots[j].isOf(Items.MAP))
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
        Text text = stack.get(DataComponentTypes.CUSTOM_NAME);
        return text == null ? null : text.getString();
    }

    private static boolean isMapArtBundle(ItemStack stack) {
        BundleContentsComponent contents = stack.get(DataComponentTypes.BUNDLE_CONTENTS);
        return contents != null && !contents.isEmpty()
                && InvUtils.bundleItems(contents).allMatch(s -> s.isOf(Items.FILLED_MAP));
    }

    public static void copyMapArtInInventory(MapartHelper cfg, boolean forceBundlesOnly) {
        if (ClickUtils.hasOngoingClicks())
            return;
        MinecraftClient mc = MinecraftClient.getInstance();
        boolean isCrafter = mc.currentScreen instanceof CraftingScreen;
        boolean isCarto = mc.currentScreen instanceof CartographyTableScreen;
        if (!(mc.currentScreen instanceof InventoryScreen || isCrafter || isCarto))
            return;
        if (mc.player == null)
            return;

        long ts = System.currentTimeMillis();
        if (ts - lastCopy < 250L)
            return;
        lastCopy = ts;

        ScreenHandler handler = ((HandledScreen<?>) mc.currentScreen).getScreenHandler();
        ItemStack[] slots = handler.slots.stream().map(Slot::getStack).toArray(ItemStack[]::new);
        ArrayDeque<InvAction> clicks = new ArrayDeque<>();

        if (!handler.getCursorStack().isEmpty()) {
            OptionalInt emptySlot = IntStream.range(0, slots.length).filter(i -> slots[i].isEmpty()).findAny();
            if (emptySlot.isEmpty())
                return;
            clicks.add(new InvAction(emptySlot.getAsInt(), 0, ActionType.CLICK));
            slots[emptySlot.getAsInt()] = handler.getCursorStack();
        }

        ConstFields f = isCrafter ? CRAFTER : isCarto ? CARTO : INV;

        int numEmptyMapsInGrid = 0;
        for (int i = f.inputStart; i < f.inputEnd; ++i) {
            if (slots[i].isEmpty())
                continue;
            if (!slots[i].isOf(Items.MAP)) {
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
        for (int i = slots.length - 1; i >= f.invStart; --i) {
            if (slots[i].isOf(Items.MAP)) {
                lastEmptyMapSlot = i;
                break;
            }
        }
        if (lastEmptyMapSlot == -1) {
            mc.player.sendMessage(Text.literal("MapCopy: No empty maps found"), true);
            return;
        }
        int totalEmptyMaps = IntStream.rangeClosed(f.invStart, lastEmptyMapSlot)
                .filter(i -> slots[i].isOf(Items.MAP)).map(i -> slots[i].getCount()).sum();

        if (forceBundlesOnly) {
            if (Arrays.stream(slots).anyMatch(MapGuiActions::isMapArtBundle)) {
                copyMapArtInBundles(cfg, clicks, slots, f, numEmptyMapsInGrid, totalEmptyMaps);
            }
            return;
        }

        int minMapCount = 65;
        int secondMinMapCount = 65;
        for (int i = f.invStart; i < f.hotbarEnd; ++i) {
            if (!slots[i].isOf(Items.FILLED_MAP))
                continue;
            if (slots[i].getCount() < minMapCount) {
                secondMinMapCount = minMapCount;
                minMapCount = slots[i].getCount();
            }
        }

        if (minMapCount >= 64) {
            if (minMapCount == 65 && Arrays.stream(slots).anyMatch(MapGuiActions::isMapArtBundle)) {
                copyMapArtInBundles(cfg, clicks, slots, f, numEmptyMapsInGrid, totalEmptyMaps);
            }
            return;
        }

        secondMinMapCount = Math.min(secondMinMapCount, minMapCount * 2);
        int numSlotsToCopy = 0;
        for (int i = f.invStart; i < f.hotbarEnd; ++i) {
            if (slots[i].isOf(Items.FILLED_MAP) && slots[i].getCount() == minMapCount)
                ++numSlotsToCopy;
        }
        int emptyMapsPerCopy = secondMinMapCount - minMapCount;
        if (totalEmptyMaps < numSlotsToCopy * emptyMapsPerCopy) {
            mc.player.sendMessage(Text.literal("Insufficient empty maps"), true);
            return;
        }

        boolean copyAll = minMapCount == emptyMapsPerCopy;
        boolean pickupHalf = minMapCount > 1 && (minMapCount + 1) / 2 >= emptyMapsPerCopy;
        int amtPickedUp = pickupHalf ? (minMapCount + 1) / 2 : minMapCount;
        boolean moveExactToCrafter = amtPickedUp == emptyMapsPerCopy || (amtPickedUp - emptyMapsPerCopy <= emptyMapsPerCopy);
        boolean leftoversInSlot = moveExactToCrafter && minMapCount > emptyMapsPerCopy;

        IdentityHashMap<InvAction, Integer> reserveClicks = new IdentityHashMap<>();
        for (int i = f.hotbarEnd - 1; i >= f.invStart; --i) {
            if (!slots[i].isOf(Items.FILLED_MAP) || slots[i].getCount() != minMapCount)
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
        }, () -> {}, clicks);
    }

    private static void copyMapArtInBundles(MapartHelper cfg, ArrayDeque<InvAction> clicks, ItemStack[] slots,
            ConstFields f, int numEmptyMapsInGrid, int totalEmptyMaps) {
        int[] slotsWithBundles = IntStream.range(f.invStart, f.hotbarEnd).filter(i -> {
            BundleContentsComponent contents = slots[i].get(DataComponentTypes.BUNDLE_CONTENTS);
            return contents != null && InvUtils.bundleItems(contents).allMatch(s -> s.isOf(Items.FILLED_MAP));
        }).toArray();
        BundleContentsComponent[] bundles = Arrays.stream(slotsWithBundles)
                .mapToObj(i -> slots[i].get(DataComponentTypes.BUNDLE_CONTENTS))
                .toArray(BundleContentsComponent[]::new);
        int srcBundles = (int) Arrays.stream(bundles).filter(Predicate.not(BundleContentsComponent::isEmpty)).count();
        boolean useTempBundle = !cfg.useBundlePacket.get();
        int usableEmptyBundles = bundles.length - srcBundles - (useTempBundle ? 1 : 0);
        if (usableEmptyBundles <= 0)
            return;

        int lastEmptySlot = lastEmptySlot(slots, f.hotbarEnd, f.invStart);
        if (lastEmptySlot == -1
                && Arrays.stream(bundles).anyMatch(b -> InvUtils.bundleItems(b).anyMatch(s -> s.getCount() > 1)))
            return;

        int destsPerSrc = srcBundles > usableEmptyBundles ? 999 : usableEmptyBundles / srcBundles;
        TreeMap<Integer, List<Integer>> bundlesToCopy = new TreeMap<>();
        HashSet<Integer> usedDests = new HashSet<>();
        HashSet<Item> srcBundleTypes = new HashSet<>();
        HashSet<Item> dstBundleTypes = new HashSet<>();

        for (int i = 0; i < slotsWithBundles.length; ++i) {
            int s1 = slotsWithBundles[i];
            if (bundles[i].isEmpty())
                continue;
            srcBundleTypes.add(slots[s1].getItem());
            ArrayList<Integer> copyDests = new ArrayList<>();
            String name1 = getCustomNameOrNull(slots[s1]);

            if (name1 != null) {
                for (int j = 0; j < slotsWithBundles.length && usedDests.size() < usableEmptyBundles
                        && copyDests.size() < destsPerSrc; ++j) {
                    if (bundles[j].isEmpty() && name1.equals(getCustomNameOrNull(slots[slotsWithBundles[j]]))
                            && usedDests.add(j)) {
                        copyDests.add(j);
                    }
                }
            }
            if (copyDests.isEmpty() && slots[s1].getItem() != Items.BUNDLE) {
                for (int j = 0; j < slotsWithBundles.length && usedDests.size() < usableEmptyBundles
                        && copyDests.size() < destsPerSrc; ++j) {
                    if (bundles[j].isEmpty() && slots[s1].getItem() == slots[slotsWithBundles[j]].getItem()
                            && (name1 == null || getCustomNameOrNull(slots[slotsWithBundles[j]]) == null)
                            && usedDests.add(j)) {
                        copyDests.add(j);
                    }
                }
            }
            if (copyDests.isEmpty()) {
                for (int j = 0; j < slotsWithBundles.length && usedDests.size() < usableEmptyBundles
                        && copyDests.size() < destsPerSrc; ++j) {
                    int s2 = slotsWithBundles[j];
                    if (!bundles[j].isEmpty())
                        continue;
                    if (name1 != null && getCustomNameOrNull(slots[s2]) != null
                            && !name1.equals(getCustomNameOrNull(slots[s2])))
                        continue;
                    if (srcBundles != usableEmptyBundles && slots[s1].getItem() != slots[s2].getItem())
                        continue;
                    if (!usedDests.add(j))
                        continue;
                    copyDests.add(j);
                }
            }
            if (copyDests.isEmpty())
                return;
            for (int j : copyDests)
                dstBundleTypes.add(slots[slotsWithBundles[j]].getItem());
            bundlesToCopy.put(i, copyDests);
        }

        int emptyMapsNeeded = bundlesToCopy.entrySet().stream()
                .mapToInt(e -> getNumStored(bundles[e.getKey()].getOccupancy()) * e.getValue().size()).sum();
        if (totalEmptyMaps < emptyMapsNeeded) {
            MinecraftClient.getInstance().player.sendMessage(Text.literal("Insufficient empty maps"), true);
            return;
        }
        if (bundlesToCopy.isEmpty())
            return;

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
                    .anyMatch(d -> d.stream().anyMatch(idx -> slots[slotsWithBundles[idx]].get(DataComponentTypes.CUSTOM_NAME) == null));
            tempBundleSlot = Arrays.stream(unusedSlots).mapToObj(i -> new PrioAndSlot(
                    (!anyUnnamedDst && slots[i].get(DataComponentTypes.CUSTOM_NAME) != null ? 4 : 0)
                            + (srcBundleTypes.contains(slots[i].getItem()) ? 2 : 0)
                            + (dstBundleTypes.contains(slots[i].getItem()) ? 1 : 0),
                    i)).min(Comparator.naturalOrder()).get().slot;
        }

        boolean selectReversed = !useTempBundle && cfg.bundlesAreReversed.get();
        for (var entry : bundlesToCopy.entrySet()) {
            BundleContentsComponent content = bundles[entry.getKey()];
            if (useTempBundle) {
                for (int k = 0; k < content.size(); ++k) {
                    clicks.add(new InvAction(slotsWithBundles[entry.getKey()], 1, ActionType.CLICK));
                    clicks.add(new InvAction(tempBundleSlot, 0, ActionType.CLICK));
                }
            }
            for (int i = 0; i < content.size(); ++i) {
                int count = content.get(i).getCount();
                if (useTempBundle) {
                    clicks.add(new InvAction(tempBundleSlot, 1, ActionType.CLICK));
                } else {
                    int innerSlot = selectReversed ? content.size() - 1 : 0;
                    clicks.add(new InvAction(slotsWithBundles[entry.getKey()], innerSlot, ActionType.BUNDLE_SELECT));
                    clicks.add(new InvAction(slotsWithBundles[entry.getKey()], 1, ActionType.CLICK));
                }
                clicks.add(new InvAction(f.inputStart, 0, ActionType.CLICK));
                boolean didShiftCraft = false;
                for (int d : entry.getValue()) {
                    if (numEmptyMapsInGrid < count) {
                        numEmptyMapsInGrid = getEmptyMapsIntoInput(clicks, slots, f, count, numEmptyMapsInGrid, 99);
                        lastEmptySlot = lastEmptySlot(slots, f.hotbarEnd, f.invStart);
                    }
                    numEmptyMapsInGrid -= count;
                    if (didShiftCraft) {
                        if (lastEmptySlot >= f.hotbarStart) {
                            clicks.add(new InvAction(f.inputStart, lastEmptySlot - f.hotbarStart, ActionType.HOTBAR_SWAP));
                        } else {
                            clicks.add(new InvAction(lastEmptySlot, 0, ActionType.CLICK));
                            clicks.add(new InvAction(f.inputStart, 0, ActionType.CLICK));
                        }
                    }
                    if (lastEmptySlot != -1 && (count > 1 || d == entry.getValue().getLast())) {
                        didShiftCraft = true;
                        clicks.add(new InvAction(f.result, 0, ActionType.SHIFT_CLICK));
                        clicks.add(new InvAction(lastEmptySlot, 1, ActionType.CLICK));
                        clicks.add(new InvAction(slotsWithBundles[d], 0, ActionType.CLICK));
                    } else {
                        didShiftCraft = false;
                        clicks.add(new InvAction(f.result, 0, ActionType.CLICK));
                        clicks.add(new InvAction(f.inputStart, 0, ActionType.CLICK));
                        clicks.add(new InvAction(f.inputStart, 1, ActionType.CLICK));
                        clicks.add(new InvAction(slotsWithBundles[d], 0, ActionType.CLICK));
                    }
                }
                int fromSlot = didShiftCraft ? lastEmptySlot : f.inputStart;
                clicks.add(new InvAction(fromSlot, 0, ActionType.CLICK));
                clicks.add(new InvAction(slotsWithBundles[entry.getKey()], 0, ActionType.CLICK));
            }
        }
        if (numEmptyMapsInGrid > 0)
            clicks.add(new InvAction(f.inputStart + 1, 0, ActionType.SHIFT_CLICK));

        ClickUtils.executeClicks(c -> true, () -> {}, clicks);
    }
}
