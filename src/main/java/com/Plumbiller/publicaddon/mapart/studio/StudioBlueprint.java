package com.Plumbiller.publicaddon.mapart.studio;

import com.Plumbiller.publicaddon.mapart.MapGroupUtils;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.GridCell;
import com.Plumbiller.publicaddon.util.inv.InvUtils;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.AABB;


public final class StudioBlueprint {
    public record CellTarget(int col, int row, BlockPos framePos, int targetRotSteps) {
    }

    public record CanvasValidationResult(
            boolean fits,
            int neededW,
            int neededH,
            int neededMaps,
            int wallW,
            int wallH,
            int wallFrames,
            BlockPos impliedTopLeft,
            BlockPos areaMin,
            BlockPos areaMax,
            List<BlockPos> missingFramePositions,
            String message) {
    }

    private final int width;
    private final int height;
    private final UUID[][] grid;
    private final int[][] rotSteps;
    private final String label;

    private boolean anchored;
    private Direction wallFacing;
    private Direction rightDir;
    private Direction downDir;
    private BlockPos topLeftFramePos;

    public StudioBlueprint(int width, int height, GridCell[][] sourceGrid, String label) {
        this.width = Math.max(1, width);
        this.height = Math.max(1, height);
        this.grid = new UUID[this.height][this.width];
        this.rotSteps = new int[this.height][this.width];
        this.label = label == null || label.isBlank() ? (this.width + "x" + this.height + " Studio") : label;

        for (int r = 0; r < this.height; ++r) {
            for (int c = 0; c < this.width; ++c) {
                GridCell cell = sourceGrid[r][c];
                if (cell != null && cell.colorsId() != null) {
                    this.grid[r][c] = cell.colorsId();
                    this.rotSteps[r][c] = cell.rotSteps();
                }
            }
        }
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }

    public String label() {
        return label;
    }

    public boolean isAnchored() {
        return anchored;
    }

    public Direction wallFacing() {
        return wallFacing;
    }

    public BlockPos topLeftFramePos() {
        return topLeftFramePos;
    }

    public int getTotalDefinedCells() {
        int count = 0;
        for (int r = 0; r < height; ++r) {
            for (int c = 0; c < width; ++c) {
                if (grid[r][c] != null)
                    ++count;
            }
        }
        return count;
    }

    public UUID getCellUuid(int col, int row) {
        if (col < 0 || col >= width || row < 0 || row >= height)
            return null;
        return grid[row][col];
    }

    public int getCellRotSteps(int col, int row) {
        if (col < 0 || col >= width || row < 0 || row >= height)
            return 0;
        return rotSteps[row][col];
    }

    public BlockPos getFramePos(int col, int row) {
        if (!anchored || topLeftFramePos == null)
            return null;
        return topLeftFramePos.relative(rightDir, col).relative(downDir, row);
    }

    public void clearAnchor() {
        anchored = false;
        wallFacing = null;
        rightDir = null;
        downDir = null;
        topLeftFramePos = null;
    }

    public static Direction[] resolvePlaneAxes(Direction facing, Direction playerHorizFacing) {
        return switch (facing) {
            case NORTH -> new Direction[] { Direction.WEST, Direction.DOWN };
            case SOUTH -> new Direction[] { Direction.EAST, Direction.DOWN };
            case EAST -> new Direction[] { Direction.NORTH, Direction.DOWN };
            case WEST -> new Direction[] { Direction.SOUTH, Direction.DOWN };
            case UP -> {
                Direction fwd = (playerHorizFacing != null && playerHorizFacing.getAxis().isHorizontal())
                        ? playerHorizFacing
                        : Direction.NORTH;
                yield new Direction[] { fwd.getClockWise(), fwd.getOpposite() };
            }
            case DOWN -> {
                Direction fwd = (playerHorizFacing != null && playerHorizFacing.getAxis().isHorizontal())
                        ? playerHorizFacing
                        : Direction.NORTH;
                yield new Direction[] { fwd.getClockWise(), fwd };
            }
        };
    }

    public void anchorFromCell(int col, int row, BlockPos framePos, Direction facing, Direction playerHorizFacing) {
        this.wallFacing = facing;
        Direction[] axes = resolvePlaneAxes(facing, playerHorizFacing);
        this.rightDir = axes[0];
        this.downDir = axes[1];
        this.topLeftFramePos = framePos.relative(rightDir, -col).relative(downDir, -row);
        this.anchored = true;
    }

    public void anchorFromTopLeft(BlockPos topLeft, Direction facing, Direction playerHorizFacing) {
        anchorFromCell(0, 0, topLeft, facing, playerHorizFacing);
    }

    public Direction rightDir() {
        return rightDir;
    }

    public Direction downDir() {
        return downDir;
    }


    public CanvasValidationResult validateWallRoom(Level world, BlockPos refFramePos, int anchorCol, int anchorRow,
            Direction facing, Direction playerHorizFacing) {
        Direction[] axes = resolvePlaneAxes(facing, playerHorizFacing);
        Direction rDir = axes[0];
        Direction dDir = axes[1];
        BlockPos impliedTopLeft = refFramePos.relative(rDir, -anchorCol).relative(dDir, -anchorRow);

        int scanRadius = Math.max(width, height) + 64;
        AABB searchBox = new AABB(refFramePos).inflate(scanRadius);
        int planeCoord = refFramePos.get(facing.getAxis());
        List<ItemFrame> planeFrames = world.getEntitiesOfClass(ItemFrame.class, searchBox,
                f -> f.getNearestViewDirection() == facing
                        && f.blockPosition().get(facing.getAxis()) == planeCoord);

        Set<BlockPos> allPlanePos = new HashSet<>();
        for (ItemFrame f : planeFrames) {
            allPlanePos.add(f.blockPosition());
        }


        Set<BlockPos> component = new HashSet<>();
        Queue<BlockPos> queue = new ArrayDeque<>();
        if (allPlanePos.contains(refFramePos)) {
            component.add(refFramePos);
            queue.add(refFramePos);
        }
        while (!queue.isEmpty()) {
            BlockPos cur = queue.poll();
            for (int dc = -1; dc <= 1; ++dc) {
                for (int dr = -1; dr <= 1; ++dr) {
                    if (dc == 0 && dr == 0)
                        continue;
                    BlockPos nb = cur.relative(rDir, dc).relative(dDir, dr);
                    if (allPlanePos.contains(nb) && component.add(nb)) {
                        queue.add(nb);
                    }
                }
            }
        }

        int minH = Integer.MAX_VALUE, maxH = Integer.MIN_VALUE;
        int minV = Integer.MAX_VALUE, maxV = Integer.MIN_VALUE;
        for (BlockPos p : component) {
            int h = projectAxis(p.subtract(refFramePos), rDir);
            int v = projectAxis(p.subtract(refFramePos), dDir);
            minH = Math.min(minH, h);
            maxH = Math.max(maxH, h);
            minV = Math.min(minV, v);
            maxV = Math.max(maxV, v);
        }
        int wallW = component.isEmpty() ? 0 : (maxH - minH + 1);
        int wallH = component.isEmpty() ? 0 : (maxV - minV + 1);


        if (anchorCol == 0 && anchorRow == 0 && wallW <= width && wallH <= height && !component.isEmpty()) {
            BlockPos wallTopLeft = refFramePos.relative(rDir, minH).relative(dDir, minV);
            impliedTopLeft = wallTopLeft;
        }

        List<BlockPos> missing = new ArrayList<>();
        for (int r = 0; r < height; ++r) {
            for (int c = 0; c < width; ++c) {
                if (grid[r][c] == null)
                    continue;
                BlockPos targetPos = impliedTopLeft.relative(rDir, c).relative(dDir, r);
                if (!component.contains(targetPos)) {
                    missing.add(targetPos);
                }
            }
        }

        BlockPos endCorner = impliedTopLeft.relative(rDir, Math.max(0, width - 1)).relative(dDir, Math.max(0, height - 1));
        BlockPos areaMin = new BlockPos(
                Math.min(impliedTopLeft.getX(), endCorner.getX()),
                Math.min(impliedTopLeft.getY(), endCorner.getY()),
                Math.min(impliedTopLeft.getZ(), endCorner.getZ()));
        BlockPos areaMax = new BlockPos(
                Math.max(impliedTopLeft.getX(), endCorner.getX()),
                Math.max(impliedTopLeft.getY(), endCorner.getY()),
                Math.max(impliedTopLeft.getZ(), endCorner.getZ()));

        int neededMaps = getTotalDefinedCells();
        boolean fits = wallW >= width && wallH >= height && missing.isEmpty();
        String msg;
        if (fits) {
            msg = String.format("Canvas OK: %dx%d wall fits %dx%d (%d map(s))",
                    wallW, wallH, width, height, neededMaps);
        } else if (wallW < width || wallH < height) {
            msg = String.format(
                    "Canvas too small! Wall is %dx%d (%d frames), need %dx%d (%d maps, %d missing frame slot(s)).",
                    wallW, wallH, component.size(), width, height, neededMaps, missing.size());
        } else {
            msg = String.format(
                    "Canvas cannot fit %dx%d here: missing %d item frame(s) in required %dx%d area (wall is %dx%d).",
                    width, height, missing.size(), width, height, wallW, wallH);
        }

        return new CanvasValidationResult(fits, width, height, neededMaps, wallW, wallH, component.size(),
                impliedTopLeft, areaMin, areaMax, missing, msg);
    }

    private static int projectAxis(BlockPos delta, Direction dir) {
        return delta.getX() * dir.getStepX()
                + delta.getY() * dir.getStepY()
                + delta.getZ() * dir.getStepZ();
    }

    public boolean containsUuid(UUID uuid) {
        if (uuid == null)
            return false;
        for (int r = 0; r < height; ++r) {
            for (int c = 0; c < width; ++c) {
                if (matchesCell(grid[r][c], uuid))
                    return true;
            }
        }
        return false;
    }

    public int[] findUniqueOrFirstCell(UUID uuid) {
        if (uuid == null)
            return null;
        int[] first = null;
        int matches = 0;
        for (int r = 0; r < height; ++r) {
            for (int c = 0; c < width; ++c) {
                if (matchesCell(grid[r][c], uuid)) {
                    if (first == null)
                        first = new int[] { c, r };
                    ++matches;
                }
            }
        }
        return first;
    }

    public List<CellTarget> getAllTargets() {
        if (!anchored)
            return List.of();
        List<CellTarget> list = new ArrayList<>();
        for (int r = 0; r < height; ++r) {
            for (int c = 0; c < width; ++c) {
                if (grid[r][c] != null) {
                    list.add(new CellTarget(c, r, getFramePos(c, r), rotSteps[r][c]));
                }
            }
        }
        return list;
    }

    public boolean isPlaneFrame(ItemFrame ife) {
        if (!anchored || ife == null || ife.getNearestViewDirection() != wallFacing)
            return false;
        BlockPos bp = ife.blockPosition();
        return switch (wallFacing.getAxis()) {
            case X -> bp.getX() == topLeftFramePos.getX();
            case Y -> bp.getY() == topLeftFramePos.getY();
            case Z -> bp.getZ() == topLeftFramePos.getZ();
        };
    }

    public CellTarget findCellAt(ItemFrame ife) {
        if (!isPlaneFrame(ife) || rightDir == null || downDir == null)
            return null;
        BlockPos bp = ife.blockPosition();
        int dx = bp.getX() - topLeftFramePos.getX();
        int dy = bp.getY() - topLeftFramePos.getY();
        int dz = bp.getZ() - topLeftFramePos.getZ();
        int col = dx * rightDir.getStepX() + dy * rightDir.getStepY() + dz * rightDir.getStepZ();
        int row = dx * downDir.getStepX() + dy * downDir.getStepY() + dz * downDir.getStepZ();
        if (col < 0 || col >= width || row < 0 || row >= height)
            return null;
        if (grid[row][col] == null)
            return null;
        return new CellTarget(col, row, bp, rotSteps[row][col]);
    }

    public int countHungInWorld(Minecraft mc) {
        if (!anchored || mc == null || mc.level == null)
            return 0;
        int hung = 0;
        BlockPos end = getFramePos(width - 1, height - 1);
        AABB box = new AABB(
                Math.min(topLeftFramePos.getX(), end.getX()) - 1,
                Math.min(topLeftFramePos.getY(), end.getY()) - 1,
                Math.min(topLeftFramePos.getZ(), end.getZ()) - 1,
                Math.max(topLeftFramePos.getX(), end.getX()) + 2,
                Math.max(topLeftFramePos.getY(), end.getY()) + 2,
                Math.max(topLeftFramePos.getZ(), end.getZ()) + 2);
        List<ItemFrame> frames = mc.level.getEntitiesOfClass(ItemFrame.class, box,
                this::isPlaneFrame);
        for (int r = 0; r < height; ++r) {
            for (int c = 0; c < width; ++c) {
                UUID expected = grid[r][c];
                if (expected == null)
                    continue;
                BlockPos targetPos = getFramePos(c, r);
                for (ItemFrame ife : frames) {
                    if (!ife.blockPosition().equals(targetPos))
                        continue;
                    ItemStack stack = ife.getItem();
                    if (!stack.is(Items.FILLED_MAP))
                        continue;
                    MapItemSavedData st = MapItem.getSavedData(stack, mc.level);
                    UUID actual = st == null ? null : MapGroupUtils.getIdForMapState(st, false);
                    if (matchesCell(expected, actual)) {
                        ++hung;
                    }
                    break;
                }
            }
        }
        return hung;
    }

    public boolean isCompleteInWorld(Minecraft mc) {
        if (!anchored || mc == null || mc.level == null)
            return false;
        int totalDefined = getTotalDefinedCells();
        if (totalDefined == 0)
            return false;
        BlockPos end = getFramePos(width - 1, height - 1);
        AABB box = new AABB(
                Math.min(topLeftFramePos.getX(), end.getX()) - 1,
                Math.min(topLeftFramePos.getY(), end.getY()) - 1,
                Math.min(topLeftFramePos.getZ(), end.getZ()) - 1,
                Math.max(topLeftFramePos.getX(), end.getX()) + 2,
                Math.max(topLeftFramePos.getY(), end.getY()) + 2,
                Math.max(topLeftFramePos.getZ(), end.getZ()) + 2);
        List<ItemFrame> frames = mc.level.getEntitiesOfClass(ItemFrame.class, box,
                this::isPlaneFrame);
        for (int r = 0; r < height; ++r) {
            for (int c = 0; c < width; ++c) {
                UUID expected = grid[r][c];
                if (expected == null)
                    continue;
                BlockPos targetPos = getFramePos(c, r);
                boolean matched = false;
                for (ItemFrame ife : frames) {
                    if (!ife.blockPosition().equals(targetPos))
                        continue;
                    ItemStack stack = ife.getItem();
                    if (!stack.is(Items.FILLED_MAP))
                        break;
                    MapItemSavedData st = MapItem.getSavedData(stack, mc.level);
                    UUID actual = st == null ? null : MapGroupUtils.getIdForMapState(st, false);
                    if (matchesCell(expected, actual) && Math.floorMod(ife.getRotation(), 4) == rotSteps[r][c]) {
                        matched = true;
                    }
                    break;
                }
                if (!matched)
                    return false;
            }
        }
        return true;
    }

    public static boolean matchesCell(UUID expected, UUID actual) {
        if (expected == null || actual == null)
            return false;
        if (expected.equals(actual))
            return true;
        if (MapGroupUtils.getUnlockedHandling() != MapGroupUtils.UnlockedMapHandling.UNIQUE) {
            UUID toggled = new UUID(InvUtils.toggleLsb(actual.getMostSignificantBits()),
                    actual.getLeastSignificantBits());
            return expected.equals(toggled);
        }
        return false;
    }
}
