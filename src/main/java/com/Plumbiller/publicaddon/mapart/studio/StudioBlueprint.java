package com.Plumbiller.publicaddon.mapart.studio;

import com.Plumbiller.publicaddon.mapart.MapGroupUtils;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.GridCell;
import com.Plumbiller.publicaddon.util.inv.InvUtils;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.item.FilledMapItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.map.MapState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;

/**
 * Armed NxM mapart layout blueprint used by MapPlacementManager to auto-hang and rotate maps
 * in world item frames by matching image UUIDs rather than relying on item names.
 */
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
        return topLeftFramePos.offset(rightDir, col).offset(downDir, row);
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
                yield new Direction[] { fwd.rotateYClockwise(), fwd.getOpposite() };
            }
            case DOWN -> {
                Direction fwd = (playerHorizFacing != null && playerHorizFacing.getAxis().isHorizontal())
                        ? playerHorizFacing
                        : Direction.NORTH;
                yield new Direction[] { fwd.rotateYClockwise(), fwd };
            }
        };
    }

    public void anchorFromCell(int col, int row, BlockPos framePos, Direction facing, Direction playerHorizFacing) {
        this.wallFacing = facing;
        Direction[] axes = resolvePlaneAxes(facing, playerHorizFacing);
        this.rightDir = axes[0];
        this.downDir = axes[1];
        this.topLeftFramePos = framePos.offset(rightDir, -col).offset(downDir, -row);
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

    /**
     * Validates that the connected item-frame wall containing {@code refFramePos} has enough room and
     * item frames to fit every non-empty tile of this WxH blueprint before placing the first map.
     */
    public CanvasValidationResult validateWallRoom(World world, BlockPos refFramePos, int anchorCol, int anchorRow,
            Direction facing, Direction playerHorizFacing) {
        Direction[] axes = resolvePlaneAxes(facing, playerHorizFacing);
        Direction rDir = axes[0];
        Direction dDir = axes[1];
        BlockPos impliedTopLeft = refFramePos.offset(rDir, -anchorCol).offset(dDir, -anchorRow);

        int scanRadius = Math.max(width, height) + 64;
        Box searchBox = new Box(refFramePos).expand(scanRadius);
        int planeCoord = refFramePos.getComponentAlongAxis(facing.getAxis());
        List<ItemFrameEntity> planeFrames = world.getEntitiesByClass(ItemFrameEntity.class, searchBox,
                f -> f.getFacing() == facing
                        && f.getBlockPos().getComponentAlongAxis(facing.getAxis()) == planeCoord);

        Set<BlockPos> allPlanePos = new HashSet<>();
        for (ItemFrameEntity f : planeFrames) {
            allPlanePos.add(f.getBlockPos());
        }

        // BFS connected component of the target wall canvas (8-connected so 1 missing inner frame still stays in-wall)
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
                    BlockPos nb = cur.offset(rDir, dc).offset(dDir, dr);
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

        // If the connected wall matches or is smaller than the blueprint dimensions and anchor is (0,0),
        // align impliedTopLeft to the wall's top-left so warnings/fits frame the exact existing wall cleanly.
        if (anchorCol == 0 && anchorRow == 0 && wallW <= width && wallH <= height && !component.isEmpty()) {
            BlockPos wallTopLeft = refFramePos.offset(rDir, minH).offset(dDir, minV);
            impliedTopLeft = wallTopLeft;
        }

        List<BlockPos> missing = new ArrayList<>();
        for (int r = 0; r < height; ++r) {
            for (int c = 0; c < width; ++c) {
                if (grid[r][c] == null)
                    continue;
                BlockPos targetPos = impliedTopLeft.offset(rDir, c).offset(dDir, r);
                if (!component.contains(targetPos)) {
                    missing.add(targetPos);
                }
            }
        }

        BlockPos endCorner = impliedTopLeft.offset(rDir, Math.max(0, width - 1)).offset(dDir, Math.max(0, height - 1));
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
        return delta.getX() * dir.getOffsetX()
                + delta.getY() * dir.getOffsetY()
                + delta.getZ() * dir.getOffsetZ();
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

    public boolean isPlaneFrame(ItemFrameEntity ife) {
        if (!anchored || ife == null || ife.getFacing() != wallFacing)
            return false;
        BlockPos bp = ife.getBlockPos();
        return switch (wallFacing.getAxis()) {
            case X -> bp.getX() == topLeftFramePos.getX();
            case Y -> bp.getY() == topLeftFramePos.getY();
            case Z -> bp.getZ() == topLeftFramePos.getZ();
        };
    }

    public int countHungInWorld(MinecraftClient mc) {
        if (!anchored || mc == null || mc.world == null)
            return 0;
        int hung = 0;
        BlockPos end = getFramePos(width - 1, height - 1);
        Box box = new Box(
                Math.min(topLeftFramePos.getX(), end.getX()) - 1,
                Math.min(topLeftFramePos.getY(), end.getY()) - 1,
                Math.min(topLeftFramePos.getZ(), end.getZ()) - 1,
                Math.max(topLeftFramePos.getX(), end.getX()) + 2,
                Math.max(topLeftFramePos.getY(), end.getY()) + 2,
                Math.max(topLeftFramePos.getZ(), end.getZ()) + 2);
        List<ItemFrameEntity> frames = mc.world.getEntitiesByClass(ItemFrameEntity.class, box,
                this::isPlaneFrame);
        for (int r = 0; r < height; ++r) {
            for (int c = 0; c < width; ++c) {
                UUID expected = grid[r][c];
                if (expected == null)
                    continue;
                BlockPos targetPos = getFramePos(c, r);
                for (ItemFrameEntity ife : frames) {
                    if (!ife.getBlockPos().equals(targetPos))
                        continue;
                    ItemStack stack = ife.getHeldItemStack();
                    if (!stack.isOf(Items.FILLED_MAP))
                        continue;
                    MapState st = FilledMapItem.getMapState(stack, mc.world);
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
