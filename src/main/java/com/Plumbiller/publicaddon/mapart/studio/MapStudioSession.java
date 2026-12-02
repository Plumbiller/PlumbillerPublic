package com.Plumbiller.publicaddon.mapart.studio;

import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.GridCell;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.WallInfo;
import com.Plumbiller.publicaddon.ui.studio.BrowserPanel.SortMode;
import com.Plumbiller.publicaddon.ui.studio.BrowserPanel.SourceFilter;
import com.Plumbiller.publicaddon.ui.studio.BrowserPanel.Tab;
import com.Plumbiller.publicaddon.ui.studio.CanvasViewport.Tool;
import com.Plumbiller.publicaddon.ui.studio.InspectorPanel.MaskMode;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * In-memory session state for MapArtStudioScreen so closing and reopening the screen preserves
 * grid contents, selections, undo history, viewport pan/zoom, filters, and memory deletions
 * for the duration of the client session.
 */
public final class MapStudioSession {
    public boolean initialized = false;

    // Screen UI state
    public boolean browserOpen = true;
    public boolean inspectorOpen = true;
    public String selectedServerKey = null;
    public UUID activeBrushUuid = null;
    public UUID inspectedUuid = null;
    public int inspectedCol = -1;
    public int inspectedRow = -1;
    public GridCell inspectedCell = null;

    // Canvas state
    public int gridW = 4;
    public int gridH = 3;
    public GridCell[][] grid = new GridCell[3][4];
    public CanvasHistory history = new CanvasHistory();
    public Tool currentTool = Tool.PLACE;
    public boolean showGridLines = true;
    public boolean showLabels = true;
    public boolean showSeams = false;
    public boolean showReadiness = false;
    public boolean showOrder = false;
    public double zoom = 0.75;
    public double panX = 24.0;
    public double panY = 24.0;
    public boolean fittedOnce = false;
    public int selectedCol = -1;
    public int selectedRow = -1;
    public int selMinCol = -1;
    public int selMaxCol = -1;
    public int selMinRow = -1;
    public int selMaxRow = -1;
    public int swapSourceCol = -1;
    public int swapSourceRow = -1;
    public WallInfo diffWall = null;
    public GridCell[][] clipboard = null;

    // Browser state
    public Tab currentTab = Tab.MAPS;
    public SourceFilter sourceFilter = SourceFilter.ALL;
    public SortMode sortMode = SortMode.NAME;
    public String tagFilter = null;
    public boolean onlyNotInActiveGroup = false;
    public boolean onlyLocked = false;
    public boolean hideMonoColor = false;
    public boolean clusterByArtwork = false;
    public String filterGroupName = null;
    public String searchQuery = "";
    public final LinkedHashSet<UUID> multiSelection = new LinkedHashSet<>();
    public final Set<String> collapsedClusters = new LinkedHashSet<>();
    public UUID lastClickedUuid = null;
    public int browserScrollY = 0;

    // Inspector state
    public MaskMode maskMode = MaskMode.NONE;
    public int previewRot = 0;
    public int inspectorScrollY = 0;

    // Maps deleted from memory during this client run
    private static final Set<UUID> deletedUuids = new HashSet<>();
    private static final MapStudioSession INSTANCE = new MapStudioSession();

    private MapStudioSession() {
    }

    public static MapStudioSession get() {
        return INSTANCE;
    }

    public static synchronized void markDeleted(UUID colorsId, UUID toggledLockId) {
        if (colorsId != null)
            deletedUuids.add(colorsId);
        if (toggledLockId != null)
            deletedUuids.add(toggledLockId);
    }

    public static synchronized void unmarkDeleted(UUID colorsId, UUID toggledLockId) {
        if (colorsId != null)
            deletedUuids.remove(colorsId);
        if (toggledLockId != null)
            deletedUuids.remove(toggledLockId);
    }

    public static synchronized boolean isDeleted(UUID colorsId) {
        return colorsId != null && deletedUuids.contains(colorsId);
    }

    public static GridCell[][] copyGrid(int w, int h, GridCell[][] src) {
        GridCell[][] copy = new GridCell[h][w];
        if (src == null)
            return copy;
        int rh = Math.min(h, src.length);
        for (int r = 0; r < rh; ++r) {
            if (src[r] != null) {
                System.arraycopy(src[r], 0, copy[r], 0, Math.min(w, src[r].length));
            }
        }
        return copy;
    }
}
