package com.Plumbiller.publicaddon.mapart;

import com.Plumbiller.publicaddon.mapart.MapGroupUtils.UnlockedMapHandling;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.GridCell;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.WallInfo;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioRenderUtils;
import com.Plumbiller.publicaddon.modules.MapartHelper;
import com.Plumbiller.publicaddon.modules.MapartHelper.SelectorDisplayMode;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.Plumbiller.publicaddon.util.inv.InvUtils;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.AABB;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;


public final class MapFrameSelector {
    public record SelectionBox(BlockPos min, BlockPos max, String dimensionId) {
        public static SelectionBox fromCorners(BlockPos a, BlockPos b, String dimensionId) {
            BlockPos min = new BlockPos(
                    Math.min(a.getX(), b.getX()),
                    Math.min(a.getY(), b.getY()),
                    Math.min(a.getZ(), b.getZ()));
            BlockPos max = new BlockPos(
                    Math.max(a.getX(), b.getX()),
                    Math.max(a.getY(), b.getY()),
                    Math.max(a.getZ(), b.getZ()));
            return new SelectionBox(min, max, dimensionId);
        }

        public boolean contains(BlockPos pos) {
            return pos.getX() >= min.getX() && pos.getX() <= max.getX()
                    && pos.getY() >= min.getY() && pos.getY() <= max.getY()
                    && pos.getZ() >= min.getZ() && pos.getZ() <= max.getZ();
        }

        public int spanX() {
            return max.getX() - min.getX() + 1;
        }

        public int spanY() {
            return max.getY() - min.getY() + 1;
        }

        public int spanZ() {
            return max.getZ() - min.getZ() + 1;
        }

        public String dimensionsLabel() {
            return spanX() + "x" + spanY() + "x" + spanZ();
        }
    }

    public record SelectionExtraction(
            int totalFrames,
            int filledMapFrames,
            int skippedUnlocked,
            int unloadedMaps,
            Set<UUID> uuids,
            List<Set<UUID>> perBoxUuids) {
    }

    private static BlockPos corner1;
    private static BlockPos corner2;
    private static String activeDimensionId;
    private static final List<SelectionBox> savedBoxes = new ArrayList<>();

    private static long lastCornerSelectMs;
    private static BlockPos lastClickedPos;
    private static boolean lastClickedWasLeft;
    private static boolean oneShotMode;

    private MapFrameSelector() {
    }

    public static synchronized void setOneShot(boolean oneShot) {
        oneShotMode = oneShot;
    }

    public static synchronized boolean isOneShot() {
        return oneShotMode;
    }

    public static synchronized void clearSelection() {
        corner1 = null;
        corner2 = null;
        activeDimensionId = null;
        savedBoxes.clear();
        lastClickedPos = null;
    }

    public static synchronized boolean hasAnyCorner() {
        return corner1 != null || corner2 != null || !savedBoxes.isEmpty();
    }

    public static synchronized boolean hasCompleteSelection(Level world) {
        if (world == null)
            return false;
        String dim = MultiVersionCompat.getWorldDimensionId(world);
        return !getAllBoxes(dim).isEmpty();
    }

    public static synchronized int getBoxCount(Level world) {
        if (world == null)
            return 0;
        return getAllBoxes(MultiVersionCompat.getWorldDimensionId(world)).size();
    }

    public static synchronized BlockPos getCorner1() {
        return corner1;
    }

    public static synchronized BlockPos getCorner2() {
        return corner2;
    }

    public static synchronized boolean commitCurrentBox(Level world) {
        if (world == null || corner1 == null || corner2 == null)
            return false;
        String dim = MultiVersionCompat.getWorldDimensionId(world);
        if (activeDimensionId != null && !activeDimensionId.equals(dim)) {
            clearSelection();
            return false;
        }
        savedBoxes.add(SelectionBox.fromCorners(corner1, corner2, dim));
        corner1 = null;
        corner2 = null;
        return true;
    }

    public static synchronized void onCornerSelected(Minecraft mc, ItemFrame ife, boolean isCorner1,
            boolean shiftHeld) {
        if (mc == null || mc.player == null || mc.level == null || ife == null)
            return;

        BlockPos pos = ife.blockPosition();
        long now = System.currentTimeMillis();
        if (pos.equals(lastClickedPos) && lastClickedWasLeft == isCorner1 && (now - lastCornerSelectMs) < 120L) {
            return;
        }
        lastCornerSelectMs = now;
        lastClickedPos = pos;
        lastClickedWasLeft = isCorner1;

        String dim = MultiVersionCompat.getWorldDimensionId(mc.level);
        if (activeDimensionId != null && !activeDimensionId.equals(dim)) {
            savedBoxes.clear();
            corner1 = null;
            corner2 = null;
        }
        activeDimensionId = dim;

        if (shiftHeld && corner1 != null && corner2 != null) {
            savedBoxes.add(SelectionBox.fromCorners(corner1, corner2, dim));
            corner1 = null;
            corner2 = null;
        }

        if (isCorner1) {
            corner1 = pos;
        } else {
            corner2 = pos;
        }

        sendCornerFeedback(mc, pos, isCorner1);

        if (oneShotMode && !shiftHeld && corner1 != null && corner2 != null) {
            oneShotMode = false;
            MapartHelper cfg = MapartHelper.get();
            if (cfg != null && cfg.selectorEnabled.get()) {
                cfg.selectorEnabled.set(false);
            }
        }
    }

    private static void sendCornerFeedback(Minecraft mc, BlockPos pos, boolean isCorner1) {
        if (mc.player == null || mc.level == null)
            return;

        String cornerLabel = isCorner1 ? "Corner 1 (L)" : "Corner 2 (R)";
        if (corner1 == null || corner2 == null) {
            int savedCount = savedBoxes.size();
            String extra = savedCount > 0 ? " [" + savedCount + " saved box(es)]" : "";
            String hoverCoords = String.format("%s: %d, %d, %d", cornerLabel, pos.getX(), pos.getY(), pos.getZ());

            MutableComponent msg = Component.literal("§b[Selector]§r " + cornerLabel + " set ")
                    .append(makeCoordsChip(hoverCoords))
                    .append(Component.literal(extra + " — " + (isCorner1
                            ? "Right-click Corner 2 (Shift+Click adds box)"
                            : "Left-click Corner 1 (Shift+Click adds box)")));
            MultiVersionCompat.displayClientMessage(mc.player, msg, false);
            return;
        }

        SelectionExtraction info = extractUuidsFromSelection(mc,
                MapGroupUtils.getUnlockedHandling() == UnlockedMapHandling.SKIP);
        List<SelectionBox> boxes = getAllBoxes(activeDimensionId);
        SelectionBox cur = boxes.getLast();

        StringBuilder coordsHover = new StringBuilder();
        coordsHover.append(String.format("Corner 1: %d, %d, %d\nCorner 2: %d, %d, %d",
                corner1.getX(), corner1.getY(), corner1.getZ(),
                corner2.getX(), corner2.getY(), corner2.getZ()));
        if (boxes.size() > 1) {
            coordsHover.append("\nBoxes: ").append(boxes.size());
        }

        MutableComponent msg = Component.literal("§b[Selector]§r " + cornerLabel + " set ")
                .append(makeCoordsChip(coordsHover.toString()))
                .append(Component.literal(String.format(
                        " | Box %s%s → §a%d map(s)§r (%d frame(s)) ",
                        cur.dimensionsLabel(),
                        boxes.size() > 1 ? " [" + boxes.size() + " boxes]" : "",
                        info.uuids().size(), info.filledMapFrames())));

        msg.append(makeActionChip("[+Group]", ChatFormatting.GREEN, ".mapartgroup create ",
                "Create a .group from this selection"));
        msg.append(Component.literal(" "));
        msg.append(makeActionChip("[Append]", ChatFormatting.AQUA, ".mapartgroup append ",
                "Add selected maps to an existing .group"));
        if (boxes.size() > 1) {
            msg.append(Component.literal(" "));
            msg.append(makeActionChip("[Multi]", ChatFormatting.GOLD, ".mapartgroup createmulti ",
                    "Create one group per selected box (<prefix>_1, <prefix>_2...)"));
        }
        msg.append(Component.literal(" "));
        msg.append(makeActionChip("[Deselect]", ChatFormatting.YELLOW, ".mapartgroup deselect",
                "Clear corner selection"));
        msg.append(Component.literal(" "));
        msg.append(makeActionChip("[Cancel]", ChatFormatting.RED, ".mapartgroup cancel",
                "Clear selection and exit selector mode"));

        MultiVersionCompat.displayClientMessage(mc.player, msg, false);
    }

    private static MutableComponent makeCoordsChip(String coordsHoverText) {
        MutableComponent chip = Component.literal("[Coords]").withStyle(ChatFormatting.YELLOW, ChatFormatting.UNDERLINE);
        return chip.withStyle(style -> style
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(coordsHoverText))));
    }

    private static MutableComponent makeActionChip(String label, ChatFormatting color, String commandSuggestion,
            String hoverText) {
        MutableComponent chip = Component.literal(label).withStyle(color, ChatFormatting.UNDERLINE);
        chip = chip.withStyle(style -> style
                .withClickEvent(new ClickEvent.SuggestCommand(commandSuggestion))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(hoverText))));
        return chip;
    }

    public static synchronized List<SelectionBox> getAllBoxes(String dimensionId) {
        List<SelectionBox> out = new ArrayList<>();
        if (dimensionId == null)
            return out;
        for (SelectionBox b : savedBoxes) {
            if (dimensionId.equals(b.dimensionId())) {
                out.add(b);
            }
        }
        if (corner1 != null && corner2 != null && dimensionId.equals(activeDimensionId)) {
            out.add(SelectionBox.fromCorners(corner1, corner2, dimensionId));
        }
        return out;
    }

    public static List<ItemFrame> getSelectedFrames(Level world) {
        if (world == null)
            return List.of();
        List<SelectionBox> boxes = getAllBoxes(MultiVersionCompat.getWorldDimensionId(world));
        if (boxes.isEmpty())
            return List.of();

        double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
        for (SelectionBox box : boxes) {
            minX = Math.min(minX, box.min().getX());
            minY = Math.min(minY, box.min().getY());
            minZ = Math.min(minZ, box.min().getZ());
            maxX = Math.max(maxX, box.max().getX() + 1.0);
            maxY = Math.max(maxY, box.max().getY() + 1.0);
            maxZ = Math.max(maxZ, box.max().getZ() + 1.0);
        }

        AABB query = new AABB(minX, minY, minZ, maxX, maxY, maxZ).inflate(0.5);
        List<ItemFrame> candidates = world.getEntitiesOfClass(ItemFrame.class, query, e -> true);
        List<ItemFrame> result = new ArrayList<>();
        Set<Integer> seenIds = new HashSet<>();
        for (ItemFrame ife : candidates) {
            BlockPos bp = ife.blockPosition();
            for (SelectionBox box : boxes) {
                if (box.contains(bp) && seenIds.add(ife.getId())) {
                    result.add(ife);
                    break;
                }
            }
        }
        return result;
    }

    public static SelectionExtraction extractUuidsFromSelection(Minecraft mc, boolean skipUnlocked) {
        if (mc == null || mc.level == null) {
            return new SelectionExtraction(0, 0, 0, 0, Set.of(), List.of());
        }
        List<SelectionBox> boxes = getAllBoxes(MultiVersionCompat.getWorldDimensionId(mc.level));
        if (boxes.isEmpty()) {
            return new SelectionExtraction(0, 0, 0, 0, Set.of(), List.of());
        }

        List<ItemFrame> frames = getSelectedFrames(mc.level);
        Set<UUID> union = new LinkedHashSet<>();
        List<Set<UUID>> perBox = new ArrayList<>(boxes.size());
        for (int i = 0; i < boxes.size(); ++i) {
            perBox.add(new LinkedHashSet<>());
        }

        int filledMapFrames = 0;
        int skippedUnlocked = 0;
        int unloadedMaps = 0;

        for (ItemFrame ife : frames) {
            ItemStack stack = ife.getItem();
            if (!stack.is(Items.FILLED_MAP))
                continue;
            filledMapFrames++;

            MapId idComp = stack.get(DataComponents.MAP_ID);
            if (idComp == null) {
                unloadedMaps++;
                continue;
            }
            MapItemSavedData state = MapItem.getSavedData(idComp, mc.level);
            if (state == null) {
                MapStateCacher.loadMapStateByName(stack, mc.level);
                state = MapItem.getSavedData(idComp, mc.level);
            }
            if (state == null || state.colors == null) {
                unloadedMaps++;
                continue;
            }
            if (skipUnlocked && !state.locked) {
                skippedUnlocked++;
                continue;
            }
            UUID uuid = MapGroupUtils.getIdForMapState(state);
            if (uuid == null)
                continue;
            union.add(uuid);
            BlockPos bp = ife.blockPosition();
            for (int b = 0; b < boxes.size(); ++b) {
                if (boxes.get(b).contains(bp)) {
                    perBox.get(b).add(uuid);
                }
            }
        }
        return new SelectionExtraction(frames.size(), filledMapFrames, skippedUnlocked, unloadedMaps, union, perBox);
    }


    public static boolean saveWallLayoutForGroup(Minecraft mc, String groupName) {
        return saveWallLayoutForGroup(mc, groupName, null);
    }

    public static boolean saveWallLayoutForGroup(Minecraft mc, String groupName, Set<UUID> allowedUuids) {
        WallInfo wall = extractWallInfo(mc);
        return saveWallLayout(wall, groupName, allowedUuids);
    }

    public static boolean saveWallLayoutForBox(Minecraft mc, SelectionBox box, String groupName) {
        return saveWallLayoutForBox(mc, box, groupName, null);
    }

    public static boolean saveWallLayoutForBox(Minecraft mc, SelectionBox box, String groupName,
            Set<UUID> allowedUuids) {
        WallInfo wall = extractWallInfoForBox(mc, box);
        return saveWallLayout(wall, groupName, allowedUuids);
    }

    private static boolean belongsToAllowedSet(UUID uuid, Set<UUID> allowedUuids) {
        if (uuid == null || allowedUuids == null)
            return true;
        if (allowedUuids.contains(uuid))
            return true;
        if (MapGroupUtils.getUnlockedHandling() != UnlockedMapHandling.UNIQUE) {
            UUID toggled = new UUID(InvUtils.toggleLsb(uuid.getMostSignificantBits()), uuid.getLeastSignificantBits());
            return allowedUuids.contains(toggled);
        }
        return false;
    }

    private static boolean saveWallLayout(WallInfo wall, String groupName, Set<UUID> allowedUuids) {
        if (wall == null || groupName == null || groupName.isBlank())
            return false;
        GridCell[][] grid = new GridCell[wall.height()][wall.width()];
        int kept = 0;
        for (int r = 0; r < wall.height(); ++r) {
            for (int c = 0; c < wall.width(); ++c) {
                int idx = r * wall.width() + c;
                if (idx < wall.cells().size()) {
                    GridCell cell = wall.cells().get(idx);
                    if (cell != null && cell.colorsId() != null && belongsToAllowedSet(cell.colorsId(), allowedUuids)) {
                        grid[r][c] = cell;
                        kept++;
                    }
                }
            }
        }
        if (kept == 0)
            return false;
        try {
            MapStudioRenderUtils.saveLayout(groupName, wall.width(), wall.height(), grid, groupName);
            return true;
        } catch (Exception e) {
            return false;
        }
    }


    public static WallInfo extractWallInfo(Minecraft mc) {
        if (mc == null || mc.level == null)
            return null;
        List<SelectionBox> boxes = getAllBoxes(MultiVersionCompat.getWorldDimensionId(mc.level));
        if (boxes.isEmpty())
            return null;
        return extractWallInfoForBox(mc, boxes.getLast());
    }

    public static WallInfo extractWallInfoForBox(Minecraft mc, SelectionBox box) {
        if (mc == null || mc.level == null || box == null)
            return null;
        List<ItemFrame> frames = mc.level.getEntitiesOfClass(ItemFrame.class,
                new AABB(box.min().getX(), box.min().getY(), box.min().getZ(),
                        box.max().getX() + 1.0, box.max().getY() + 1.0, box.max().getZ() + 1.0).inflate(0.5),
                ife -> box.contains(ife.blockPosition()) && ife.getItem().is(Items.FILLED_MAP));
        if (frames.isEmpty())
            return null;


        Map<Direction, Integer> facingCounts = new HashMap<>();
        for (ItemFrame ife : frames) {
            facingCounts.merge(ife.getDirection(), 1, Integer::sum);
        }
        Direction facing = Direction.NORTH;
        int bestCount = -1;
        for (var e : facingCounts.entrySet()) {
            if (e.getValue() > bestCount) {
                bestCount = e.getValue();
                facing = e.getKey();
            }
        }


        if (facing.getAxis().isVertical()) {
            facing = frames.getFirst().getNearestViewDirection();
        }
        Direction wallDir = facing;
        List<ItemFrame> wallFrames = frames.stream()
                .filter(f -> f.getNearestViewDirection() == wallDir)
                .toList();
        if (wallFrames.isEmpty())
            wallFrames = frames;


        int minH = Integer.MAX_VALUE, maxH = Integer.MIN_VALUE;
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        Map<Long, ItemFrame> byGrid = new HashMap<>();

        if (wallDir == Direction.UP || wallDir == Direction.DOWN) {
            for (ItemFrame f : wallFrames) {
                minH = Math.min(minH, f.getBlockX());
                maxH = Math.max(maxH, f.getBlockX());
                minZ = Math.min(minZ, f.getBlockZ());
                maxZ = Math.max(maxZ, f.getBlockZ());
            }
            int w = maxH - minH + 1;
            int h = maxZ - minZ + 1;
            if (w <= 0 || h <= 0 || w * h > 65536)
                return null;
            for (ItemFrame f : wallFrames) {
                long k = (((long) (f.getBlockX() - minH)) << 20) | (f.getBlockZ() - minZ);
                byGrid.put(k, f);
            }
            List<BlockPos> positions = new ArrayList<>(w * h);
            List<GridCell> cells = new ArrayList<>(w * h);
            for (int r = 0; r < h; ++r) {
                for (int c = 0; c < w; ++c) {
                    ItemFrame frame = byGrid.get((((long) c) << 20) | r);
                    positions.add(frame != null ? frame.blockPosition() : new BlockPos(minH + c, wallFrames.getFirst().getBlockY(), minZ + r));
                    cells.add(toCell(mc.level, frame));
                }
            }
            String label = String.format("World Selection (%dx%d)", w, h);
            return new WallInfo(label, wallDir, w, h, positions, cells);
        }

        for (ItemFrame f : wallFrames) {
            int hCoord = horizontalWallCoord(f, wallDir);
            minH = Math.min(minH, hCoord);
            maxH = Math.max(maxH, hCoord);
            minY = Math.min(minY, f.getBlockY());
            maxY = Math.max(maxY, f.getBlockY());
        }
        int w = maxH - minH + 1;
        int h = maxY - minY + 1;
        if (w <= 0 || h <= 0 || w * h > 65536)
            return null;
        for (ItemFrame f : wallFrames) {
            int col = horizontalWallCoord(f, wallDir) - minH;
            int row = maxY - f.getBlockY();
            byGrid.put((((long) col) << 20) | row, f);
        }
        List<BlockPos> positions = new ArrayList<>(w * h);
        List<GridCell> cells = new ArrayList<>(w * h);
        ItemFrame rep = wallFrames.getFirst();
        for (int r = 0; r < h; ++r) {
            for (int c = 0; c < w; ++c) {
                ItemFrame frame = byGrid.get((((long) c) << 20) | r);
                positions.add(frame != null ? frame.blockPosition() : new BlockPos(rep.getBlockX(), maxY - r, rep.getBlockZ()));
                cells.add(toCell(mc.level, frame));
            }
        }
        String label = String.format("World Selection (%dx%d)", w, h);
        return new WallInfo(label, wallDir, w, h, positions, cells);
    }

    private static int horizontalWallCoord(ItemFrame f, Direction facing) {
        return switch (facing) {
            case NORTH -> -f.getBlockX();
            case SOUTH -> f.getBlockX();
            case WEST -> f.getBlockZ();
            case EAST -> -f.getBlockZ();
            default -> f.getBlockX();
        };
    }

    private static GridCell toCell(Level world, ItemFrame f) {
        if (f == null)
            return null;
        ItemStack stack = f.getItem();
        if (!stack.is(Items.FILLED_MAP))
            return null;
        MapId id = stack.get(DataComponents.MAP_ID);
        MapItemSavedData state = id == null ? null : MapItem.getSavedData(id, world);
        if (state == null)
            return null;
        UUID uuid = MapGroupUtils.getIdForMapState(state, false);
        if (uuid == null)
            return null;
        return new GridCell(uuid, Math.floorMod(f.getRotation(), 4), stack.getHoverName().getString(), id.id());
    }

    public static void render(Render3DEvent event, Minecraft mc, MapartHelper cfg) {
        if (mc == null || mc.player == null || mc.level == null || cfg == null)
            return;

        SelectorDisplayMode mode = cfg.selectorDisplayMode.get();
        if (mode == SelectorDisplayMode.OFF)
            return;

        String dim = MultiVersionCompat.getWorldDimensionId(mc.level);
        List<SelectionBox> boxes = getAllBoxes(dim);

        if (mode == SelectorDisplayMode.HIGHLIGHT_FRAMES) {
            if (!boxes.isEmpty()) {
                List<ItemFrame> frames = getSelectedFrames(mc.level);
                for (ItemFrame ife : frames) {
                    AABB b = ife.getBoundingBox();
                    event.renderer.box(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ,
                            cfg.selectorFrameSideColor.get(), cfg.selectorFrameLineColor.get(),
                            cfg.selectorFrameShapeMode.get(), 0);
                }
            }
            if (dim.equals(activeDimensionId)) {
                renderPendingCornerFrame(event, mc.level, corner1, boxes, cfg);
                renderPendingCornerFrame(event, mc.level, corner2, boxes, cfg);
            }
            return;
        }


        for (SelectionBox box : boxes) {
            event.renderer.box(
                    box.min().getX(), box.min().getY(), box.min().getZ(),
                    box.max().getX() + 1.0, box.max().getY() + 1.0, box.max().getZ() + 1.0,
                    cfg.selectorAreaSideColor.get(), cfg.selectorAreaLineColor.get(),
                    cfg.selectorAreaShapeMode.get(), 0);
        }
        if (dim.equals(activeDimensionId) && (corner1 == null || corner2 == null)) {
            BlockPos single = corner1 != null ? corner1 : corner2;
            if (single != null) {
                event.renderer.box(
                        single.getX(), single.getY(), single.getZ(),
                        single.getX() + 1.0, single.getY() + 1.0, single.getZ() + 1.0,
                        cfg.selectorAreaSideColor.get(), cfg.selectorAreaLineColor.get(),
                        cfg.selectorAreaShapeMode.get(), 0);
            }
        }
    }

    private static void renderPendingCornerFrame(Render3DEvent event, Level world, BlockPos corner,
            List<SelectionBox> existingBoxes, MapartHelper cfg) {
        if (corner == null)
            return;
        for (SelectionBox b : existingBoxes) {
            if (b.contains(corner))
                return;
        }
        List<ItemFrame> atCorner = world.getEntitiesOfClass(ItemFrame.class,
                new AABB(corner).inflate(0.25), e -> e.blockPosition().equals(corner));
        if (!atCorner.isEmpty()) {
            for (ItemFrame ife : atCorner) {
                AABB b = ife.getBoundingBox();
                event.renderer.box(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ,
                        cfg.selectorFrameSideColor.get(), cfg.selectorFrameLineColor.get(),
                        cfg.selectorFrameShapeMode.get(), 0);
            }
        } else {
            event.renderer.box(
                    corner.getX(), corner.getY(), corner.getZ(),
                    corner.getX() + 1.0, corner.getY() + 1.0, corner.getZ() + 1.0,
                    cfg.selectorFrameSideColor.get(), cfg.selectorFrameLineColor.get(),
                    cfg.selectorFrameShapeMode.get(), 0);
        }
    }
}
