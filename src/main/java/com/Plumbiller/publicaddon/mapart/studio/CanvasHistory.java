package com.Plumbiller.publicaddon.mapart.studio;

import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.GridCell;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;

/**
 * Undo/Redo snapshot stack for NxM studio canvas mutations.
 */
public final class CanvasHistory {
    public record Snapshot(int width, int height, GridCell[] cells) {
        public static Snapshot capture(int width, int height, GridCell[][] grid) {
            GridCell[] flat = new GridCell[width * height];
            for (int r = 0; r < height; ++r) {
                System.arraycopy(grid[r], 0, flat, r * width, width);
            }
            return new Snapshot(width, height, flat);
        }

        public GridCell[][] toGrid() {
            GridCell[][] grid = new GridCell[height][width];
            for (int r = 0; r < height; ++r) {
                System.arraycopy(cells, r * width, grid[r], 0, width);
            }
            return grid;
        }

        public boolean sameContent(Snapshot other) {
            return other != null && width == other.width && height == other.height
                    && Arrays.equals(cells, other.cells);
        }
    }

    private static final int MAX_HISTORY = 100;
    private final Deque<Snapshot> undoStack = new ArrayDeque<>();
    private final Deque<Snapshot> redoStack = new ArrayDeque<>();

    public void clear() {
        undoStack.clear();
        redoStack.clear();
    }

    public void pushBeforeEdit(int width, int height, GridCell[][] currentGrid) {
        Snapshot snap = Snapshot.capture(width, height, currentGrid);
        if (!undoStack.isEmpty() && undoStack.peek().sameContent(snap)) {
            return;
        }
        undoStack.push(snap);
        while (undoStack.size() > MAX_HISTORY) {
            undoStack.removeLast();
        }
        redoStack.clear();
    }

    public boolean canUndo() {
        return !undoStack.isEmpty();
    }

    public boolean canRedo() {
        return !redoStack.isEmpty();
    }

    public Snapshot undo(int currentWidth, int currentHeight, GridCell[][] currentGrid) {
        if (undoStack.isEmpty())
            return null;
        redoStack.push(Snapshot.capture(currentWidth, currentHeight, currentGrid));
        return undoStack.pop();
    }

    public Snapshot redo(int currentWidth, int currentHeight, GridCell[][] currentGrid) {
        if (redoStack.isEmpty())
            return null;
        undoStack.push(Snapshot.capture(currentWidth, currentHeight, currentGrid));
        return redoStack.pop();
    }
}
