package com.Plumbiller.publicaddon.ui.studio;

import com.mojang.blaze3d.platform.InputConstants;
import com.Plumbiller.publicaddon.mapart.studio.CanvasHistory;
import com.Plumbiller.publicaddon.mapart.studio.MapGridAutoArranger;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioCatalog;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.GridCell;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.ReadinessStatus;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.StudioMapEntry;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.WallInfo;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioRenderUtils;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioSession;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import com.Plumbiller.publicaddon.compat.CompatGraphics;


public final class CanvasViewport {
    public enum Tool {
        PLACE("Place", "P", "Click empty (or Shift+Click) to place active map; click filled cell to inspect"),
        PAN("Pan", "H", "Drag anywhere on canvas to pan, or click a map to inspect"),
        MOVE("Move", "V", "Click or Shift+Drag box to select cells, then drag to reposition"),
        SWAP("Swap", "S", "Click two grid cells to exchange their maps"),
        PICK("Pick", "I", "Inspect a cell's map and set it as active for Place"),
        CLEAR("Clear", "E", "Clear clicked/dragged cells from the studio grid"),
        ROTATE("Rotate", "R", "Rotate placed grid cell 90 degrees clockwise");

        public final String label;
        public final String shortcut;
        public final String description;

        Tool(String label, String shortcut, String description) {
            this.label = label;
            this.shortcut = shortcut;
            this.description = description;
        }
    }

    public static final int MAX_GRID_DIM = 512;
    public static final double MIN_ZOOM = 0.015;

    public interface Host {
        StudioMapEntry getActiveBrushEntry();

        void onInspectCell(int col, int row, GridCell cell, StudioMapEntry entry, boolean setAsBrush);

        void onCanvasChanged();

        void onShowToast(String message);
    }

    private final Host host;
    private final MapStudioRenderUtils renderUtils;
    private CanvasHistory history = new CanvasHistory();
    private MapStudioCatalog catalog;

    public int gridW = 4;
    public int gridH = 3;
    public GridCell[][] grid = new GridCell[gridH][gridW];

    public Tool currentTool = Tool.PLACE;
    public boolean showGridLines = true;
    public boolean showLabels = true;
    public boolean showSeams = false;
    public boolean showReadiness = false;
    public boolean showOrder = false;

    public double zoom = 0.75;
    public double panX = 24.0;
    public double panY = 24.0;

    private int x, y, w, h;


    public int selectedCol = -1;
    public int selectedRow = -1;
    private int selMinCol = -1, selMaxCol = -1, selMinRow = -1, selMaxRow = -1;
    private int swapSourceCol = -1, swapSourceRow = -1;

    private boolean panning = false;
    private boolean paintingDrag = false;
    private boolean marqueeDrag = false;
    private boolean movingSelection = false;
    private boolean draggingMinimap = false;
    private boolean draggingHScroll = false;
    private boolean draggingVScroll = false;
    private double scrollbarGrab = 0.0;
    private int rightClickClearCol = -1, rightClickClearRow = -1;
    private double rightDragAccum = 0;
    private int panClickCol = -1, panClickRow = -1;
    private double panDragAccum = 0;
    private int mmX, mmY, mmW, mmH;
    private double mmScale;
    private int marqueeStartCol = -1, marqueeStartRow = -1;
    private int moveGrabCol = -1, moveGrabRow = -1;
    private int hoverCol = -1, hoverRow = -1;

    private WallInfo diffWall;
    private GridCell[][] clipboard;

    public CanvasViewport(Host host, MapStudioRenderUtils renderUtils) {
        this.host = host;
        this.renderUtils = renderUtils;
    }

    public void setCatalog(MapStudioCatalog catalog) {
        this.catalog = catalog;
    }

    public void setBounds(int x, int y, int w, int h) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
    }

    public boolean contains(double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    public int getHoverCol() {
        return hoverCol;
    }

    public int getHoverRow() {
        return hoverRow;
    }

    public CanvasHistory getHistory() {
        return history;
    }

    public void saveToSession(MapStudioSession s) {
        s.gridW = gridW;
        s.gridH = gridH;
        s.grid = MapStudioSession.copyGrid(gridW, gridH, grid);
        s.history = history;
        s.currentTool = currentTool;
        s.showGridLines = showGridLines;
        s.showLabels = showLabels;
        s.showSeams = showSeams;
        s.showReadiness = showReadiness;
        s.showOrder = showOrder;
        s.zoom = zoom;
        s.panX = panX;
        s.panY = panY;
        s.selectedCol = selectedCol;
        s.selectedRow = selectedRow;
        s.selMinCol = selMinCol;
        s.selMaxCol = selMaxCol;
        s.selMinRow = selMinRow;
        s.selMaxRow = selMaxRow;
        s.swapSourceCol = swapSourceCol;
        s.swapSourceRow = swapSourceRow;
        s.diffWall = diffWall;
        s.clipboard = clipboard;
    }

    public void restoreFromSession(MapStudioSession s) {
        gridW = Math.clamp(s.gridW, 1, MAX_GRID_DIM);
        gridH = Math.clamp(s.gridH, 1, MAX_GRID_DIM);
        grid = MapStudioSession.copyGrid(gridW, gridH, s.grid);
        if (s.history != null)
            history = s.history;
        currentTool = s.currentTool != null ? s.currentTool : Tool.PLACE;
        showGridLines = s.showGridLines;
        showLabels = s.showLabels;
        showSeams = s.showSeams;
        showReadiness = s.showReadiness;
        showOrder = s.showOrder;
        zoom = s.zoom;
        panX = s.panX;
        panY = s.panY;
        selectedCol = s.selectedCol;
        selectedRow = s.selectedRow;
        selMinCol = s.selMinCol;
        selMaxCol = s.selMaxCol;
        selMinRow = s.selMinRow;
        selMaxRow = s.selMaxRow;
        swapSourceCol = s.swapSourceCol;
        swapSourceRow = s.swapSourceRow;
        diffWall = s.diffWall;
        clipboard = s.clipboard;
    }

    public void setDiffWall(WallInfo wall) {
        this.diffWall = wall;
    }

    public WallInfo getDiffWall() {
        return diffWall;
    }

    public double tilePixels() {
        return 128.0 * zoom;
    }

    public void fitToViewport() {
        if (w <= 20 || h <= 20)
            return;
        double availW = Math.max(64, w - 32);
        double availH = Math.max(64, h - 32);
        double zx = availW / (gridW * 128.0);
        double zy = availH / (gridH * 128.0);
        zoom = Math.clamp(Math.min(zx, zy), MIN_ZOOM, 4.0);
        double totalW = gridW * tilePixels();
        double totalH = gridH * tilePixels();
        panX = (w - totalW) * 0.5;
        panY = (h - totalH) * 0.5;
    }

    public void resizeGrid(int newW, int newH) {
        newW = Math.clamp(newW, 1, MAX_GRID_DIM);
        newH = Math.clamp(newH, 1, MAX_GRID_DIM);
        if (newW == gridW && newH == gridH)
            return;
        history.pushBeforeEdit(gridW, gridH, grid);
        GridCell[][] next = new GridCell[newH][newW];
        int copyH = Math.min(gridH, newH);
        int copyW = Math.min(gridW, newW);
        for (int r = 0; r < copyH; ++r) {
            System.arraycopy(grid[r], 0, next[r], 0, copyW);
        }
        gridW = newW;
        gridH = newH;
        grid = next;
        clearSelectionBox();
        host.onCanvasChanged();
    }

    public void applyArrangedGrid(int newW, int newH, GridCell[][] newGrid) {
        history.pushBeforeEdit(gridW, gridH, grid);
        gridW = Math.clamp(newW, 1, MAX_GRID_DIM);
        gridH = Math.clamp(newH, 1, MAX_GRID_DIM);
        grid = new GridCell[gridH][gridW];
        for (int r = 0; r < Math.min(gridH, newGrid.length); ++r) {
            for (int c = 0; c < Math.min(gridW, newGrid[r].length); ++c) {
                grid[r][c] = newGrid[r][c];
            }
        }
        clearSelectionBox();
        fitToViewport();
        host.onCanvasChanged();
    }

    public void clearGrid() {
        history.pushBeforeEdit(gridW, gridH, grid);
        grid = new GridCell[gridH][gridW];
        clearSelectionBox();
        host.onCanvasChanged();
    }

    public void trimEmptyBorders() {
        int minC = gridW, maxC = -1, minR = gridH, maxR = -1;
        for (int r = 0; r < gridH; ++r) {
            for (int c = 0; c < gridW; ++c) {
                if (grid[r][c] != null) {
                    minC = Math.min(minC, c);
                    maxC = Math.max(maxC, c);
                    minR = Math.min(minR, r);
                    maxR = Math.max(maxR, r);
                }
            }
        }
        if (maxC < minC) {
            host.onShowToast("Canvas is already empty.");
            return;
        }
        int nw = maxC - minC + 1;
        int nh = maxR - minR + 1;
        if (nw == gridW && nh == gridH)
            return;
        history.pushBeforeEdit(gridW, gridH, grid);
        GridCell[][] next = new GridCell[nh][nw];
        for (int r = 0; r < nh; ++r) {
            System.arraycopy(grid[minR + r], minC, next[r], 0, nw);
        }
        gridW = nw;
        gridH = nh;
        grid = next;
        clearSelectionBox();
        fitToViewport();
        host.onCanvasChanged();
    }

    public void transposeGrid() {
        history.pushBeforeEdit(gridW, gridH, grid);
        GridCell[][] next = new GridCell[gridW][gridH];
        for (int r = 0; r < gridH; ++r) {
            for (int c = 0; c < gridW; ++c) {
                next[c][r] = grid[r][c];
            }
        }
        int oldW = gridW;
        gridW = gridH;
        gridH = oldW;
        grid = next;
        clearSelectionBox();
        fitToViewport();
        host.onCanvasChanged();
    }

    public void flipGrid(boolean vertical) {
        history.pushBeforeEdit(gridW, gridH, grid);
        GridCell[][] next = new GridCell[gridH][gridW];
        for (int r = 0; r < gridH; ++r) {
            for (int c = 0; c < gridW; ++c) {
                int nr = vertical ? (gridH - 1 - r) : r;
                int nc = vertical ? c : (gridW - 1 - c);
                next[nr][nc] = grid[r][c];
            }
        }
        grid = next;
        host.onCanvasChanged();
    }

    public void rotateAllTiles(int deltaSteps) {
        if (countFilled() == 0)
            return;
        history.pushBeforeEdit(gridW, gridH, grid);
        for (int r = 0; r < gridH; ++r) {
            for (int c = 0; c < gridW; ++c) {
                if (grid[r][c] != null) {
                    grid[r][c] = grid[r][c].withRotation(grid[r][c].rotSteps() + deltaSteps);
                }
            }
        }
        host.onCanvasChanged();
    }

    public void rotateGridCW() {
        history.pushBeforeEdit(gridW, gridH, grid);
        GridCell[][] next = new GridCell[gridW][gridH];
        for (int r = 0; r < gridH; ++r) {
            for (int c = 0; c < gridW; ++c) {
                GridCell cell = grid[r][c];
                next[c][gridH - 1 - r] = cell != null ? cell.withRotation(cell.rotSteps() + 1) : null;
            }
        }
        int oldW = gridW;
        gridW = gridH;
        gridH = oldW;
        grid = next;
        clearSelectionBox();
        fitToViewport();
        host.onCanvasChanged();
    }

    public int resetAllRotations() {
        int changed = 0;
        for (int r = 0; r < gridH; ++r) {
            for (int c = 0; c < gridW; ++c) {
                if (grid[r][c] != null && grid[r][c].rotSteps() != 0) {
                    changed++;
                }
            }
        }
        if (changed == 0)
            return 0;
        history.pushBeforeEdit(gridW, gridH, grid);
        for (int r = 0; r < gridH; ++r) {
            for (int c = 0; c < gridW; ++c) {
                if (grid[r][c] != null && grid[r][c].rotSteps() != 0) {
                    grid[r][c] = grid[r][c].withRotation(0);
                }
            }
        }
        host.onCanvasChanged();
        return changed;
    }

    public void shiftGridLinear(int delta) {
        int total = gridW * gridH;
        if (total <= 1 || countFilled() == 0)
            return;
        history.pushBeforeEdit(gridW, gridH, grid);
        GridCell[][] next = new GridCell[gridH][gridW];
        for (int idx = 0; idx < total; ++idx) {
            int r = idx / gridW;
            int c = idx % gridW;
            int dst = Math.floorMod(idx + delta, total);
            next[dst / gridW][dst % gridW] = grid[r][c];
        }
        grid = next;
        host.onCanvasChanged();
    }

    public void reverseOddRows() {
        if (gridH < 2 || gridW < 2 || countFilled() == 0)
            return;
        history.pushBeforeEdit(gridW, gridH, grid);
        for (int r = 1; r < gridH; r += 2) {
            for (int c = 0; c < gridW / 2; ++c) {
                GridCell tmp = grid[r][c];
                grid[r][c] = grid[r][gridW - 1 - c];
                grid[r][gridW - 1 - c] = tmp;
            }
        }
        host.onCanvasChanged();
    }

    public int removeDuplicateCells() {
        java.util.HashSet<UUID> seen = new java.util.HashSet<>();
        int dupes = 0;
        for (int r = 0; r < gridH; ++r) {
            for (int c = 0; c < gridW; ++c) {
                GridCell cell = grid[r][c];
                if (cell != null && cell.colorsId() != null && !seen.add(cell.colorsId())) {
                    dupes++;
                }
            }
        }
        if (dupes == 0)
            return 0;
        history.pushBeforeEdit(gridW, gridH, grid);
        seen.clear();
        for (int r = 0; r < gridH; ++r) {
            for (int c = 0; c < gridW; ++c) {
                GridCell cell = grid[r][c];
                if (cell != null && cell.colorsId() != null && !seen.add(cell.colorsId())) {
                    grid[r][c] = null;
                }
            }
        }
        host.onCanvasChanged();
        return dupes;
    }

    public void undo() {
        CanvasHistory.Snapshot snap = history.undo(gridW, gridH, grid);
        if (snap != null) {
            gridW = snap.width();
            gridH = snap.height();
            grid = snap.toGrid();
            clearSelectionBox();
            host.onCanvasChanged();
        }
    }

    public void redo() {
        CanvasHistory.Snapshot snap = history.redo(gridW, gridH, grid);
        if (snap != null) {
            gridW = snap.width();
            gridH = snap.height();
            grid = snap.toGrid();
            clearSelectionBox();
            host.onCanvasChanged();
        }
    }

    public int countFilled() {
        int n = 0;
        for (int r = 0; r < gridH; ++r) {
            for (int c = 0; c < gridW; ++c) {
                if (grid[r][c] != null)
                    ++n;
            }
        }
        return n;
    }

    public List<StudioMapEntry> getFilledEntriesInOrder() {
        List<StudioMapEntry> out = new ArrayList<>();
        if (catalog == null)
            return out;
        for (int r = 0; r < gridH; ++r) {
            for (int c = 0; c < gridW; ++c) {
                GridCell cell = grid[r][c];
                if (cell != null && cell.colorsId() != null) {
                    StudioMapEntry e = catalog.findEntryForGroupUuid(cell.colorsId());
                    if (e != null)
                        out.add(e);
                }
            }
        }
        return out;
    }

    public List<UUID> getAllUuidsInGrid() {
        List<UUID> out = new ArrayList<>();
        for (int r = 0; r < gridH; ++r) {
            for (int c = 0; c < gridW; ++c) {
                if (grid[r][c] != null && grid[r][c].colorsId() != null) {
                    out.add(grid[r][c].colorsId());
                }
            }
        }
        return out;
    }

    public void render(CompatGraphics ctx, Minecraft mc, Font tr, int mouseX, int mouseY,
            StudioMapEntry draggingEntry) {
        updateHoverCell(mouseX, mouseY);

        ctx.fill(x, y, x + w, y + h, 0xFF0E1016);
        MapStudioRenderUtils.drawBorder(ctx, x, y, x + w, y + h, 0xFF2B3140, 1);

        ctx.enableScissor(x + 1, y + 1, x + w - 1, y + h - 1);

        double tp = tilePixels();
        int ox = x + (int) Math.round(panX);
        int oy = y + (int) Math.round(panY);
        int totalW = (int) Math.round(gridW * tp);
        int totalH = (int) Math.round(gridH * tp);


        int visX1 = Math.max(x + 1, ox);
        int visY1 = Math.max(y + 1, oy);
        int visX2 = Math.min(x + w - 1, ox + Math.max(1, totalW));
        int visY2 = Math.min(y + h - 1, oy + Math.max(1, totalH));
        if (visX2 > visX1 && visY2 > visY1) {
            ctx.fill(visX1, visY1, visX2, visY2, 0xFF23262E);
            int cs = Math.max(4, (int) Math.round(8 * zoom));
            int startRow = Math.max(0, (visY1 - oy) / cs);
            int startCol = Math.max(0, (visX1 - ox) / cs);
            for (int cy = oy + startRow * cs; cy < visY2; cy += cs) {
                int ry1 = Math.max(visY1, cy);
                int ry2 = Math.min(visY2, cy + cs);
                if (ry2 <= ry1)
                    continue;
                int rowOdd = ((cy - oy) / cs) & 1;
                int firstCol = startCol + ((startCol & 1) == rowOdd ? 0 : 1);
                for (int cx = ox + firstCol * cs; cx < visX2; cx += cs * 2) {
                    int rx1 = Math.max(visX1, cx);
                    int rx2 = Math.min(visX2, cx + cs);
                    if (rx2 > rx1) {
                        ctx.fill(rx1, ry1, rx2, ry2, 0xFF2E323D);
                    }
                }
            }
        }

        for (int r = 0; r < gridH; ++r) {
            int cy1 = oy + (int) Math.round(r * tp);
            int cy2 = oy + (int) Math.round((r + 1) * tp);
            if (cy2 < y || cy1 > y + h)
                continue;
            for (int c = 0; c < gridW; ++c) {
                int cx1 = ox + (int) Math.round(c * tp);
                int cx2 = ox + (int) Math.round((c + 1) * tp);
                if (cx2 < x || cx1 > x + w)
                    continue;
                int cw = Math.max(1, cx2 - cx1);
                int ch = Math.max(1, cy2 - cy1);

                GridCell cell = grid[r][c];
                StudioMapEntry entry = (cell != null && catalog != null)
                        ? catalog.findEntryForGroupUuid(cell.colorsId())
                        : null;

                if (entry != null) {
                    MapStudioRenderUtils.drawMapEntry(mc, renderUtils, ctx, entry, cell.rotSteps(), cx1, cy1, cw, ch);
                } else if (cell != null) {
                    ctx.fill(cx1, cy1, cx2, cy2, 0xFF272136);
                    if (cw >= 28) {
                        ctx.drawString(tr, "?", cx1 + cw / 2 - 2, cy1 + ch / 2 - 4, 0xFFF87171, false);
                    }
                }


                if (c == hoverCol && r == hoverRow && contains(mouseX, mouseY)) {
                    StudioMapEntry preview = draggingEntry != null ? draggingEntry
                            : (currentTool == Tool.PLACE ? host.getActiveBrushEntry() : null);
                    if (preview != null) {
                        ctx.fill(cx1, cy1, cx2, cy2, 0x5538BDF8);
                        if (cell == null || draggingEntry != null) {
                            MapStudioRenderUtils.drawMapEntry(mc, renderUtils, ctx, preview, 0, cx1, cy1, cw, ch);
                            ctx.fill(cx1, cy1, cx2, cy2, 0x44000000);
                        }
                    }
                }

                if (showGridLines) {
                    MapStudioRenderUtils.drawBorder(ctx, cx1, cy1, cx2, cy2, 0x55475569, 1);
                }


                if (showLabels && cw >= 36) {
                    String coord = c + "," + r;
                    ctx.fill(cx1 + 1, cy1 + 1, cx1 + tr.width(coord) + 4, cy1 + 10, 0x88000000);
                    ctx.drawString(tr, coord, cx1 + 2, cy1 + 2, 0xFFCBD5E1, false);
                    if (cell != null && cw >= 54) {
                        String nm = entry != null ? entry.getPrimaryName()
                                : (cell.hintName() != null ? cell.hintName() : "");
                        if (!nm.isEmpty()) {
                            String trimmed = nm.length() > Math.max(4, cw / 6)
                                    ? nm.substring(0, Math.max(4, cw / 6)) + ".."
                                    : nm;
                            ctx.fill(cx1 + 1, cy2 - 11, cx2 - 1, cy2 - 1, 0x88000000);
                            ctx.drawString(tr, trimmed, cx1 + 2, cy2 - 9, 0xFFF1F5F9, false);
                        }
                    }
                }

                if (showOrder && cw >= 24) {
                    String ord = String.valueOf(r * gridW + c + 1);
                    int ow = tr.width(ord) + 4;
                    ctx.fill(cx2 - ow - 1, cy1 + 1, cx2 - 1, cy1 + 11, 0xAA0F172A);
                    ctx.drawString(tr, ord, cx2 - ow + 1, cy1 + 2, 0xFF38BDF8, false);
                }

                if (showReadiness && cell != null) {
                    ReadinessStatus st = entry != null ? entry.getReadiness() : ReadinessStatus.MISSING;
                    int badgeW = Math.min(cw - 4, tr.width(st.label()) + 6);
                    int by = showLabels && cw >= 54 ? cy2 - 22 : cy2 - 12;
                    ctx.fill(cx1 + 2, by, cx1 + 2 + badgeW, by + 10, 0xCC0F172A);
                    ctx.fill(cx1 + 2, by, cx1 + 4, by + 10, st.color());
                    if (cw >= 46) {
                        ctx.drawString(tr, st.label(), cx1 + 6, by + 1, st.color(), false);
                    }
                }

                if (cell != null && cell.rotSteps() != 0 && cw >= 24) {
                    String rotStr = (cell.rotSteps() * 90) + "°";
                    ctx.drawString(tr, rotStr, cx1 + 2, cy1 + (showLabels ? 12 : 2), 0xFFFACC15, true);
                }


                if (diffWall != null) {
                    int idx = r * gridW + c;
                    if (r < diffWall.height() && c < diffWall.width() && idx < diffWall.cells().size()) {
                        GridCell worldCell = diffWall.cells().get(idx);
                        int diffColor = computeDiffColor(cell, worldCell);
                        if (diffColor != 0) {
                            MapStudioRenderUtils.drawBorder(ctx, cx1 + 1, cy1 + 1, cx2 - 1, cy2 - 1, diffColor, 2);
                        }
                    }
                }


                boolean inSelBox = c >= selMinCol && c <= selMaxCol && r >= selMinRow && r <= selMaxRow;
                boolean isPrimarySel = (c == selectedCol && r == selectedRow)
                        || (c == swapSourceCol && r == swapSourceRow);
                if (isPrimarySel) {
                    MapStudioRenderUtils.drawBorder(ctx, cx1, cy1, cx2, cy2, 0xFFFFFFFF, 2);
                } else if (inSelBox) {
                    MapStudioRenderUtils.drawBorder(ctx, cx1, cy1, cx2, cy2, 0xFF38BDF8, 2);
                } else if (c == hoverCol && r == hoverRow && contains(mouseX, mouseY)) {
                    MapStudioRenderUtils.drawBorder(ctx, cx1, cy1, cx2, cy2, 0xAAFFFFFF, 1);
                }
            }
        }


        if (showSeams && catalog != null) {
            renderSeamHeatmap(ctx, ox, oy, tp);
        }

        MapStudioRenderUtils.drawBorder(ctx, ox - 1, oy - 1, ox + totalW + 1, oy + totalH + 1, 0xFF475569, 1);

        renderCanvasScrollbars(ctx, totalW, totalH);


        if (totalW > w || totalH > h || ox < x || oy < y || ox + totalW > x + w || oy + totalH > y + h) {
            renderMinimap(ctx, totalW, totalH);
        } else {
            mmW = mmH = 0;
        }

        ctx.disableScissor();
    }

    private int computeDiffColor(GridCell canvasCell, GridCell worldCell) {
        if (canvasCell == null && worldCell == null)
            return 0;
        if (canvasCell != null && worldCell == null)
            return 0xFFEF4444;
        if (canvasCell == null)
            return 0xFF38BDF8;
        if (!canvasCell.colorsId().equals(worldCell.colorsId()))
            return 0xFFF97316;
        if (canvasCell.rotSteps() != worldCell.rotSteps())
            return 0xFFFACC15;
        return 0xFF22C55E;
    }

    private void renderSeamHeatmap(CompatGraphics ctx, int ox, int oy, double tp) {
        int rMin = Math.max(0, (int) Math.floor((y - oy) / tp) - 1);
        int rMax = Math.min(gridH - 1, (int) Math.ceil((y + h - oy) / tp));
        int cMin = Math.max(0, (int) Math.floor((x - ox) / tp) - 1);
        int cMax = Math.min(gridW - 1, (int) Math.ceil((x + w - ox) / tp));
        for (int r = rMin; r <= rMax; ++r) {
            for (int c = cMin; c <= cMax; ++c) {
                if (grid[r][c] == null)
                    continue;
                if (c + 1 < gridW && grid[r][c + 1] != null) {
                    int score = MapGridAutoArranger.pairEdgeScore(grid[r][c], grid[r][c + 1], true, catalog.byUuid);
                    if (score >= 0) {
                        int sx = ox + (int) Math.round((c + 1) * tp);
                        int sy1 = oy + (int) Math.round(r * tp) + 2;
                        int sy2 = oy + (int) Math.round((r + 1) * tp) - 2;
                        ctx.fill(sx - 1, sy1, sx + 2, sy2, seamColor(score));
                    }
                }
                if (r + 1 < gridH && grid[r + 1][c] != null) {
                    int score = MapGridAutoArranger.pairEdgeScore(grid[r][c], grid[r + 1][c], false, catalog.byUuid);
                    if (score >= 0) {
                        int sy = oy + (int) Math.round((r + 1) * tp);
                        int sx1 = ox + (int) Math.round(c * tp) + 2;
                        int sx2 = ox + (int) Math.round((c + 1) * tp) - 2;
                        ctx.fill(sx1, sy - 1, sx2, sy + 2, seamColor(score));
                    }
                }
            }
        }
    }

    private static int seamColor(int score) {
        if (score >= 260)
            return 0xDD22C55E;
        if (score >= 80)
            return 0xDDFACC15;
        return 0xDDEF4444;
    }

    public void panBy(double dx, double dy) {
        panX += dx;
        panY += dy;
        clampPan();
    }

    private void clampPan() {
        double totalW = gridW * tilePixels();
        double totalH = gridH * tilePixels();
        double minX = -totalW + 40.0;
        double maxX = Math.max(minX, w - 40.0);
        double minY = -totalH + 40.0;
        double maxY = Math.max(minY, h - 40.0);
        panX = Math.clamp(panX, minX, maxX);
        panY = Math.clamp(panY, minY, maxY);
    }

    public boolean hasActiveMoveSelection() {
        return currentTool == Tool.MOVE && selMinCol >= 0 && selMinRow >= 0;
    }

    private void renderCanvasScrollbars(CompatGraphics ctx, int totalW, int totalH) {
        double minX = -totalW + 40.0;
        double maxX = Math.max(minX + 1.0, w - 40.0);
        double minY = -totalH + 40.0;
        double maxY = Math.max(minY + 1.0, h - 40.0);


        int hBarW = Math.max(20, w - 12);
        int hBarY = y + h - 7;
        ctx.fill(x + 2, hBarY, x + 2 + hBarW, hBarY + 5, 0x88111319);
        double fracX = Math.clamp((maxX - panX) / (maxX - minX), 0.0, 1.0);
        int thumbW = scrollThumb(hBarW, w, totalW);
        int thumbX = x + 2 + (int) Math.round(fracX * (hBarW - thumbW));
        ctx.fill(thumbX, hBarY, thumbX + thumbW, hBarY + 5, draggingHScroll ? 0xFF38BDF8 : 0xFF475569);


        int vBarH = Math.max(20, h - 12);
        int vBarX = x + w - 7;
        ctx.fill(vBarX, y + 2, vBarX + 5, y + 2 + vBarH, 0x88111319);
        double fracY = Math.clamp((maxY - panY) / (maxY - minY), 0.0, 1.0);
        int thumbH = scrollThumb(vBarH, h, totalH);
        int thumbY = y + 2 + (int) Math.round(fracY * (vBarH - thumbH));
        ctx.fill(vBarX, thumbY, vBarX + 5, thumbY + thumbH, draggingVScroll ? 0xFF38BDF8 : 0xFF475569);
    }

    private void renderMinimap(CompatGraphics ctx, int totalW, int totalH) {
        int mmMax = 76;
        double scale = Math.min((double) mmMax / Math.max(1, totalW), (double) mmMax / Math.max(1, totalH));
        int mw = Math.max(18, (int) Math.round(totalW * scale));
        int mh = Math.max(18, (int) Math.round(totalH * scale));
        int mx = x + w - mw - 12;
        int my = y + h - mh - 12;
        mmX = mx;
        mmY = my;
        mmW = mw;
        mmH = mh;
        mmScale = scale;

        ctx.fill(mx - 2, my - 2, mx + mw + 2, my + mh + 2, 0xCC0F172A);
        MapStudioRenderUtils.drawBorder(ctx, mx - 2, my - 2, mx + mw + 2, my + mh + 2, 0xFF334155, 1);

        int stepR = Math.max(1, gridH / mh);
        int stepC = Math.max(1, gridW / mw);
        double cw = (double) mw / gridW;
        double ch = (double) mh / gridH;
        for (int r = 0; r < gridH; r += stepR) {
            for (int c = 0; c < gridW; c += stepC) {
                boolean hasFilled = false;
                for (int dr = 0; dr < stepR && r + dr < gridH && !hasFilled; ++dr) {
                    for (int dc = 0; dc < stepC && c + dc < gridW; ++dc) {
                        if (grid[r + dr][c + dc] != null) {
                            hasFilled = true;
                            break;
                        }
                    }
                }
                int x1 = mx + (int) Math.round(c * cw);
                int y1 = my + (int) Math.round(r * ch);
                int x2 = mx + (int) Math.round(Math.min(gridW, c + stepC) * cw);
                int y2 = my + (int) Math.round(Math.min(gridH, r + stepR) * ch);
                ctx.fill(x1, y1, Math.max(x1 + 1, x2), Math.max(y1 + 1, y2),
                        hasFilled ? 0xFF38BDF8 : 0xFF1E293B);
            }
        }

        int vx1 = mx + (int) Math.round((-panX) * scale);
        int vy1 = my + (int) Math.round((-panY) * scale);
        int vx2 = mx + (int) Math.round((w - panX) * scale);
        int vy2 = my + (int) Math.round((h - panY) * scale);
        MapStudioRenderUtils.drawBorder(ctx,
                Math.clamp(vx1, mx, mx + mw), Math.clamp(vy1, my, my + mh),
                Math.clamp(vx2, mx, mx + mw), Math.clamp(vy2, my, my + mh),
                0xFFFFFFFF, 1);
    }

    private void centerViewAtMinimapPoint(double mx, double my) {
        if (mmW <= 0 || mmH <= 0 || mmScale <= 0)
            return;
        double worldX = (mx - mmX) / mmScale;
        double worldY = (my - mmY) / mmScale;
        panX = w * 0.5 - worldX;
        panY = h * 0.5 - worldY;
        clampPan();
    }

    private static int scrollThumb(int bar, int view, double total) {
        return Math.clamp((int) Math.round(bar * (view / (total + view))), Math.min(24, bar), bar);
    }

    /** Where in the bar the mouse took hold; beside the bar its middle jumps to the mouse. */
    private static double grabOffset(double pos, int bar, int thumb, double frac) {
        double off = pos - frac * (bar - thumb);
        return off >= -1.0 && off <= thumb ? off : thumb / 2.0;
    }

    private void startHScroll(double mx) {
        double totalW = gridW * tilePixels();
        double minX = -totalW + 40.0;
        double maxX = Math.max(minX + 1.0, w - 40.0);
        int hBarW = Math.max(20, w - 12);
        scrollbarGrab = grabOffset(mx - (x + 2), hBarW, scrollThumb(hBarW, w, totalW),
                Math.clamp((maxX - panX) / (maxX - minX), 0.0, 1.0));
        draggingHScroll = true;
        jumpHScroll(mx);
    }

    private void startVScroll(double my) {
        double totalH = gridH * tilePixels();
        double minY = -totalH + 40.0;
        double maxY = Math.max(minY + 1.0, h - 40.0);
        int vBarH = Math.max(20, h - 12);
        scrollbarGrab = grabOffset(my - (y + 2), vBarH, scrollThumb(vBarH, h, totalH),
                Math.clamp((maxY - panY) / (maxY - minY), 0.0, 1.0));
        draggingVScroll = true;
        jumpVScroll(my);
    }

    private void jumpHScroll(double mx) {
        double totalW = gridW * tilePixels();
        double minX = -totalW + 40.0;
        double maxX = Math.max(minX + 1.0, w - 40.0);
        int hBarW = Math.max(20, w - 12);
        double frac = Math.clamp((mx - (x + 2) - scrollbarGrab)
                / Math.max(1, hBarW - scrollThumb(hBarW, w, totalW)), 0.0, 1.0);
        panX = maxX - frac * (maxX - minX);
        clampPan();
    }

    private void jumpVScroll(double my) {
        double totalH = gridH * tilePixels();
        double minY = -totalH + 40.0;
        double maxY = Math.max(minY + 1.0, h - 40.0);
        int vBarH = Math.max(20, h - 12);
        double frac = Math.clamp((my - (y + 2) - scrollbarGrab)
                / Math.max(1, vBarH - scrollThumb(vBarH, h, totalH)), 0.0, 1.0);
        panY = maxY - frac * (maxY - minY);
        clampPan();
    }

    private void updateHoverCell(double mx, double my) {
        if (!contains(mx, my)) {
            hoverCol = -1;
            hoverRow = -1;
            return;
        }
        double tp = tilePixels();
        double gx = (mx - (x + panX)) / tp;
        double gy = (my - (y + panY)) / tp;
        int c = (int) Math.floor(gx);
        int r = (int) Math.floor(gy);
        if (c >= 0 && c < gridW && r >= 0 && r < gridH) {
            hoverCol = c;
            hoverRow = r;
        } else {
            hoverCol = -1;
            hoverRow = -1;
        }
    }

    public boolean mouseClicked(double mx, double my, int button, boolean spaceDown, boolean altDown,
            boolean shiftDown) {
        if (!contains(mx, my))
            return false;


        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            if (mmW > 0 && mx >= mmX - 2 && mx <= mmX + mmW + 2 && my >= mmY - 2 && my <= mmY + mmH + 2) {
                draggingMinimap = true;
                centerViewAtMinimapPoint(mx, my);
                return true;
            }
            if (my >= y + h - 9 && mx < x + w - 9) {
                startHScroll(mx);
                return true;
            }
            if (mx >= x + w - 9 && my < y + h - 9) {
                startVScroll(my);
                return true;
            }
        }

        updateHoverCell(mx, my);


        if (button == InputConstants.MOUSE_BUTTON_MIDDLE || (button == InputConstants.MOUSE_BUTTON_LEFT && (spaceDown || currentTool == Tool.PAN || hoverCol == -1 || hoverRow == -1))) {
            panning = true;
            if (button == InputConstants.MOUSE_BUTTON_LEFT && !spaceDown && hoverCol >= 0 && hoverRow >= 0) {
                panClickCol = hoverCol;
                panClickRow = hoverRow;
                panDragAccum = 0;
            } else {
                panClickCol = -1;
                panClickRow = -1;
            }
            return true;
        }


        if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
            panning = true;
            rightClickClearCol = hoverCol;
            rightClickClearRow = hoverRow;
            rightDragAccum = 0;
            return true;
        }

        if (button != InputConstants.MOUSE_BUTTON_LEFT)
            return false;

        if (altDown || currentTool == Tool.PICK) {
            pickCell(hoverCol, hoverRow, true);
            return true;
        }

        switch (currentTool) {
            case PLACE -> {
                StudioMapEntry brush = host.getActiveBrushEntry();
                boolean cellOccupied = grid[hoverRow][hoverCol] != null;
                if (brush != null && (!cellOccupied || shiftDown)) {
                    history.pushBeforeEdit(gridW, gridH, grid);
                    placeEntryAt(hoverCol, hoverRow, brush, false);
                    pickCell(hoverCol, hoverRow, false);
                    paintingDrag = true;
                } else {
                    pickCell(hoverCol, hoverRow, false);
                    if (brush == null && !cellOccupied) {
                        host.onShowToast("Select a map from the Browser first (or Right-Drag / H to Pan).");
                    }
                }
            }
            case CLEAR -> {
                history.pushBeforeEdit(gridW, gridH, grid);
                grid[hoverRow][hoverCol] = null;
                paintingDrag = true;
                host.onCanvasChanged();
            }
            case ROTATE -> {
                GridCell cell = grid[hoverRow][hoverCol];
                if (cell != null) {
                    history.pushBeforeEdit(gridW, gridH, grid);
                    grid[hoverRow][hoverCol] = cell.withRotation(cell.rotSteps() + 1);
                    pickCell(hoverCol, hoverRow, false);
                    host.onCanvasChanged();
                }
            }
            case SWAP -> {
                if (swapSourceCol == -1) {
                    swapSourceCol = hoverCol;
                    swapSourceRow = hoverRow;
                    pickCell(hoverCol, hoverRow, false);
                } else {
                    if (swapSourceCol != hoverCol || swapSourceRow != hoverRow) {
                        history.pushBeforeEdit(gridW, gridH, grid);
                        GridCell tmp = grid[swapSourceRow][swapSourceCol];
                        grid[swapSourceRow][swapSourceCol] = grid[hoverRow][hoverCol];
                        grid[hoverRow][hoverCol] = tmp;
                        host.onCanvasChanged();
                    }
                    pickCell(hoverCol, hoverRow, false);
                    swapSourceCol = -1;
                    swapSourceRow = -1;
                }
            }
            case MOVE -> {
                if (shiftDown) {
                    marqueeDrag = true;
                    marqueeStartCol = hoverCol;
                    marqueeStartRow = hoverRow;
                    setSelectionBox(hoverCol, hoverRow, hoverCol, hoverRow);
                } else if (hoverCol >= selMinCol && hoverCol <= selMaxCol
                        && hoverRow >= selMinRow && hoverRow <= selMaxRow) {
                    movingSelection = true;
                    moveGrabCol = hoverCol;
                    moveGrabRow = hoverRow;
                    history.pushBeforeEdit(gridW, gridH, grid);
                } else {
                    setSelectionBox(hoverCol, hoverRow, hoverCol, hoverRow);
                    selectedCol = hoverCol;
                    selectedRow = hoverRow;
                    pickCell(hoverCol, hoverRow, false);
                    if (grid[hoverRow][hoverCol] != null) {
                        movingSelection = true;
                        moveGrabCol = hoverCol;
                        moveGrabRow = hoverRow;
                        history.pushBeforeEdit(gridW, gridH, grid);
                    }
                }
            }
            default -> {
            }
        }
        return true;
    }

    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (draggingMinimap) {
            centerViewAtMinimapPoint(mx, my);
            return true;
        }
        if (draggingHScroll) {
            jumpHScroll(mx);
            return true;
        }
        if (draggingVScroll) {
            jumpVScroll(my);
            return true;
        }
        if (panning) {
            double dist = Math.hypot(dx, dy);
            rightDragAccum += dist;
            panDragAccum += dist;
            if (rightDragAccum > 3.0) {
                rightClickClearCol = -1;
                rightClickClearRow = -1;
            }
            if (panDragAccum > 3.0) {
                panClickCol = -1;
                panClickRow = -1;
            }
            panBy(dx, dy);
            return true;
        }
        if (!contains(mx, my))
            return false;
        updateHoverCell(mx, my);
        if (hoverCol == -1 || hoverRow == -1)
            return false;

        if (paintingDrag) {
            if (currentTool == Tool.CLEAR) {
                if (grid[hoverRow][hoverCol] != null) {
                    grid[hoverRow][hoverCol] = null;
                    host.onCanvasChanged();
                }
            } else if (currentTool == Tool.PLACE) {
                StudioMapEntry brush = host.getActiveBrushEntry();
                if (brush != null && (grid[hoverRow][hoverCol] == null
                        || !grid[hoverRow][hoverCol].colorsId().equals(brush.colorsId))) {
                    placeEntryAt(hoverCol, hoverRow, brush, false);
                }
            }
            return true;
        }

        if (marqueeDrag) {
            setSelectionBox(marqueeStartCol, marqueeStartRow, hoverCol, hoverRow);
            return true;
        }

        if (movingSelection && (hoverCol != moveGrabCol || hoverRow != moveGrabRow)) {
            int dCol = hoverCol - moveGrabCol;
            int dRow = hoverRow - moveGrabRow;
            if (shiftSelectionBox(dCol, dRow)) {
                moveGrabCol = hoverCol;
                moveGrabRow = hoverRow;
            }
            return true;
        }
        return false;
    }

    public void mouseReleased(double mx, double my, StudioMapEntry droppedEntry) {
        if (rightClickClearCol >= 0 && rightClickClearRow >= 0 && rightDragAccum <= 3.0) {
            if (grid[rightClickClearRow][rightClickClearCol] != null) {
                history.pushBeforeEdit(gridW, gridH, grid);
                grid[rightClickClearRow][rightClickClearCol] = null;
                host.onCanvasChanged();
            }
        }
        if (panClickCol >= 0 && panClickRow >= 0 && panDragAccum <= 3.0) {
            pickCell(panClickCol, panClickRow, false);
        }
        if (droppedEntry != null && contains(mx, my)) {
            updateHoverCell(mx, my);
            if (hoverCol != -1 && hoverRow != -1) {
                placeEntryAt(hoverCol, hoverRow, droppedEntry, true);
                pickCell(hoverCol, hoverRow, true);
            }
        }
        panning = false;
        paintingDrag = false;
        marqueeDrag = false;
        movingSelection = false;
        draggingMinimap = false;
        draggingHScroll = false;
        draggingVScroll = false;
        rightClickClearCol = -1;
        rightClickClearRow = -1;
        panClickCol = -1;
        panClickRow = -1;
    }

    public boolean mouseScrolled(double mx, double my, double horizontalAmount, double verticalAmount,
            boolean shiftDown, boolean altDown) {
        if (!contains(mx, my))
            return false;
        if (horizontalAmount != 0.0) {
            panBy(horizontalAmount * 36.0, 0.0);
        }
        if (shiftDown && verticalAmount != 0.0) {
            panBy(verticalAmount * 36.0, 0.0);
            return true;
        }
        if (altDown && verticalAmount != 0.0) {
            panBy(0.0, verticalAmount * 36.0);
            return true;
        }
        if (verticalAmount != 0.0) {
            double oldZoom = zoom;
            double factor = verticalAmount > 0 ? 1.15 : (1.0 / 1.15);
            double newZoom = Math.clamp(oldZoom * factor, MIN_ZOOM, 8.0);
            double relX = mx - (x + panX);
            double relY = my - (y + panY);
            double ratio = newZoom / oldZoom;
            panX = mx - x - relX * ratio;
            panY = my - y - relY * ratio;
            zoom = newZoom;
            clampPan();
        }
        return true;
    }

    public void placeEntryAt(int col, int row, StudioMapEntry entry, boolean recordUndo) {
        if (col < 0 || col >= gridW || row < 0 || row >= gridH || entry == null)
            return;
        if (recordUndo) {
            history.pushBeforeEdit(gridW, gridH, grid);
        }
        grid[row][col] = new GridCell(entry.colorsId, 0, entry.getPrimaryName(), entry.getPrimaryMapId());
        selectedCol = col;
        selectedRow = row;
        host.onCanvasChanged();
    }

    private void pickCell(int col, int row, boolean setAsBrush) {
        selectedCol = col;
        selectedRow = row;
        GridCell cell = grid[row][col];
        StudioMapEntry entry = (cell != null && catalog != null)
                ? catalog.findEntryForGroupUuid(cell.colorsId())
                : null;
        host.onInspectCell(col, row, cell, entry, setAsBrush);
    }

    private void setSelectionBox(int c1, int r1, int c2, int r2) {
        selMinCol = Math.max(0, Math.min(c1, c2));
        selMaxCol = Math.min(gridW - 1, Math.max(c1, c2));
        selMinRow = Math.max(0, Math.min(r1, r2));
        selMaxRow = Math.min(gridH - 1, Math.max(r1, r2));
    }

    private void clearSelectionBox() {
        selectedCol = selectedRow = -1;
        selMinCol = selMaxCol = selMinRow = selMaxRow = -1;
        swapSourceCol = swapSourceRow = -1;
    }

    public boolean shiftSelectionBox(int dCol, int dRow) {
        if (selMinCol < 0 || selMinRow < 0)
            return false;
        int nMinC = selMinCol + dCol;
        int nMaxC = selMaxCol + dCol;
        int nMinR = selMinRow + dRow;
        int nMaxR = selMaxRow + dRow;
        if (nMinC < 0 || nMaxC >= gridW || nMinR < 0 || nMaxR >= gridH)
            return false;

        int bw = selMaxCol - selMinCol + 1;
        int bh = selMaxRow - selMinRow + 1;
        GridCell[][] moving = new GridCell[bh][bw];
        for (int r = 0; r < bh; ++r) {
            for (int c = 0; c < bw; ++c) {
                moving[r][c] = grid[selMinRow + r][selMinCol + c];
                grid[selMinRow + r][selMinCol + c] = null;
            }
        }
        for (int r = 0; r < bh; ++r) {
            for (int c = 0; c < bw; ++c) {
                grid[nMinR + r][nMinC + c] = moving[r][c];
            }
        }
        selMinCol = nMinC;
        selMaxCol = nMaxC;
        selMinRow = nMinR;
        selMaxRow = nMaxR;
        if (selectedCol != -1) {
            selectedCol += dCol;
            selectedRow += dRow;
        }
        host.onCanvasChanged();
        return true;
    }

    public void deleteSelection() {
        if (selMinCol >= 0 && selMinRow >= 0) {
            history.pushBeforeEdit(gridW, gridH, grid);
            for (int r = selMinRow; r <= selMaxRow; ++r) {
                for (int c = selMinCol; c <= selMaxCol; ++c) {
                    grid[r][c] = null;
                }
            }
            host.onCanvasChanged();
        } else if (selectedCol >= 0 && selectedRow >= 0 && grid[selectedRow][selectedCol] != null) {
            history.pushBeforeEdit(gridW, gridH, grid);
            grid[selectedRow][selectedCol] = null;
            host.onCanvasChanged();
        }
    }

    public void copySelection() {
        if (selMinCol >= 0 && selMinRow >= 0) {
            int bw = selMaxCol - selMinCol + 1;
            int bh = selMaxRow - selMinRow + 1;
            clipboard = new GridCell[bh][bw];
            for (int r = 0; r < bh; ++r) {
                System.arraycopy(grid[selMinRow + r], selMinCol, clipboard[r], 0, bw);
            }
            host.onShowToast("Copied " + bw + "x" + bh + " selection");
        } else if (selectedCol >= 0 && selectedRow >= 0 && grid[selectedRow][selectedCol] != null) {
            clipboard = new GridCell[][] { { grid[selectedRow][selectedCol] } };
            host.onShowToast("Copied 1x1 cell");
        }
    }

    public void pasteSelection() {
        if (clipboard == null || clipboard.length == 0)
            return;
        int targetC = hoverCol >= 0 ? hoverCol : (selectedCol >= 0 ? selectedCol : 0);
        int targetR = hoverRow >= 0 ? hoverRow : (selectedRow >= 0 ? selectedRow : 0);
        history.pushBeforeEdit(gridW, gridH, grid);
        for (int r = 0; r < clipboard.length && targetR + r < gridH; ++r) {
            for (int c = 0; c < clipboard[r].length && targetC + c < gridW; ++c) {
                if (clipboard[r][c] != null) {
                    grid[targetR + r][targetC + c] = clipboard[r][c];
                }
            }
        }
        host.onCanvasChanged();
    }

    public void rotateSelectedOrHovered() {
        int c = selectedCol >= 0 ? selectedCol : hoverCol;
        int r = selectedRow >= 0 ? selectedRow : hoverRow;
        if (c >= 0 && c < gridW && r >= 0 && r < gridH && grid[r][c] != null) {
            history.pushBeforeEdit(gridW, gridH, grid);
            grid[r][c] = grid[r][c].withRotation(grid[r][c].rotSteps() + 1);
            pickCell(c, r, false);
            host.onCanvasChanged();
        }
    }
}
