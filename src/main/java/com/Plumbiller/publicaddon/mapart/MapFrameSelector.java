package com.Plumbiller.publicaddon.mapart;

import com.Plumbiller.publicaddon.mapart.MapGroupUtils.UnlockedMapHandling;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.GridCell;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.WallInfo;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioRenderUtils;
import com.Plumbiller.publicaddon.modules.MapartHelper;
import com.Plumbiller.publicaddon.modules.MapartHelper.SelectorDisplayMode;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import net.minecraft.client.MinecraftClient;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.MapIdComponent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.item.FilledMapItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.map.MapState;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Tracks player-selected world corners (Left-Click = Corner 1, Right-Click = Corner 2)
 * on ItemFrameEntities for creating/appending mapart groups and exporting selected walls.
 */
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

    private MapFrameSelector() {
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

    public static synchronized boolean hasCompleteSelection(World world) {
        if (world == null)
            return false;
        String dim = MultiVersionCompat.getWorldDimensionId(world);
        return !getAllBoxes(dim).isEmpty();
    }

    public static synchronized int getBoxCount(World world) {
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

    public static synchronized boolean commitCurrentBox(World world) {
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

    public static synchronized void onCornerSelected(MinecraftClient mc, ItemFrameEntity ife, boolean isCorner1,
            boolean shiftHeld) {
        if (mc == null || mc.player == null || mc.world == null || ife == null)
            return;

        BlockPos pos = ife.getBlockPos();
        long now = System.currentTimeMillis();
        if (pos.equals(lastClickedPos) && lastClickedWasLeft == isCorner1 && (now - lastCornerSelectMs) < 120L) {
            return;
        }
        lastCornerSelectMs = now;
        lastClickedPos = pos;
        lastClickedWasLeft = isCorner1;

        String dim = MultiVersionCompat.getWorldDimensionId(mc.world);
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
    }

    private static void sendCornerFeedback(MinecraftClient mc, BlockPos pos, boolean isCorner1) {
        if (mc.player == null || mc.world == null)
            return;

        String cornerLabel = isCorner1 ? "Corner 1 (L)" : "Corner 2 (R)";
        if (corner1 == null || corner2 == null) {
            int savedCount = savedBoxes.size();
            String extra = savedCount > 0 ? " [" + savedCount + " saved box(es)]" : "";
            String hoverCoords = String.format("%s: %d, %d, %d", cornerLabel, pos.getX(), pos.getY(), pos.getZ());

            MutableText msg = Text.literal("§b[Selector]§r " + cornerLabel + " set ")
                    .append(makeCoordsChip(hoverCoords))
                    .append(Text.literal(extra + " — " + (isCorner1
                            ? "Right-click Corner 2 (Shift+Click adds box)"
                            : "Left-click Corner 1 (Shift+Click adds box)")));
            mc.player.sendMessage(msg, false);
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

        MutableText msg = Text.literal("§b[Selector]§r " + cornerLabel + " set ")
                .append(makeCoordsChip(coordsHover.toString()))
                .append(Text.literal(String.format(
                        " | Box %s%s → §a%d map(s)§r (%d frame(s)) ",
                        cur.dimensionsLabel(),
                        boxes.size() > 1 ? " [" + boxes.size() + " boxes]" : "",
                        info.uuids().size(), info.filledMapFrames())));

        msg.append(makeActionChip("[+Group]", Formatting.GREEN, ".mapartgroup create ",
                "Create a .group from this selection"));
        msg.append(Text.literal(" "));
        msg.append(makeActionChip("[Append]", Formatting.AQUA, ".mapartgroup append ",
                "Add selected maps to an existing .group"));
        if (boxes.size() > 1) {
            msg.append(Text.literal(" "));
            msg.append(makeActionChip("[Multi]", Formatting.GOLD, ".mapartgroup createmulti ",
                    "Create one group per selected box (<prefix>_1, <prefix>_2...)"));
        }
        msg.append(Text.literal(" "));
        msg.append(makeActionChip("[Deselect]", Formatting.YELLOW, ".mapartgroup deselect",
                "Clear corner selection"));
        msg.append(Text.literal(" "));
        msg.append(makeActionChip("[Cancel]", Formatting.RED, ".mapartgroup cancel",
                "Clear selection and exit selector mode"));

        mc.player.sendMessage(msg, false);
    }

    private static MutableText makeCoordsChip(String coordsHoverText) {
        MutableText chip = Text.literal("[Coords]").formatted(Formatting.YELLOW, Formatting.UNDERLINE);
        return chip.styled(style -> style
                .withHoverEvent(new HoverEvent.ShowText(Text.literal(coordsHoverText))));
    }

    private static MutableText makeActionChip(String label, Formatting color, String commandSuggestion,
            String hoverText) {
        MutableText chip = Text.literal(label).formatted(color, Formatting.UNDERLINE);
        chip = chip.styled(style -> style
                .withClickEvent(new ClickEvent.SuggestCommand(commandSuggestion))
                .withHoverEvent(new HoverEvent.ShowText(Text.literal(hoverText))));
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

    public static List<ItemFrameEntity> getSelectedFrames(World world) {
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

        Box query = new Box(minX, minY, minZ, maxX, maxY, maxZ).expand(0.5);
        List<ItemFrameEntity> candidates = world.getEntitiesByClass(ItemFrameEntity.class, query, e -> true);
        List<ItemFrameEntity> result = new ArrayList<>();
        Set<Integer> seenIds = new HashSet<>();
        for (ItemFrameEntity ife : candidates) {
            BlockPos bp = ife.getBlockPos();
            for (SelectionBox box : boxes) {
                if (box.contains(bp) && seenIds.add(ife.getId())) {
                    result.add(ife);
                    break;
                }
            }
        }
        return result;
    }

    public static SelectionExtraction extractUuidsFromSelection(MinecraftClient mc, boolean skipUnlocked) {
        if (mc == null || mc.world == null) {
            return new SelectionExtraction(0, 0, 0, 0, Set.of(), List.of());
        }
        List<SelectionBox> boxes = getAllBoxes(MultiVersionCompat.getWorldDimensionId(mc.world));
        if (boxes.isEmpty()) {
            return new SelectionExtraction(0, 0, 0, 0, Set.of(), List.of());
        }

        List<ItemFrameEntity> frames = getSelectedFrames(mc.world);
        Set<UUID> union = new LinkedHashSet<>();
        List<Set<UUID>> perBox = new ArrayList<>(boxes.size());
        for (int i = 0; i < boxes.size(); ++i) {
            perBox.add(new LinkedHashSet<>());
        }

        int filledMapFrames = 0;
        int skippedUnlocked = 0;
        int unloadedMaps = 0;

        for (ItemFrameEntity ife : frames) {
            ItemStack stack = ife.getHeldItemStack();
            if (!stack.isOf(Items.FILLED_MAP))
                continue;
            filledMapFrames++;

            MapIdComponent idComp = stack.get(DataComponentTypes.MAP_ID);
            if (idComp == null) {
                unloadedMaps++;
                continue;
            }
            MapState state = FilledMapItem.getMapState(idComp, mc.world);
            if (state == null) {
                MapStateCacher.loadMapStateByName(stack, mc.world);
                state = FilledMapItem.getMapState(idComp, mc.world);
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
            BlockPos bp = ife.getBlockPos();
            for (int b = 0; b < boxes.size(); ++b) {
                if (boxes.get(b).contains(bp)) {
                    perBox.get(b).add(uuid);
                }
            }
        }
        return new SelectionExtraction(frames.size(), filledMapFrames, skippedUnlocked, unloadedMaps, union, perBox);
    }

    /**
     * Saves the exact WxH relative grid coordinates & rotations for the latest selected wall
     * under the same name in mapart_layouts/ so Studio ToGrid restores it without guessing.
     */
    public static boolean saveWallLayoutForGroup(MinecraftClient mc, String groupName) {
        WallInfo wall = extractWallInfo(mc);
        return saveWallLayout(wall, groupName);
    }

    public static boolean saveWallLayoutForBox(MinecraftClient mc, SelectionBox box, String groupName) {
        WallInfo wall = extractWallInfoForBox(mc, box);
        return saveWallLayout(wall, groupName);
    }

    private static boolean saveWallLayout(WallInfo wall, String groupName) {
        if (wall == null || groupName == null || groupName.isBlank())
            return false;
        GridCell[][] grid = new GridCell[wall.height()][wall.width()];
        for (int r = 0; r < wall.height(); ++r) {
            for (int c = 0; c < wall.width(); ++c) {
                int idx = r * wall.width() + c;
                if (idx < wall.cells().size()) {
                    grid[r][c] = wall.cells().get(idx);
                }
            }
        }
        try {
            MapStudioRenderUtils.saveLayout(groupName, wall.width(), wall.height(), grid, groupName);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Converts the latest completed flat wall selection into an ordered WallInfo for Studio or PNG export.
     */
    public static WallInfo extractWallInfo(MinecraftClient mc) {
        if (mc == null || mc.world == null)
            return null;
        List<SelectionBox> boxes = getAllBoxes(MultiVersionCompat.getWorldDimensionId(mc.world));
        if (boxes.isEmpty())
            return null;
        return extractWallInfoForBox(mc, boxes.getLast());
    }

    public static WallInfo extractWallInfoForBox(MinecraftClient mc, SelectionBox box) {
        if (mc == null || mc.world == null || box == null)
            return null;
        List<ItemFrameEntity> frames = mc.world.getEntitiesByClass(ItemFrameEntity.class,
                new Box(box.min().getX(), box.min().getY(), box.min().getZ(),
                        box.max().getX() + 1.0, box.max().getY() + 1.0, box.max().getZ() + 1.0).expand(0.5),
                ife -> box.contains(ife.getBlockPos()) && ife.getHeldItemStack().isOf(Items.FILLED_MAP));
        if (frames.isEmpty())
            return null;

        // Pick dominant wall facing
        Map<Direction, Integer> facingCounts = new HashMap<>();
        for (ItemFrameEntity ife : frames) {
            facingCounts.merge(ife.getHorizontalFacing(), 1, Integer::sum);
        }
        Direction facing = Direction.NORTH;
        int bestCount = -1;
        for (var e : facingCounts.entrySet()) {
            if (e.getValue() > bestCount) {
                bestCount = e.getValue();
                facing = e.getKey();
            }
        }

        // Only vertical walls fit cleanly into WallInfo N x M
        if (facing.getAxis().isVertical()) {
            facing = frames.getFirst().getFacing();
        }
        Direction wallDir = facing;
        List<ItemFrameEntity> wallFrames = frames.stream()
                .filter(f -> f.getFacing() == wallDir)
                .toList();
        if (wallFrames.isEmpty())
            wallFrames = frames;

        // Determine right vector matching how a player views a wall facing `wallDir`
        int minH = Integer.MAX_VALUE, maxH = Integer.MIN_VALUE;
        int minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
        Map<Long, ItemFrameEntity> byGrid = new HashMap<>();

        if (wallDir == Direction.UP || wallDir == Direction.DOWN) {
            for (ItemFrameEntity f : wallFrames) {
                minH = Math.min(minH, f.getBlockX());
                maxH = Math.max(maxH, f.getBlockX());
                minZ = Math.min(minZ, f.getBlockZ());
                maxZ = Math.max(maxZ, f.getBlockZ());
            }
            int w = maxH - minH + 1;
            int h = maxZ - minZ + 1;
            if (w <= 0 || h <= 0 || w * h > 65536)
                return null;
            for (ItemFrameEntity f : wallFrames) {
                long k = (((long) (f.getBlockX() - minH)) << 20) | (f.getBlockZ() - minZ);
                byGrid.put(k, f);
            }
            List<BlockPos> positions = new ArrayList<>(w * h);
            List<GridCell> cells = new ArrayList<>(w * h);
            for (int r = 0; r < h; ++r) {
                for (int c = 0; c < w; ++c) {
                    ItemFrameEntity frame = byGrid.get((((long) c) << 20) | r);
                    positions.add(frame != null ? frame.getBlockPos() : new BlockPos(minH + c, wallFrames.getFirst().getBlockY(), minZ + r));
                    cells.add(toCell(mc.world, frame));
                }
            }
            String label = String.format("World Selection (%dx%d @ %d,%d,%d)", w, h, minH,
                    wallFrames.getFirst().getBlockY(), minZ);
            return new WallInfo(label, wallDir, w, h, positions, cells);
        }

        for (ItemFrameEntity f : wallFrames) {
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
        for (ItemFrameEntity f : wallFrames) {
            int col = horizontalWallCoord(f, wallDir) - minH;
            int row = maxY - f.getBlockY();
            byGrid.put((((long) col) << 20) | row, f);
        }
        List<BlockPos> positions = new ArrayList<>(w * h);
        List<GridCell> cells = new ArrayList<>(w * h);
        ItemFrameEntity rep = wallFrames.getFirst();
        for (int r = 0; r < h; ++r) {
            for (int c = 0; c < w; ++c) {
                ItemFrameEntity frame = byGrid.get((((long) c) << 20) | r);
                positions.add(frame != null ? frame.getBlockPos() : new BlockPos(rep.getBlockX(), maxY - r, rep.getBlockZ()));
                cells.add(toCell(mc.world, frame));
            }
        }
        String label = String.format("World Selection (%dx%d @ %d,%d,%d)",
                w, h, rep.getBlockX(), maxY, rep.getBlockZ());
        return new WallInfo(label, wallDir, w, h, positions, cells);
    }

    private static int horizontalWallCoord(ItemFrameEntity f, Direction facing) {
        return switch (facing) {
            case NORTH -> -f.getBlockX();
            case SOUTH -> f.getBlockX();
            case WEST -> f.getBlockZ();
            case EAST -> -f.getBlockZ();
            default -> f.getBlockX();
        };
    }

    private static GridCell toCell(World world, ItemFrameEntity f) {
        if (f == null)
            return null;
        ItemStack stack = f.getHeldItemStack();
        if (!stack.isOf(Items.FILLED_MAP))
            return null;
        MapIdComponent id = stack.get(DataComponentTypes.MAP_ID);
        MapState state = id == null ? null : FilledMapItem.getMapState(id, world);
        if (state == null)
            return null;
        UUID uuid = MapGroupUtils.getIdForMapState(state, false);
        if (uuid == null)
            return null;
        return new GridCell(uuid, Math.floorMod(f.getRotation(), 4), stack.getName().getString(), id.id());
    }

    public static void render(Render3DEvent event, MinecraftClient mc, MapartHelper cfg) {
        if (mc == null || mc.player == null || mc.world == null || cfg == null)
            return;

        SelectorDisplayMode mode = cfg.selectorDisplayMode.get();
        if (mode == SelectorDisplayMode.OFF)
            return;

        String dim = MultiVersionCompat.getWorldDimensionId(mc.world);
        List<SelectionBox> boxes = getAllBoxes(dim);

        if (mode == SelectorDisplayMode.HIGHLIGHT_FRAMES) {
            if (!boxes.isEmpty()) {
                List<ItemFrameEntity> frames = getSelectedFrames(mc.world);
                for (ItemFrameEntity ife : frames) {
                    Box b = ife.getBoundingBox();
                    event.renderer.box(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ,
                            cfg.selectorFrameSideColor.get(), cfg.selectorFrameLineColor.get(),
                            cfg.selectorFrameShapeMode.get(), 0);
                }
            }
            if (dim.equals(activeDimensionId)) {
                renderPendingCornerFrame(event, mc.world, corner1, boxes, cfg);
                renderPendingCornerFrame(event, mc.world, corner2, boxes, cfg);
            }
            return;
        }

        // SOLID_AREA mode (RestrictedAreas-style bounding box lines + fill sides)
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

    private static void renderPendingCornerFrame(Render3DEvent event, World world, BlockPos corner,
            List<SelectionBox> existingBoxes, MapartHelper cfg) {
        if (corner == null)
            return;
        for (SelectionBox b : existingBoxes) {
            if (b.contains(corner))
                return; // already highlighted as part of completed box
        }
        List<ItemFrameEntity> atCorner = world.getEntitiesByClass(ItemFrameEntity.class,
                new Box(corner).expand(0.25), e -> e.getBlockPos().equals(corner));
        if (!atCorner.isEmpty()) {
            for (ItemFrameEntity ife : atCorner) {
                Box b = ife.getBoundingBox();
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
