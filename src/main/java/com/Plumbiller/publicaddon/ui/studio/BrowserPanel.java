package com.Plumbiller.publicaddon.ui.studio;

import com.mojang.blaze3d.platform.InputConstants;
import com.Plumbiller.publicaddon.mapart.MapColorUtils.Palette;
import com.Plumbiller.publicaddon.mapart.MapGroupUtils;
import com.Plumbiller.publicaddon.mapart.MapStateCacher;
import com.Plumbiller.publicaddon.mapart.MapTagManager;
import com.Plumbiller.publicaddon.mapart.MapTagManager.MapTag;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioCatalog;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.ArtworkCluster;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.GroupInfo;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.MapSource;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.StudioMapEntry;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.WallInfo;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioRenderUtils;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioSession;
import com.Plumbiller.publicaddon.modules.MapartHelper;
import com.Plumbiller.publicaddon.util.inv.InvUtils;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import com.Plumbiller.publicaddon.compat.CompatGraphics;


public final class BrowserPanel {
    public enum Tab {
        MAPS("Maps"),
        GROUPS("Groups"),
        SOURCES("Walls/Src");

        public final String title;

        Tab(String title) {
            this.title = title;
        }
    }

    public enum SourceFilter {
        ALL("All"),
        INV("Inv"),
        FRAMES("Frames"),
        CACHE("Cache"),
        UNPLACED("Unplaced");

        public final String label;

        SourceFilter(String label) {
            this.label = label;
        }

        public SourceFilter next() {
            SourceFilter[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    public enum SortMode {
        NAME("Name"),
        MAP_ID("ID"),
        COLORS("Colors"),
        HEIGHT("Height");

        public final String label;

        SortMode(String label) {
            this.label = label;
        }

        public SortMode next() {
            SortMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    public interface Host {
        void onSelectPrimaryEntry(StudioMapEntry entry, boolean equipPlaceTool);

        void onStartDragEntry(StudioMapEntry entry);

        void onAutoFillFromEntries(List<StudioMapEntry> entries);

        void onCreateGroupFromEntries(List<StudioMapEntry> entries);

        void onAddEntriesToGroup(String groupName, List<StudioMapEntry> entries);

        void onActivateGroup(String groupName);

        void onLoadGroupToCanvas(GroupInfo group);

        void onDeleteGroup(String groupName);

        void onCompareGroup(String groupName);

        void onImportWallToCanvas(WallInfo wall, boolean diffOnly);

        void onSwitchServerCache(String serverKey);

        void onOpenEntryContextMenu(StudioMapEntry entry, int mx, int my);

        void onOpenGroupContextMenu(GroupInfo group, int mx, int my);

        void onShowToast(String message);

        default void onSourceFilterChanged(SourceFilter filter) {
        }
    }

    private record HitRect(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final Host host;
    private final MapStudioRenderUtils renderUtils;
    private MapStudioCatalog catalog;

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

    private final LinkedHashSet<UUID> multiSelection = new LinkedHashSet<>();
    private final Set<String> collapsedClusters = new LinkedHashSet<>();
    private UUID lastClickedUuid;

    private List<StudioMapEntry> filteredEntries = new ArrayList<>();
    private List<String> cachedServers = null;
    private int scrollY = 0;
    private int contentHeight = 0;
    private boolean draggingScrollbar = false;
    private double scrollbarGrab = 0.0;
    private int listTop = 0;
    private int listBottom = 0;
    private boolean inList = false;

    private int x, y, w, h;
    private boolean loading = false;
    private final List<HitRect> hitRects = new ArrayList<>();
    private StudioMapEntry hoveredEntry;
    private GroupInfo hoveredGroup;
    private String hoveredHint;
    private String hoveredCoordTooltip;

    public BrowserPanel(Host host, MapStudioRenderUtils renderUtils) {
        this.host = host;
        this.renderUtils = renderUtils;
    }

    public void setLoading(boolean loading) {
        this.loading = loading;
    }

    public void setCatalog(MapStudioCatalog catalog) {
        this.catalog = catalog;
        this.loading = false;
        this.cachedServers = null;
        rebuildFiltered();
    }

    public void setBounds(int x, int y, int w, int h) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.h = h;
    }

    public void setSearchQuery(String q) {
        String next = q == null ? "" : q;
        if (!next.equals(searchQuery)) {
            searchQuery = next;
            scrollY = 0;
            rebuildFiltered();
        }
    }

    public List<StudioMapEntry> getSelectedEntries() {
        if (catalog == null)
            return List.of();
        List<StudioMapEntry> list = new ArrayList<>();
        for (UUID id : multiSelection) {
            StudioMapEntry e = catalog.byUuid.get(id);
            if (e != null)
                list.add(e);
        }
        return list;
    }

    public void clearSelection() {
        multiSelection.clear();
        lastClickedUuid = null;
    }

    public void removeFromSelection(UUID id) {
        if (id != null) {
            multiSelection.remove(id);
            if (id.equals(lastClickedUuid)) {
                lastClickedUuid = null;
            }
        }
    }

    public void saveToSession(MapStudioSession s) {
        s.currentTab = currentTab;
        s.sourceFilter = sourceFilter;
        s.sortMode = sortMode;
        s.tagFilter = tagFilter;
        s.onlyNotInActiveGroup = onlyNotInActiveGroup;
        s.onlyLocked = onlyLocked;
        s.hideMonoColor = hideMonoColor;
        s.clusterByArtwork = clusterByArtwork;
        s.filterGroupName = filterGroupName;
        s.searchQuery = searchQuery;
        s.multiSelection.clear();
        s.multiSelection.addAll(multiSelection);
        s.collapsedClusters.clear();
        s.collapsedClusters.addAll(collapsedClusters);
        s.lastClickedUuid = lastClickedUuid;
        s.browserScrollY = scrollY;
    }

    public void restoreFromSession(MapStudioSession s) {
        currentTab = s.currentTab != null ? s.currentTab : Tab.MAPS;
        sourceFilter = s.sourceFilter != null ? s.sourceFilter : SourceFilter.ALL;
        sortMode = s.sortMode != null ? s.sortMode : SortMode.NAME;
        tagFilter = s.tagFilter;
        onlyNotInActiveGroup = s.onlyNotInActiveGroup;
        onlyLocked = s.onlyLocked;
        hideMonoColor = s.hideMonoColor;
        clusterByArtwork = s.clusterByArtwork;
        filterGroupName = s.filterGroupName;
        searchQuery = s.searchQuery != null ? s.searchQuery : "";
        multiSelection.clear();
        multiSelection.addAll(s.multiSelection);
        collapsedClusters.clear();
        collapsedClusters.addAll(s.collapsedClusters);
        lastClickedUuid = s.lastClickedUuid;
        scrollY = Math.max(0, s.browserScrollY);
    }

    public void selectEntries(List<StudioMapEntry> entries) {
        multiSelection.clear();
        for (StudioMapEntry e : entries) {
            if (e != null) {
                multiSelection.add(e.colorsId);
                lastClickedUuid = e.colorsId;
            }
        }
        if (!entries.isEmpty()) {
            host.onSelectPrimaryEntry(entries.getFirst(), false);
        }
    }

    public void selectAllFiltered() {
        if (filteredEntries.isEmpty()) {
            host.onShowToast("No visible maps to select.");
            return;
        }
        selectEntries(filteredEntries);
        host.onShowToast("Selected " + filteredEntries.size() + " visible map(s).");
    }

    public void rebuildFiltered() {
        if (catalog == null) {
            filteredEntries = List.of();
            return;
        }
        String q = searchQuery.trim().toLowerCase(Locale.ROOT);
        String qNoHash = q.startsWith("#") ? q.substring(1) : q;

        List<StudioMapEntry> out = new ArrayList<>();
        for (StudioMapEntry e : catalog.allEntries) {
            if (filterGroupName != null && !e.memberOfGroups.contains(filterGroupName))
                continue;
            if (!matchesSourceFilter(e))
                continue;
            if (tagFilter != null && !MapTagManager.hasTag(e.colorsId, tagFilter))
                continue;
            if (onlyNotInActiveGroup && e.isInActiveGroup())
                continue;
            if (onlyLocked && !e.isLocked())
                continue;
            if (hideMonoColor && (e.isMonoColor || e.isFullyTransparent))
                continue;
            if (!q.isEmpty() && !matchesQuery(e, q, qNoHash))
                continue;
            out.add(e);
        }

        Comparator<StudioMapEntry> cmp = switch (sortMode) {
            case NAME -> Comparator.comparing(StudioMapEntry::getPrimaryName, String.CASE_INSENSITIVE_ORDER);
            case MAP_ID -> Comparator.comparingInt(e -> e.getPrimaryMapId() == null ? Integer.MAX_VALUE : e.getPrimaryMapId());
            case COLORS -> Comparator.comparingInt((StudioMapEntry e) -> e.getColorData() == null ? 0 : e.getColorData().uniqueColors()).reversed();
            case HEIGHT -> Comparator.comparingInt((StudioMapEntry e) -> e.getColorData() == null ? 0 : e.getColorData().height()).reversed();
        };
        out.sort(cmp);
        filteredEntries = out;
    }

    private boolean matchesSourceFilter(StudioMapEntry e) {
        return switch (sourceFilter) {
            case ALL -> true;
            case INV -> e.sources.contains(MapSource.INVENTORY) || e.sources.contains(MapSource.NESTED_INVENTORY)
                    || e.sources.contains(MapSource.OPEN_CONTAINER);
            case FRAMES -> e.sources.contains(MapSource.ITEM_FRAME);
            case CACHE -> e.sources.contains(MapSource.CACHE_BY_NAME) || e.sources.contains(MapSource.CACHE_BY_ID)
                    || e.sources.contains(MapSource.CACHE_EC) || e.sources.contains(MapSource.CACHE_INV_SLOTS)
                    || e.sources.contains(MapSource.CACHE_CONTAINERS);
            case UNPLACED -> !e.isPlacedInWorld();
        };
    }

    private static boolean matchesQuery(StudioMapEntry e, String q, String qNoHash) {
        for (String name : e.knownNames) {
            if (name.toLowerCase(Locale.ROOT).contains(q))
                return true;
        }
        for (Integer id : e.knownMapIds) {
            if (String.valueOf(id).contains(qNoHash))
                return true;
        }
        return e.colorsId.toString().toLowerCase(Locale.ROOT).startsWith(q);
    }

    public boolean contains(double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    public String getHoveredHint() {
        return hoveredHint;
    }

    public String getHoveredCoordTooltip() {
        return hoveredCoordTooltip;
    }

    public void render(CompatGraphics ctx, Minecraft mc, Font tr, int mouseX, int mouseY,
            StudioMapEntry activeEntry, int searchFieldYOffset) {
        hitRects.clear();
        hoveredEntry = null;
        hoveredGroup = null;
        hoveredHint = null;
        hoveredCoordTooltip = null;

        ctx.fill(x, y, x + w, y + h, 0xFF181B24);
        MapStudioRenderUtils.drawBorder(ctx, x, y, x + w, y + h, 0xFF2B3140, 1);

        int pad = 5;
        int curY = y + pad;


        int tabW = (w - pad * 2 - 4) / 3;
        for (int i = 0; i < Tab.values().length; ++i) {
            Tab tab = Tab.values()[i];
            int tx = x + pad + i * (tabW + 2);
            boolean active = tab == currentTab;
            boolean hov = mouseX >= tx && mouseX < tx + tabW && mouseY >= curY && mouseY < curY + 16;
            ctx.fill(tx, curY, tx + tabW, curY + 16, active ? 0xFF0284C7 : (hov ? 0xFF2A3142 : 0xFF202532));
            MapStudioRenderUtils.drawBorder(ctx, tx, curY, tx + tabW, curY + 16,
                    active ? 0xFF38BDF8 : 0xFF333B4F, 1);
            drawCenteredText(ctx, tr, tab.title, tx + tabW / 2, curY + 4, active ? 0xFFFFFFFF : 0xFFCBD5E1);
            hitRects.add(new HitRect(tx, curY, tabW, 16, () -> {
                currentTab = tab;
                scrollY = 0;
                if (tab == Tab.SOURCES) {
                    cachedServers = null;
                }
            }));
        }
        curY += 20;

        if (currentTab == Tab.MAPS) {
            curY += searchFieldYOffset;
            curY = renderMapFilters(ctx, tr, mouseX, mouseY, pad, curY);
            int footerH = multiSelection.isEmpty() ? 20 : 36;
            int listTop = curY;
            int listBottom = y + h - footerH - 4;
            renderMapsScrollArea(ctx, mc, tr, mouseX, mouseY, listTop, listBottom, activeEntry);
            renderMapsFooter(ctx, tr, mouseX, mouseY, listBottom + 2, footerH);
        } else if (currentTab == Tab.GROUPS) {
            renderGroupsTab(ctx, mc, tr, mouseX, mouseY, curY);
        } else {
            renderSourcesTab(ctx, tr, mouseX, mouseY, curY);
        }
    }

    private int renderMapFilters(CompatGraphics ctx, Font tr, int mouseX, int mouseY, int pad, int curY) {
        int innerW = w - pad * 2;
        int third = (innerW - 4) / 3;

        drawChip(ctx, tr, x + pad, curY, third, 14, "Src: " + sourceFilter.label, sourceFilter != SourceFilter.ALL,
                mouseX, mouseY, () -> {
                    sourceFilter = sourceFilter.next();
                    scrollY = 0;
                    rebuildFiltered();
                    host.onSourceFilterChanged(sourceFilter);
                }, "Cycle source filter (All, Inv, Frames, Cache, Unplaced)");

        drawChip(ctx, tr, x + pad + third + 2, curY, third, 14,
                "Tag: " + (tagFilter == null ? "All" : tagFilter), tagFilter != null,
                mouseX, mouseY, () -> {
                    List<String> tags = MapTagManager.getAllAvailableTags();
                    if (tags.isEmpty()) {
                        tagFilter = null;
                    } else if (tagFilter == null) {
                        tagFilter = tags.getFirst();
                    } else {
                        int idx = -1;
                        for (int i = 0; i < tags.size(); ++i) {
                            if (tags.get(i).equalsIgnoreCase(tagFilter)) {
                                idx = i;
                                break;
                            }
                        }
                        tagFilter = (idx >= 0 && idx + 1 < tags.size()) ? tags.get(idx + 1) : null;
                    }
                    scrollY = 0;
                    rebuildFiltered();
                }, "Filter by tag (All, NSFW, SFW, 1x1, or custom tags)");

        drawChip(ctx, tr, x + pad + (third + 2) * 2, curY, innerW - (third + 2) * 2, 14, "Sort: " + sortMode.label,
                false, mouseX, mouseY, () -> {
                    sortMode = sortMode.next();
                    rebuildFiltered();
                }, "Change map sort order");
        curY += 16;

        drawChip(ctx, tr, x + pad, curY, third, 14, "!Group", onlyNotInActiveGroup, mouseX, mouseY, () -> {
            onlyNotInActiveGroup = !onlyNotInActiveGroup;
            scrollY = 0;
            rebuildFiltered();
        }, "Show only maps missing from active group");

        drawChip(ctx, tr, x + pad + third + 2, curY, third, 14, "Locked", onlyLocked, mouseX, mouseY, () -> {
            onlyLocked = !onlyLocked;
            scrollY = 0;
            rebuildFiltered();
        }, "Show only locked maps");

        drawChip(ctx, tr, x + pad + (third + 2) * 2, curY, innerW - (third + 2) * 2, 14, "Cluster",
                clusterByArtwork, mouseX, mouseY, () -> {
                    clusterByArtwork = !clusterByArtwork;
                    scrollY = 0;
                }, "Group multi-map artworks together by name");
        curY += 16;

        if (filterGroupName != null) {
            drawChip(ctx, tr, x + pad, curY, innerW, 14, "Group: " + filterGroupName + "  [x]", true,
                    mouseX, mouseY, () -> {
                        filterGroupName = null;
                        rebuildFiltered();
                    }, "Clear group filter");
            curY += 16;
        }
        return curY + 2;
    }

    private void renderMapsScrollArea(CompatGraphics ctx, Minecraft mc, Font tr, int mouseX, int mouseY,
            int top, int bottom, StudioMapEntry activeEntry) {
        if (bottom <= top)
            return;
        if (loading && catalog == null) {
            ctx.drawString(tr, "Loading world & caches...", x + 8, top + 10, 0xFF38BDF8, false);
            contentHeight = 0;
            return;
        }
        int listX = x + 4;
        int listW = w - 12;
        beginList(ctx, top, bottom);

        if (clusterByArtwork && filterGroupName == null && catalog != null && !catalog.clusters.isEmpty()) {
            contentHeight = renderClusteredGrid(ctx, mc, tr, mouseX, mouseY, listX, listW, top, bottom, activeEntry);
        } else {
            contentHeight = renderFlatGrid(ctx, mc, tr, mouseX, mouseY, listX, listW, top, bottom, activeEntry);
        }

        endList(ctx);
        renderScrollbar(ctx, top, bottom);
    }

    private int renderFlatGrid(CompatGraphics ctx, Minecraft mc, Font tr, int mouseX, int mouseY,
            int listX, int listW, int top, int bottom, StudioMapEntry activeEntry) {
        int cols = Math.max(2, listW / 54);
        int gap = 4;
        int tileSize = Math.max(32, (listW - (cols - 1) * gap) / cols);
        int rowStride = tileSize + 13;

        int rows = (filteredEntries.size() + cols - 1) / cols;
        int totalH = Math.max(0, rows * rowStride + 4);

        for (int i = 0; i < filteredEntries.size(); ++i) {
            int col = i % cols;
            int row = i / cols;
            int tx = listX + col * (tileSize + gap);
            int ty = top + 2 + row * rowStride - scrollY;
            if (ty + rowStride < top || ty > bottom)
                continue;
            renderMapTile(ctx, mc, tr, filteredEntries.get(i), tx, ty, tileSize, mouseX, mouseY, top, bottom,
                    activeEntry);
        }
        return totalH;
    }

    private int renderClusteredGrid(CompatGraphics ctx, Minecraft mc, Font tr, int mouseX, int mouseY,
            int listX, int listW, int top, int bottom, StudioMapEntry activeEntry) {
        Set<UUID> visibleSet = new LinkedHashSet<>();
        for (StudioMapEntry e : filteredEntries) {
            visibleSet.add(e.colorsId);
        }
        int cols = Math.max(2, listW / 54);
        int gap = 4;
        int tileSize = Math.max(32, (listW - (cols - 1) * gap) / cols);
        int rowStride = tileSize + 13;

        int curY = top + 2 - scrollY;
        int totalH = 2;
        Set<UUID> shownInClusters = new LinkedHashSet<>();

        for (ArtworkCluster cluster : catalog.clusters) {
            List<StudioMapEntry> members = cluster.entries().stream()
                    .filter(e -> visibleSet.contains(e.colorsId))
                    .toList();
            if (members.isEmpty())
                continue;
            members.forEach(m -> shownInClusters.add(m.colorsId));

            boolean collapsed = collapsedClusters.contains(cluster.title());
            if (curY + 16 >= top && curY <= bottom) {
                int hdrY = curY;
                boolean hov = mouseX >= listX && mouseX < listX + listW && mouseY >= Math.max(top, hdrY)
                        && mouseY < Math.min(bottom, hdrY + 15);
                ctx.fill(listX, hdrY, listX + listW, hdrY + 15, hov ? 0xFF283044 : 0xFF1F2433);
                String arrow = collapsed ? "▸ " : "▾ ";
                int selW = 24;
                int fillW = 30;
                String label = arrow + trimToWidth(tr, cluster.title(), listW - selW - fillW - 14)
                        + " (" + members.size() + ")";
                ctx.drawString(tr, label, listX + 3, hdrY + 4, 0xFFE2E8F0, false);


                int sx = listX + listW - selW - fillW - 4;
                int fx = listX + listW - fillW - 2;
                boolean selHov = mouseX >= sx && mouseX < sx + selW && mouseY >= Math.max(top, hdrY + 1)
                        && mouseY < Math.min(bottom, hdrY + 14);
                boolean fillHov = mouseX >= fx && mouseX < fx + fillW && mouseY >= Math.max(top, hdrY + 1)
                        && mouseY < Math.min(bottom, hdrY + 14);
                ctx.fill(sx, hdrY + 1, sx + selW, hdrY + 14, selHov ? 0xFF334155 : 0xFF1E293B);
                drawCenteredText(ctx, tr, "Sel", sx + selW / 2, hdrY + 4, 0xFFE2E8F0);
                ctx.fill(fx, hdrY + 1, fx + fillW, hdrY + 14, fillHov ? 0xFF0369A1 : 0xFF075985);
                drawCenteredText(ctx, tr, "Grid", fx + fillW / 2, hdrY + 4, 0xFFFFFFFF);
                addHitRect(sx, hdrY + 1, selW, 13, () -> {
                    selectEntries(members);
                    host.onShowToast("Selected " + members.size() + " maps in '" + cluster.title() + "'");
                });
                addHitRect(fx, hdrY + 1, fillW, 13, () -> host.onAutoFillFromEntries(members));
                addHitRect(listX, hdrY, listW - selW - fillW - 6, 15, () -> {
                    if (!collapsedClusters.add(cluster.title())) {
                        collapsedClusters.remove(cluster.title());
                    }
                });
            }
            curY += 17;
            totalH += 17;

            if (!collapsed) {
                int rows = (members.size() + cols - 1) / cols;
                for (int i = 0; i < members.size(); ++i) {
                    int col = i % cols;
                    int row = i / cols;
                    int tx = listX + col * (tileSize + gap);
                    int ty = curY + row * rowStride;
                    if (ty + rowStride >= top && ty <= bottom) {
                        renderMapTile(ctx, mc, tr, members.get(i), tx, ty, tileSize, mouseX, mouseY, top, bottom,
                                activeEntry);
                    }
                }
                int blockH = rows * rowStride + 2;
                curY += blockH;
                totalH += blockH;
            }
        }

        List<StudioMapEntry> singles = filteredEntries.stream()
                .filter(e -> !shownInClusters.contains(e.colorsId))
                .toList();
        if (!singles.isEmpty()) {
            if (curY + 16 >= top && curY <= bottom) {
                ctx.fill(listX, curY, listX + listW, curY + 15, 0xFF1F2433);
                ctx.drawString(tr, "Individual / Unclustered (" + singles.size() + ")", listX + 3, curY + 4, 0xFF94A3B8,
                        false);
            }
            curY += 17;
            totalH += 17;
            int rows = (singles.size() + cols - 1) / cols;
            for (int i = 0; i < singles.size(); ++i) {
                int col = i % cols;
                int row = i / cols;
                int tx = listX + col * (tileSize + gap);
                int ty = curY + row * rowStride;
                if (ty + rowStride >= top && ty <= bottom) {
                    renderMapTile(ctx, mc, tr, singles.get(i), tx, ty, tileSize, mouseX, mouseY, top, bottom,
                            activeEntry);
                }
            }
            totalH += rows * rowStride + 4;
        }
        return totalH;
    }

    private void renderMapTile(CompatGraphics ctx, Minecraft mc, Font tr, StudioMapEntry entry,
            int tx, int ty, int tileSize, int mouseX, int mouseY, int clipTop, int clipBottom,
            StudioMapEntry activeEntry) {
        boolean isSelected = multiSelection.contains(entry.colorsId);
        boolean isPrimary = activeEntry != null && activeEntry.colorsId.equals(entry.colorsId);
        boolean inClipMouse = mouseY >= clipTop && mouseY < clipBottom;
        boolean hovered = inClipMouse && mouseX >= tx && mouseX < tx + tileSize && mouseY >= ty
                && mouseY < ty + tileSize + 11;
        if (hovered) {
            hoveredEntry = entry;
            hoveredHint = entry.getPrimaryName()
                    + (entry.getPrimaryMapId() != null ? " (#" + entry.getPrimaryMapId() + ")" : "");
        }

        if (entry.isSemiTransparent || entry.isFullyTransparent) {
            MapStudioRenderUtils.drawCheckerboard(ctx, tx, ty, tileSize, tileSize, 6);
        } else {
            ctx.fill(tx, ty, tx + tileSize, ty + tileSize, 0xFF101218);
        }
        MapStudioRenderUtils.drawMapEntry(mc, renderUtils, ctx, entry, 0, tx, ty, tileSize, tileSize);

        int borderCol = getTileStatusBorderColor(entry);
        if (isPrimary) {
            MapStudioRenderUtils.drawBorder(ctx, tx - 1, ty - 1, tx + tileSize + 1, ty + tileSize + 1, 0xFFFFFFFF, 2);
        } else if (isSelected) {
            MapStudioRenderUtils.drawBorder(ctx, tx - 1, ty - 1, tx + tileSize + 1, ty + tileSize + 1, 0xFF38BDF8, 2);
        } else if (hovered) {
            MapStudioRenderUtils.drawBorder(ctx, tx, ty, tx + tileSize, ty + tileSize, 0xFFE2E8F0, 1);
        } else {
            MapStudioRenderUtils.drawBorder(ctx, tx, ty, tx + tileSize, ty + tileSize, borderCol, 1);
        }


        int dotX = tx + tileSize - 5;
        if (entry.sources.contains(MapSource.INVENTORY) || entry.sources.contains(MapSource.NESTED_INVENTORY)) {
            ctx.fill(dotX, ty + 2, dotX + 3, ty + 5, 0xFF22C55E);
            dotX -= 4;
        }
        if (entry.isPlacedInWorld()) {
            ctx.fill(dotX, ty + 2, dotX + 3, ty + 5, 0xFFA855F7);
            dotX -= 4;
        }
        if (MapGroupUtils.getCurrentGroup() != null && !entry.isInActiveGroup()) {
            ctx.fill(dotX, ty + 2, dotX + 3, ty + 5, 0xFFF59E0B);
        }
        if (!entry.isLocked()) {
            ctx.fill(tx + 2, ty + 2, tx + 5, ty + 5, 0xFFFACC15);
        }


        List<String> tags = MapTagManager.getTagLabels(entry.colorsId);
        if (!tags.isEmpty()) {
            boolean blurredNsfw = tags.stream().anyMatch(t -> MapTag.NSFW.label.equalsIgnoreCase(t))
                    && MapartHelper.isBlurNsfwActive();
            if (blurredNsfw) {
                int bw = tr.width("NSFW") + 4;
                int bx = tx + (tileSize - bw) / 2;
                int by = ty + (tileSize - 10) / 2;
                ctx.fill(bx, by, bx + bw, by + 10, 0xCC7F1D1D);
                ctx.drawString(tr, "NSFW", bx + 2, by + 1, 0xFFFCA5A5, false);
            } else {
                int px = tx + 2;
                for (String tag : tags) {
                    int tw = tr.width(tag) + 3;
                    if (px + tw > tx + tileSize - 2)
                        break;
                    ctx.fill(px, ty + tileSize - 10, px + tw, ty + tileSize - 1, 0xCC0F172A);
                    ctx.drawString(tr, tag, px + 2, ty + tileSize - 9, MapTagManager.getTagAccentColor(tag), false);
                    px += tw + 2;
                }
            }
        }

        String label = trimToWidth(tr, entry.getPrimaryName(), tileSize);
        ctx.drawString(tr, label, tx, ty + tileSize + 2, isSelected ? 0xFF38BDF8 : 0xFFCBD5E1, false);
    }

    private static int getTileStatusBorderColor(StudioMapEntry e) {
        MapartHelper cfg = MapartHelper.get();
        if (e.isCensored)
            return cfg != null ? (0xFF000000 | rgb(cfg.colorCensored.get())) : 0xFFEF4444;
        if (MapGroupUtils.getCurrentGroup() != null && !e.isInActiveGroup())
            return cfg != null ? (0xFF000000 | rgb(cfg.colorNotInGroup.get())) : 0xFFF59E0B;
        if (e.sources.contains(MapSource.INVENTORY) || e.sources.contains(MapSource.NESTED_INVENTORY))
            return cfg != null ? (0xFF000000 | rgb(cfg.colorInInv.get())) : 0xFF22C55E;
        if (e.isPlacedInWorld())
            return cfg != null ? (0xFF000000 | rgb(cfg.colorInIframe.get())) : 0xFFA855F7;
        if (!e.isLocked())
            return cfg != null ? (0xFF000000 | rgb(cfg.colorUnlocked.get())) : 0xFFFACC15;
        return 0xFF334155;
    }

    private static int rgb(com.Plumbiller.publicaddon.core.util.SettingColor c) {
        return ((c.r & 0xFF) << 16) | ((c.g & 0xFF) << 8) | (c.b & 0xFF);
    }

    private void renderMapsFooter(CompatGraphics ctx, Font tr, int mouseX, int mouseY, int fy, int footerH) {
        if (loading && catalog == null) {
            ctx.drawString(tr, "Scanning caches in background...", x + 5, fy + 3, 0xFF94A3B8, false);
            return;
        }
        int total = catalog == null ? 0 : catalog.allEntries.size();
        if (multiSelection.isEmpty()) {
            int selBtnW = 58;
            String countStr = String.format("%d / %d maps", filteredEntries.size(), total);
            ctx.drawString(tr, trimToWidth(tr, countStr, w - selBtnW - 14), x + 5, fy + 5, 0xFF94A3B8, false);
            drawChip(ctx, tr, x + w - selBtnW - 5, fy + 1, selBtnW, 15, "Select All", false, mouseX, mouseY,
                    this::selectAllFiltered, "Select all " + filteredEntries.size() + " visible maps (Ctrl+A)");
            return;
        }
        int pad = 5;
        int innerW = w - pad * 2;
        int half = (innerW - 2) / 2;
        List<StudioMapEntry> sel = getSelectedEntries();
        drawChip(ctx, tr, x + pad, fy, half, 15, "Auto-Fill (" + sel.size() + ")", true, mouseX, mouseY,
                () -> host.onAutoFillFromEntries(sel), "Arrange selected maps onto the NxM grid");
        drawChip(ctx, tr, x + pad + half + 2, fy, innerW - half - 2, 15, "+ New Group", false, mouseX, mouseY,
                () -> host.onCreateGroupFromEntries(sel), "Create a .group file from selected maps");
        fy += 17;
        String activeName = MapGroupUtils.getCurrentGroupName();
        if (activeName != null) {
            int third = (innerW - 4) / 3;
            drawChip(ctx, tr, x + pad, fy, third, 15, "+ To Active", false, mouseX, mouseY,
                    () -> host.onAddEntriesToGroup(activeName, sel),
                    "Add selected maps to active group '" + activeName + "'");
            drawChip(ctx, tr, x + pad + third + 2, fy, third, 15, "Sel All", false, mouseX, mouseY,
                    this::selectAllFiltered, "Select all visible maps (Ctrl+A)");
            drawChip(ctx, tr, x + pad + (third + 2) * 2, fy, innerW - (third + 2) * 2, 15, "Clear", false,
                    mouseX, mouseY, this::clearSelection, "Clear multi-selection");
        } else {
            drawChip(ctx, tr, x + pad, fy, half, 15, "Select All", false, mouseX, mouseY,
                    this::selectAllFiltered, "Select all visible maps (Ctrl+A)");
            drawChip(ctx, tr, x + pad + half + 2, fy, innerW - half - 2, 15, "Clear Sel", false, mouseX, mouseY,
                    this::clearSelection, "Clear multi-selection");
        }
    }

    private void renderGroupsTab(CompatGraphics ctx, Minecraft mc, Font tr, int mouseX, int mouseY,
            int startY) {
        int pad = 5;
        int innerW = w - pad * 2;
        int half = (innerW - 2) / 2;
        drawChip(ctx, tr, x + pad, startY, half, 15, "+ From Selection", false, mouseX, mouseY,
                () -> host.onCreateGroupFromEntries(getSelectedEntries()),
                "Create group from browser selection");
        drawChip(ctx, tr, x + pad + half + 2, startY, innerW - half - 2, 15, "Reset Active", false, mouseX, mouseY,
                () -> host.onActivateGroup(null), "Clear currently active .mapartgroup");
        startY += 20;

        String activeName = MapGroupUtils.getCurrentGroupName();
        int top = startY;
        int bottom = y + h - 4;
        beginList(ctx, top, bottom);

        if (catalog == null || catalog.groups.isEmpty()) {
            ctx.drawString(tr, "No .group files saved yet.", x + pad, top + 6, 0xFF94A3B8, false);
            contentHeight = 20;
            endList(ctx);
            return;
        }

        int cardH = 68;
        int cardRight = x + w - 10;
        int cardInnerW = cardRight - (x + pad) - 8;
        int btnThird = (cardInnerW - 4) / 3;
        int btnLast = cardInnerW - (btnThird + 2) * 2;
        int curY = top - scrollY;
        for (GroupInfo g : catalog.groups) {
            if (curY + cardH >= top && curY <= bottom) {
                boolean cardHov = mouseX >= x + pad && mouseX < cardRight
                        && mouseY >= Math.max(top, curY) && mouseY < Math.min(bottom, curY + cardH - 4);
                if (cardHov) {
                    hoveredGroup = g;
                }
                boolean isActive = g.name().equals(activeName);
                ctx.fill(x + pad, curY, cardRight, curY + cardH - 4,
                        isActive ? 0xFF1D3448 : (cardHov ? 0xFF252B3B : 0xFF202532));
                MapStudioRenderUtils.drawBorder(ctx, x + pad, curY, cardRight, curY + cardH - 4,
                        isActive ? 0xFF38BDF8 : (cardHov ? 0xFF475569 : 0xFF2E3648), 1);


                int previewCount = Math.min(3, g.resolved().size());
                int collageW = previewCount * 16;
                for (int p = 0; p < previewCount; ++p) {
                    int px = cardRight - 4 - (previewCount - p) * 16;
                    MapStudioRenderUtils.drawMapEntry(mc, renderUtils, ctx, g.resolved().get(p), 0, px, curY + 4, 14,
                            14);
                }

                int textMaxW = Math.max(40, cardInnerW - collageW - 6);
                String title = (isActive ? "* " : "") + g.name();
                ctx.drawString(tr, trimToWidth(tr, title, textMaxW), x + pad + 4, curY + 4,
                        isActive ? 0xFF38BDF8 : 0xFFF1F5F9, false);
                String counts = String.format("%d/%d loaded%s", g.resolved().size(), g.uuids().size(),
                        g.missing().isEmpty() ? "" : " (" + g.missing().size() + " uncached)");
                ctx.drawString(tr, trimToWidth(tr, counts, textMaxW), x + pad + 4, curY + 15, 0xFF94A3B8, false);


                int bx = x + pad + 4;
                int by1 = curY + 29;
                drawSmallBtn(ctx, tr, bx, by1, btnThird, 14, isActive ? "Active" : "Use", isActive, mouseX, mouseY,
                        () -> host.onActivateGroup(g.name()), "Set as active .mapartgroup");
                drawSmallBtn(ctx, tr, bx + btnThird + 2, by1, btnThird, 14, "Select All", false, mouseX, mouseY, () -> {
                    filterGroupName = g.name();
                    currentTab = Tab.MAPS;
                    scrollY = 0;
                    rebuildFiltered();
                    selectEntries(g.resolved());
                    host.onShowToast("Selected " + g.resolved().size() + " maps in '" + g.name() + "'");
                }, "Filter to this group and select all " + g.resolved().size() + " loaded maps");
                drawSmallBtn(ctx, tr, bx + (btnThird + 2) * 2, by1, btnLast, 14, "Browse", false, mouseX, mouseY, () -> {
                    filterGroupName = g.name();
                    currentTab = Tab.MAPS;
                    scrollY = 0;
                    rebuildFiltered();
                }, "Filter Maps tab to members of this group");


                int by2 = curY + 45;
                drawSmallBtn(ctx, tr, bx, by2, btnThird, 14, "ToGrid", false, mouseX, mouseY,
                        () -> host.onLoadGroupToCanvas(g),
                        "Load saved wall WxH layout onto grid (or Auto-Fill if no layout saved)");
                drawSmallBtn(ctx, tr, bx + btnThird + 2, by2, btnThird, 14, "Diff", false, mouseX, mouseY,
                        () -> host.onCompareGroup(g.name()), "Compare against active group");
                drawSmallBtn(ctx, tr, bx + (btnThird + 2) * 2, by2, btnLast, 14, "Del", false, mouseX, mouseY,
                        () -> host.onDeleteGroup(g.name()), "Delete group file");
            }
            curY += cardH;
        }
        contentHeight = catalog.groups.size() * cardH;
        endList(ctx);
        renderScrollbar(ctx, top, bottom);
    }

    private void renderSourcesTab(CompatGraphics ctx, Font tr, int mouseX, int mouseY, int startY) {
        int pad = 5;
        int innerW = w - pad * 2;
        int curY = startY;

        ctx.drawString(tr, "Server Cache Source:", x + pad, curY, 0xFF94A3B8, false);
        curY += 11;
        if (cachedServers == null) {
            List<String> list = new ArrayList<>(MapStateCacher.listCachedServers());
            String liveKey = InvUtils.getServerKey();
            if (!list.contains(liveKey)) {
                list.addFirst(liveKey);
            }
            cachedServers = list;
        }
        List<String> servers = cachedServers;
        String liveKey = InvUtils.getServerKey();
        String activeServer = catalog != null ? catalog.serverKey : liveKey;
        drawChip(ctx, tr, x + pad, curY, innerW, 15,
                trimToWidth(tr, "Server: " + activeServer, innerW - 8),
                catalog != null && !catalog.isCurrentServer, mouseX, mouseY, () -> {
                    int idx = servers.indexOf(activeServer);
                    String next = servers.get((idx + 1) % servers.size());
                    host.onSwitchServerCache(next);
                }, "Cycle between current server and other cached server folders (read-only)");
        curY += 20;

        ctx.drawString(tr, "Nearby Item-Frame Walls:", x + pad, curY, 0xFF94A3B8, false);
        curY += 12;
        int bottom = y + h - 4;
        beginList(ctx, curY, bottom);
        if (catalog == null || catalog.walls.isEmpty()) {
            ctx.drawString(tr, "No hung map walls loaded nearby.", x + pad, curY + 4, 0xFF64748B, false);
            contentHeight = 20;
            endList(ctx);
            return;
        }

        int cardH = 40;
        int wy = curY - scrollY;
        String coordsTag = "[Coords]";
        int coordsTagW = tr.width(coordsTag);
        for (WallInfo wall : catalog.walls) {
            if (wy + cardH >= curY && wy <= bottom) {
                int cardRight = x + w - 10;
                ctx.fill(x + pad, wy, cardRight, wy + cardH - 4, 0xFF202532);
                MapStudioRenderUtils.drawBorder(ctx, x + pad, wy, cardRight, wy + cardH - 4, 0xFF2E3648, 1);
                boolean hasPos = wall.positions() != null && !wall.positions().isEmpty();
                int labelMaxW = innerW - 10 - (hasPos ? coordsTagW + 6 : 0);
                ctx.drawString(tr, trimToWidth(tr, wall.label(), Math.max(24, labelMaxW)), x + pad + 4, wy + 4,
                        0xFFE2E8F0, false);
                if (hasPos) {
                    int cx = cardRight - coordsTagW - 4;
                    int cy = wy + 4;
                    boolean hov = mouseY >= curY && mouseY < bottom
                            && mouseX >= cx - 1 && mouseX < cx + coordsTagW + 1
                            && mouseY >= cy - 1 && mouseY < cy + 10;
                    ctx.drawString(tr, coordsTag, cx, cy, hov ? 0xFFFDE047 : 0xFFFACC15, false);
                    if (hov) {
                        net.minecraft.core.BlockPos p = wall.positions().getFirst();
                        hoveredCoordTooltip = String.format("Coords: %d, %d, %d (%s)",
                                p.getX(), p.getY(), p.getZ(), wall.facing().name());
                    }
                }
                drawSmallBtn(ctx, tr, x + pad + 4, wy + 18, 86, 14, "Import to Grid", false, mouseX, mouseY,
                        () -> host.onImportWallToCanvas(wall, false),
                        "Import this wall's tiles and rotations into the NxM canvas");
                drawSmallBtn(ctx, tr, x + pad + 94, wy + 18, 66, 14, "Wall Diff", false, mouseX, mouseY,
                        () -> host.onImportWallToCanvas(wall, true),
                        "Compare canvas against this world wall");
            }
            wy += cardH;
        }
        contentHeight = catalog.walls.size() * cardH;
        endList(ctx);
        renderScrollbar(ctx, curY, bottom);
    }

    private void renderScrollbar(CompatGraphics ctx, int top, int bottom) {
        clampScroll();
        int viewH = bottom - top;
        if (contentHeight <= viewH || viewH <= 0)
            return;
        int barX = x + w - 6;
        ctx.fill(barX, top, barX + 4, bottom, 0xFF111319);
        int thumbH = thumbHeight();
        int thumbY = top + (int) ((double) scrollY / maxScroll() * (viewH - thumbH));
        ctx.fill(barX, thumbY, barX + 4, thumbY + thumbH, 0xFF475569);
    }

    public boolean mouseClicked(double mx, double my, int button, boolean ctrlDown, boolean shiftDown) {
        if (!contains(mx, my))
            return false;
        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            for (int i = hitRects.size() - 1; i >= 0; --i) {
                HitRect hr = hitRects.get(i);
                if (hr.contains(mx, my)) {
                    hr.action().run();
                    return true;
                }
            }
            if (mx >= x + w - 10 && mx <= x + w && my >= listTop && my < listBottom && maxScroll() > 0) {
                startScrollbarDrag(my);
                return true;
            }
        }
        if (currentTab == Tab.MAPS && hoveredEntry != null && button == InputConstants.MOUSE_BUTTON_LEFT) {
            handleEntryClick(hoveredEntry, ctrlDown, shiftDown);
            host.onStartDragEntry(hoveredEntry);
            return true;
        }
        if (currentTab == Tab.MAPS && hoveredEntry != null && button == InputConstants.MOUSE_BUTTON_RIGHT) {
            if (!multiSelection.contains(hoveredEntry.colorsId)) {
                multiSelection.clear();
                multiSelection.add(hoveredEntry.colorsId);
                lastClickedUuid = hoveredEntry.colorsId;
                host.onSelectPrimaryEntry(hoveredEntry, false);
            }
            host.onOpenEntryContextMenu(hoveredEntry, (int) mx, (int) my);
            return true;
        }
        if (currentTab == Tab.GROUPS && hoveredGroup != null && button == InputConstants.MOUSE_BUTTON_RIGHT) {
            host.onOpenGroupContextMenu(hoveredGroup, (int) mx, (int) my);
            return true;
        }
        return true;
    }

    private void handleEntryClick(StudioMapEntry entry, boolean ctrl, boolean shift) {
        if (shift && lastClickedUuid != null) {
            int a = -1;
            int b = -1;
            for (int i = 0; i < filteredEntries.size(); ++i) {
                UUID id = filteredEntries.get(i).colorsId;
                if (id.equals(lastClickedUuid))
                    a = i;
                if (id.equals(entry.colorsId))
                    b = i;
            }
            if (a != -1 && b != -1) {
                int lo = Math.min(a, b);
                int hi = Math.max(a, b);
                if (!ctrl)
                    multiSelection.clear();
                for (int i = lo; i <= hi; ++i) {
                    multiSelection.add(filteredEntries.get(i).colorsId);
                }
                host.onSelectPrimaryEntry(entry, true);
                return;
            }
        }
        if (ctrl) {
            if (!multiSelection.add(entry.colorsId)) {
                multiSelection.remove(entry.colorsId);
            }
        } else {
            multiSelection.clear();
            multiSelection.add(entry.colorsId);
        }
        lastClickedUuid = entry.colorsId;
        host.onSelectPrimaryEntry(entry, !ctrl);
    }

    public boolean mouseDragged(double mx, double my, int button) {
        if (draggingScrollbar && button == InputConstants.MOUSE_BUTTON_LEFT) {
            dragScrollbarTo(my);
            return true;
        }
        return false;
    }

    public void mouseReleased() {
        draggingScrollbar = false;
    }

    public boolean mouseScrolled(double mx, double my, double verticalAmount) {
        if (!contains(mx, my))
            return false;
        scrollY -= (int) Math.round(verticalAmount * 28.0);
        clampScroll();
        return true;
    }

    private int maxScroll() {
        return Math.max(0, contentHeight - (listBottom - listTop));
    }

    private int thumbHeight() {
        int viewH = listBottom - listTop;
        return Math.max(16, (int) ((double) viewH * viewH / Math.max(1, contentHeight)));
    }

    /** Grabs the bar where the mouse is; a click beside it first moves its middle to the mouse. */
    private void startScrollbarDrag(double my) {
        int thumbH = thumbHeight();
        double thumbY = listTop + (double) scrollY / maxScroll() * (listBottom - listTop - thumbH);
        boolean onThumb = my >= thumbY - 1 && my <= thumbY + thumbH;
        scrollbarGrab = onThumb ? my - thumbY : thumbH / 2.0;
        draggingScrollbar = true;
        if (!onThumb)
            dragScrollbarTo(my);
    }

    private void dragScrollbarTo(double my) {
        int track = listBottom - listTop - thumbHeight();
        if (track <= 0)
            return;
        double frac = Math.clamp((my - scrollbarGrab - listTop) / track, 0.0, 1.0);
        scrollY = (int) Math.round(frac * maxScroll());
    }

    private void clampScroll() {
        scrollY = Math.clamp(scrollY, 0, maxScroll());
    }

    private void beginList(CompatGraphics ctx, int top, int bottom) {
        listTop = top;
        listBottom = bottom;
        inList = true;
        ctx.enableScissor(x + 1, top, x + w - 1, bottom);
    }

    private void endList(CompatGraphics ctx) {
        inList = false;
        ctx.disableScissor();
    }

    /** Rows scrolled out of the list only take clicks on the part that can be seen. */
    private void addHitRect(int rx, int ry, int rw, int rh, Runnable action) {
        int y1 = inList ? Math.max(ry, listTop) : ry;
        int y2 = inList ? Math.min(ry + rh, listBottom) : ry + rh;
        if (y2 > y1)
            hitRects.add(new HitRect(rx, y1, rw, y2 - y1, action));
    }

    private void drawChip(CompatGraphics ctx, Font tr, int cx, int cy, int cw, int ch, String text,
            boolean active, int mx, int my, Runnable onClick, String hint) {
        boolean hov = mx >= cx && mx < cx + cw && my >= cy && my < cy + ch
                && (!inList || (my >= listTop && my < listBottom));
        if (hov)
            hoveredHint = hint;
        ctx.fill(cx, cy, cx + cw, cy + ch, active ? 0xFF0369A1 : (hov ? 0xFF2B3347 : 0xFF202532));
        MapStudioRenderUtils.drawBorder(ctx, cx, cy, cx + cw, cy + ch, active ? 0xFF38BDF8 : 0xFF333C50, 1);
        drawCenteredText(ctx, tr, trimToWidth(tr, text, cw - 4), cx + cw / 2, cy + 3,
                active ? 0xFFFFFFFF : 0xFFCBD5E1);
        addHitRect(cx, cy, cw, ch, onClick);
    }

    private void drawSmallBtn(CompatGraphics ctx, Font tr, int bx, int by, int bw, int bh, String text,
            boolean active, int mx, int my, Runnable onClick, String hint) {
        drawChip(ctx, tr, bx, by, bw, bh, text, active, mx, my, onClick, hint);
    }

    private static void drawCenteredText(CompatGraphics ctx, Font tr, String s, int cx, int y, int color) {
        int tw = tr.width(s);
        ctx.drawString(tr, s, cx - tw / 2, y, color, false);
    }

    private static String trimToWidth(Font tr, String s, int maxW) {
        if (s == null || maxW <= 6)
            return "";
        if (tr.width(s) <= maxW)
            return s;
        String ell = "..";
        int ew = tr.width(ell);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); ++i) {
            char c = s.charAt(i);
            if (tr.width(sb.toString() + c) + ew > maxW)
                break;
            sb.append(c);
        }
        return sb.append(ell).toString();
    }
}
