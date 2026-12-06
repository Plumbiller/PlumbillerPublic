package com.Plumbiller.publicaddon.mapart;

import com.Plumbiller.publicaddon.mapart.MapRelationUtils.RelatedMapsData;
import com.Plumbiller.publicaddon.mapart.studio.StudioBlueprint;
import com.Plumbiller.publicaddon.mapart.studio.StudioBlueprint.CanvasValidationResult;
import com.Plumbiller.publicaddon.mapart.studio.StudioBlueprint.CellTarget;
import com.Plumbiller.publicaddon.modules.MapartHelper;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.Plumbiller.publicaddon.util.inv.ClickUtils;
import com.Plumbiller.publicaddon.util.inv.ClickUtils.ActionType;
import com.Plumbiller.publicaddon.util.inv.ClickUtils.InvAction;
import com.Plumbiller.publicaddon.util.inv.InvUtils;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.core.Vec3i;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EnderChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

public final class MapPlacementManager {
    private record PosData2D(boolean isSideways, String minPos2, String maxPos2) {
    }

    private record Pos2DPair(String posA1, String posA2, String posB1, String posB2) {
    }

    private record AxisData(int constAxis, int varAxis1, int varAxis2) {
    }

    private record RelPos2D(int a1, int a2, int b1, int b2) {
    }

    private record TrailLenAndScore(int len, long score) {
    }

    private record MapPlacementData(int slot, int bundleSlot, ItemFrame ife, BlockPos bp) {
    }

    private static final PosData2D POS_DATA_404 = new PosData2D(false, null, null);
    private static final Pattern P_OF_SIZE = Pattern.compile("^\\s*(?:of|/)\\s*(0*[1-9]\\d*).*$");

    private final HashMap<String, PosData2D> posData2dForName = new HashMap<>();
    private volatile long restockDeadlineNanos;


    private Direction placeDir;
    private Level placeWorld;
    private ItemFrame lastIfe;
    private ItemFrame lastIfeAuto;
    private ItemStack lastStack;
    private ItemStack lastStackAuto;
    private String lastPosStr;
    private Boolean varAxis1Neg;
    private Boolean varAxis2Neg;
    private Boolean axisMatch;
    private RelatedMapsData currentData;
    private Integer ofSize;
    private Integer rowWidth;
    private final ArrayList<ItemStack> allMapItems = new ArrayList<>();
    private final ArrayList<Integer> stacksHashesForCurrentData = new ArrayList<>();
    private final int[] recentPlaceAttempts = new int[20];
    private int placeAttemptIdx;
    private int lastPlaceAttemptIdx;
    private int ticksSinceInvAction;
    private int ticksSinceStudioAction;
    private int ticksWaitingForManualClick;
    private boolean calledRecalcLayout;
    private boolean handRestockFailed;
    private ItemStack lastHandRestockFallbackStack;


    private Direction removeDir;
    private Level removeWorld;
    private int removeConstAxis;
    private int numMatchingRemoved;
    private ItemFrame lastRemovedIfe;
    private ItemStack lastRemovedStack;
    private final int[] recentRemoveAttempts = new int[20];
    private int removeAttemptIdx;


    private Block iframePlaceAgainstBlock;
    private Item iframeItem;
    private Direction iframeDir;
    private int iframeAxis;
    private final BlockPos[] recentIframeAttempts = new BlockPos[20];
    private int iframeAttemptIdx;

    private record CanvasWarning(BlockPos areaMin, BlockPos areaMax, List<BlockPos> missingSlots, String dimensionId,
            long expiresAtMs) {
    }


    private StudioBlueprint studioBlueprint;
    private int studioProgressNotified = -1;
    private CanvasWarning canvasWarning;


    private final LinkedHashSet<Integer> groupUnhangEntityIds = new LinkedHashSet<>();
    private String groupUnhangLabel;
    private int groupUnhangInitialCount;
    private boolean worldUnhangSelecting = false;
    private boolean worldUnhangUseGreen = false;
    private int ticksSinceUnhangAction = 0;

    private boolean canvasPlacerArmed = false;
    private BlockPos canvasCorner1;
    private BlockPos canvasCorner2;
    private Direction canvasFacing;
    private Item canvasFrameItem = Items.ITEM_FRAME;
    private String canvasDimensionId;
    private int ticksSinceCanvasPlace = 0;

    private final LinkedHashSet<Integer> breakCanvasEntityIds = new LinkedHashSet<>();
    private int breakCanvasInitialCount = 0;
    private boolean breakCanvasSelecting = false;
    private int ticksSinceBreakCanvas = 0;

    private static volatile boolean automatedInteraction = false;

    public static boolean isAutomatedInteraction() {
        return automatedInteraction;
    }

    private static void runAutomatedInteraction(Runnable action) {
        automatedInteraction = true;
        try {
            action.run();
        } finally {
            automatedInteraction = false;
        }
    }

    public void resetAll() {
        disableAutoPlace();
        disableAutoRemove();
        disableIframePlacer();
        clearStudioBlueprint();
        stopGroupUnhang();
        stopCanvasPlacer();
        stopBreakCanvas();
        clearCanvasWarning();
        posData2dForName.clear();
        restockDeadlineNanos = 0;
    }

    public void setStudioBlueprint(StudioBlueprint blueprint) {
        disableAutoPlace();
        stopGroupUnhang();
        this.studioBlueprint = blueprint;
        this.studioProgressNotified = -1;
        this.ticksSinceStudioAction = 0;
    }

    public StudioBlueprint getStudioBlueprint() {
        return studioBlueprint;
    }

    public void clearStudioBlueprint() {
        this.studioBlueprint = null;
        this.studioProgressNotified = -1;
        this.ticksSinceStudioAction = 0;
    }

    public void clearCanvasWarning() {
        this.canvasWarning = null;
    }

    public boolean isGroupUnhangActive() {
        return !groupUnhangEntityIds.isEmpty();
    }

    public int getGroupUnhangRemaining() {
        return groupUnhangEntityIds.size();
    }

    public void startGroupUnhang(List<ItemFrame> targets, String label) {
        clearStudioBlueprint();
        disableAutoPlace();
        clearCanvasWarning();
        groupUnhangEntityIds.clear();
        if (targets != null) {
            for (ItemFrame ife : targets) {
                if (ife != null && ife.getItem().is(Items.FILLED_MAP)) {
                    groupUnhangEntityIds.add(ife.getId());
                }
            }
        }
        groupUnhangLabel = label == null ? "group" : label;
        groupUnhangInitialCount = groupUnhangEntityIds.size();
    }

    public void stopGroupUnhang() {
        groupUnhangEntityIds.clear();
        groupUnhangLabel = null;
        groupUnhangInitialCount = 0;
        worldUnhangSelecting = false;
        worldUnhangUseGreen = false;
        ticksSinceUnhangAction = 0;
    }

    public boolean isWorldUnhangActive() {
        return worldUnhangSelecting || !groupUnhangEntityIds.isEmpty();
    }

    public void startWorldUnhangSelector(Minecraft mc, MapartHelper cfg) {
        clearStudioBlueprint();
        disableAutoPlace();
        stopCanvasPlacer();
        clearCanvasWarning();
        stopGroupUnhang();
        MapFrameSelector.clearSelection();
        worldUnhangSelecting = true;
        MapFrameSelector.setOneShot(true);
        if (cfg != null) {
            if (!cfg.isActive())
                cfg.toggle();
            cfg.selectorEnabled.set(true);
        }
        if (mc != null && mc.player != null) {
            MultiVersionCompat.displayClientMessage(mc.player,
                    Component.literal("§b[Unhang]§r Left-Click Corner 1 and Right-Click Corner 2 on item frames to unhang all maps inside."),
                    false);
        }
    }

    public boolean isCanvasPlacerActive() {
        return canvasPlacerArmed;
    }

    public void startCanvasPlacer(Minecraft mc, MapartHelper cfg) {
        clearStudioBlueprint();
        disableAutoPlace();
        stopGroupUnhang();
        clearCanvasWarning();
        if (cfg != null) {
            if (!cfg.isActive())
                cfg.toggle();
            if (cfg.selectorEnabled.get())
                cfg.selectorEnabled.set(false);
        }
        canvasPlacerArmed = true;
        canvasCorner1 = null;
        canvasCorner2 = null;
        canvasFacing = null;
        canvasFrameItem = Items.ITEM_FRAME;
        canvasDimensionId = null;
        ticksSinceCanvasPlace = 0;
        if (mc != null && mc.player != null) {
            MultiVersionCompat.displayClientMessage(mc.player,
                    Component.literal("§b[Place Canvas]§r Armed! Place an item frame at Corner 1, then another at Corner 2 on the same wall."),
                    false);
        }
    }

    public void stopCanvasPlacer() {
        canvasPlacerArmed = false;
        canvasCorner1 = null;
        canvasCorner2 = null;
        canvasFacing = null;
        canvasDimensionId = null;
        ticksSinceCanvasPlace = 0;
    }

    public boolean isBreakCanvasActive() {
        return breakCanvasSelecting || !breakCanvasEntityIds.isEmpty();
    }

    public void startBreakCanvasSelector(Minecraft mc, MapartHelper cfg) {
        clearStudioBlueprint();
        disableAutoPlace();
        stopGroupUnhang();
        stopCanvasPlacer();
        clearCanvasWarning();
        stopBreakCanvas();
        MapFrameSelector.clearSelection();
        breakCanvasSelecting = true;
        MapFrameSelector.setOneShot(true);
        if (cfg != null) {
            if (!cfg.isActive())
                cfg.toggle();
            cfg.selectorEnabled.set(true);
        }
        if (mc != null && mc.player != null) {
            MultiVersionCompat.displayClientMessage(mc.player,
                    Component.literal("§b[Break Canvas]§r Left-Click Corner 1 and Right-Click Corner 2 to break empty item frames inside."),
                    false);
        }
    }

    public void stopBreakCanvas() {
        breakCanvasEntityIds.clear();
        breakCanvasInitialCount = 0;
        breakCanvasSelecting = false;
        ticksSinceBreakCanvas = 0;
    }

    public void highlightMissingWallPositions(BlockPos areaMin, BlockPos areaMax, List<BlockPos> missingSlots,
            String dimensionId) {
        if (areaMin == null || areaMax == null || missingSlots == null || missingSlots.isEmpty() || dimensionId == null)
            return;
        this.canvasWarning = new CanvasWarning(areaMin, areaMax, new ArrayList<>(missingSlots), dimensionId,
                System.currentTimeMillis() + 15000L);
    }


    public boolean tryArmBlueprintWithWallCheck(Minecraft mc, StudioBlueprint bp, boolean notifyIfUnanchored) {
        clearCanvasWarning();
        if (bp == null || mc == null || mc.player == null || mc.level == null)
            return false;

        if (mc.hitResult instanceof EntityHitResult ehr && ehr.getEntity() instanceof ItemFrame aimed) {
            CanvasValidationResult res = bp.validateWallRoom(mc.level, aimed.blockPosition(), 0, 0,
                    aimed.getNearestViewDirection(), mc.player.getDirection());
            if (!res.fits()) {
                canvasWarning = new CanvasWarning(res.areaMin(), res.areaMax(), res.missingFramePositions(),
                        MultiVersionCompat.getWorldDimensionId(mc.level), System.currentTimeMillis() + 15000L);
                MultiVersionCompat.displayClientMessage(mc.player, Component.literal("§c[Group Hang] " + res.message()
                        + " Missing slots are highlighted in red."), false);
                return false;
            }
            bp.anchorFromTopLeft(res.impliedTopLeft(), aimed.getNearestViewDirection(), mc.player.getDirection());
            setStudioBlueprint(bp);
            MultiVersionCompat.displayClientMessage(mc.player, Component.literal(String.format(
                    "§a[Group Hang] Armed & anchored '%s' (%dx%d). Recipient item frames highlighted in green!",
                    bp.label(), bp.width(), bp.height())), false);
            return true;
        }

        setStudioBlueprint(bp);
        if (notifyIfUnanchored) {
            MultiVersionCompat.displayClientMessage(mc.player, Component.literal(String.format(
                    "§b[Group Hang] Armed '%s' (%dx%d). Place/click 1 map on an item frame to check wall size & anchor.",
                    bp.label(), bp.width(), bp.height())), false);
        }
        return true;
    }


    public boolean validateBlueprintBeforeInteract(Player player, InteractionHand hand, ItemFrame ife,
            MapartHelper cfg) {
        if (studioBlueprint == null || studioBlueprint.isAnchored() || player == null || hand != InteractionHand.MAIN_HAND)
            return false;
        ItemStack stack = player.getItemInHand(hand);
        if (!stack.is(Items.FILLED_MAP))
            return false;
        Level world = MultiVersionCompat.getEntityWorld(player);
        if (world == null)
            return false;

        MapItemSavedData st = MapItem.getSavedData(stack, world);
        UUID cid = st == null ? null : MapGroupUtils.getIdForMapState(st, false);
        int[] cell = studioBlueprint.findUniqueOrFirstCell(cid);
        if (cell == null)
            return false;

        CanvasValidationResult res = studioBlueprint.validateWallRoom(world, ife.blockPosition(), cell[0], cell[1],
                ife.getNearestViewDirection(), player.getDirection());
        if (!res.fits()) {
            canvasWarning = new CanvasWarning(res.areaMin(), res.areaMax(), res.missingFramePositions(),
                    MultiVersionCompat.getWorldDimensionId(world), System.currentTimeMillis() + 15000L);
            clearStudioBlueprint();
            MultiVersionCompat.displayClientMessage(player, Component.literal("§c[Group Hang] " + res.message()
                    + " Refused to arm before placing! Required " + res.neededW() + "x" + res.neededH()
                    + " area is highlighted."), false);
            return true;
        }

        clearCanvasWarning();
        studioBlueprint.anchorFromCell(cell[0], cell[1], ife.blockPosition(), ife.getNearestViewDirection(),
                player.getDirection());
        MultiVersionCompat.displayClientMessage(player, Component.literal(String.format(
                "§a[Group Hang] Anchored %dx%d at (%d,%d). Recipient item frames highlighted in green!",
                studioBlueprint.width(), studioBlueprint.height(), cell[0], cell[1])), false);
        return false;
    }

    private static boolean isMisplacedBlueprintFrame(Minecraft mc, ItemFrame ife, UUID expected) {
        if (ife == null || expected == null || mc == null || mc.level == null)
            return false;
        ItemStack held = ife.getItem();
        if (held.isEmpty())
            return false;
        if (!held.is(Items.FILLED_MAP))
            return true;
        MapItemSavedData st = MapItem.getSavedData(held, mc.level);
        if (st == null && MapStateCacher.loadMapStateByName(held, mc.level)) {
            st = MapItem.getSavedData(held, mc.level);
        }
        if (st == null)
            return false;
        UUID actual = MapGroupUtils.getIdForMapState(st, false);
        return actual != null && !StudioBlueprint.matchesCell(expected, actual);
    }

    public void disableAutoPlace() {
        placeDir = null;
        placeWorld = null;
        lastIfe = lastIfeAuto = null;
        lastStack = lastStackAuto = null;
        lastPosStr = null;
        varAxis1Neg = varAxis2Neg = axisMatch = null;
        currentData = null;
        ofSize = rowWidth = null;
        calledRecalcLayout = handRestockFailed = false;
        allMapItems.clear();
        stacksHashesForCurrentData.clear();
    }

    public void disableAutoRemove() {
        removeDir = null;
        removeWorld = null;
        removeConstAxis = numMatchingRemoved = 0;
        lastRemovedIfe = null;
        lastRemovedStack = null;
    }

    public void disableIframePlacer() {
        iframeDir = null;
        iframeItem = null;
        iframePlaceAgainstBlock = null;
    }

    public boolean hasKnownAutoPlaceLayout() {
        return !stacksHashesForCurrentData.isEmpty();
    }

    public boolean isActivelyRemoving() {
        return removeDir != null;
    }

    private static String getCustomNameOrNull(ItemStack stack) {
        Component text = stack.get(DataComponents.CUSTOM_NAME);
        return text == null ? null : text.getString();
    }


    public InteractionResult onAttackEntity(Player player, Entity entity, MapartHelper cfg) {
        if (studioBlueprint != null && studioBlueprint.isAnchored()) {
            if (entity instanceof ItemFrame ife && studioBlueprint.isPlaneFrame(ife)) {

            } else {
                clearStudioBlueprint();
                MultiVersionCompat.displayClientMessage(player, Component.literal("Studio Blueprint disarmed"), true);
            }
            return InteractionResult.PASS;
        }
        if (cfg.autoHang.get() && hasKnownAutoPlaceLayout()) {
            BlockPos placement;
            if (entity instanceof ItemFrame ife && ife.getItem().is(Items.FILLED_MAP)
                    && ifePosFilter().test(ife)
                    && (placement = getPlacement(ife.getItem(), cfg)) != null
                    && !placement.equals(ife.blockPosition())) {

            } else {
                disableAutoPlace();
            }
        } else if (cfg.autoUnHang.get() && entity instanceof ItemFrame ife
                && ife.getItem().is(Items.FILLED_MAP)) {
            onMapRemoved(ife, cfg);
        }
        return InteractionResult.PASS;
    }

    public InteractionResult onInteractEntity(Player player, InteractionHand hand, Entity entity, MapartHelper cfg) {
        if (!(entity instanceof ItemFrame ife))
            return InteractionResult.PASS;

        if (cfg.autoUnHang.get() && isActivelyRemoving()) {
            disableAutoRemove();
        }
        if (cfg.disallowOffhandIframe.get() && hand != InteractionHand.MAIN_HAND) {
            return InteractionResult.FAIL;
        }
        if (!ife.getItem().isEmpty()) {
            if (studioBlueprint != null && studioBlueprint.isAnchored() && cfg.autoHangAntiRotate.get()
                    && studioBlueprint.isPlaneFrame(ife) && ife.getItem().is(Items.FILLED_MAP)) {
                return InteractionResult.FAIL;
            }
            if (cfg.autoHang.get() && cfg.autoHangAntiRotate.get() && hasKnownAutoPlaceLayout()
                    && ife.getItem().is(Items.FILLED_MAP)
                    && getNearestMapPlacement(player, true, true, cfg) != null) {
                return InteractionResult.FAIL;
            }
            return InteractionResult.PASS;
        }

        ItemStack stack = player.getItemInHand(hand);
        if (cfg.disallowOffhandIframe.get() && restockDeadlineNanos != 0
                && System.nanoTime() < restockDeadlineNanos
                && (stack.isEmpty() || stack.is(Items.FILLED_MAP))) {
            return InteractionResult.FAIL;
        }
        if (!stack.is(Items.FILLED_MAP) || stack.getCount() > 2)
            return InteractionResult.PASS;

        int shSlot = hand == InteractionHand.MAIN_HAND ? MultiVersionCompat.getSelectedSlot(player.getInventory()) : 40;
        MapStateTracker.setCurrentlyBeingPlacedMapArt(stack, shSlot, ife);

        if (studioBlueprint != null) {
            if (!studioBlueprint.isAnchored()) {
                MapItemSavedData st = MapItem.getSavedData(stack, MultiVersionCompat.getEntityWorld(player));
                UUID cid = st == null ? null : MapGroupUtils.getIdForMapState(st, false);
                int[] cell = studioBlueprint.findUniqueOrFirstCell(cid);
                if (cell != null) {
                    studioBlueprint.anchorFromCell(cell[0], cell[1], ife.blockPosition(), ife.getNearestViewDirection(),
                            player.getDirection());
                    MultiVersionCompat.displayClientMessage(player, Component.literal(String.format("Studio Blueprint anchored (%dx%d at cell %d,%d)",
                            studioBlueprint.width(), studioBlueprint.height(), cell[0], cell[1])), true);
                    return InteractionResult.PASS;
                }
            } else {
                return InteractionResult.PASS;
            }
        }

        if (cfg.autoHang.get() && recalcLayout(player, ife, stack, true, cfg)) {
            return InteractionResult.PASS;
        }
        if (cfg.handRestock.get()) {
            tryToStockNextMap(stack, hand, true, cfg);
        }
        return InteractionResult.PASS;
    }

    public void onUseBlock(Player player, Level world, InteractionHand hand, BlockHitResult hitResult, MapartHelper cfg) {
        Item heldItem = player.getItemInHand(hand).getItem();
        if (canvasPlacerArmed && (heldItem == Items.ITEM_FRAME || heldItem == Items.GLOW_ITEM_FRAME)) {
            BlockPos wallBp = hitResult.getBlockPos();
            Direction dir = hitResult.getDirection();
            BlockPos framePos = wallBp.relative(dir);
            String dim = MultiVersionCompat.getWorldDimensionId(world);
            if (canvasCorner1 == null || !dim.equals(canvasDimensionId)) {
                canvasCorner1 = framePos.immutable();
                canvasCorner2 = null;
                canvasFacing = dir;
                canvasFrameItem = heldItem;
                canvasDimensionId = dim;
                MultiVersionCompat.displayClientMessage(player,
                        Component.literal("§b[Place Canvas]§r Corner 1 set! Place an item frame at Corner 2 on the same wall."),
                        false);
            } else if (canvasCorner2 == null) {
                if (dir != canvasFacing || framePos.get(dir.getAxis()) != canvasCorner1.get(dir.getAxis())) {
                    MultiVersionCompat.displayClientMessage(player,
                            Component.literal("§c[Place Canvas]§r Corner 2 must be on the same wall plane and facing!"),
                            false);
                } else {
                    canvasCorner2 = framePos.immutable();
                    int spanX = Math.abs(canvasCorner2.getX() - canvasCorner1.getX()) + 1;
                    int spanY = Math.abs(canvasCorner2.getY() - canvasCorner1.getY()) + 1;
                    int spanZ = Math.abs(canvasCorner2.getZ() - canvasCorner1.getZ()) + 1;
                    int total = spanX * spanY * spanZ;
                    MultiVersionCompat.displayClientMessage(player,
                            Component.literal(String.format("§a[Place Canvas]§r Canvas locked (%d frames). Filling missing spots (green = missing, red = blocked).", total)),
                            false);
                }
            }
            return;
        }
        if (!cfg.iframeAutoPlace.get())
            return;
        if (heldItem != Items.ITEM_FRAME && heldItem != Items.GLOW_ITEM_FRAME)
            return;

        BlockPos bp = hitResult.getBlockPos();
        BlockState bs = world.getBlockState(bp);
        if (!player.isSecondaryUseActive() && opensOnClick(world, bp, bs)) {
            disableIframePlacer();
            return;
        }
        iframePlaceAgainstBlock = bs.getBlock();
        iframeItem = heldItem;
        iframeDir = hitResult.getDirection();
        iframeAxis = switch (iframeDir) {
            case UP, DOWN -> bp.getY();
            case EAST, WEST -> bp.getX();
            case NORTH, SOUTH -> bp.getZ();
        };
    }

    public void onEntityRemoved(Entity entity) {
        if (iframeDir != null && entity instanceof ItemFrame ife
                && ife.getDirection() == iframeDir
                && distFromIframePlane(ife.blockPosition().relative(iframeDir.getOpposite())) == 0
                && (ife.tickCount > 0 || Arrays.stream(recentIframeAttempts)
                        .noneMatch(attempt -> attempt != null && ife.blockPosition().equals(attempt)))
                && Minecraft.getInstance().player != null
                && ife.distanceToSqr(Minecraft.getInstance().player) < 32.0 * 32.0) {
            disableIframePlacer();
        }
    }

    public void onTick(Minecraft mc, MapartHelper cfg) {
        if (mc.player == null || mc.level == null) {
            disableAutoPlace();
            disableAutoRemove();
            disableIframePlacer();
            return;
        }
        if (studioBlueprint != null && studioBlueprint.isAnchored()) {
            tickStudioBlueprint((LocalPlayer) mc.player, cfg);
        } else if (cfg.autoHang.get()) {
            synchronized (stacksHashesForCurrentData) {
                placeNearestMap(mc.player, cfg);
            }
        } else if (hasKnownAutoPlaceLayout()) {
            disableAutoPlace();
        }

        if (cfg.autoUnHang.get()) {
            removeNearestMap(mc, cfg);
        } else if (isActivelyRemoving()) {
            disableAutoRemove();
        }

        if (worldUnhangSelecting && MapFrameSelector.hasCompleteSelection(mc.level)) {
            List<ItemFrame> targets = MapFrameSelector.getSelectedFrames(mc.level).stream()
                    .filter(ife -> ife.getItem().is(Items.FILLED_MAP))
                    .toList();
            MapFrameSelector.clearSelection();
            worldUnhangSelecting = false;
            if (cfg.selectorEnabled.get()) {
                cfg.selectorEnabled.set(false);
            }
            if (targets.isEmpty()) {
                MultiVersionCompat.displayClientMessage(mc.player,
                        Component.literal("§e[Unhang]§r No filled maps found inside selection. Deactivated."),
                        false);
            } else {
                startGroupUnhang(targets, "selection");
                worldUnhangUseGreen = true;
                MultiVersionCompat.displayClientMessage(mc.player,
                        Component.literal(String.format("§a[Unhang]§r Unhanging %d map(s) (highlighted in green)...", targets.size())),
                        false);
            }
        }

        if (!groupUnhangEntityIds.isEmpty()) {
            tickGroupUnhang(mc, cfg);
        }

        if (breakCanvasSelecting && MapFrameSelector.hasCompleteSelection(mc.level)) {
            List<ItemFrame> targets = MapFrameSelector.getSelectedFrames(mc.level).stream()
                    .filter(ife -> ife.isAlive() && ife.getItem().isEmpty())
                    .toList();
            MapFrameSelector.clearSelection();
            breakCanvasSelecting = false;
            if (cfg.selectorEnabled.get()) {
                cfg.selectorEnabled.set(false);
            }
            if (targets.isEmpty()) {
                MultiVersionCompat.displayClientMessage(mc.player,
                        Component.literal("§e[Break Canvas]§r No empty item frames found inside selection. Deactivated."),
                        false);
            } else {
                breakCanvasEntityIds.clear();
                for (ItemFrame f : targets) {
                    breakCanvasEntityIds.add(f.getId());
                }
                breakCanvasInitialCount = breakCanvasEntityIds.size();
                ticksSinceBreakCanvas = 0;
                MultiVersionCompat.displayClientMessage(mc.player,
                        Component.literal(String.format("§c[Break Canvas]§r Breaking %d empty item frame(s)...", breakCanvasInitialCount)),
                        false);
            }
        }

        if (!breakCanvasEntityIds.isEmpty()) {
            tickBreakCanvas(mc, cfg);
        }

        if (canvasPlacerArmed && canvasCorner1 != null && canvasCorner2 != null) {
            tickCanvasPlacer(mc, cfg);
        }

        if (cfg.iframeAutoPlace.get()) {
            tickIframeAutoPlace(mc, cfg);
        } else if (iframeDir != null) {
            disableIframePlacer();
        }
    }


    private PosData2D getPosData2D(List<String> posStrs, boolean isSideways) {
        boolean hasSpace = posStrs.stream().anyMatch(n -> n.indexOf(' ') != -1);
        boolean cutMid = !hasSpace
                && posStrs.stream().allMatch(n -> (n.length() == 2 && n.charAt(0) != '-') || MapRelationUtils.get2dPosCut(n) != -1);
        boolean someSpace = hasSpace && posStrs.stream().anyMatch(n -> n.indexOf(' ') == -1);
        List<String> pos2s;
        if (cutMid) {
            pos2s = posStrs.stream()
                    .map(n -> isSideways
                            ? n.substring(0, n.length() == 2 ? 1 : MapRelationUtils.get2dPosCut(n))
                            : n.substring(n.length() == 2 ? 1 : MapRelationUtils.get2dPosCut(n)))
                    .toList();
        } else if (someSpace) {
            int spaceIdx = posStrs.stream().filter(n -> n.indexOf(' ') != -1).findAny().get().indexOf(' ');
            pos2s = posStrs.stream()
                    .map(n -> isSideways ? n.substring(0, spaceIdx)
                            : n.substring(spaceIdx + (n.indexOf(' ') == spaceIdx ? 1 : 0)))
                    .toList();
        } else if (hasSpace) {
            pos2s = posStrs.stream()
                    .map(n -> isSideways ? n.substring(0, n.indexOf(' ')) : n.substring(n.indexOf(' ') + 1))
                    .toList();
        } else {
            return new PosData2D(isSideways, null, null);
        }
        Comparator<String> c = (a, b) -> {
            if (!Character.isDigit(a.charAt(a.length() - 1)) || !Character.isDigit(b.charAt(b.length() - 1)))
                return a.compareTo(b);
            try {
                return Integer.compare(Integer.parseInt(a), Integer.parseInt(b));
            } catch (NumberFormatException ignored) {
                return a.compareTo(b);
            }
        };
        String min = pos2s.stream().min(c).get();
        String max = pos2s.stream().max(c).get();
        if (min.length() == 1 && !min.matches("[A01TL]"))
            min = null;
        return new PosData2D(isSideways, min, max);
    }

    private int checkComesAfter1d(String posA, String posB) {
        if (posA.equals("L") && posB.equals("M"))
            return 5;
        if (posA.equals("M") && posB.equals("R"))
            return 4;
        if (posA.equals("L") && posB.equals("R"))
            return 4;
        if (posA.equals("9") && posB.equals("A"))
            return 3;
        boolean sameLen = posA.length() == posB.length();
        if (sameLen && !posA.isEmpty() && posA.charAt(0) != '-'
                && posA.regionMatches(0, posB, 0, posA.length() - 1)
                && (posA.codePointAt(posA.length() - 1) + 1 == posB.codePointAt(posB.length() - 1)
                        || (posA.codePointAt(posA.length() - 1) == '9' && posB.codePointAt(posB.length() - 1) == 'A'
                                && posA.length() > 1))) {
            return 5;
        }
        if (posA.matches("-?\\d+") && posB.matches("-?\\d+")) {
            try {
                int a = Integer.parseInt(posA);
                if (a != Integer.MAX_VALUE && a + 1 == Integer.parseInt(posB))
                    return 4;
            } catch (NumberFormatException ignored) {
            }
        }
        return 0;
    }

    private int checkComesAfter2d(Pos2DPair posStrs, PosData2D posData2d) {
        String posA1 = !posData2d.isSideways ? posStrs.posA1 : posStrs.posA2;
        String posA2 = !posData2d.isSideways ? posStrs.posA2 : posStrs.posA1;
        String posB1 = !posData2d.isSideways ? posStrs.posB1 : posStrs.posB2;
        String posB2 = !posData2d.isSideways ? posStrs.posB2 : posStrs.posB1;

        if (posA1.equals(posB1))
            return checkComesAfter1d(posA2, posB2);
        if (posData2d.minPos2 != null) {
            if (posB2.equals(posData2d.minPos2) && posA2.equals(posData2d.maxPos2))
                return -checkComesAfter1d(posA1, posB1);
        } else {
            if (posB2.matches("[A0]") && posData2d.maxPos2 == null ? !posA2.equals(posB2)
                    : posA2.equals(posData2d.maxPos2)) {
                return -Math.max(checkComesAfter1d(posA1, posB1) - 1, 0);
            }
            if (posB2.equals("1") && posData2d.maxPos2 == null ? !posA2.matches("[01]")
                    : posA2.equals(posData2d.maxPos2)) {
                return -Math.max(checkComesAfter1d(posA1, posB1) - 2, 0);
            }
        }
        return 0;
    }

    private Pos2DPair get2dPosStrs(String posA, String posB) {
        int cutA = posA.indexOf(' ');
        int cutB = posB.indexOf(' ');
        int cutSpaceA = 1;
        int cutSpaceB = 1;
        if (cutA == -1 && cutB == -1) {
            if (posA.length() == 2 && posB.length() == 2 && posA.charAt(0) != '-' && posB.charAt(0) != '-') {
                cutA = cutB = 1;
            } else {
                cutA = MapRelationUtils.get2dPosCut(posA);
                cutB = MapRelationUtils.get2dPosCut(posB);
            }
            cutSpaceA = cutSpaceB = 0;
        }
        if (cutA == -1 && cutB == -1)
            return null;
        if ((cutA == -1) != (cutB == -1)) {
            if (cutA != -1 && posA.length() == posB.length() + 1) {
                cutB = cutA;
                cutSpaceB = 0;
            } else if (cutB != -1 && posB.length() == posA.length() + 1) {
                cutA = cutB;
                cutSpaceA = 0;
            } else {
                return null;
            }
        }
        return new Pos2DPair(
                posA.substring(0, cutA), posA.substring(cutA + cutSpaceA),
                posB.substring(0, cutB), posB.substring(cutB + cutSpaceB));
    }

    private int checkComesAfterStrict(String posA, String posB, PosData2D posData2d) {
        if (posA.isBlank() || posB.isBlank() || posA.equals(posB))
            return 1;
        if (posA.equals("T R") && posB.equals("M L"))
            return 5;
        if (posA.equals("M R") && posB.equals("B L"))
            return 5;
        if (posA.equals("T R") && posB.equals("B L"))
            return 4;
        if (posA.matches("[A-Z]9") && posB.matches("[A-Z]10") && posA.charAt(0) == posB.charAt(0))
            return 5;
        if (posData2d == null)
            return checkComesAfter1d(posA, posB);
        if (posData2d.maxPos2 == null) {
            int check1d = checkComesAfter1d(posA, posB);
            if (check1d != 0)
                return check1d;
        }
        Pos2DPair posStrs2d = get2dPosStrs(posA, posB);
        return posStrs2d == null ? checkComesAfter1d(posA, posB) : checkComesAfter2d(posStrs2d, posData2d);
    }

    private int checkComesAfterAnyOrder(String posA, String posB, PosData2D posData2d) {
        int a = checkComesAfterStrict(posA, posB, posData2d);
        int b = checkComesAfterStrict(posB, posA, posData2d);
        return Math.abs(a) > Math.abs(b) ? a : b;
    }

    private boolean simpleCanComeAfter(String name1, String name2) {
        if (name1 == null && name2 == null)
            return true;
        if (name1 == null || name2 == null)
            return false;
        if (name1.equals(name2))
            return true;
        name1 = MapRelationUtils.canonicalName(name1);
        name2 = MapRelationUtils.canonicalName(name2);
        int a = MapRelationUtils.commonPrefixLen(name1, name2);
        int b = MapRelationUtils.commonSuffixLen(name1, name2);
        int o = a - (Math.min(name1.length(), name2.length()) - b);
        if (o > 0) {
            a -= o;
            b -= o;
        }
        String posA = MapRelationUtils.simplifyPosStr(name1.substring(a, name1.length() - b));
        String posB = MapRelationUtils.simplifyPosStr(name2.substring(a, name2.length() - b));
        boolean validA = MapRelationUtils.isValidPosStr(posA);
        boolean validB = MapRelationUtils.isValidPosStr(posB);
        if (!validA && !validB)
            return true;
        if (!validA || !validB)
            return false;
        if ((posA.indexOf(' ') == -1) != (posB.indexOf(' ') == -1))
            return true;
        PosData2D reg = getPosData2D(List.of(posA, posB), false);
        PosData2D rot = getPosData2D(List.of(posA, posB), true);
        return checkComesAfterAnyOrder(posA, posB, reg) != 0 || checkComesAfterAnyOrder(posA, posB, rot) != 0;
    }

    private static String getPosStrFromName(String name, RelatedMapsData data) {
        if (data.prefixLen() == -1)
            return name;
        String noArtist = MapRelationUtils.removeByArtist(name);
        return MapRelationUtils.simplifyPosStr(noArtist.substring(data.prefixLen(), noArtist.length() - data.suffixLen()));
    }

    private int getNextSlotByNameUsingPosData2d(List<ItemStack> slots, RelatedMapsData data, String prevPosStr,
            PosData2D posData2d) {
        int bestSlot = data.slots().getFirst();
        int bestConfidence = 0;
        for (int i : data.slots()) {
            String posStr = getPosStrFromName(getCustomNameOrNull(slots.get(i)), data);
            int confidence = checkComesAfterAnyOrder(prevPosStr, posStr, posData2d);
            if (Math.abs(confidence) > Math.abs(bestConfidence)) {
                bestConfidence = confidence;
                bestSlot = i;
            }
        }
        return bestSlot * (bestConfidence < 0 ? -1 : 1);
    }

    private TrailLenAndScore getTrailLengthAndScore(List<ItemStack> slots, RelatedMapsData data, ItemStack prevMap,
            int prevSlot, PosData2D posData2d, Level world) {
        int trailLength = 0;
        long scoreSum = 0;
        RelatedMapsData copiedData = new RelatedMapsData(data.prefixLen(), data.suffixLen(), new ArrayList<>(data.slots()));
        while (!copiedData.slots().isEmpty()) {
            String prevName = getCustomNameOrNull(prevMap);
            String prevPosStr = getPosStrFromName(prevName, data);
            int i = getNextSlotByNameUsingPosData2d(slots, copiedData, prevPosStr, posData2d);
            int currSlot = Math.abs(i);
            MapItemSavedData prevState = MapItem.getSavedData(prevMap, world);
            MapItemSavedData currState = MapItem.getSavedData(prevMap = slots.get(currSlot), world);
            if (prevState != null && currState != null && i > 0) {
                scoreSum += MapRelationUtils.adjacentEdgeScore(prevState.colors, currState.colors, true);
            }
            copiedData.slots().remove(Integer.valueOf(prevSlot));
            prevSlot = currSlot;
            ++trailLength;
        }
        return new TrailLenAndScore(trailLength, scoreSum);
    }

    private int getNextSlotByName(List<ItemStack> slots, ItemStack prevMap, int prevSlot, Level world) {
        String prevName = getCustomNameOrNull(prevMap);
        MapItemSavedData state = MapItem.getSavedData(prevMap, world);
        Boolean locked = state == null ? null : state.locked;
        RelatedMapsData data = MapRelationUtils.getRelatedMapsByName(slots, prevName, prevMap.getCount(), locked, world);
        data.slots().remove(Integer.valueOf(prevSlot));
        if (data.slots().isEmpty() || data.prefixLen() == -1)
            return -1;

        data.slots().sort((i, j) -> i == 45 ? -99 : (i - j) - (i >= 36 ? 99 : 0));
        String nameWoArtist = MapRelationUtils.removeByArtist(prevName);
        String prevPosStr = MapRelationUtils
                .simplifyPosStr(nameWoArtist.substring(data.prefixLen(), nameWoArtist.length() - data.suffixLen()));

        PosData2D posData2d = posData2dForName.getOrDefault(prevName, POS_DATA_404);
        if (posData2d == POS_DATA_404) {
            List<String> mapNames = Stream.concat(Stream.of(prevName),
                    data.slots().stream().map(i -> getCustomNameOrNull(slots.get(i)))).toList();
            String suffixStr = nameWoArtist.substring(nameWoArtist.length() - data.suffixLen());
            if (suffixStr.matches("\\s*(of|/)\\s*\\d+.*")) {
                posData2d = null;
            } else {
                List<String> mapPosStrs = mapNames.stream().map(n -> getPosStrFromName(n, data)).toList();
                PosData2D sideways = getPosData2D(mapPosStrs, true);
                PosData2D regular = getPosData2D(mapPosStrs, false);
                TrailLenAndScore swTrail = getTrailLengthAndScore(slots, data, prevMap, prevSlot, sideways, world);
                TrailLenAndScore regTrail = getTrailLengthAndScore(slots, data, prevMap, prevSlot, regular, world);
                boolean isSideways = swTrail.len > regTrail.len
                        || (swTrail.len == regTrail.len && swTrail.score > regTrail.score);
                posData2d = isSideways ? sideways : regular;
            }
            for (String n : mapNames)
                posData2dForName.put(n, posData2d);
        }

        int i = getNextSlotByNameUsingPosData2d(slots, data, prevPosStr, posData2d);
        return Math.abs(i);
    }

    private int getNextSlotByImage(List<ItemStack> slots, ItemStack prevMap, int prevSlot, Level world) {
        String prevName = getCustomNameOrNull(prevMap);
        int prevCount = prevMap.getCount();
        MapItemSavedData prevState = MapItem.getSavedData(prevMap, world);
        if (prevState == null)
            return -1;

        List<Integer> relatedSlots = MapRelationUtils
                .getRelatedMapsByName(slots, prevName, prevCount, prevState.locked, world).slots();
        int bestSlot = -1;
        int bestScore = 50;
        for (int i = 0; i < slots.size(); ++i) {
            if (!MapRelationUtils.isMapArtWithCount(slots.get(i), prevCount) || i == prevSlot)
                continue;
            MapItemSavedData state = MapItem.getSavedData(slots.get(i), world);
            if (state == null)
                continue;
            String name = getCustomNameOrNull(slots.get(i));
            if (!simpleCanComeAfter(prevName, name))
                continue;
            int score = Math.max(
                    MapRelationUtils.adjacentEdgeScore(prevState.colors, state.colors, true),
                    (int) (0.8 * MapRelationUtils.adjacentEdgeScore(prevState.colors, state.colors, false)))
                    * (relatedSlots.contains(i) ? 2 : 1);
            if (score > bestScore) {
                bestScore = score;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    private int getNextSlotFirstMap(List<ItemStack> slots, ItemStack prevMap, int prevSlot, Level world) {
        int prevCount = prevMap.getCount();
        MapItemSavedData prevState = MapItem.getSavedData(prevMap, world);
        Boolean prevLocked = prevState == null ? null : prevState.locked;
        String prevName = getCustomNameOrNull(prevMap);
        boolean prevWas1x1 = MapRelationUtils.getRelatedMapsByName(slots, prevName, prevCount, prevLocked, world)
                .slots().size() < 2;

        int bestSlot = -1;
        int bestScore = 0;
        String bestPosStr = null;
        int[] scanOrder = IntStream.concat(
                IntStream.concat(IntStream.range(36, 45), IntStream.range(9, 36)),
                IntStream.of(45)).toArray();
        for (int i : scanOrder) {
            if (!MapRelationUtils.isMapArtWithCount(slots.get(i), prevCount) || i == prevSlot)
                continue;
            if (bestScore < 1) {
                bestScore = 1;
                bestSlot = i;
            }
            MapItemSavedData state = MapItem.getSavedData(slots.get(i), world);
            if (state == null || (prevLocked != null && state.locked != prevLocked))
                continue;
            if (bestScore < 2) {
                bestScore = 2;
                bestSlot = i;
            }
            String name = getCustomNameOrNull(slots.get(i));
            if (name == null)
                continue;
            if (bestScore < 3) {
                bestScore = 3;
                bestSlot = i;
            }
            RelatedMapsData data = MapRelationUtils.getRelatedMapsByName(slots, name, prevCount, prevLocked, world);
            if (data.slots().size() < 2 != prevWas1x1)
                continue;
            if (bestScore < 4) {
                bestScore = 4;
                bestSlot = i;
            }
            String posStr = getPosStrFromName(name, data);
            if (bestPosStr == null || posStr.compareTo(bestPosStr) < 0) {
                bestPosStr = posStr;
                bestScore = 5;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    private boolean isInNearbyItemFrame(ItemStack stack, Player player, int dist) {
        Level world = MultiVersionCompat.getEntityWorld(player);
        return !world.getEntitiesOfClass(
                ItemFrame.class,
                AABB.ofSize(new Vec3(player.getX(), player.getY(), player.getZ()), dist, dist, dist),
                e -> ItemStack.matches(e.getItem(), stack)).isEmpty();
    }

    private List<ItemStack> getSlotsWithBundleSub(List<ItemStack> slots, Player player, String prevName,
            MapartHelper cfg) {
        if (!cfg.restockFromBundle.get())
            return slots;
        boolean anyBundle = slots.stream().map(s -> s.get(DataComponents.BUNDLE_CONTENTS))
                .anyMatch(b -> b != null && !b.isEmpty() && InvUtils.bundleItems(b).allMatch(s -> s.is(Items.FILLED_MAP)));
        if (!anyBundle)
            return slots;
        ArrayList<ItemStack> res = new ArrayList<>(slots);
        for (int i = 0; i < slots.size(); ++i) {
            BundleContents contents = slots.get(i).get(DataComponents.BUNDLE_CONTENTS);
            if (contents == null || contents.isEmpty())
                continue;
            int topIdx = cfg.bundlesAreReversed.get() ? contents.size() - 1 : 0;
            ItemStack stack = MultiVersionCompat.getBundleItem(contents, topIdx);
            if (!stack.is(Items.FILLED_MAP))
                continue;
            if (slots.stream().anyMatch(s -> ItemStack.isSameItemSameComponents(s, stack)))
                continue;
            if (stack.getCount() == 1 && isInNearbyItemFrame(stack, player, 20))
                continue;
            String name = getCustomNameOrNull(stack);
            if ((prevName == null) != (name == null) || (prevName != null && prevName.equals(name)))
                continue;
            res.set(i, stack);
        }
        return res;
    }

    private ItemStack tryToStockNextMap(ItemStack prevMap, InteractionHand hand, boolean allowOtherMapart, MapartHelper cfg) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.level == null)
            return null;
        int prevSlot = hand == InteractionHand.MAIN_HAND
                ? MultiVersionCompat.getSelectedSlot(player.getInventory()) + 36
                : 45;
        List<ItemStack> slots = player.inventoryMenu.slots.stream().map(Slot::getItem).toList();
        String prevName = getCustomNameOrNull(prevMap);
        List<ItemStack> slotsWithBundleSub = getSlotsWithBundleSub(slots, player, prevName, cfg);

        int restockFromSlot = -1;
        if (cfg.restockUseNames.get() && prevName != null) {
            restockFromSlot = getNextSlotByName(slotsWithBundleSub, prevMap, prevSlot, mc.level);
        }
        if (allowOtherMapart && cfg.restockUseImage.get() && restockFromSlot == -1
                && !posData2dForName.containsKey(prevName)) {
            if (MapItem.getSavedData(prevMap, mc.level) != null) {
                restockFromSlot = getNextSlotByImage(slots, prevMap, prevSlot, mc.level);
            }
        }
        if (allowOtherMapart && restockFromSlot == -1) {
            restockFromSlot = getNextSlotFirstMap(slots, prevMap, prevSlot, mc.level);
        }
        if (restockFromSlot == -1)
            return null;

        boolean isHotbarSlot = restockFromSlot >= 36 && restockFromSlot < 45;
        if (prevMap.getCount() > 2 && !isHotbarSlot)
            return null;

        int restockFromSlotFinal = restockFromSlot;
        ItemStack prevMapCopy = prevMap.copy();
        long deadline = restockDeadlineNanos = System.nanoTime() + 3_000_000_000L;
        new Thread(() -> {
            while (restockDeadlineNanos == deadline && mc.player == player && !player.getAbilities().instabuild
                    && MapStateTracker.hasCurrentlyBeingPlacedMapArt() && System.nanoTime() < deadline) {
                Thread.yield();
            }
            if (restockDeadlineNanos != deadline || mc.player != player || System.nanoTime() >= deadline)
                return;
            mc.execute(() -> {
                try {
                    if (restockDeadlineNanos != deadline || mc.player != player || !player.isAlive()
                            || System.nanoTime() >= deadline)
                        return;
                    if (!(allowOtherMapart ? cfg.handRestock.get() : cfg.autoHang.get()))
                        return;
                    if (!player.getAbilities().instabuild
                            && ItemStack.matches(player.inventoryMenu.slots.get(prevSlot).getItem(), prevMapCopy)) {
                        return;
                    }
                    int selected = MultiVersionCompat.getSelectedSlot(player.getInventory());
                    if (slots.get(restockFromSlotFinal).get(DataComponents.BUNDLE_CONTENTS) != null) {
                        ArrayDeque<InvAction> clicks = new ArrayDeque<>();
                        clicks.add(new InvAction(restockFromSlotFinal, 1, ActionType.CLICK));
                        clicks.add(new InvAction(36 + selected, 0, ActionType.CLICK));
                        ClickUtils.executeClicks(c -> true, () -> {}, clicks);
                    } else if (isHotbarSlot) {
                        MultiVersionCompat.setSelectedSlot(player.getInventory(), restockFromSlotFinal - 36);
                    } else if (mc.gameMode != null) {
                        MultiVersionCompat.clickSlot(mc, 0, restockFromSlotFinal, selected, ActionType.HOTBAR_SWAP,
                                player);
                    }
                } finally {
                    if (restockDeadlineNanos == deadline)
                        restockDeadlineNanos = 0;
                }
            });
        }, "Plumbiller-hand-restock").start();
        return slots.get(restockFromSlot);
    }


    private static AxisData getAxisData(ItemFrame ife) {
        BlockPos bp = ife.blockPosition();
        return switch (ife.getDirection()) {
            case UP, DOWN -> new AxisData(bp.getY(), bp.getX(), bp.getZ());
            case EAST, WEST -> new AxisData(bp.getX(), bp.getY(), bp.getZ());
            case NORTH, SOUTH -> new AxisData(bp.getZ(), bp.getX(), bp.getY());
        };
    }

    private static int intFromPos(String pos) {
        if (pos.charAt(0) < 'A' || pos.charAt(0) > 'Z')
            return Integer.parseInt(pos);
        int res = pos.charAt(0) - 'A';
        for (int i = 1; i < pos.length(); ++i) {
            res *= 26;
            res += pos.charAt(i) - 'A';
        }
        return res;
    }

    private static int intFromTLBR(char c, boolean hasM) {
        return switch (c) {
            case 'T', 'L' -> 0;
            case 'M' -> 1;
            case 'B', 'R' -> hasM ? 2 : 1;
            default -> throw new IllegalArgumentException();
        };
    }

    private static boolean posStrIs1D(String posStr) {
        return posStr.matches("[1-9][0-9]*|[A-Z]");
    }

    private RelPos2D getRelativePosPair(String posA, String posB) {
        if (ofSize != null) {
            if (!posStrIs1D(posA) || !posStrIs1D(posB))
                return null;
            boolean numA = Character.isDigit(posA.charAt(0));
            boolean numB = Character.isDigit(posB.charAt(0));
            if (numA != numB)
                return null;
            int a = numA ? Integer.parseInt(posA) - 1 : posA.charAt(0) - 'A';
            int b = numB ? Integer.parseInt(posB) - 1 : posB.charAt(0) - 'A';
            return rowWidth != null ? new RelPos2D(a % rowWidth, a / rowWidth, b % rowWidth, b / rowWidth) : null;
        }
        if (posA.matches("[TMB] [LMR]") && posB.matches("[TMB] [LMR]")) {
            boolean hasM1 = currentData.slots().stream()
                    .anyMatch(i -> getPosStrFromItem(allMapItems.get(i)).charAt(0) == 'M');
            boolean hasM2 = currentData.slots().stream()
                    .anyMatch(i -> getPosStrFromItem(allMapItems.get(i)).charAt(2) == 'M');
            return new RelPos2D(
                    intFromTLBR(posA.charAt(0), hasM1), intFromTLBR(posA.charAt(2), hasM2),
                    intFromTLBR(posB.charAt(0), hasM1), intFromTLBR(posB.charAt(2), hasM2));
        }
        int cutA = posA.indexOf(' ');
        int cutB = posB.indexOf(' ');
        int cutSpaceA = 1;
        int cutSpaceB = 1;
        if (cutA == -1 && cutB == -1) {
            if (posA.length() == 2 && posB.length() == 2 && posA.charAt(0) != '-' && posB.charAt(0) != '-') {
                cutA = cutB = 1;
            } else {
                cutA = MapRelationUtils.get2dPosCut(posA);
                cutB = MapRelationUtils.get2dPosCut(posB);
            }
            cutSpaceA = cutSpaceB = 0;
        }
        if (cutA == -1 && cutB == -1)
            return null;
        if ((cutA == -1) != (cutB == -1)) {
            if (cutA != -1 && posA.length() == posB.length() + 1) {
                cutB = cutA;
                cutSpaceB = 0;
            } else if (cutB != -1 && posB.length() == posA.length() + 1) {
                cutA = cutB;
                cutSpaceA = 0;
            } else {
                return null;
            }
        }
        String posA1 = posA.substring(0, cutA);
        String posA2 = posA.substring(cutA + cutSpaceA);
        String posB1 = posB.substring(0, cutB);
        String posB2 = posB.substring(cutB + cutSpaceB);
        if (Stream.of(posA1, posA2, posB1, posB2).anyMatch(p -> !p.matches("[A-Z]+|-?[0-9]+")))
            return null;
        return new RelPos2D(intFromPos(posA1), intFromPos(posA2), intFromPos(posB1), intFromPos(posB2));
    }

    private String getPosStrFromItem(ItemStack stack) {
        return getPosStrFromName(stack.getHoverName().getString(), currentData);
    }

    private boolean isPartOfCurrentAutoPlace(ItemStack stack) {
        int hashCode = ItemStack.hashItemAndComponents(stack);
        if (stacksHashesForCurrentData.contains(hashCode))
            return true;
        RelatedMapsData data = MapRelationUtils.getRelatedMapsByName0(List.of(lastStack, stack), placeWorld);
        if (data.slots().size() != 2 || data.prefixLen() == -1)
            return false;
        stacksHashesForCurrentData.add(hashCode);
        return true;
    }

    private Predicate<ItemFrame> ifePosFilter() {
        return switch (placeDir) {
            case UP, DOWN -> ife -> ife.getDirection() == placeDir && ife.getBlockY() == lastIfe.getBlockY();
            case EAST, WEST -> ife -> ife.getDirection() == placeDir && ife.getBlockX() == lastIfe.getBlockX();
            case NORTH, SOUTH -> ife -> ife.getDirection() == placeDir && ife.getBlockZ() == lastIfe.getBlockZ();
        };
    }

    private List<ItemFrame> getReachableItemFrames(Player player, double scanDist) {
        AABB box = player.getBoundingBox().inflate(scanDist, scanDist, scanDist);
        return MultiVersionCompat.getEntityWorld(player).getEntitiesOfClass(ItemFrame.class, box, ifePosFilter());
    }

    private BlockPos getRelativeBp(AxisData data, boolean axis, boolean neg) {
        int offset = neg ? -1 : 1;
        return switch (placeDir) {
            case UP, DOWN -> axis
                    ? new BlockPos(data.varAxis1 + offset, data.constAxis, data.varAxis2)
                    : new BlockPos(data.varAxis1, data.constAxis, data.varAxis2 + offset);
            case EAST, WEST -> axis
                    ? new BlockPos(data.constAxis, data.varAxis1 + offset, data.varAxis2)
                    : new BlockPos(data.constAxis, data.varAxis1, data.varAxis2 + offset);
            case NORTH, SOUTH -> axis
                    ? new BlockPos(data.varAxis1 + offset, data.varAxis2, data.constAxis)
                    : new BlockPos(data.varAxis1, data.varAxis2 + offset, data.constAxis);
        };
    }

    private boolean checkPosMatch1D(ItemFrame ife, int pos) {
        return ife != null && isPartOfCurrentAutoPlace(ife.getItem())
                && Integer.parseInt(getPosStrFromItem(ife.getItem())) == pos;
    }

    private boolean calcWidthUsingAdjIFrames(Player player, AxisData currAxisData, int a, int b, MapartHelper cfg) {
        double scanDist = cfg.autoHangReach.get() + 3.0;
        Map<Vec3i, ItemFrame> ifes = getReachableItemFrames(player, scanDist).stream()
                .collect(Collectors.toMap(ItemFrame::blockPosition, Function.identity(), (x, y) -> x));

        int rowOffset = a - b;
        boolean rowAxisNeg = axisMatch ? varAxis1Neg : varAxis2Neg;
        ItemFrame ifeExtendingRow = ifes.get(getRelativeBp(currAxisData, axisMatch, (rowOffset > 0) == rowAxisNeg));
        if (ifeExtendingRow != null && isPartOfCurrentAutoPlace(ifeExtendingRow.getItem()))
            return false;
        boolean emptyRowExtend = ifeExtendingRow != null && ifeExtendingRow.getItem().isEmpty();

        int candidateWidth = Math.abs(rowOffset) + 1;
        int minPos = Math.min(a, b);
        int maxPos = Math.max(a, b);
        Boolean isTopOrBottomRow = maxPos < candidateWidth ? Boolean.TRUE
                : minPos >= ofSize - candidateWidth ? Boolean.FALSE : null;
        Boolean colOffsetNeg = axisMatch ? varAxis2Neg : varAxis1Neg;
        if (isTopOrBottomRow != null && colOffsetNeg != null) {
            ItemFrame ifeOnNextRow = ifes
                    .get(getRelativeBp(currAxisData, !axisMatch, colOffsetNeg ^ !isTopOrBottomRow));
            if (emptyRowExtend) {
                if (checkPosMatch1D(ifeOnNextRow, isTopOrBottomRow ? maxPos + 1 : minPos - 1))
                    rowWidth = candidateWidth;
            } else if (ifeOnNextRow != null && ifeOnNextRow.getItem().isEmpty()) {
                rowWidth = candidateWidth;
            }
            return false;
        }
        ItemFrame ifeColNeg = ifes.get(getRelativeBp(currAxisData, !axisMatch, true));
        if (ifeColNeg != null && isPartOfCurrentAutoPlace(ifeColNeg.getItem())) {
            return recalcLayout(player, ifeColNeg, ifeColNeg.getItem(), false, cfg);
        }
        ItemFrame ifeColPos = ifes.get(getRelativeBp(currAxisData, !axisMatch, false));
        if (ifeColPos != null && isPartOfCurrentAutoPlace(ifeColPos.getItem())) {
            return recalcLayout(player, ifeColPos, ifeColPos.getItem(), false, cfg);
        }
        if (emptyRowExtend)
            return false;
        boolean emptyColNeg = ifeColNeg != null && ifeColNeg.getItem().isEmpty();
        boolean emptyColPos = ifeColPos != null && ifeColPos.getItem().isEmpty();
        if (!emptyColNeg && !emptyColPos)
            return false;
        if (emptyColNeg != emptyColPos && isTopOrBottomRow != null) {
            boolean colIsNeg = emptyColNeg ^ !isTopOrBottomRow;
            if (axisMatch)
                varAxis2Neg = colIsNeg;
            else
                varAxis1Neg = colIsNeg;
        }
        if (b == 0 || b == ofSize - 1) {
            rowWidth = candidateWidth;
            return true;
        }
        return false;
    }

    private boolean tryActivateFromSymbolicPos(Player player, ItemFrame ife, ItemStack stack,
            MapartHelper cfg) {
        if (ife.getRotation() % 4 != 0)
            return false;
        ArrayList<ItemStack> mapItems = new ArrayList<>();
        mapItems.add(stack);
        Level world = MultiVersionCompat.getEntityWorld(player);
        NonNullList<ItemStack> main = MultiVersionCompat.getMainStacks(player.getInventory());
        InvUtils.getAllNestedItems(main.stream()).filter(s -> s.is(Items.FILLED_MAP)).forEach(mapItems::add);
        Direction ifeDir = ife.getDirection();
        AxisData ifeAxisData = getAxisData(ife);
        double scanDist = cfg.autoHangReach.get() + 2.0;
        world.getEntitiesOfClass(ItemFrame.class, player.getBoundingBox().inflate(scanDist),
                otherIfe -> otherIfe.getDirection() == ifeDir
                        && getAxisData(otherIfe).constAxis == ifeAxisData.constAxis)
                .stream().map(ItemFrame::getItem).filter(s -> s.is(Items.FILLED_MAP))
                .forEach(mapItems::add);

        RelatedMapsData data = MapRelationUtils.getRelatedMapsByName0(mapItems, world);
        if (data.prefixLen() == -1)
            return false;
        HashSet<String> posStrs = new HashSet<>();
        for (int slot : data.slots()) {
            String posStr = getPosStrFromName(mapItems.get(slot).getHoverName().getString(), data);
            if (!posStr.matches("[TMB] [LMR]"))
                return false;
            posStrs.add(posStr);
        }
        boolean hasM1 = posStrs.stream().anyMatch(pos -> pos.charAt(0) == 'M');
        boolean hasM2 = posStrs.stream().anyMatch(pos -> pos.charAt(2) == 'M');
        if (posStrs.size() != (hasM1 ? 3 : 2) * (hasM2 ? 3 : 2))
            return false;

        placeDir = ifeDir;
        placeWorld = MultiVersionCompat.getEntityWorld(ife);
        lastPosStr = getPosStrFromName(stack.getHoverName().getString(), data);
        currentData = data;
        allMapItems.addAll(mapItems);
        switch (placeDir) {
            case UP -> {
                axisMatch = false;
                varAxis1Neg = false;
                varAxis2Neg = false;
            }
            case DOWN -> {
                axisMatch = false;
                varAxis1Neg = false;
                varAxis2Neg = true;
            }
            case NORTH -> {
                axisMatch = false;
                varAxis1Neg = true;
                varAxis2Neg = true;
            }
            case SOUTH -> {
                axisMatch = false;
                varAxis1Neg = false;
                varAxis2Neg = true;
            }
            case WEST -> {
                axisMatch = true;
                varAxis1Neg = true;
                varAxis2Neg = false;
            }
            case EAST -> {
                axisMatch = true;
                varAxis1Neg = true;
                varAxis2Neg = true;
            }
        }
        currentData.slots().stream().map(i -> ItemStack.hashItemAndComponents(allMapItems.get(i)))
                .forEach(stacksHashesForCurrentData::add);
        return true;
    }

    private boolean recalcLayout(Player player, ItemFrame currIfe, ItemStack currStack,
            boolean updateLastIfe, MapartHelper cfg) {
        synchronized (stacksHashesForCurrentData) {
            Component currNameText = currStack.get(DataComponents.CUSTOM_NAME);
            if (currNameText == null)
                return false;
            String currName = currNameText.getString();
            String currPosStr = null;
            try {
                if (!cfg.autoHang.get() || currIfe == null || currStack.getCount() != 1) {
                    disableAutoPlace();
                    return false;
                }
                if (lastIfe == null) {
                    return tryActivateFromSymbolicPos(player, currIfe, currStack, cfg);
                }
                if ((placeDir = currIfe.getDirection()) != lastIfe.getDirection()) {
                    disableAutoPlace();
                    return false;
                }
                if ((placeWorld = MultiVersionCompat.getEntityWorld(currIfe)) != MultiVersionCompat
                        .getEntityWorld(lastIfe)) {
                    disableAutoPlace();
                    return false;
                }
                AxisData currAxisData = getAxisData(currIfe);
                AxisData lastAxisData = getAxisData(lastIfe);
                if (currAxisData.constAxis != lastAxisData.constAxis) {
                    disableAutoPlace();
                    return false;
                }
                int ifeOffset1 = currAxisData.varAxis1 - lastAxisData.varAxis1;
                int ifeOffset2 = currAxisData.varAxis2 - lastAxisData.varAxis2;
                if (ifeOffset1 == 0 && ifeOffset2 == 0) {
                    disableAutoPlace();
                    return false;
                }
                RelatedMapsData data = MapRelationUtils.getRelatedMapsByName0(List.of(currStack, lastStack),
                        placeWorld);
                if (data.slots().size() != 2 || data.prefixLen() == -1) {
                    disableAutoPlace();
                    return false;
                }
                boolean fetchData = currentData == null;
                if (fetchData) {
                    allMapItems.add(currStack);
                    allMapItems.add(lastStack);
                    NonNullList<ItemStack> main = MultiVersionCompat.getMainStacks(player.getInventory());
                    InvUtils.getAllNestedItems(main.stream()).filter(s -> s.is(Items.FILLED_MAP))
                            .forEach(allMapItems::add);
                    currentData = MapRelationUtils.getRelatedMapsByName0(allMapItems, placeWorld);
                    if (currentData.slots().size() <= 3) {
                        disableAutoPlace();
                        return false;
                    }
                    getReachableItemFrames(player, cfg.autoHangReach.get() + 2.0).stream()
                            .map(ItemFrame::getItem).filter(s -> s.is(Items.FILLED_MAP))
                            .forEach(allMapItems::add);
                    currentData = MapRelationUtils.getRelatedMapsByName0(allMapItems, placeWorld);
                    if (currentData.prefixLen() == -1) {
                        disableAutoPlace();
                        return false;
                    }
                    String nameWoArtist = MapRelationUtils.removeByArtist(currName);
                    String suffixStr = nameWoArtist.substring(nameWoArtist.length() - currentData.suffixLen());
                    Matcher m = P_OF_SIZE.matcher(suffixStr);
                    if (posStrIs1D(getPosStrFromItem(currStack)) && m.find()) {
                        ofSize = Integer.parseInt(m.group(1));
                    }
                }
                currPosStr = getPosStrFromName(currName, currentData);
                if (fetchData || lastPosStr == null)
                    lastPosStr = getPosStrFromItem(lastStack);
                if (fetchData && ofSize == null && posStrIs1D(currPosStr)) {
                    if (!posStrIs1D(lastPosStr)) {
                        disableAutoPlace();
                        return false;
                    }
                    HashSet<Integer> hashes = new HashSet<>();
                    allMapItems.stream().map(s -> ItemStack.hashItemAndComponents(s)).forEach(hashes::add);
                    ofSize = hashes.size();
                }

                if (ofSize != null && rowWidth == null) {
                    if (!currPosStr.matches("-?\\d+") || Math.abs(ifeOffset1) > ofSize || Math.abs(ifeOffset2) > ofSize) {
                        disableAutoPlace();
                        return false;
                    }
                    int a = Integer.parseInt(currPosStr) - 1;
                    int b = Integer.parseInt(lastPosStr) - 1;
                    if (a >= ofSize || b >= ofSize || a < 0 || b < 0 || a == b) {
                        disableAutoPlace();
                        return false;
                    }
                    int posOffset = a - b;
                    if (ifeOffset1 == 0 || ifeOffset2 == 0) {
                        int ifeOffset = ifeOffset1 + ifeOffset2;
                        boolean onSameRow = Math.abs(posOffset) == Math.abs(ifeOffset);
                        boolean isAxisMatch = (ifeOffset1 != 0) == onSameRow;
                        if (axisMatch == null)
                            axisMatch = isAxisMatch;
                        else if (axisMatch != isAxisMatch) {
                            disableAutoPlace();
                            return false;
                        }
                        boolean isNeg = (ifeOffset > 0 != posOffset > 0);
                        if (ifeOffset1 != 0) {
                            if (varAxis1Neg == null)
                                varAxis1Neg = isNeg;
                            else if (varAxis1Neg != isNeg) {
                                disableAutoPlace();
                                return false;
                            }
                        } else {
                            if (varAxis2Neg == null)
                                varAxis2Neg = isNeg;
                            else if (varAxis2Neg != isNeg) {
                                disableAutoPlace();
                                return false;
                            }
                        }
                    }
                    if (axisMatch != null) {
                        int colOffset = axisMatch ? ifeOffset2 : ifeOffset1;
                        int rowOffset = axisMatch ? ifeOffset1 : ifeOffset2;
                        if (colOffset == 0) {
                            if (Math.abs(a - b) != Math.abs(rowOffset)) {
                                disableAutoPlace();
                                return false;
                            }
                            int candidateWidth = Math.abs(rowOffset) + 1;
                            if (ofSize % candidateWidth == 0) {
                                calcWidthUsingAdjIFrames(player, currAxisData, a, b, cfg);
                                if (placeDir == null)
                                    return false;
                            }
                            if (rowWidth == null)
                                updateLastIfe = false;
                        } else if (rowOffset == 0) {
                            rowWidth = Math.abs(posOffset) / Math.abs(colOffset);
                        } else if (varAxis1Neg != null || varAxis2Neg != null) {
                            Boolean rowNeg = axisMatch ? varAxis1Neg : varAxis2Neg;
                            Boolean colNeg = axisMatch ? varAxis2Neg : varAxis1Neg;
                            if (rowNeg != null) {
                                int test1 = posOffset - rowOffset * (rowNeg ? -1 : 1);
                                rowWidth = Math.abs(test1 / colOffset);
                                if (axisMatch)
                                    varAxis2Neg = test1 / colOffset < 0;
                                else
                                    varAxis1Neg = test1 / colOffset < 0;
                            } else if (colNeg != null) {
                                int test1 = Math.abs(posOffset - rowOffset);
                                int test2 = Math.abs(posOffset + rowOffset);
                                int off = colOffset * (colNeg ? -1 : 1);
                                boolean posWorks = test1 % off == 0;
                                boolean negWorks = test2 % off == 0;
                                if (posWorks && !negWorks)
                                    rowWidth = test1 / off;
                                else if (negWorks && !posWorks)
                                    rowWidth = test2 / off;
                            }
                        }
                        if (rowWidth != null && (rowWidth == 0 || ofSize % rowWidth != 0)) {
                            disableAutoPlace();
                            return false;
                        }
                    }
                }

                RelPos2D pos2dPair = getRelativePosPair(currPosStr, lastPosStr);
                if (pos2dPair == null) {
                    if (ofSize != null && rowWidth == null)
                        return false;
                    disableAutoPlace();
                    return false;
                }
                int posOffset1 = pos2dPair.a1 - pos2dPair.b1;
                int posOffset2 = pos2dPair.a2 - pos2dPair.b2;
                if ((Math.abs(posOffset1) != Math.abs(ifeOffset1) && Math.abs(posOffset1) != Math.abs(ifeOffset2))
                        || (Math.abs(posOffset2) != Math.abs(ifeOffset1)
                                && Math.abs(posOffset2) != Math.abs(ifeOffset2))) {
                    disableAutoPlace();
                    return false;
                }
                if (Math.abs(posOffset1) != Math.abs(posOffset2)) {
                    boolean axisMatches = Math.abs(posOffset1) == Math.abs(ifeOffset1);
                    if (axisMatch != null && axisMatch != axisMatches) {
                        disableAutoPlace();
                        return false;
                    }
                    axisMatch = axisMatches;
                }
                if (axisMatch == null) {
                    boolean sameSign = ((ifeOffset1 == posOffset1) == (ifeOffset1 == posOffset2))
                            && ((ifeOffset2 == posOffset1) == (ifeOffset2 == posOffset2));
                    if (!sameSign)
                        return false;
                    boolean isNeg = ifeOffset1 != posOffset1;
                    if (varAxis1Neg == null)
                        varAxis1Neg = isNeg;
                    else if (varAxis1Neg != isNeg) {
                        disableAutoPlace();
                        return false;
                    }
                    if (varAxis2Neg == null)
                        varAxis2Neg = isNeg;
                    else if (varAxis2Neg != isNeg) {
                        disableAutoPlace();
                        return false;
                    }
                } else {
                    if (ifeOffset1 != 0) {
                        int posOffset = axisMatch ? posOffset1 : posOffset2;
                        boolean isNeg = ifeOffset1 != posOffset;
                        if (isNeg && ifeOffset1 != -posOffset) {
                            disableAutoPlace();
                            return false;
                        }
                        if (varAxis1Neg == null)
                            varAxis1Neg = isNeg;
                        else if (varAxis1Neg != isNeg) {
                            disableAutoPlace();
                            return false;
                        }
                    }
                    if (ifeOffset2 != 0) {
                        int posOffset = axisMatch ? posOffset2 : posOffset1;
                        boolean isNeg = ifeOffset2 != posOffset;
                        if (isNeg && ifeOffset2 != -posOffset) {
                            disableAutoPlace();
                            return false;
                        }
                        if (varAxis2Neg == null)
                            varAxis2Neg = isNeg;
                        else if (varAxis2Neg != isNeg) {
                            disableAutoPlace();
                            return false;
                        }
                    }
                }

                if (!stacksHashesForCurrentData.isEmpty())
                    return true;
                stacksHashesForCurrentData.ensureCapacity(currentData.slots().size());
                currentData.slots().stream().map(i -> ItemStack.hashItemAndComponents(allMapItems.get(i)))
                        .forEach(stacksHashesForCurrentData::add);
                return true;
            } finally {
                if (updateLastIfe) {
                    lastIfe = currIfe;
                    lastStack = currStack;
                    if (currPosStr != null)
                        lastPosStr = currPosStr;
                }
            }
        }
    }

    private BlockPos getPlacement(ItemStack stack, MapartHelper cfg) {
        synchronized (stacksHashesForCurrentData) {
            if (!isPartOfCurrentAutoPlace(stack))
                return null;
            RelPos2D pos2dPair = getRelativePosPair(getPosStrFromItem(stack), lastPosStr);
            if (pos2dPair == null)
                return null;
            int axisOffset1;
            int axisOffset2;
            if (axisMatch == null) {
                if (pos2dPair.a1 - pos2dPair.b1 != pos2dPair.a2 - pos2dPair.b2)
                    return null;
                axisOffset1 = axisOffset2 = pos2dPair.a1 - pos2dPair.b1;
            } else if (axisMatch) {
                axisOffset1 = pos2dPair.a1 - pos2dPair.b1;
                axisOffset2 = pos2dPair.a2 - pos2dPair.b2;
            } else {
                axisOffset1 = pos2dPair.a2 - pos2dPair.b2;
                axisOffset2 = pos2dPair.a1 - pos2dPair.b1;
            }
            if ((varAxis1Neg == null && axisOffset1 != 0) || (varAxis2Neg == null && axisOffset2 != 0))
                return null;
            AxisData data = getAxisData(lastIfe);
            int varAxis1 = axisOffset1 == 0 ? data.varAxis1 : data.varAxis1 + axisOffset1 * (varAxis1Neg ? -1 : 1);
            int varAxis2 = axisOffset2 == 0 ? data.varAxis2 : data.varAxis2 + axisOffset2 * (varAxis2Neg ? -1 : 1);
            return switch (placeDir) {
                case UP, DOWN -> new BlockPos(varAxis1, data.constAxis, varAxis2);
                case EAST, WEST -> new BlockPos(data.constAxis, varAxis1, varAxis2);
                case NORTH, SOUTH -> new BlockPos(varAxis1, varAxis2, data.constAxis);
            };
        }
    }

    private Vec3 getPlaceAgainstSurface(BlockPos ifeBp, Direction dir) {
        Vec3 center = Vec3.atCenterOf(ifeBp);
        return switch (dir) {
            case UP -> center.add(0, -0.5, 0);
            case DOWN -> center.add(0, 0.5, 0);
            case EAST -> center.add(-0.5, 0, 0);
            case WEST -> center.add(0.5, 0, 0);
            case NORTH -> center.add(0, 0, 0.5);
            case SOUTH -> center.add(0, 0, -0.5);
        };
    }

    private MapPlacementData getNearestMapPlacement(Player player, boolean allowOutsideReach,
            boolean allowMapInHand, MapartHelper cfg) {
        List<ItemStack> slots = player.inventoryMenu.slots.stream().map(Slot::getItem).toList();
        double maxReach = allowOutsideReach ? 999.0 : cfg.autoHangReach.get();
        double maxReachSq = maxReach * maxReach;
        double bpScanDist = maxReach + 2.0;
        double bpScanDistSq = bpScanDist * bpScanDist;

        Map<Vec3i, ItemFrame> ifes = getReachableItemFrames(player, bpScanDist).stream()
                .collect(Collectors.toMap(ItemFrame::blockPosition, Function.identity(), (x, y) -> x));
        boolean canPlaceIframes = cfg.autoHangPlaceIframes.get();
        if (!canPlaceIframes && ifes.isEmpty())
            return null;

        double nearestDistSq = Double.MAX_VALUE;
        ItemFrame nearestIfe = null;
        BlockPos nearestBp = null;
        int nearestSlot = -1;
        int bundleSlot = 0;
        boolean nearestIsInHotbar = false;
        int selected = MultiVersionCompat.getSelectedSlot(player.getInventory());
        Vec3 eyePos = player.getEyePosition();

        invloop: for (int i = slots.size() - 1; i >= 0; --i) {
            boolean isInHotbar = i >= 36 && i < 45 && slots.get(i).is(Items.FILLED_MAP);
            if (nearestIsInHotbar && !isInHotbar)
                continue;
            if (!allowMapInHand && i - 36 == selected)
                continue;
            BundleContents contents = slots.get(i).get(DataComponents.BUNDLE_CONTENTS);
            if (bundleSlot == -1 && contents != null)
                continue;
            int bundleSz = contents != null ? contents.size() : 0;
            boolean allowOnlyTop = !cfg.useBundlePacket.get();
            int topSlot = cfg.bundlesAreReversed.get() ? bundleSz - 1 : 0;

            for (int j = -1; j < bundleSz; ++j) {
                ItemStack mapStack;
                if (j == -1)
                    mapStack = slots.get(i);
                else if (allowOnlyTop && j != topSlot)
                    continue;
                else
                    mapStack = MultiVersionCompat.getBundleItem(contents, j);
                if (!mapStack.is(Items.FILLED_MAP))
                    continue;
                BlockPos ifeBp = getPlacement(mapStack, cfg);
                if (ifeBp == null || Vec3.atCenterOf(ifeBp).distanceToSqr(eyePos) > bpScanDistSq)
                    continue;

                ItemFrame ife = ifes.get(ifeBp);
                Vec3 ifeEyePos;
                if (ife == null) {
                    if (!canPlaceIframes || nearestIfe != null)
                        continue;
                    ifeEyePos = getPlaceAgainstSurface(ifeBp, placeDir);
                } else {
                    if (!ife.getItem().isEmpty())
                        continue;
                    ifeEyePos = ife.getEyePosition();
                }
                double distSq = ifeEyePos.distanceToSqr(eyePos);
                if (distSq > maxReachSq)
                    continue;
                if (ife == null) {
                    int bpHash = ifeBp.hashCode() + 1;
                    if (Arrays.stream(recentPlaceAttempts).anyMatch(h -> h == bpHash))
                        continue;
                } else if (Arrays.stream(recentPlaceAttempts).anyMatch(id -> id == ife.getId())) {
                    continue;
                }
                boolean justUseIt = isInHotbar && i - 36 == selected && distSq <= maxReachSq;
                if (justUseIt || distSq < nearestDistSq || (isInHotbar && !nearestIsInHotbar)) {
                    nearestIsInHotbar = isInHotbar;
                    nearestDistSq = distSq;
                    nearestSlot = i;
                    bundleSlot = j;
                    nearestIfe = ife;
                    nearestBp = ifeBp;
                    if (justUseIt)
                        break invloop;
                }
            }
        }
        return nearestBp == null ? null : new MapPlacementData(nearestSlot, bundleSlot, nearestIfe, nearestBp);
    }

    private static boolean isIFrame(Item item) {
        return item == Items.ITEM_FRAME || item == Items.GLOW_ITEM_FRAME;
    }

    private void triggerActivePlacer(LocalPlayer player, MapartHelper cfg) {
        if (studioBlueprint != null && studioBlueprint.isAnchored()) {
            tickStudioBlueprint(player, cfg);
        } else {
            placeNearestMap(player, cfg);
        }
    }

    private void getMapIntoMainHand(LocalPlayer player, int slot, int bundleSlot, MapartHelper cfg) {
        getMapIntoMainHand(player, slot, bundleSlot, cfg, cfg.autoHangInvDelay.get());
    }

    private void getMapIntoMainHand(LocalPlayer player, int slot, int bundleSlot, MapartHelper cfg, int delayTicks) {
        if (ticksSinceInvAction < delayTicks)
            return;
        Runnable onDone = delayTicks == 0 ? () -> triggerActivePlacer(player, cfg) : () -> {
            ticksSinceInvAction = 0;
            ticksSinceStudioAction = 0;
        };
        int selectedSlot = MultiVersionCompat.getSelectedSlot(player.getInventory());
        NonNullList<ItemStack> main = MultiVersionCompat.getMainStacks(player.getInventory());

        if (bundleSlot == -1) {
            if (slot >= 36 && slot < 45) {
                MultiVersionCompat.setSelectedSlot(player.getInventory(), slot - 36);
                if (delayTicks > 0) {
                    ticksSinceInvAction = 0;
                    ticksSinceStudioAction = 0;
                } else {
                    triggerActivePlacer(player, cfg);
                }
            } else {
                int nextHb = (selectedSlot + 1) % 9;
                if (isIFrame(player.getInventory().getItem(selectedSlot).getItem())
                        && !isIFrame(player.getInventory().getItem(nextHb).getItem())) {
                    MultiVersionCompat.setSelectedSlot(player.getInventory(), nextHb);
                }
                ticksSinceInvAction = 0;
                ticksSinceStudioAction = 0;
                ClickUtils.executeClicks(c -> true, onDone,
                        new InvAction(slot, MultiVersionCompat.getSelectedSlot(player.getInventory()),
                                ActionType.HOTBAR_SWAP));
            }
        } else {
            if (slot == selectedSlot + 36 || !player.getMainHandItem().isEmpty()) {
                int hbSlot = 0;
                while (hbSlot < 9 && !main.get(hbSlot).isEmpty())
                    ++hbSlot;
                if (hbSlot != 9) {
                    MultiVersionCompat.setSelectedSlot(player.getInventory(), hbSlot);
                } else {
                    ticksSinceInvAction = 0;
                    ticksSinceStudioAction = 0;
                    ClickUtils.executeClicks(c -> true, onDone,
                            new InvAction(selectedSlot + 36, 0, ActionType.SHIFT_CLICK));
                    return;
                }
            }
            BundleContents contents = player.inventoryMenu.slots.get(slot).getItem()
                    .get(DataComponents.BUNDLE_CONTENTS);
            if (contents == null)
                return;
            ArrayDeque<InvAction> clicks = new ArrayDeque<>();
            if (cfg.useBundlePacket.get()) {
                player.inventoryMenu.setSelectedBundleItemIndex(slot, bundleSlot);
                boolean reversed = cfg.bundlesAreReversed.get();
                int topBundleSlot = reversed ? contents.size() - 1 : 0;
                if (bundleSlot != topBundleSlot) {
                    int bundleSlotUsed = reversed ? contents.size() - (bundleSlot + 1) : bundleSlot;
                    clicks.add(new InvAction(slot, bundleSlotUsed, ActionType.BUNDLE_SELECT));
                }
            }
            clicks.add(new InvAction(slot, 1, ActionType.CLICK));
            clicks.add(new InvAction(MultiVersionCompat.getSelectedSlot(player.getInventory()) + 36, 0,
                    ActionType.CLICK));
            ticksSinceInvAction = 0;
            ticksSinceStudioAction = 0;
            ClickUtils.executeClicks(c -> true, onDone, clicks);
        }
    }

    private void placeNearestMap(LocalPlayer player, MapartHelper cfg) {
        if (!hasKnownAutoPlaceLayout() || ClickUtils.hasOngoingClicks())
            return;
        ++ticksSinceInvAction;
        if (player.containerMenu != null && player.containerMenu.containerId != 0)
            return;
        if (!player.getAbilities().instabuild && MapStateTracker.hasCurrentlyBeingPlacedMapArt()
                && ++ticksWaitingForManualClick <= 60) {
            return;
        }
        ticksWaitingForManualClick = 0;

        if (++placeAttemptIdx >= recentPlaceAttempts.length)
            placeAttemptIdx = 0;
        recentPlaceAttempts[placeAttemptIdx] = 0;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.gameMode == null)
            return;

        Entity recentE = mc.level.getEntity(recentPlaceAttempts[lastPlaceAttemptIdx]);
        if (recentE instanceof ItemFrame ife
                && ItemStack.matches(player.getMainHandItem(), ife.getItem())) {
            return;
        }
        for (int idx = (placeAttemptIdx + 1) % recentPlaceAttempts.length; idx != placeAttemptIdx; idx = (idx + 1)
                % recentPlaceAttempts.length) {
            Entity e = mc.level.getEntity(recentPlaceAttempts[idx]);
            if (e instanceof ItemFrame ife && ife.getItem().isEmpty())
                return;
        }

        MapPlacementData data = getNearestMapPlacement(player, false, true, cfg);
        if (data == null) {
            if (lastIfeAuto != null && (axisMatch == null || varAxis1Neg == null || varAxis2Neg == null)
                    && !calledRecalcLayout) {
                recalcLayout(player, lastIfeAuto, lastStackAuto, true, cfg);
                calledRecalcLayout = true;
            } else if (!player.getMainHandItem().is(Items.FILLED_MAP) && !handRestockFailed) {
                ItemStack restock = tryToStockNextMap(lastStackAuto != null ? lastStackAuto : lastStack, InteractionHand.MAIN_HAND,
                        false, cfg);
                if (restock == null || restock == lastHandRestockFallbackStack)
                    handRestockFailed = true;
                else
                    lastHandRestockFallbackStack = restock;
            }
            return;
        }
        calledRecalcLayout = handRestockFailed = false;

        if (player.inventoryMenu != null && !player.inventoryMenu.getCarried().isEmpty()) {
            for (int i = 44; i >= 0; --i) {
                if (!player.inventoryMenu.slots.get(i).hasItem()) {
                    ClickUtils.executeClicks(c -> true, () -> {}, new InvAction(i, 0, ActionType.CLICK));
                    return;
                }
            }
            disableAutoPlace();
            return;
        }

        if (data.ife == null) {
            InteractionHand hand;
            if (isIFrame(player.getMainHandItem().getItem()))
                hand = InteractionHand.MAIN_HAND;
            else if (isIFrame(player.getOffhandItem().getItem()))
                hand = InteractionHand.OFF_HAND;
            else {
                NonNullList<ItemStack> main = MultiVersionCompat.getMainStacks(player.getInventory());
                int hbSlot = 0;
                while (hbSlot < 9 && !isIFrame(main.get(hbSlot).getItem()))
                    ++hbSlot;
                if (hbSlot == 9)
                    return;
                MultiVersionCompat.setSelectedSlot(player.getInventory(), hbSlot);
                hand = InteractionHand.MAIN_HAND;
            }
            recentPlaceAttempts[placeAttemptIdx] = data.bp.hashCode() + 1;
            BlockHitResult hit = new BlockHitResult(getPlaceAgainstSurface(data.bp, placeDir), placeDir,
                    data.bp.relative(placeDir.getOpposite()), false);
            mc.gameMode.useItemOn(player, hand, hit);
            return;
        }

        if (data.slot != MultiVersionCompat.getSelectedSlot(player.getInventory()) + 36 || data.bundleSlot != -1) {
            getMapIntoMainHand(player, data.slot, data.bundleSlot, cfg);
            return;
        }

        MapStateTracker.setCurrentlyBeingPlacedMapArt(player.getMainHandItem(),
                MultiVersionCompat.getSelectedSlot(player.getInventory()), data.ife);
        recentPlaceAttempts[placeAttemptIdx] = data.ife.getId();
        lastPlaceAttemptIdx = placeAttemptIdx;
        lastStackAuto = player.getMainHandItem();
        lastIfeAuto = data.ife;
        Vec3 interactionPos = new Vec3(data.ife.getX(), data.ife.getY() + 0.0625, data.ife.getZ());
        runAutomatedInteraction(() -> MultiVersionCompat.interactEntityAt(
                mc.gameMode, player, data.ife, interactionPos, InteractionHand.MAIN_HAND));
    }


    private void tickStudioBlueprint(LocalPlayer player, MapartHelper cfg) {
        if (studioBlueprint == null || !studioBlueprint.isAnchored() || ClickUtils.hasOngoingClicks())
            return;
        ++ticksSinceInvAction;
        ++ticksSinceStudioAction;
        if (player.containerMenu != null && player.containerMenu.containerId != 0)
            return;
        if (!player.getAbilities().instabuild && MapStateTracker.hasCurrentlyBeingPlacedMapArt()
                && ++ticksWaitingForManualClick <= 60) {
            return;
        }
        ticksWaitingForManualClick = 0;

        if (++placeAttemptIdx >= recentPlaceAttempts.length)
            placeAttemptIdx = 0;
        recentPlaceAttempts[placeAttemptIdx] = 0;
        if (++removeAttemptIdx >= recentRemoveAttempts.length)
            removeAttemptIdx = 0;
        recentRemoveAttempts[removeAttemptIdx] = 0;

        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.gameMode == null)
            return;

        int studioDelay = cfg.studioPlacerDelay.get();
        int totalDefined = studioBlueprint.getTotalDefinedCells();
        int hungCount = studioBlueprint.countHungInWorld(mc);
        if (hungCount != studioProgressNotified) {
            studioProgressNotified = hungCount;
            MultiVersionCompat.displayClientMessage(player, Component.literal(String.format("Studio Placer: %d/%d maps hung", hungCount, totalDefined)),
                    true);
        }

        if (totalDefined > 0 && hungCount >= totalDefined && studioBlueprint.isCompleteInWorld(mc)) {
            String doneLabel = studioBlueprint.label();
            clearStudioBlueprint();
            MultiVersionCompat.displayClientMessage(player,
                    Component.literal(String.format("§a[Studio Placer] Finished placing '%s' (%d/%d maps). Disarmed!",
                            doneLabel, totalDefined, totalDefined)),
                    false);
            return;
        }

        if (ticksSinceStudioAction < studioDelay)
            return;

        double maxReach = cfg.autoHangReach.get();
        double maxReachSq = maxReach * maxReach;
        double scanDist = maxReach + 2.0;
        AABB box = player.getBoundingBox().inflate(scanDist, scanDist, scanDist);
        List<ItemFrame> planeFrames = mc.level.getEntitiesOfClass(ItemFrame.class, box,
                studioBlueprint::isPlaneFrame);
        Map<BlockPos, ItemFrame> frameMap = new HashMap<>();
        for (ItemFrame ife : planeFrames) {
            frameMap.putIfAbsent(ife.blockPosition(), ife);
        }

        Vec3 eyePos = player.getEyePosition();
        List<CellTarget> targets = studioBlueprint.getAllTargets();

        for (CellTarget target : targets) {
            ItemFrame ife = frameMap.get(target.framePos());
            if (ife == null || ife.getItem().isEmpty())
                continue;
            if (ife.getEyePosition().distanceToSqr(eyePos) > maxReachSq)
                continue;
            if (Arrays.stream(recentRemoveAttempts).anyMatch(id -> id == ife.getId()))
                continue;
            if (isMisplacedBlueprintFrame(mc, ife, studioBlueprint.getCellUuid(target.col(), target.row()))) {
                recentRemoveAttempts[removeAttemptIdx] = ife.getId();
                ticksSinceStudioAction = 0;
                final ItemFrame wrongIfe = ife;
                runAutomatedInteraction(() -> mc.gameMode.attack(player, wrongIfe));
                return;
            }
        }

        for (CellTarget target : targets) {
            ItemFrame ife = frameMap.get(target.framePos());
            if (ife == null || !ife.getItem().is(Items.FILLED_MAP))
                continue;
            if (ife.getEyePosition().distanceToSqr(eyePos) > maxReachSq)
                continue;
            if (Arrays.stream(recentPlaceAttempts).anyMatch(id -> id == ife.getId()))
                continue;
            MapItemSavedData st = MapItem.getSavedData(ife.getItem(), mc.level);
            UUID actual = st == null ? null : MapGroupUtils.getIdForMapState(st, false);
            UUID expected = studioBlueprint.getCellUuid(target.col(), target.row());
            if (StudioBlueprint.matchesCell(expected, actual) && (ife.getRotation() % 4) != target.targetRotSteps()) {
                recentPlaceAttempts[placeAttemptIdx] = ife.getId();
                ticksSinceStudioAction = 0;
                Vec3 interactionPos = new Vec3(ife.getX(), ife.getY() + 0.0625, ife.getZ());
                runAutomatedInteraction(() -> MultiVersionCompat.interactEntityAt(
                        mc.gameMode, player, ife, interactionPos, InteractionHand.MAIN_HAND));
                return;
            }
        }


        boolean canPlaceIframes = cfg.autoHangPlaceIframes.get();
        Direction wallFacing = studioBlueprint.wallFacing();
        List<Slot> slots = player.inventoryMenu.slots;
        int selected = MultiVersionCompat.getSelectedSlot(player.getInventory());

        double nearestDistSq = Double.MAX_VALUE;
        CellTarget bestTarget = null;
        ItemFrame bestIfe = null;
        int bestSlot = -1;
        int bestBundleSlot = -1;
        boolean bestInHotbar = false;

        for (CellTarget target : targets) {
            ItemFrame ife = frameMap.get(target.framePos());
            Vec3 targetEye;
            if (ife == null) {
                if (!canPlaceIframes)
                    continue;
                BlockPos supportBp = target.framePos().relative(wallFacing.getOpposite());
                if (mc.level.getBlockState(supportBp).isAir())
                    continue;
                int bpHash = target.framePos().hashCode() + 1;
                if (Arrays.stream(recentPlaceAttempts).anyMatch(h -> h == bpHash))
                    continue;
                targetEye = getPlaceAgainstSurface(target.framePos(), wallFacing);
            } else {
                if (!ife.getItem().isEmpty())
                    continue;
                if (Arrays.stream(recentPlaceAttempts).anyMatch(id -> id == ife.getId()))
                    continue;
                targetEye = ife.getEyePosition();
            }

            double distSq = targetEye.distanceToSqr(eyePos);
            if (distSq > maxReachSq)
                continue;

            UUID expected = studioBlueprint.getCellUuid(target.col(), target.row());
            for (int i = slots.size() - 1; i >= 0; --i) {
                ItemStack slotStack = slots.get(i).getItem();
                boolean isHotbar = i >= 36 && i < 45 && slotStack.is(Items.FILLED_MAP);
                if (bestInHotbar && !isHotbar)
                    continue;

                BundleContents contents = slotStack.get(DataComponents.BUNDLE_CONTENTS);
                int bundleSz = contents != null ? contents.size() : 0;
                boolean allowOnlyTop = !cfg.useBundlePacket.get();
                int topSlot = cfg.bundlesAreReversed.get() ? bundleSz - 1 : 0;

                for (int j = -1; j < bundleSz; ++j) {
                    ItemStack mapStack;
                    if (j == -1) {
                        mapStack = slotStack;
                    } else if (allowOnlyTop && j != topSlot) {
                        continue;
                    } else {
                        mapStack = MultiVersionCompat.getBundleItem(contents, j);
                    }
                    if (!mapStack.is(Items.FILLED_MAP))
                        continue;
                    MapItemSavedData st = MapItem.getSavedData(mapStack, mc.level);
                    if (st == null && MapStateCacher.loadMapStateByName(mapStack, mc.level)) {
                        st = MapItem.getSavedData(mapStack, mc.level);
                    }
                    UUID actual = st == null ? null : MapGroupUtils.getIdForMapState(st, false);
                    if (!StudioBlueprint.matchesCell(expected, actual))
                        continue;

                    boolean inHand = isHotbar && i - 36 == selected;
                    if (inHand || distSq < nearestDistSq || (isHotbar && !bestInHotbar)) {
                        nearestDistSq = distSq;
                        bestTarget = target;
                        bestIfe = ife;
                        bestSlot = i;
                        bestBundleSlot = j;
                        bestInHotbar = isHotbar;
                        if (inHand)
                            break;
                    }
                }
            }
        }

        if (bestTarget == null)
            return;

        if (player.inventoryMenu != null && !player.inventoryMenu.getCarried().isEmpty()) {
            for (int i = 44; i >= 0; --i) {
                if (!player.inventoryMenu.slots.get(i).hasItem()) {
                    ticksSinceStudioAction = 0;
                    ClickUtils.executeClicks(c -> true, () -> ticksSinceStudioAction = 0,
                            new InvAction(i, 0, ActionType.CLICK));
                    return;
                }
            }
            return;
        }

        if (bestIfe == null) {
            InteractionHand hand;
            if (isIFrame(player.getMainHandItem().getItem())) {
                hand = InteractionHand.MAIN_HAND;
            } else if (isIFrame(player.getOffhandItem().getItem())) {
                hand = InteractionHand.OFF_HAND;
            } else {
                NonNullList<ItemStack> main = MultiVersionCompat.getMainStacks(player.getInventory());
                int hbSlot = 0;
                while (hbSlot < 9 && !isIFrame(main.get(hbSlot).getItem()))
                    ++hbSlot;
                if (hbSlot == 9)
                    return;
                MultiVersionCompat.setSelectedSlot(player.getInventory(), hbSlot);
                if (studioDelay > 0) {
                    ticksSinceStudioAction = 0;
                    return;
                }
                hand = InteractionHand.MAIN_HAND;
            }
            recentPlaceAttempts[placeAttemptIdx] = bestTarget.framePos().hashCode() + 1;
            ticksSinceStudioAction = 0;
            BlockHitResult hit = new BlockHitResult(getPlaceAgainstSurface(bestTarget.framePos(), wallFacing),
                    wallFacing, bestTarget.framePos().relative(wallFacing.getOpposite()), false);
            mc.gameMode.useItemOn(player, hand, hit);
            return;
        }

        if (bestSlot != selected + 36 || bestBundleSlot != -1) {
            getMapIntoMainHand(player, bestSlot, bestBundleSlot, cfg, studioDelay);
            return;
        }

        ItemStack mainHand = player.getMainHandItem();
        if (!mainHand.is(Items.FILLED_MAP)) {
            return;
        }

        MapStateTracker.setCurrentlyBeingPlacedMapArt(mainHand, selected, bestIfe);
        recentPlaceAttempts[placeAttemptIdx] = bestIfe.getId();
        lastPlaceAttemptIdx = placeAttemptIdx;
        ticksSinceStudioAction = 0;
        Vec3 interactionPos = new Vec3(bestIfe.getX(), bestIfe.getY() + 0.0625, bestIfe.getZ());
        final ItemFrame targetIfe = bestIfe;
        runAutomatedInteraction(() -> MultiVersionCompat.interactEntityAt(
                mc.gameMode, player, targetIfe, interactionPos, InteractionHand.MAIN_HAND));
    }


    private boolean onMapRemoved(ItemFrame ife, MapartHelper cfg) {
        try {
            if (!cfg.autoUnHang.get() || ife == null) {
                disableAutoRemove();
                return false;
            }
            int numReq = cfg.autoUnHangAfter.get();
            if (numReq > 1 && lastRemovedIfe != null) {
                if (ife.getDirection() != lastRemovedIfe.getDirection()
                        || MultiVersionCompat.getEntityWorld(ife) != MultiVersionCompat.getEntityWorld(lastRemovedIfe)) {
                    disableAutoRemove();
                    return false;
                }
                RelatedMapsData data = MapRelationUtils.getRelatedMapsByName0(
                        List.of(ife.getItem(), lastRemovedStack), MultiVersionCompat.getEntityWorld(ife));
                if (data.slots().size() != 2) {
                    disableAutoRemove();
                    return false;
                }
            }
            if (++numMatchingRemoved < numReq)
                return false;
            removeDir = ife.getDirection();
            removeWorld = MultiVersionCompat.getEntityWorld(ife);
            removeConstAxis = switch (removeDir) {
                case UP, DOWN -> ife.getBlockY();
                case EAST, WEST -> ife.getBlockX();
                case NORTH, SOUTH -> ife.getBlockZ();
            };
            lastRemovedStack = ife.getItem();
            AABB box = ife.getBoundingBox().inflate(2, 2, 2);
            if (removeWorld.getEntitiesOfClass(ItemFrame.class, box,
                    o -> o.getDirection() == removeDir && distFromRemovePlane(o.blockPosition()) == 0
                            && o.getItem().is(Items.FILLED_MAP)
                            && isRelatedForRemove(o.getItem()))
                    .isEmpty()) {
                disableAutoRemove();
                return false;
            }
            return true;
        } finally {
            if (ife != null) {
                recentRemoveAttempts[removeAttemptIdx] = ife.getId();
                lastRemovedIfe = ife;
                lastRemovedStack = ife.getItem().copy();
            }
        }
    }

    private double distFromRemovePlane(BlockPos bp) {
        return switch (removeDir) {
            case UP, DOWN -> Math.abs(bp.getY() - removeConstAxis);
            case EAST, WEST -> Math.abs(bp.getX() - removeConstAxis);
            case NORTH, SOUTH -> Math.abs(bp.getZ() - removeConstAxis);
        };
    }

    private boolean isRelatedForRemove(ItemStack stack) {
        return MapRelationUtils.getRelatedMapsByName0(List.of(lastRemovedStack, stack), removeWorld).slots().size() == 2;
    }

    private void removeNearestMap(Minecraft mc, MapartHelper cfg) {
        if (removeDir == null || mc.player == null || mc.level == null || mc.gameMode == null)
            return;
        if (mc.player.containerMenu != null && mc.player.containerMenu.containerId != 0)
            return;

        if (++removeAttemptIdx >= recentRemoveAttempts.length)
            removeAttemptIdx = 0;
        recentRemoveAttempts[removeAttemptIdx] = 0;

        double maxReach = cfg.autoUnHangReach.get();
        double scanDist = maxReach + 2.0;
        Vec3 eyePos = mc.player.getEyePosition();
        List<ItemFrame> ifes = mc.level.getEntitiesOfClass(ItemFrame.class,
                mc.player.getBoundingBox().inflate(scanDist, scanDist, scanDist),
                ife -> ife.getDirection() == removeDir && distFromRemovePlane(ife.blockPosition()) == 0
                        && ife.getItem().is(Items.FILLED_MAP)
                        && ife.distanceToSqr(eyePos) <= maxReach * maxReach
                        && isRelatedForRemove(ife.getItem()));
        if (ifes.isEmpty())
            return;

        ifes.sort(Comparator.comparingDouble(a -> a.distanceToSqr(eyePos)));
        for (ItemFrame ife : ifes) {
            if (Arrays.stream(recentRemoveAttempts).anyMatch(id -> id == ife.getId()))
                continue;
            recentRemoveAttempts[removeAttemptIdx] = ife.getId();
            runAutomatedInteraction(() -> mc.gameMode.attack(mc.player, ife));
            return;
        }
    }

    private void tickGroupUnhang(Minecraft mc, MapartHelper cfg) {
        if (mc.player == null || mc.level == null || mc.gameMode == null)
            return;
        if (mc.player.containerMenu != null && mc.player.containerMenu.containerId != 0)
            return;

        Iterator<Integer> it = groupUnhangEntityIds.iterator();
        while (it.hasNext()) {
            Entity e = mc.level.getEntity(it.next());
            if (!(e instanceof ItemFrame ife) || !ife.isAlive() || ife.getItem().isEmpty()) {
                it.remove();
            }
        }
        if (groupUnhangEntityIds.isEmpty()) {
            MultiVersionCompat.displayClientMessage(mc.player, Component.literal(String.format("§a[Group Unhang] Finished unhanging %d map(s) (%s).",
                    groupUnhangInitialCount, groupUnhangLabel)), false);
            stopGroupUnhang();
            return;
        }

        if (++removeAttemptIdx >= recentRemoveAttempts.length)
            removeAttemptIdx = 0;
        recentRemoveAttempts[removeAttemptIdx] = 0;

        ++ticksSinceUnhangAction;
        int unhangDelay = cfg.studioPlacerDelay.get();
        if (ticksSinceUnhangAction < unhangDelay)
            return;

        double maxReach = cfg.autoUnHangReach.get();
        double maxReachSq = maxReach * maxReach;
        Vec3 eyePos = mc.player.getEyePosition();
        ItemFrame nearest = null;
        double bestDistSq = Double.MAX_VALUE;
        for (int entityId : groupUnhangEntityIds) {
            if (Arrays.stream(recentRemoveAttempts).anyMatch(id -> id == entityId))
                continue;
            Entity e = mc.level.getEntity(entityId);
            if (!(e instanceof ItemFrame ife) || ife.getItem().isEmpty())
                continue;
            double dSq = ife.distanceToSqr(eyePos);
            if (dSq <= maxReachSq && dSq < bestDistSq) {
                bestDistSq = dSq;
                nearest = ife;
            }
        }
        if (nearest != null) {
            recentRemoveAttempts[removeAttemptIdx] = nearest.getId();
            ticksSinceUnhangAction = 0;
            final ItemFrame target = nearest;
            runAutomatedInteraction(() -> mc.gameMode.attack(mc.player, target));
        }
    }

    private void tickBreakCanvas(Minecraft mc, MapartHelper cfg) {
        if (mc.player == null || mc.level == null || mc.gameMode == null)
            return;
        if (mc.player.containerMenu != null && mc.player.containerMenu.containerId != 0)
            return;

        Iterator<Integer> it = breakCanvasEntityIds.iterator();
        while (it.hasNext()) {
            Entity e = mc.level.getEntity(it.next());
            if (!(e instanceof ItemFrame ife) || !ife.isAlive() || !ife.getItem().isEmpty()) {
                it.remove();
            }
        }
        if (breakCanvasEntityIds.isEmpty()) {
            MultiVersionCompat.displayClientMessage(mc.player,
                    Component.literal(String.format("§a[Break Canvas]§r Finished breaking %d empty item frame(s). Deactivated!",
                            breakCanvasInitialCount)),
                    false);
            stopBreakCanvas();
            return;
        }

        if (++removeAttemptIdx >= recentRemoveAttempts.length)
            removeAttemptIdx = 0;
        recentRemoveAttempts[removeAttemptIdx] = 0;

        ++ticksSinceBreakCanvas;
        int delay = cfg.studioPlacerDelay.get();
        if (ticksSinceBreakCanvas < delay)
            return;

        double maxReach = cfg.autoUnHangReach.get();
        double maxReachSq = maxReach * maxReach;
        Vec3 eyePos = mc.player.getEyePosition();
        ItemFrame nearest = null;
        double bestDistSq = Double.MAX_VALUE;
        for (int entityId : breakCanvasEntityIds) {
            if (Arrays.stream(recentRemoveAttempts).anyMatch(id -> id == entityId))
                continue;
            Entity e = mc.level.getEntity(entityId);
            if (!(e instanceof ItemFrame ife) || !ife.isAlive() || !ife.getItem().isEmpty())
                continue;
            double dSq = ife.distanceToSqr(eyePos);
            if (dSq <= maxReachSq && dSq < bestDistSq) {
                bestDistSq = dSq;
                nearest = ife;
            }
        }
        if (nearest != null) {
            recentRemoveAttempts[removeAttemptIdx] = nearest.getId();
            ticksSinceBreakCanvas = 0;
            final ItemFrame target = nearest;
            runAutomatedInteraction(() -> mc.gameMode.attack(mc.player, target));
        }
    }

    private boolean isCanvasSpotBlocked(Level world, BlockPos framePos, Direction facing) {
        BlockPos supportBp = framePos.relative(facing.getOpposite());
        BlockState supportBs = world.getBlockState(supportBp);
        if (supportBs.isAir() || !supportBs.isFaceSturdy(world, supportBp, facing))
            return true;
        BlockState frameBs = world.getBlockState(framePos);
        return frameBs.isCollisionShapeFullBlock(world, framePos) || frameBs.isRedstoneConductor(world, framePos);
    }

    private void tickCanvasPlacer(Minecraft mc, MapartHelper cfg) {
        if (!canvasPlacerArmed || canvasCorner1 == null || canvasCorner2 == null || canvasFacing == null
                || mc.player == null || mc.level == null || mc.gameMode == null)
            return;
        if (!MultiVersionCompat.getWorldDimensionId(mc.level).equals(canvasDimensionId)) {
            stopCanvasPlacer();
            return;
        }
        if (mc.player.containerMenu != null && mc.player.containerMenu.containerId != 0)
            return;

        if (++iframeAttemptIdx >= recentIframeAttempts.length)
            iframeAttemptIdx = 0;
        recentIframeAttempts[iframeAttemptIdx] = null;

        ++ticksSinceCanvasPlace;
        int delay = cfg.studioPlacerDelay.get();

        int minX = Math.min(canvasCorner1.getX(), canvasCorner2.getX());
        int maxX = Math.max(canvasCorner1.getX(), canvasCorner2.getX());
        int minY = Math.min(canvasCorner1.getY(), canvasCorner2.getY());
        int maxY = Math.max(canvasCorner1.getY(), canvasCorner2.getY());
        int minZ = Math.min(canvasCorner1.getZ(), canvasCorner2.getZ());
        int maxZ = Math.max(canvasCorner1.getZ(), canvasCorner2.getZ());

        AABB areaBox = new AABB(minX - 1.0, minY - 1.0, minZ - 1.0, maxX + 2.0, maxY + 2.0, maxZ + 2.0);
        HashSet<BlockPos> existingFrames = new HashSet<>();
        for (ItemFrame ife : mc.level.getEntitiesOfClass(ItemFrame.class, areaBox,
                f -> f.isAlive() && f.getDirection() == canvasFacing)) {
            existingFrames.add(ife.blockPosition());
        }

        double maxReach = cfg.iframeReach.get();
        double maxReachSq = maxReach * maxReach;
        Vec3 eyePos = mc.player.getEyePosition();

        int missingCount = 0;
        int blockedCount = 0;
        int totalSpots = 0;
        BlockPos bestPos = null;
        double bestDistSq = Double.MAX_VALUE;

        for (int x = minX; x <= maxX; ++x) {
            for (int y = minY; y <= maxY; ++y) {
                for (int z = minZ; z <= maxZ; ++z) {
                    totalSpots++;
                    BlockPos bp = new BlockPos(x, y, z);
                    if (existingFrames.contains(bp))
                        continue;
                    if (isCanvasSpotBlocked(mc.level, bp, canvasFacing)) {
                        blockedCount++;
                        continue;
                    }
                    missingCount++;
                    if (Arrays.stream(recentIframeAttempts).anyMatch(a -> a != null && bp.equals(a)))
                        continue;
                    double dSq = getPlaceAgainstSurface(bp, canvasFacing).distanceToSqr(eyePos);
                    if (dSq <= maxReachSq && dSq < bestDistSq) {
                        bestDistSq = dSq;
                        bestPos = bp;
                    }
                }
            }
        }

        if (missingCount == 0) {
            String msg = blockedCount == 0
                    ? String.format("§a[Place Canvas]§r Finished placing all %d item frame(s). Deactivated!", totalSpots)
                    : String.format("§e[Place Canvas]§r Placed all reachable item frames (%d blocked spot(s) skipped). Deactivated!", blockedCount);
            MultiVersionCompat.displayClientMessage(mc.player, Component.literal(msg), false);
            stopCanvasPlacer();
            return;
        }

        if (bestPos == null || ticksSinceCanvasPlace < delay)
            return;

        InteractionHand hand;
        if (isIFrame(mc.player.getMainHandItem().getItem())) {
            hand = InteractionHand.MAIN_HAND;
        } else if (isIFrame(mc.player.getOffhandItem().getItem())) {
            hand = InteractionHand.OFF_HAND;
        } else {
            NonNullList<ItemStack> main = MultiVersionCompat.getMainStacks(mc.player.getInventory());
            int hbSlot = -1;
            for (int i = 0; i < 9; ++i) {
                if (main.get(i).getItem() == canvasFrameItem) {
                    hbSlot = i;
                    break;
                }
            }
            if (hbSlot == -1) {
                for (int i = 0; i < 9; ++i) {
                    if (isIFrame(main.get(i).getItem())) {
                        hbSlot = i;
                        break;
                    }
                }
            }
            if (hbSlot == -1)
                return;
            MultiVersionCompat.setSelectedSlot(playerInv(mc), hbSlot);
            if (delay > 0) {
                ticksSinceCanvasPlace = 0;
                return;
            }
            hand = InteractionHand.MAIN_HAND;
        }

        recentIframeAttempts[iframeAttemptIdx] = bestPos;
        ticksSinceCanvasPlace = 0;
        BlockPos supportBp = bestPos.relative(canvasFacing.getOpposite());
        BlockHitResult hit = new BlockHitResult(getPlaceAgainstSurface(bestPos, canvasFacing), canvasFacing, supportBp, false);
        runAutomatedInteraction(() -> mc.gameMode.useItemOn(mc.player, hand, hit));
    }

    public void renderVisuals(Render3DEvent event, Minecraft mc, MapartHelper cfg) {
        if (mc == null || mc.level == null || cfg == null)
            return;


        if (!groupUnhangEntityIds.isEmpty() && cfg.highlightUnhangTargets.get()) {
            Color side = worldUnhangUseGreen ? cfg.placerTargetSideColor.get() : cfg.unhangTargetSideColor.get();
            Color line = worldUnhangUseGreen ? cfg.placerTargetLineColor.get() : cfg.unhangTargetLineColor.get();
            for (int entityId : groupUnhangEntityIds) {
                Entity e = mc.level.getEntity(entityId);
                if (e instanceof ItemFrame ife && ife.isAlive() && !ife.getItem().isEmpty()) {
                    AABB b = ife.getBoundingBox();
                    event.renderer.box(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ,
                            side, line, ShapeMode.Both, 0);
                }
            }
        }

        if (!breakCanvasEntityIds.isEmpty()) {
            Color side = new Color(239, 68, 68, 75);
            Color line = new Color(239, 68, 68, 255);
            for (int entityId : breakCanvasEntityIds) {
                Entity e = mc.level.getEntity(entityId);
                if (e instanceof ItemFrame ife && ife.isAlive() && ife.getItem().isEmpty()) {
                    AABB b = ife.getBoundingBox();
                    event.renderer.box(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ,
                            side, line, ShapeMode.Both, 0);
                }
            }
        }

        if (canvasPlacerArmed && canvasCorner1 != null && canvasFacing != null
                && MultiVersionCompat.getWorldDimensionId(mc.level).equals(canvasDimensionId)) {
            if (canvasCorner2 == null) {
                Color c1Side = new Color(56, 189, 248, 70);
                Color c1Line = new Color(56, 189, 248, 255);
                event.renderer.box(
                        canvasCorner1.getX() + 0.04, canvasCorner1.getY() + 0.04, canvasCorner1.getZ() + 0.04,
                        canvasCorner1.getX() + 0.96, canvasCorner1.getY() + 0.96, canvasCorner1.getZ() + 0.96,
                        c1Side, c1Line, ShapeMode.Both, 0);
            } else {
                int minX = Math.min(canvasCorner1.getX(), canvasCorner2.getX());
                int maxX = Math.max(canvasCorner1.getX(), canvasCorner2.getX());
                int minY = Math.min(canvasCorner1.getY(), canvasCorner2.getY());
                int maxY = Math.max(canvasCorner1.getY(), canvasCorner2.getY());
                int minZ = Math.min(canvasCorner1.getZ(), canvasCorner2.getZ());
                int maxZ = Math.max(canvasCorner1.getZ(), canvasCorner2.getZ());

                event.renderer.box(minX, minY, minZ, maxX + 1.0, maxY + 1.0, maxZ + 1.0,
                        new Color(56, 189, 248, 20), new Color(56, 189, 248, 220), ShapeMode.Lines, 0);

                AABB areaBox = new AABB(minX - 1.0, minY - 1.0, minZ - 1.0, maxX + 2.0, maxY + 2.0, maxZ + 2.0);
                HashSet<BlockPos> existingFrames = new HashSet<>();
                for (ItemFrame ife : mc.level.getEntitiesOfClass(ItemFrame.class, areaBox,
                        f -> f.isAlive() && f.getDirection() == canvasFacing)) {
                    existingFrames.add(ife.blockPosition());
                }

                Color missFill = cfg.placerTargetSideColor.get();
                Color missLine = cfg.placerTargetLineColor.get();
                Color blockFill = new Color(239, 68, 68, 85);
                Color blockLine = new Color(239, 68, 68, 255);

                for (int x = minX; x <= maxX; ++x) {
                    for (int y = minY; y <= maxY; ++y) {
                        for (int z = minZ; z <= maxZ; ++z) {
                            BlockPos bp = new BlockPos(x, y, z);
                            if (existingFrames.contains(bp))
                                continue;
                            boolean blocked = isCanvasSpotBlocked(mc.level, bp, canvasFacing);
                            event.renderer.box(
                                    x + 0.06, y + 0.06, z + 0.06,
                                    x + 0.94, y + 0.94, z + 0.94,
                                    blocked ? blockFill : missFill,
                                    blocked ? blockLine : missLine,
                                    ShapeMode.Both, 0);
                        }
                    }
                }
            }
        }


        if (studioBlueprint != null && studioBlueprint.isAnchored() && cfg.highlightPlacerTargets.get()) {
            Color side = cfg.placerTargetSideColor.get();
            Color line = cfg.placerTargetLineColor.get();
            BlockPos tl = studioBlueprint.topLeftFramePos();
            BlockPos br = studioBlueprint.getFramePos(studioBlueprint.width() - 1, studioBlueprint.height() - 1);
            if (tl != null && br != null) {
                AABB planeBox = new AABB(
                        Math.min(tl.getX(), br.getX()) - 1.0,
                        Math.min(tl.getY(), br.getY()) - 1.0,
                        Math.min(tl.getZ(), br.getZ()) - 1.0,
                        Math.max(tl.getX(), br.getX()) + 2.0,
                        Math.max(tl.getY(), br.getY()) + 2.0,
                        Math.max(tl.getZ(), br.getZ()) + 2.0);
                Map<BlockPos, ItemFrame> frameMap = new HashMap<>();
                for (ItemFrame f : mc.level.getEntitiesOfClass(ItemFrame.class, planeBox,
                        studioBlueprint::isPlaneFrame)) {
                    frameMap.putIfAbsent(f.blockPosition(), f);
                }
                for (CellTarget target : studioBlueprint.getAllTargets()) {
                    ItemFrame ife = frameMap.get(target.framePos());
                    if (ife == null)
                        continue;
                    UUID expected = studioBlueprint.getCellUuid(target.col(), target.row());
                    if (isMisplacedBlueprintFrame(mc, ife, expected)) {
                        AABB b = ife.getBoundingBox();
                        event.renderer.box(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ,
                                cfg.unhangTargetSideColor.get(), cfg.unhangTargetLineColor.get(), ShapeMode.Both, 0);
                        continue;
                    }
                    boolean needsWork = true;
                    ItemStack held = ife.getItem();
                    if (held.is(Items.FILLED_MAP)) {
                        MapItemSavedData st = MapItem.getSavedData(held, mc.level);
                        UUID actual = st == null ? null : MapGroupUtils.getIdForMapState(st, false);
                        if (StudioBlueprint.matchesCell(expected, actual)
                                && Math.floorMod(ife.getRotation(), 4) == target.targetRotSteps()) {
                            needsWork = false;
                        }
                    }
                    if (needsWork) {
                        AABB b = ife.getBoundingBox();
                        event.renderer.box(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ,
                                side, line, ShapeMode.Both, 0);
                    }
                }
            }
        }


        if (canvasWarning != null) {
            String curDim = MultiVersionCompat.getWorldDimensionId(mc.level);
            if (System.currentTimeMillis() > canvasWarning.expiresAtMs() || !curDim.equals(canvasWarning.dimensionId())) {
                canvasWarning = null;
            } else {
                BlockPos min = canvasWarning.areaMin();
                BlockPos max = canvasWarning.areaMax();
                event.renderer.box(
                        min.getX(), min.getY(), min.getZ(),
                        max.getX() + 1.0, max.getY() + 1.0, max.getZ() + 1.0,
                        new Color(245, 158, 11, 45), new Color(245, 158, 11, 255), ShapeMode.Both, 0);
                Color missFill = new Color(239, 68, 68, 95);
                Color missLine = new Color(239, 68, 68, 255);
                for (BlockPos m : canvasWarning.missingSlots()) {
                    event.renderer.box(
                            m.getX() + 0.04, m.getY() + 0.04, m.getZ() + 0.04,
                            m.getX() + 0.96, m.getY() + 0.96, m.getZ() + 0.96,
                            missFill, missLine, ShapeMode.Both, 0);
                }
            }
        }
    }


    private double distFromIframePlane(BlockPos bp) {
        return switch (iframeDir) {
            case UP, DOWN -> Math.abs(bp.getY() - iframeAxis);
            case EAST, WEST -> Math.abs(bp.getX() - iframeAxis);
            case NORTH, SOUTH -> Math.abs(bp.getZ() - iframeAxis);
        };
    }

    private Vec3 getIframePlaceSurface(BlockPos wallBp) {
        Vec3 center = Vec3.atCenterOf(wallBp);
        return switch (iframeDir) {
            case UP -> center.add(0, 0.5, 0);
            case DOWN -> center.add(0, -0.5, 0);
            case EAST -> center.add(0.5, 0, 0);
            case WEST -> center.add(-0.5, 0, 0);
            case NORTH -> center.add(0, 0, -0.5);
            case SOUTH -> center.add(0, 0, 0.5);
        };
    }

    private static boolean opensOnClick(Level world, BlockPos bp, BlockState bs) {
        return bs.getMenuProvider(world, bp) != null || bs.getBlock() instanceof EnderChestBlock;
    }

    private boolean isValidIframePlacement(BlockPos bp, Level world, List<ItemFrame> existingIfes,
            boolean sneaking, MapartHelper cfg) {
        if (distFromIframePlane(bp) != 0)
            return false;
        BlockState bs = world.getBlockState(bp);
        if (!sneaking && opensOnClick(world, bp, bs))
            return false;
        if (cfg.iframeMustMatchBlock.get() && bs.getBlock() != iframePlaceAgainstBlock)
            return false;

        BlockPos ifeBp = bp.relative(iframeDir);
        BlockState ifeBs = world.getBlockState(ifeBp);
        if (ifeBs.isCollisionShapeFullBlock(world, ifeBp) || ifeBs.isRedstoneConductor(world, ifeBp))
            return false;
        if (existingIfes.stream().anyMatch(ife -> ife.blockPosition().equals(ifeBp)))
            return false;
        if (cfg.iframeMustConnect.get()
                && existingIfes.stream().noneMatch(ife -> ife.blockPosition().distManhattan(ifeBp) == 1))
            return false;
        return true;
    }

    private void tickIframeAutoPlace(Minecraft mc, MapartHelper cfg) {
        if (iframeDir == null || mc.player == null || mc.level == null || mc.gameMode == null)
            return;

        if (++iframeAttemptIdx >= recentIframeAttempts.length)
            iframeAttemptIdx = 0;
        recentIframeAttempts[iframeAttemptIdx] = null;

        Vec3 vel = mc.player.getDeltaMovement();
        if (vel.x * vel.x + vel.z * vel.z > 0.0001 || Math.abs(vel.y) > 0.08)
            return;

        double maxReach = cfg.iframeReach.get();
        int scanDist = (int) (maxReach + 2);
        BlockPos clientBp = mc.player.blockPosition();
        if (distFromIframePlane(clientBp) > scanDist)
            return;

        AABB box = mc.player.getBoundingBox().inflate(scanDist, scanDist, scanDist);
        List<ItemFrame> ifes = mc.level.getEntitiesOfClass(ItemFrame.class, box,
                ife -> ife.getDirection() == iframeDir
                        && distFromIframePlane(ife.blockPosition().relative(iframeDir.getOpposite())) == 0);

        Vec3 eyePos = mc.player.getEyePosition();
        boolean sneaking = mc.player.isSecondaryUseActive();
        Optional<BlockPos> closest = MultiVersionCompat.withinManhattanStream(clientBp, scanDist, scanDist, scanDist)
                .filter(bp -> isValidIframePlacement(bp, mc.level, ifes, sneaking, cfg))
                .filter(bp -> getIframePlaceSurface(bp).distanceToSqr(eyePos) <= maxReach * maxReach)
                .filter(bp -> Arrays.stream(recentIframeAttempts).noneMatch(a -> a != null && bp.equals(a)))
                .findFirst();
        if (closest.isEmpty())
            return;

        InteractionHand hand;
        if (mc.player.getOffhandItem().getItem() == iframeItem) {
            hand = InteractionHand.OFF_HAND;
        } else {
            hand = InteractionHand.MAIN_HAND;
            if (mc.player.getMainHandItem().getItem() != iframeItem) {
                NonNullList<ItemStack> main = MultiVersionCompat.getMainStacks(mc.player.getInventory());
                int hbSlot = 0;
                while (hbSlot < 9 && main.get(hbSlot).getItem() != iframeItem)
                    ++hbSlot;
                if (hbSlot == 9)
                    return;
                MultiVersionCompat.setSelectedSlot(playerInv(mc), hbSlot);
                return;
            }
        }

        BlockPos bp = closest.get().immutable();
        recentIframeAttempts[iframeAttemptIdx] = bp;
        if (cfg.iframeRaycast.get()) {
            BlockHitResult hit = new BlockHitResult(getIframePlaceSurface(bp), iframeDir, bp, false);
            if (cfg.iframeRotatePlayer.get()) {
                mc.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES,
                        hit.getLocation());
            }
            mc.gameMode.useItemOn(mc.player, hand, hit);
        } else {
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(bp), iframeDir, bp, true);
            mc.gameMode.useItemOn(mc.player, hand, hit);
            if (mc.getConnection() != null) {
                mc.getConnection().send(new ServerboundPlayerActionPacket(
                        ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ZERO, Direction.DOWN));
            }
        }
    }

    private static net.minecraft.world.entity.player.Inventory playerInv(Minecraft mc) {
        return mc.player.getInventory();
    }
}
