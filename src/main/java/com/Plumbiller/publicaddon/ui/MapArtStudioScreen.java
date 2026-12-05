package com.Plumbiller.publicaddon.ui;

import com.Plumbiller.publicaddon.chat.ChatStorage;
import com.Plumbiller.publicaddon.chat.MapShareCodec;
import com.Plumbiller.publicaddon.chat.MapShareCodec.MapSharePayload;
import com.Plumbiller.publicaddon.chat.PlumbillerChatManager;
import com.Plumbiller.publicaddon.mapart.MapGroupUtils;
import com.Plumbiller.publicaddon.mapart.MapPlacementManager;
import com.Plumbiller.publicaddon.mapart.MapStateCacher;
import com.Plumbiller.publicaddon.mapart.MapStateTracker;
import com.Plumbiller.publicaddon.mapart.MapTagManager;
import com.Plumbiller.publicaddon.mapart.MapTagManager.MapTag;
import com.Plumbiller.publicaddon.mapart.studio.MapGridAutoArranger;
import com.Plumbiller.publicaddon.mapart.studio.MapGridAutoArranger.ArrangeResult;
import com.Plumbiller.publicaddon.mapart.studio.MapLocateManager;
import com.Plumbiller.publicaddon.mapart.studio.MapLocateManager.LocateResult;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioCatalog;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.GridCell;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.GroupInfo;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.LayoutCellDto;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.StudioLayoutDto;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.StudioMapEntry;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.WallInfo;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioRenderUtils;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioSession;
import com.Plumbiller.publicaddon.mapart.studio.StudioBlueprint;
import com.Plumbiller.publicaddon.modules.MapartHelper;
import com.Plumbiller.publicaddon.ui.studio.BrowserPanel;
import com.Plumbiller.publicaddon.ui.studio.BrowserPanel.Tab;
import com.Plumbiller.publicaddon.ui.studio.CanvasViewport;
import com.Plumbiller.publicaddon.ui.studio.CanvasViewport.Tool;
import com.Plumbiller.publicaddon.ui.studio.InspectorPanel;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.Plumbiller.publicaddon.util.inv.InvUtils;
import com.Plumbiller.publicaddon.compat.CompatGraphics;
import com.Plumbiller.publicaddon.compat.CompatKeyHandler;
import com.Plumbiller.publicaddon.compat.CompatScreen;
import meteordevelopment.meteorclient.utils.misc.input.KeyAction;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioToolRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;


public class MapArtStudioScreen extends CompatScreen
        implements BrowserPanel.Host, CanvasViewport.Host, InspectorPanel.Host {

    private enum ModalMode {
        NONE,
        CREATE_GROUP,
        SAVE_LAYOUT,
        LOAD_LAYOUT,
        EXPORT_PNG,
        COMPARE_GROUP,
        ASK_ARRANGE_DIMENSIONS,
        CONFIRM_AUTO_ARRANGE,
        SHARE_CHAT,
        ADD_CUSTOM_TAG
    }

    private record ShareScopeOption(String label, String kind, String groupName) {
    }

    private record EntryContextMenu(int x, int y, StudioMapEntry entry, GroupInfo group) {
    }

    private record TopBtn(int x, int y, int w, int h, String label, boolean active, boolean accent,
            Runnable action, String hint) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private static final int DEFAULT_TOPBAR_H = 44;
    private static final int STATUSBAR_H = 18;
    private int topBarH = DEFAULT_TOPBAR_H;

    private final MapStudioRenderUtils renderUtils = new MapStudioRenderUtils();
    private final BrowserPanel browser = new BrowserPanel(this, renderUtils);
    private final CanvasViewport canvas = new CanvasViewport(this, renderUtils);
    private final InspectorPanel inspector = new InspectorPanel(this, renderUtils);

    private MapStudioCatalog catalog;
    private CompletableFuture<MapStudioCatalog> pendingCatalogFuture;
    private String selectedServerKey;

    private boolean browserOpen = true;
    private boolean inspectorOpen = true;

    private StudioMapEntry activeBrushEntry;
    private StudioMapEntry inspectedEntry;
    private int inspectedCol = -1;
    private int inspectedRow = -1;
    private GridCell inspectedCell;
    private StudioMapEntry draggingEntry;

    private EditBox searchField;
    private EditBox modalField;
    private EditBox widthField;
    private EditBox heightField;
    private EditBox autoWField;
    private EditBox autoHField;

    private ModalMode modalMode = ModalMode.NONE;
    private List<StudioMapEntry> modalPendingEntries = List.of();
    private List<StudioMapEntry> pendingArrangeSource = List.of();
    private List<String> modalListItems = List.of();
    private String compareTargetGroup;
    private ArrangeResult pendingArrangeResult;
    private boolean lastArrangeUsedFixedDims = false;
    private CompletableFuture<ArrangeResult> pendingArrangeFuture;

    private EntryContextMenu entryContextMenu;
    private boolean tagsSubmenuOpen = false;
    private final List<TopBtn> contextMenuButtons = new ArrayList<>();
    private StudioMapEntry pendingCustomTagEntry;
    private GroupInfo pendingCustomTagGroup;
    private StudioMapEntry shareTargetEntry;
    private GroupInfo shareTargetGroup;
    private List<ShareScopeOption> shareScopeOptions = List.of();
    private int selectedShareScopeIdx = 0;
    private List<ChatStorage.StoredChat> shareChatsList = List.of();
    private int shareChatScrollOffset = 0;

    private final List<TopBtn> topButtons = new ArrayList<>();
    private String openDropdownKey = null;
    private int openDropdownX = 0;
    private int openDropdownY = 0;
    private final List<DropdownItemHit> openDropdownHits = new ArrayList<>();
    private record DropdownItemHit(int x, int y, int w, int h, StudioTool tool) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }
    private final StudioContext studioContext = new StudioContext() {
        @Override public CanvasViewport canvas() { return canvas; }
        @Override public Tool currentTool() { return canvas.currentTool; }
        @Override public void setTool(Tool tool) { canvas.currentTool = tool; }
        @Override public void runAutoArrange() { runAutoArrangeAction(); }
        @Override public void runAutoOrient() { runAutoOrientAction(); }
        @Override public void refreshCatalog() { MapArtStudioScreen.this.refreshCatalog(); }
        @Override public void openCreateGroupModal() { MapArtStudioScreen.this.openCreateGroupModal(getCanvasOrBrowserSelection()); }
        @Override public void createGroupOfUnhungCanvasMaps() { MapArtStudioScreen.this.createGroupOfUnhungCanvasMaps(); }
        @Override public void openSaveLayoutModal() { MapArtStudioScreen.this.openSaveLayoutModal(); }
        @Override public void openLoadLayoutModal() { MapArtStudioScreen.this.openLoadLayoutModal(); }
        @Override public void openExportPngModal() { MapArtStudioScreen.this.openExportPngModal(); }
        @Override public boolean isPlacerArmed() { return MapArtStudioScreen.this.isPlacerArmed(); }
        @Override public void toggleWorldPlacer() { MapArtStudioScreen.this.toggleWorldPlacer(); }
        @Override public void showToast(String message) { onShowToast(message); }
    };
    private final List<TopBtn> modalButtons = new ArrayList<>();
    private String hoveredHint;

    private String toastMessage;
    private long toastUntilMs;

    private boolean fittedOnce = false;
    private final CompatKeyHandler keyHandler = new CompatKeyHandler(this::handleCompatKey);
    private final boolean[] prevMouseDown = new boolean[3];
    private double prevMouseX = -1;
    private double prevMouseY = -1;

    public MapArtStudioScreen() {
        super(Component.literal("MapArt Studio"));
    }

    @Override
    protected void init() {
        super.init();
        keyHandler.register();
        MapStudioSession session = MapStudioSession.get();
        if (session.initialized) {
            restoreFromSession(session);
        } else {
            selectedServerKey = InvUtils.getServerKey();
        }
        if (catalog == null && pendingCatalogFuture == null) {
            refreshCatalog();
        }
        String prevSearch = searchField != null ? searchField.getValue() : browser.searchQuery;
        searchField = new EditBox(font, 0, 0, 100, 15, Component.literal("Search"));
        searchField.setMaxLength(128);
        searchField.setHint(Component.literal("Search name, #id, uuid..."));
        searchField.setValue(prevSearch);
        searchField.setResponder(browser::setSearchQuery);
        addWidget(searchField);

        modalField = new EditBox(font, 0, 0, 200, 18, Component.literal("Input"));
        modalField.setMaxLength(96);
        addWidget(modalField);

        widthField = new EditBox(font, 0, 0, 28, 16, Component.literal(""));
        widthField.setMaxLength(3);
        MultiVersionCompat.setDigitsOnlyFilter(widthField);
        widthField.setValue(String.valueOf(canvas.gridW));
        addWidget(widthField);

        heightField = new EditBox(font, 0, 0, 28, 16, Component.literal(""));
        heightField.setMaxLength(3);
        MultiVersionCompat.setDigitsOnlyFilter(heightField);
        heightField.setValue(String.valueOf(canvas.gridH));
        addWidget(heightField);

        autoWField = new EditBox(font, 0, 0, 52, 18, Component.literal(""));
        autoWField.setMaxLength(3);
        autoWField.setHint(Component.literal("Width"));
        MultiVersionCompat.setDigitsOnlyFilter(autoWField);
        addWidget(autoWField);

        autoHField = new EditBox(font, 0, 0, 52, 18, Component.literal(""));
        autoHField.setMaxLength(3);
        autoHField.setHint(Component.literal("Height"));
        MultiVersionCompat.setDigitsOnlyFilter(autoHField);
        addWidget(autoHField);

        syncTextFieldVisibility();
        updatePanelBounds();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void removed() {
        saveToSession();
        keyHandler.unregister();
        renderUtils.resetTextures();
        super.removed();
    }

    @Override
    public void onClose() {
        saveToSession();
        keyHandler.unregister();
        renderUtils.resetTextures();
        super.onClose();
    }

    private void saveToSession() {
        MapStudioSession s = MapStudioSession.get();
        s.initialized = true;
        s.browserOpen = browserOpen;
        s.inspectorOpen = inspectorOpen;
        s.selectedServerKey = selectedServerKey;
        s.fittedOnce = fittedOnce;
        s.activeBrushUuid = activeBrushEntry != null ? activeBrushEntry.colorsId : s.activeBrushUuid;
        if (activeBrushEntry == null && s.inspectedUuid != null) {
            s.activeBrushUuid = null;
        }
        s.inspectedUuid = inspectedEntry != null ? inspectedEntry.colorsId : null;
        s.inspectedCol = inspectedCol;
        s.inspectedRow = inspectedRow;
        s.inspectedCell = inspectedCell;
        canvas.saveToSession(s);
        browser.saveToSession(s);
        inspector.saveToSession(s);
    }

    private void restoreFromSession(MapStudioSession s) {
        browserOpen = s.browserOpen;
        inspectorOpen = s.inspectorOpen;
        selectedServerKey = (s.selectedServerKey != null && !s.selectedServerKey.isBlank())
                ? s.selectedServerKey
                : InvUtils.getServerKey();
        fittedOnce = s.fittedOnce;
        inspectedCol = s.inspectedCol;
        inspectedRow = s.inspectedRow;
        inspectedCell = s.inspectedCell;
        canvas.restoreFromSession(s);
        browser.restoreFromSession(s);
        inspector.restoreFromSession(s);
    }

    private void refreshCatalog() {
        browser.setLoading(true);
        pendingCatalogFuture = MapStudioCatalog.buildSnapshotAsync(Minecraft.getInstance(), selectedServerKey);
    }

    private void applyCatalog(MapStudioCatalog loaded) {
        catalog = loaded;
        browser.setCatalog(catalog);
        canvas.setCatalog(catalog);
        inspector.setCatalog(catalog);
        MapStudioSession session = MapStudioSession.get();
        if (activeBrushEntry != null) {
            activeBrushEntry = catalog.findEntryForGroupUuid(activeBrushEntry.colorsId);
        } else if (session.initialized && session.activeBrushUuid != null) {
            activeBrushEntry = catalog.findEntryForGroupUuid(session.activeBrushUuid);
        }
        if (inspectedEntry != null) {
            inspectedEntry = catalog.findEntryForGroupUuid(inspectedEntry.colorsId);
        } else if (session.initialized && session.inspectedUuid != null) {
            inspectedEntry = catalog.findEntryForGroupUuid(session.inspectedUuid);
        }
        if (inspectedCol >= 0 && inspectedCol < canvas.gridW && inspectedRow >= 0 && inspectedRow < canvas.gridH) {
            GridCell cell = canvas.grid[inspectedRow][inspectedCol];
            if (cell != null && cell.colorsId() != null) {
                inspectedCell = cell;
                if (inspectedEntry == null) {
                    inspectedEntry = catalog.findEntryForGroupUuid(cell.colorsId());
                }
            }
        }
    }

    private void updatePanelBounds() {
        int leftW = browserOpen ? Math.clamp((int) (width * 0.25), 192, 286) : 0;
        int rightW = inspectorOpen ? Math.clamp((int) (width * 0.23), 186, 272) : 0;
        int mainY = topBarH;
        int mainH = Math.max(80, height - topBarH - STATUSBAR_H);

        if (browserOpen) {
            browser.setBounds(0, mainY, leftW, mainH);
            if (searchField != null) {
                searchField.setPosition(6, mainY + 25);
                searchField.setWidth(leftW - 12);
            }
        }
        int canvasX = leftW;
        int canvasW = Math.max(120, width - leftW - rightW);
        canvas.setBounds(canvasX, mainY, canvasW, mainH);

        if (inspectorOpen) {
            inspector.setBounds(width - rightW, mainY, rightW, mainH);
        }
    }

    private void syncTextFieldVisibility() {
        boolean showSearch = modalMode == ModalMode.NONE && browserOpen && browser.currentTab == Tab.MAPS;
        if (searchField != null) {
            searchField.visible = showSearch;
            searchField.active = showSearch;
            if (!showSearch && searchField.isFocused()) {
                searchField.setFocused(false);
            }
        }
        boolean showModalInput = modalMode == ModalMode.CREATE_GROUP || modalMode == ModalMode.SAVE_LAYOUT
                || modalMode == ModalMode.EXPORT_PNG || modalMode == ModalMode.SHARE_CHAT
                || modalMode == ModalMode.ADD_CUSTOM_TAG;
        if (modalField != null) {
            modalField.visible = showModalInput;
            modalField.active = showModalInput;
        }
        boolean showSizeInputs = modalMode == ModalMode.NONE;
        if (widthField != null) {
            widthField.visible = showSizeInputs;
            widthField.active = showSizeInputs;
            if (!showSizeInputs && widthField.isFocused()) {
                widthField.setFocused(false);
            }
        }
        if (heightField != null) {
            heightField.visible = showSizeInputs;
            heightField.active = showSizeInputs;
            if (!showSizeInputs && heightField.isFocused()) {
                heightField.setFocused(false);
            }
        }
        boolean showAutoDims = modalMode == ModalMode.ASK_ARRANGE_DIMENSIONS;
        if (autoWField != null) {
            autoWField.visible = showAutoDims;
            autoWField.active = showAutoDims;
            if (!showAutoDims && autoWField.isFocused()) {
                autoWField.setFocused(false);
            }
        }
        if (autoHField != null) {
            autoHField.visible = showAutoDims;
            autoHField.active = showAutoDims;
            if (!showAutoDims && autoHField.isFocused()) {
                autoHField.setFocused(false);
            }
        }
    }

    @Override
    protected void renderCompat(CompatGraphics ctx, int mouseX, int mouseY, float delta) {
        if (pendingCatalogFuture != null && pendingCatalogFuture.isDone()) {
            CompletableFuture<MapStudioCatalog> done = pendingCatalogFuture;
            pendingCatalogFuture = null;
            try {
                applyCatalog(done.get());
            } catch (Exception e) {
                browser.setLoading(false);
                onShowToast("Failed loading catalog: " + e.getMessage());
            }
        }
        if (pendingArrangeFuture != null && pendingArrangeFuture.isDone()) {
            CompletableFuture<ArrangeResult> done = pendingArrangeFuture;
            pendingArrangeFuture = null;
            try {
                pendingArrangeResult = done.get();
                modalMode = ModalMode.CONFIRM_AUTO_ARRANGE;
            } catch (Exception e) {
                onShowToast("Auto-arrange failed: " + e.getMessage());
            }
        }

        syncTextFieldVisibility();
        hoveredHint = null;

        ctx.fill(0, 0, width, height, 0xFF14161D);

        renderTopBar(ctx, mouseX, mouseY, delta);
        updatePanelBounds();
        if (!fittedOnce) {
            canvas.fitToViewport();
            fittedOnce = true;
        }
        pollPointerEvents(mouseX, mouseY);

        if (browserOpen) {
            browser.render(ctx, minecraft, font, mouseX, mouseY, inspectedEntry, 19);
            if (browser.currentTab == Tab.MAPS && searchField != null) {
                ctx.renderWidget(searchField, mouseX, mouseY, delta);
            }
        }

        canvas.render(ctx, minecraft, font, mouseX, mouseY, draggingEntry);

        if (inspectorOpen) {
            inspector.render(ctx, minecraft, font, mouseX, mouseY, inspectedEntry,
                    inspectedCol, inspectedRow, inspectedCell);
        }

        if (draggingEntry != null) {
            int ds = 36;
            MapStudioRenderUtils.drawMapEntry(minecraft, renderUtils, ctx, draggingEntry, 0,
                    mouseX - ds / 2, mouseY - ds / 2, ds, ds);
            MapStudioRenderUtils.drawBorder(ctx, mouseX - ds / 2, mouseY - ds / 2,
                    mouseX + ds / 2, mouseY + ds / 2, 0xFF38BDF8, 1);
        }

        if (openDropdownKey != null && modalMode == ModalMode.NONE) {
            renderOpenDropdown(ctx, mouseX, mouseY);
        }
        renderStatusBar(ctx);
        if (entryContextMenu != null && modalMode == ModalMode.NONE) {
            renderEntryContextMenu(ctx, mouseX, mouseY);
        }
        renderToast(ctx);

        if (modalMode != ModalMode.NONE) {
            renderModal(ctx, mouseX, mouseY, delta);
        }
    }

    private static final class FlowToolbar {
        final int startX;
        final int maxX;
        int x;
        int y;
        final int rowH = 16;
        final int rowGap = 3;

        FlowToolbar(int startX, int startY, int maxX) {
            this.startX = startX;
            this.x = startX;
            this.y = startY;
            this.maxX = maxX;
        }

        void ensureSpace(int neededW) {
            if (x > startX && x + neededW > maxX) {
                x = startX;
                y += rowH + rowGap;
            }
        }

        void gap(int px) {
            if (x > startX) {
                x += px;
            }
        }

        int totalHeight() {
            return y + rowH + 4;
        }
    }

    private void renderTopBar(CompatGraphics ctx, int mouseX, int mouseY, float delta) {
        topButtons.clear();

        int leftMargin = 28;
        int rightLimit = width - 28;
        FlowToolbar flow = new FlowToolbar(leftMargin, 3, rightLimit);

        List<Runnable> drawTexts = new ArrayList<>();


        addFlowBtn(leftMargin - 24, 3, 20, 16, browserOpen ? "<<" : ">>", browserOpen, false,
                mouseX, mouseY, () -> browserOpen = !browserOpen, "Toggle Browser panel");
        addFlowBtn(width - 24, 3, 20, 16, inspectorOpen ? ">>" : "<<", inspectorOpen, false,
                mouseX, mouseY, () -> inspectorOpen = !inspectorOpen, "Toggle Inspector panel");


        for (StudioToolRegistry.Category cat : StudioToolRegistry.getCategories()) {
            String btnLabel = cat.displayName() + " v";
            int bw = Math.max(42, font.width(btnLabel) + 10);
            flow.ensureSpace(bw);
            final int dropX = flow.x;
            final int dropY = flow.y + flow.rowH + 1;
            boolean isOpen = cat.key().equals(openDropdownKey);
            addFlowBtn(flow.x, flow.y, bw, flow.rowH, btnLabel, isOpen, false,
                    mouseX, mouseY, () -> {
                        if (cat.key().equals(openDropdownKey)) {
                            openDropdownKey = null;
                        } else {
                            openDropdownKey = cat.key();
                            openDropdownX = dropX;
                            openDropdownY = dropY;
                        }
                    }, cat.displayName() + " menu (" + cat.tools().size() + " tools)");
            flow.x += bw + 3;
        }
        flow.gap(6);

        int fieldW = 28;
        int dimPairW = 13 + 1 + fieldW + 1 + 13;
        int fullDimsW = dimPairW + 10 + dimPairW;
        flow.ensureSpace(fullDimsW);

        addFlowBtn(flow.x, flow.y, 13, flow.rowH, "-", false, false, mouseX, mouseY,
                () -> stepGridSize(-1, 0), "Decrease columns (width)");
        flow.x += 14;
        if (widthField != null) {
            widthField.setPosition(flow.x, flow.y);
            widthField.setWidth(fieldW);
            String targetWStr = String.valueOf(canvas.gridW);
            if (!widthField.isFocused() && !widthField.getValue().equals(targetWStr)) {
                widthField.setValue(targetWStr);
            }
            if (widthField.isMouseOver(mouseX, mouseY)) {
                hoveredHint = "Grid columns (1-" + CanvasViewport.MAX_GRID_DIM + ") - type a number & press Enter";
            }
        }
        flow.x += fieldW + 1;
        addFlowBtn(flow.x, flow.y, 13, flow.rowH, "+", false, false, mouseX, mouseY,
                () -> stepGridSize(1, 0), "Increase columns (width)");
        flow.x += 15;

        final int sepX = flow.x;
        final int sepY = flow.y + 4;
        drawTexts.add(() -> ctx.drawString(font, "x", sepX, sepY, 0xFF94A3B8, false));
        flow.x += 8;

        addFlowBtn(flow.x, flow.y, 13, flow.rowH, "-", false, false, mouseX, mouseY,
                () -> stepGridSize(0, -1), "Decrease rows (height)");
        flow.x += 14;
        if (heightField != null) {
            heightField.setPosition(flow.x, flow.y);
            heightField.setWidth(fieldW);
            String targetHStr = String.valueOf(canvas.gridH);
            if (!heightField.isFocused() && !heightField.getValue().equals(targetHStr)) {
                heightField.setValue(targetHStr);
            }
            if (heightField.isMouseOver(mouseX, mouseY)) {
                hoveredHint = "Grid rows (1-" + CanvasViewport.MAX_GRID_DIM + ") - type a number & press Enter";
            }
        }
        flow.x += fieldW + 1;
        addFlowBtn(flow.x, flow.y, 13, flow.rowH, "+", false, false, mouseX, mouseY,
                () -> stepGridSize(0, 1), "Increase rows (height)");
        flow.x += 17;

        topBarH = Math.max(24, flow.totalHeight());
        ctx.fill(0, 0, width, topBarH, 0xFF1A1D26);
        ctx.fill(0, topBarH - 1, width, topBarH, 0xFF2B3140);

        for (TopBtn btn : topButtons) {
            boolean hov = btn.contains(mouseX, mouseY);
            if (hov && btn.hint() != null)
                hoveredHint = btn.hint();
            int bg = btn.active() ? 0xFF0284C7
                    : (btn.accent() ? (hov ? 0xFF16A34A : 0xFF15803D) : (hov ? 0xFF2B3347 : 0xFF232836));
            int border = btn.active() ? 0xFF38BDF8 : (btn.accent() ? 0xFF4ADE80 : 0xFF333C50);
            ctx.fill(btn.x(), btn.y(), btn.x() + btn.w(), btn.y() + btn.h(), bg);
            MapStudioRenderUtils.drawBorder(ctx, btn.x(), btn.y(), btn.x() + btn.w(), btn.y() + btn.h(), border, 1);
            int tw = font.width(btn.label());
            ctx.drawString(font, btn.label(), btn.x() + (btn.w() - tw) / 2, btn.y() + 4, 0xFFF8FAFC, false);
        }
        for (Runnable r : drawTexts) {
            r.run();
        }
        if (modalMode == ModalMode.NONE) {
            if (widthField != null)
                ctx.renderWidget(widthField, mouseX, mouseY, delta);
            if (heightField != null)
                ctx.renderWidget(heightField, mouseX, mouseY, delta);
        }
    }

    private void renderOpenDropdown(CompatGraphics ctx, int mouseX, int mouseY) {
        openDropdownHits.clear();
        StudioToolRegistry.Category activeCat = null;
        for (StudioToolRegistry.Category cat : StudioToolRegistry.getCategories()) {
            if (cat.key().equals(openDropdownKey)) {
                activeCat = cat;
                break;
            }
        }
        if (activeCat == null || activeCat.tools().isEmpty()) {
            openDropdownKey = null;
            return;
        }

        int itemH = 18;
        int maxW = 120;
        for (StudioTool tool : activeCat.tools()) {
            String prefix = tool.isActive(studioContext) ? "* " : "  ";
            maxW = Math.max(maxW, font.width(prefix + tool.label()) + 18);
        }
        int menuX = Math.max(2, Math.min(openDropdownX, width - maxW - 4));
        int menuY = openDropdownY;
        int menuH = activeCat.tools().size() * itemH + 4;

        ctx.fill(menuX, menuY, menuX + maxW, menuY + menuH, 0xF0171B24);
        MapStudioRenderUtils.drawBorder(ctx, menuX, menuY, menuX + maxW, menuY + menuH, 0xFF334155, 1);

        int cy = menuY + 2;
        for (StudioTool tool : activeCat.tools()) {
            boolean enabled = tool.isEnabled(studioContext);
            boolean active = tool.isActive(studioContext);
            boolean accent = tool.isAccent(studioContext);
            boolean hov = mouseX >= menuX + 2 && mouseX < menuX + maxW - 2 && mouseY >= cy && mouseY < cy + itemH;
            if (hov && tool.hint() != null) {
                hoveredHint = tool.hint();
            }
            if (hov && enabled) {
                ctx.fill(menuX + 2, cy, menuX + maxW - 2, cy + itemH, 0xFF2B3347);
            } else if (active) {
                ctx.fill(menuX + 2, cy, menuX + maxW - 2, cy + itemH, 0xFF0C4A6E);
            }
            int textColor = !enabled ? 0xFF64748B : (active ? 0xFF38BDF8 : (accent ? 0xFF4ADE80 : 0xFFF1F5F9));
            String prefix = active ? "* " : "  ";
            ctx.drawString(font, prefix + tool.label(), menuX + 6, cy + 5, textColor, false);
            openDropdownHits.add(new DropdownItemHit(menuX + 2, cy, maxW - 4, itemH, tool));
            cy += itemH;
        }
    }

    private void stepGridSize(int dw, int dh) {
        commitGridSizeFields();
        canvas.resizeGrid(canvas.gridW + dw, canvas.gridH + dh);
        if (widthField != null)
            widthField.setValue(String.valueOf(canvas.gridW));
        if (heightField != null)
            heightField.setValue(String.valueOf(canvas.gridH));
    }

    private void commitGridSizeFields() {
        int newW = parseDimField(widthField, canvas.gridW);
        int newH = parseDimField(heightField, canvas.gridH);
        if (newW != canvas.gridW || newH != canvas.gridH) {
            canvas.resizeGrid(newW, newH);
        }
        if (widthField != null)
            widthField.setValue(String.valueOf(canvas.gridW));
        if (heightField != null)
            heightField.setValue(String.valueOf(canvas.gridH));
    }

    private static int parseDimField(EditBox field, int fallback) {
        if (field == null)
            return fallback;
        String txt = field.getValue().trim();
        if (txt.isEmpty())
            return fallback;
        try {
            return Math.clamp(Integer.parseInt(txt), 1, CanvasViewport.MAX_GRID_DIM);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private void flowNextBtn(FlowToolbar flow, String label, boolean active, boolean accent, int mx, int my,
            Runnable action, String hint) {
        int bw = Math.max(24, font.width(label) + 8);
        flow.ensureSpace(bw);
        addFlowBtn(flow.x, flow.y, bw, flow.rowH, label, active, accent, mx, my, action, hint);
        flow.x += bw + 2;
    }

    private void addFlowBtn(int bx, int by, int bw, int bh, String label, boolean active, boolean accent,
            int mx, int my, Runnable action, String hint) {
        topButtons.add(new TopBtn(bx, by, bw, bh, label, active, accent, action, hint));
    }

    private void renderStatusBar(CompatGraphics ctx) {
        int sy = height - STATUSBAR_H;
        ctx.fill(0, sy, width, height, 0xFF1A1D26);
        ctx.fill(0, sy, width, sy + 1, 0xFF2B3140);

        String activeGroup = MapGroupUtils.getCurrentGroupName();
        String groupStr = activeGroup == null ? "Group: none" : "Group: " + activeGroup;
        String cellStr = canvas.getHoverCol() >= 0
                ? String.format("Cell (%d,%d)", canvas.getHoverCol(), canvas.getHoverRow())
                : String.format("Grid %dx%d (%d/%d)", canvas.gridW, canvas.gridH, canvas.countFilled(),
                        canvas.gridW * canvas.gridH);
        String zoomStr = String.format("Zoom %d%%", Math.round(canvas.zoom * 100.0));
        String brushStr = activeBrushEntry != null ? "Active: " + activeBrushEntry.getPrimaryName() : "Active: none";

        String hint = hoveredHint != null ? hoveredHint
                : (browser.getHoveredHint() != null ? browser.getHoveredHint()
                        : (inspector.getHoveredHint() != null ? inspector.getHoveredHint() : null));

        String leftText = hint != null ? hint : (cellStr + "  |  " + zoomStr + "  |  " + groupStr + "  |  " + brushStr);
        ctx.drawString(font, leftText, 6, sy + 5, hint != null ? 0xFF38BDF8 : 0xFF94A3B8, false);

        StudioBlueprint bp = getActiveBlueprint();
        if (bp != null) {
            String bpTxt = bp.isAnchored()
                    ? String.format("Placer: ARMED (%dx%d @ %d,%d,%d)", bp.width(), bp.height(),
                            bp.topLeftFramePos().getX(), bp.topLeftFramePos().getY(), bp.topLeftFramePos().getZ())
                    : String.format("Placer: ARMED (%dx%d - place 1 map to anchor)", bp.width(), bp.height());
            int tw = font.width(bpTxt);
            ctx.drawString(font, bpTxt, width - tw - 6, sy + 5, 0xFF4ADE80, false);
        }
    }

    private void renderToast(CompatGraphics ctx) {
        if (toastMessage == null || System.currentTimeMillis() > toastUntilMs)
            return;
        int tw = font.width(toastMessage) + 16;
        int tx = (width - tw) / 2;
        int ty = height - STATUSBAR_H - 26;
        ctx.fill(tx, ty, tx + tw, ty + 18, 0xEE0F172A);
        MapStudioRenderUtils.drawBorder(ctx, tx, ty, tx + tw, ty + 18, 0xFF38BDF8, 1);
        ctx.drawString(font, toastMessage, tx + 8, ty + 5, 0xFFF8FAFC, false);
    }

    private void renderModal(CompatGraphics ctx, int mouseX, int mouseY, float delta) {
        modalButtons.clear();
        ctx.fill(0, 0, width, height, 0xAA000000);

        int mw = (modalMode == ModalMode.CONFIRM_AUTO_ARRANGE || modalMode == ModalMode.ASK_ARRANGE_DIMENSIONS
                || modalMode == ModalMode.SHARE_CHAT)
                        ? 364 : 300;
        int mh = switch (modalMode) {
            case LOAD_LAYOUT, COMPARE_GROUP -> 210;
            case SHARE_CHAT -> 262;
            case ASK_ARRANGE_DIMENSIONS -> 136;
            case CONFIRM_AUTO_ARRANGE -> 124;
            default -> 108;
        };
        int mx = (width - mw) / 2;
        int my = (height - mh) / 2;

        ctx.fill(mx, my, mx + mw, my + mh, 0xFF1A1E29);
        MapStudioRenderUtils.drawBorder(ctx, mx, my, mx + mw, my + mh, 0xFF38BDF8, 1);

        String title = switch (modalMode) {
            case CREATE_GROUP -> "Create .group (" + modalPendingEntries.size() + " maps)";
            case SAVE_LAYOUT -> "Save NxM Layout";
            case LOAD_LAYOUT -> "Load Saved NxM Layout";
            case EXPORT_PNG -> "Export Stitched PNG (" + (canvas.gridW * 128) + "x" + (canvas.gridH * 128) + ")";
            case COMPARE_GROUP -> "Compare Group: " + compareTargetGroup;
            case ASK_ARRANGE_DIMENSIONS -> "Auto-Arrange (" + pendingArrangeSource.size() + " maps)";
            case CONFIRM_AUTO_ARRANGE -> "Auto-Arrange Pixel Continuity";
            case SHARE_CHAT -> "Share to PlumbillerChat (E2E)";
            case ADD_CUSTOM_TAG -> pendingCustomTagGroup != null
                    ? ("Add Tag to Group '" + pendingCustomTagGroup.name() + "'")
                    : "Add Custom Tag";
            default -> "";
        };
        ctx.drawString(font, title, mx + 10, my + 8, 0xFFF1F5F9, false);

        if (modalMode == ModalMode.ASK_ARRANGE_DIMENSIONS) {
            ctx.drawString(font, "Do you know the dimensions (Width x Height) of this mapart?",
                    mx + 10, my + 27, 0xFFF8FAFC, false);
            ctx.drawString(font, "Enter known W x H to trust your size, or click Auto-Detect:",
                    mx + 10, my + 40, 0xFF94A3B8, false);

            int rowY = my + 60;
            ctx.drawString(font, "Width:", mx + 14, rowY + 5, 0xFFCBD5E1, false);
            int wBoxX = mx + 52;
            if (autoWField != null) {
                autoWField.setPosition(wBoxX, rowY);
                autoWField.setWidth(56);
                ctx.renderWidget(autoWField, mouseX, mouseY, delta);
            }
            ctx.drawString(font, "x   Height:", wBoxX + 64, rowY + 5, 0xFFCBD5E1, false);
            int hBoxX = wBoxX + 124;
            if (autoHField != null) {
                autoHField.setPosition(hBoxX, rowY);
                autoHField.setWidth(56);
                ctx.renderWidget(autoHField, mouseX, mouseY, delta);
            }

            boolean hasBoth = hasValidAutoDimFields();
            addModalBtn(ctx, mx + 10, my + mh - 28, 108, 18, "Solve WxH", hasBoth, mouseX, mouseY,
                    this::submitKnownArrangeDims);
            addModalBtn(ctx, mx + 124, my + mh - 28, 162, 18, "I Don't Know (Auto-Detect)", !hasBoth,
                    mouseX, mouseY, () -> launchPixelAutoArrange(null, null));
            addModalBtn(ctx, mx + mw - 68, my + mh - 28, 58, 18, "Cancel", false, mouseX, mouseY,
                    this::closeModal);
        } else if (modalMode == ModalMode.CONFIRM_AUTO_ARRANGE && pendingArrangeResult != null) {
            ArrangeResult res = pendingArrangeResult;
            int confColor = res.confidencePct() >= 75 ? 0xFF4ADE80
                    : (res.confidencePct() >= 45 ? 0xFFFACC15 : 0xFFF97316);
            String dimLine = lastArrangeUsedFixedDims
                    ? String.format("Fixed dimensions: %dx%d (%d%% seam continuity)",
                            res.width(), res.height(), res.confidencePct())
                    : String.format("Calculated dimensions: %dx%d (%d%% confidence)",
                            res.width(), res.height(), res.confidencePct());
            String countLine = res.unplacedCount() > 0
                    ? String.format("Placed %d map(s) (%d extra didn't fit %dx%d).",
                            res.placedCount(), res.unplacedCount(), res.width(), res.height())
                    : String.format("Matched %d mapart(s) by edge pixel continuity.", res.placedCount());
            String askLine = String.format("Clear the grid and apply this %dx%d layout?", res.width(), res.height());
            ctx.drawString(font, dimLine, mx + 10, my + 30, confColor, false);
            ctx.drawString(font, countLine, mx + 10, my + 45, 0xFFCBD5E1, false);
            ctx.drawString(font, askLine, mx + 10, my + 63, 0xFFF8FAFC, false);

            addModalBtn(ctx, mx + mw - 188, my + mh - 28, 112, 18, "Yes, Clear & Apply", true, mouseX, mouseY,
                    this::confirmAutoArrange);
            addModalBtn(ctx, mx + mw - 68, my + mh - 28, 58, 18, "No", false, mouseX, mouseY,
                    this::closeModal);
        } else if (modalMode == ModalMode.CREATE_GROUP || modalMode == ModalMode.SAVE_LAYOUT
                || modalMode == ModalMode.EXPORT_PNG || modalMode == ModalMode.ADD_CUSTOM_TAG) {
            modalField.setPosition(mx + 10, my + 32);
            modalField.setWidth(mw - 20);
            modalField.setHint(Component.literal(modalMode == ModalMode.ADD_CUSTOM_TAG
                    ? "Enter custom tag name..." : ""));
            ctx.renderWidget(modalField, mouseX, mouseY, delta);

            addModalBtn(ctx, mx + mw - 134, my + mh - 28, 58, 18, "Confirm", true, mouseX, mouseY,
                    this::confirmModal);
            addModalBtn(ctx, mx + mw - 68, my + mh - 28, 58, 18, "Cancel", false, mouseX, mouseY,
                    this::closeModal);
        } else if (modalMode == ModalMode.LOAD_LAYOUT) {
            int ly = my + 28;
            if (modalListItems.isEmpty()) {
                ctx.drawString(font, "No saved layouts in mapart_layouts/", mx + 10, ly + 8, 0xFF94A3B8, false);
            } else {
                int maxShow = Math.min(7, modalListItems.size());
                for (int i = 0; i < maxShow; ++i) {
                    String name = modalListItems.get(i);
                    addModalBtn(ctx, mx + 10, ly, mw - 62, 18, name, false, mouseX, mouseY,
                            () -> loadLayoutByName(name));
                    addModalBtn(ctx, mx + mw - 48, ly, 38, 18, "Del", false, mouseX, mouseY, () -> {
                        MapStudioRenderUtils.deleteLayout(name);
                        modalListItems = MapStudioRenderUtils.listSavedLayouts();
                    });
                    ly += 21;
                }
            }
            addModalBtn(ctx, mx + mw - 68, my + mh - 26, 58, 18, "Close", false, mouseX, mouseY, this::closeModal);
        } else if (modalMode == ModalMode.COMPARE_GROUP) {
            renderCompareModalBody(ctx, mx, my, mw, mh, mouseX, mouseY);
        } else if (modalMode == ModalMode.SHARE_CHAT) {
            renderShareChatModalBody(ctx, mx, my, mw, mh, mouseX, mouseY, delta);
        }
    }

    private void renderEntryContextMenu(CompatGraphics ctx, int mouseX, int mouseY) {
        contextMenuButtons.clear();
        if (entryContextMenu == null || (entryContextMenu.entry() == null && entryContextMenu.group() == null))
            return;
        StudioMapEntry entry = entryContextMenu.entry();
        GroupInfo group = entryContextMenu.group();

        int mw = 152;
        int rowH = 18;
        int mh = 18 + (rowH * 4) + 6;
        int mx = Math.min(entryContextMenu.x(), Math.max(4, width - mw - 4));
        int my = Math.min(entryContextMenu.y(), Math.max(4, height - mh - 4));

        ctx.fill(mx - 1, my - 1, mx + mw + 1, my + mh + 1, 0xFF38BDF8);
        ctx.fill(mx, my, mx + mw, my + mh, 0xFF131722);

        String header = group != null ? ("Group: " + group.name()) : entry.getPrimaryName();
        ctx.fill(mx, my, mx + mw, my + 16, 0xFF1E2433);
        ctx.drawString(font, font.plainSubstrByWidth(header, mw - 10), mx + 5, my + 4, 0xFFF1F5F9, false);

        int tagsRowY = my + 18;
        int shareRowY = tagsRowY + rowH;
        int locateRowY = shareRowY + rowH;
        int deleteRowY = locateRowY + rowH;

        boolean overTagsRow = mouseX >= mx && mouseX <= mx + mw + 6 && mouseY >= tagsRowY && mouseY < tagsRowY + rowH;
        boolean overOtherMainRow = mouseX >= mx && mouseX <= mx + mw && mouseY >= shareRowY && mouseY < my + mh;

        List<String> availableTags = MapTagManager.getAllAvailableTags();
        int subW = 132;
        int subH = (availableTags.size() + 1) * rowH + 8;
        int subX = (mx + mw + subW + 4 <= width) ? (mx + mw) : Math.max(4, mx - subW);
        int subY = Math.min(tagsRowY, Math.max(4, height - subH - 4));
        boolean overSubmenu = tagsSubmenuOpen && mouseX >= subX - 6 && mouseX <= subX + subW + 2
                && mouseY >= subY - 2 && mouseY <= subY + subH + 2;

        if (overTagsRow || overSubmenu) {
            tagsSubmenuOpen = true;
        } else if (overOtherMainRow || mouseX < Math.min(mx, subX) - 10 || mouseX > Math.max(mx + mw, subX + subW) + 10
                || mouseY < Math.min(my, subY) - 10 || mouseY > Math.max(my + mh, subY + subH) + 10) {
            tagsSubmenuOpen = false;
        }


        ctx.fill(mx + 3, tagsRowY, mx + mw - 3, tagsRowY + rowH - 1,
                (overTagsRow || tagsSubmenuOpen) ? 0xFF2C364D : 0xFF1C2230);
        ctx.drawString(font, "Tags", mx + 8, tagsRowY + 5,
                (overTagsRow || tagsSubmenuOpen) ? 0xFFFFFFFF : 0xFFE2E8F0, false);
        ctx.drawString(font, ">", mx + mw - 12, tagsRowY + 5,
                (overTagsRow || tagsSubmenuOpen) ? 0xFF38BDF8 : 0xFF94A3B8, false);
        contextMenuButtons.add(new TopBtn(mx + 3, tagsRowY, mw - 6, rowH - 1, "Tags", false, false,
                () -> tagsSubmenuOpen = !tagsSubmenuOpen, null));


        addCtxBtn(ctx, mx + 3, shareRowY, mw - 6, rowH - 1, "Share in PlumbillerChat...", 0xFF38BDF8, 0xFF1C2230,
                mouseX, mouseY, () -> {
                    entryContextMenu = null;
                    tagsSubmenuOpen = false;
                    if (group != null) {
                        openShareChatModalForGroup(group);
                    } else {
                        openShareChatModal(entry);
                    }
                });


        addCtxBtn(ctx, mx + 3, locateRowY, mw - 6, rowH - 1, "Locate in World", 0xFF4ADE80, 0xFF1C2230,
                mouseX, mouseY, () -> {
                    entryContextMenu = null;
                    tagsSubmenuOpen = false;
                    saveToSession();
                    LocateResult res = group != null
                            ? MapLocateManager.locateGroupInWorld(minecraft, group.name(), group.uuids())
                            : MapLocateManager.locateInWorld(minecraft, entry);
                    if (!res.located()) {
                        onShowToast(res.message());
                    }
                });


        addCtxBtn(ctx, mx + 3, deleteRowY, mw - 6, rowH - 1, "Delete from Memory", 0xFFF87171, 0xFF1C2230,
                mouseX, mouseY, () -> {
                    entryContextMenu = null;
                    tagsSubmenuOpen = false;
                    if (group != null) {
                        deleteGroupEntriesFromMemory(group);
                    } else {
                        deleteEntryFromMemory(entry);
                    }
                });


        if (tagsSubmenuOpen) {
            ctx.fill(subX - 1, subY - 1, subX + subW + 1, subY + subH + 1, 0xFF38BDF8);
            ctx.fill(subX, subY, subX + subW, subY + subH, 0xFF131722);
            int sy = subY + 4;
            for (String tag : availableTags) {
                String statePrefix;
                boolean active;
                if (group != null) {
                    int hasCount = 0;
                    for (UUID u : group.uuids()) {
                        if (MapTagManager.hasTag(u, tag))
                            hasCount++;
                    }
                    active = !group.uuids().isEmpty() && hasCount == group.uuids().size();
                    statePrefix = active ? "[✓] " : (hasCount > 0 ? "[~] " : "[  ] ");
                } else {
                    active = MapTagManager.hasTag(entry.colorsId, tag);
                    statePrefix = active ? "[✓] " : "[  ] ";
                }
                int accent = MapTagManager.getTagAccentColor(tag);
                int bg = active ? MapTagManager.getTagBgColor(tag) : 0xFF1C2230;
                addCtxBtn(ctx, subX + 3, sy, subW - 6, rowH - 1, statePrefix + tag,
                        active ? accent : 0xFFCBD5E1, bg, mouseX, mouseY, () -> {
                            if (group != null) {
                                onToggleTagForGroup(group, tag);
                            } else {
                                onToggleTag(entry, tag);
                            }
                        });
                sy += rowH;
            }
            ctx.fill(subX + 4, sy + 1, subX + subW - 4, sy + 2, 0xFF2B3447);
            sy += 4;
            addCtxBtn(ctx, subX + 3, sy, subW - 6, rowH - 1, "+ Add Tag...", 0xFFFACC15, 0xFF1C2230,
                    mouseX, mouseY, () -> {
                        entryContextMenu = null;
                        tagsSubmenuOpen = false;
                        openAddCustomTagModal(entry, group);
                    });
        }
    }

    private void addCtxBtn(CompatGraphics ctx, int bx, int by, int bw, int bh, String label, int textCol, int bgCol,
            int mx, int my, Runnable action) {
        boolean hov = mx >= bx && mx < bx + bw && my >= by && my < by + bh;
        ctx.fill(bx, by, bx + bw, by + bh, hov ? 0xFF2C364D : bgCol);
        ctx.drawString(font, font.plainSubstrByWidth(label, bw - 8), bx + 5, by + 4,
                hov ? 0xFFFFFFFF : textCol, false);
        contextMenuButtons.add(new TopBtn(bx, by, bw, bh, label, false, false, action, null));
    }

    private void renderShareChatModalBody(CompatGraphics ctx, int mx, int my, int mw, int mh, int mouseX, int mouseY,
            float delta) {
        if (!PlumbillerChatManager.isConfigured()) {
            ctx.drawString(font, "PlumbillerChat is not configured yet.", mx + 10, my + 34, 0xFFFACC15, false);
            ctx.drawString(font, "Enable PlumbillerChat or run /pchat to set up E2EE.", mx + 10, my + 48,
                    0xFF94A3B8, false);
            addModalBtn(ctx, mx + mw - 68, my + mh - 26, 58, 18, "Close", false, mouseX, mouseY, this::closeModal);
            return;
        }

        int cy = my + 26;
        ctx.drawString(font, "What to share:", mx + 10, cy, 0xFF94A3B8, false);
        cy += 12;
        int sx = mx + 10;
        for (int i = 0; i < shareScopeOptions.size(); ++i) {
            ShareScopeOption opt = shareScopeOptions.get(i);
            int bw = Math.min(mw - 20, Math.max(64, font.width(opt.label()) + 12));
            if (sx + bw > mx + mw - 10) {
                sx = mx + 10;
                cy += 20;
            }
            final int idx = i;
            addModalBtn(ctx, sx, cy, bw, 17, opt.label(), i == selectedShareScopeIdx, mouseX, mouseY,
                    () -> selectedShareScopeIdx = idx);
            sx += bw + 4;
        }
        cy += 22;

        ctx.drawString(font, "Optional message:", mx + 10, cy, 0xFF94A3B8, false);
        cy += 11;
        modalField.setPosition(mx + 10, cy);
        modalField.setWidth(mw - 20);
        modalField.setHint(Component.literal("Add a note (optional)..."));
        ctx.renderWidget(modalField, mouseX, mouseY, delta);
        cy += 23;

        ctx.drawString(font, "Select friend or group chat to send:", mx + 10, cy, 0xFF94A3B8, false);
        cy += 12;

        int listBottom = my + mh - 32;
        int rowH = 22;
        if (shareChatsList.isEmpty()) {
            ctx.drawString(font, "No PlumbillerChat friends/groups found yet.", mx + 10, cy + 8, 0xFF64748B,
                    false);
        } else {
            int maxRows = Math.max(1, (listBottom - cy) / rowH);
            int maxOff = Math.max(0, shareChatsList.size() - maxRows);
            shareChatScrollOffset = Math.clamp(shareChatScrollOffset, 0, maxOff);
            for (int i = shareChatScrollOffset; i < Math.min(shareChatsList.size(), shareChatScrollOffset + maxRows); ++i) {
                ChatStorage.StoredChat chat = shareChatsList.get(i);
                String prefix = "GROUP".equalsIgnoreCase(chat.chatType) ? "# " : "@ ";
                String chatTitle = prefix + (chat.title != null ? chat.title : "Chat");
                addModalBtn(ctx, mx + 10, cy, mw - 76, 19, chatTitle, false, mouseX, mouseY,
                        () -> executeShareToChat(chat));
                addModalBtn(ctx, mx + mw - 62, cy, 52, 19, "Send", true, mouseX, mouseY,
                        () -> executeShareToChat(chat));
                cy += rowH;
            }
        }
        addModalBtn(ctx, mx + mw - 68, my + mh - 26, 58, 18, "Cancel", false, mouseX, mouseY, this::closeModal);
    }

    private void renderCompareModalBody(CompatGraphics ctx, int mx, int my, int mw, int mh, int mouseX, int mouseY) {
        String activeName = MapGroupUtils.getCurrentGroupName();
        HashSet<UUID> activeSet = MapGroupUtils.getCurrentGroup();
        byte[] targetBytes = MapGroupUtils.loadGroupBytes(compareTargetGroup);
        HashSet<UUID> targetSet = targetBytes == null ? new HashSet<>()
                : (targetBytes.length == 0 ? new HashSet<>() : MapGroupUtils.decodeGroupBytes(targetBytes));
        if (targetSet == null)
            targetSet = new HashSet<>();

        int ly = my + 28;
        if (activeSet == null || activeName == null) {
            ctx.drawString(font, "Activate another group first to compare against.", mx + 10, ly + 6, 0xFFF59E0B,
                    false);
            addModalBtn(ctx, mx + mw - 68, my + mh - 26, 58, 18, "Close", false, mouseX, mouseY, this::closeModal);
            return;
        }

        Set<UUID> shared = new HashSet<>(activeSet);
        shared.retainAll(targetSet);
        Set<UUID> onlyActive = new HashSet<>(activeSet);
        onlyActive.removeAll(targetSet);
        Set<UUID> onlyTarget = new HashSet<>(targetSet);
        onlyTarget.removeAll(activeSet);

        ctx.drawString(font, "Active: " + activeName + " (" + activeSet.size() + ")", mx + 10, ly, 0xFF38BDF8,
                false);
        ly += 13;
        ctx.drawString(font, "Target: " + compareTargetGroup + " (" + targetSet.size() + ")", mx + 10, ly,
                0xFFE2E8F0, false);
        ly += 16;
        ctx.drawString(font, "Shared: " + shared.size(), mx + 10, ly, 0xFF4ADE80, false);
        ly += 13;
        ctx.drawString(font, "Only in " + activeName + ": " + onlyActive.size(), mx + 10, ly, 0xFFFACC15, false);
        ly += 13;
        ctx.drawString(font, "Only in " + compareTargetGroup + ": " + onlyTarget.size(), mx + 10, ly, 0xFFF97316,
                false);
        ly += 22;

        addModalBtn(ctx, mx + 10, ly, mw - 20, 18, "Load 'Only in " + compareTargetGroup + "' to Grid", false,
                mouseX, mouseY, () -> {
                    loadUuidSetToCanvas(onlyTarget);
                    closeModal();
                });
        ly += 22;
        addModalBtn(ctx, mx + 10, ly, mw - 20, 18, "Load 'Shared' to Grid", false, mouseX, mouseY, () -> {
            loadUuidSetToCanvas(shared);
            closeModal();
        });
        addModalBtn(ctx, mx + mw - 68, my + mh - 26, 58, 18, "Close", false, mouseX, mouseY, this::closeModal);
    }

    private void addModalBtn(CompatGraphics ctx, int bx, int by, int bw, int bh, String label, boolean accent,
            int mx, int my, Runnable action) {
        boolean hov = mx >= bx && mx < bx + bw && my >= by && my < by + bh;
        ctx.fill(bx, by, bx + bw, by + bh, accent ? (hov ? 0xFF0369A1 : 0xFF0284C7) : (hov ? 0xFF2B3347 : 0xFF232836));
        MapStudioRenderUtils.drawBorder(ctx, bx, by, bx + bw, by + bh, accent ? 0xFF38BDF8 : 0xFF475569, 1);
        int tw = font.width(label);
        ctx.drawString(font, label, bx + (bw - tw) / 2, by + 5, 0xFFF8FAFC, false);
        modalButtons.add(new TopBtn(bx, by, bw, bh, label, false, accent, action, null));
    }

    private void pollPointerEvents(double mouseX, double mouseY) {
        if (minecraft == null || minecraft.getWindow() == null)
            return;
        if (prevMouseX < 0) {
            prevMouseX = mouseX;
            prevMouseY = mouseY;
        }
        double dx = mouseX - prevMouseX;
        double dy = mouseY - prevMouseY;

        for (int button = 0; button < 3; ++button) {
            boolean down = MultiVersionCompat.isMouseButtonDown(button);
            if (down && !prevMouseDown[button]) {
                handleMouseDown(mouseX, mouseY, button);
            } else if (down && prevMouseDown[button] && (dx != 0.0 || dy != 0.0)) {
                handleMouseDrag(mouseX, mouseY, button, dx, dy);
            } else if (!down && prevMouseDown[button]) {
                handleMouseUp(mouseX, mouseY, button);
            }
            prevMouseDown[button] = down;
        }
        prevMouseX = mouseX;
        prevMouseY = mouseY;
    }

    private void handleMouseDown(double mouseX, double mouseY, int button) {
        if (modalMode == ModalMode.NONE && entryContextMenu != null) {
            if (button == 0) {
                for (TopBtn btn : contextMenuButtons) {
                    if (btn.contains(mouseX, mouseY)) {
                        btn.action().run();
                        return;
                    }
                }
            }
            entryContextMenu = null;
        }

        if (modalMode != ModalMode.NONE) {
            for (TopBtn btn : modalButtons) {
                if (btn.contains(mouseX, mouseY) && button == 0) {
                    btn.action().run();
                    return;
                }
            }
            if (modalField != null && modalField.visible) {
                boolean over = modalField.isMouseOver(mouseX, mouseY);
                modalField.setFocused(over);
                setFocused(over ? modalField : null);
            }
            if (modalMode == ModalMode.ASK_ARRANGE_DIMENSIONS && autoWField != null && autoHField != null) {
                boolean overW = autoWField.isMouseOver(mouseX, mouseY);
                boolean overH = autoHField.isMouseOver(mouseX, mouseY);
                autoWField.setFocused(overW);
                autoHField.setFocused(overH);
                if (overW)
                    setFocused(autoWField);
                else if (overH)
                    setFocused(autoHField);
                else
                    setFocused(null);
            }
            return;
        }

        if (widthField != null && widthField.visible && heightField != null && heightField.visible) {
            boolean overW = widthField.isMouseOver(mouseX, mouseY);
            boolean overH = heightField.isMouseOver(mouseX, mouseY);
            if (overW || overH) {
                commitGridSizeFields();
                widthField.setFocused(overW);
                heightField.setFocused(overH);
                if (searchField != null)
                    searchField.setFocused(false);
                return;
            }
            if (widthField.isFocused() || heightField.isFocused()) {
                commitGridSizeFields();
                widthField.setFocused(false);
                heightField.setFocused(false);
                setFocused(null);
            }
        }

        if (browserOpen && browser.currentTab == Tab.MAPS && searchField != null && searchField.visible) {
            boolean overSearch = searchField.isMouseOver(mouseX, mouseY);
            searchField.setFocused(overSearch);
            if (overSearch) {
                return;
            }
        }

        if (openDropdownKey != null) {
            if (button == 0) {
                for (DropdownItemHit hit : openDropdownHits) {
                    if (hit.contains(mouseX, mouseY)) {
                        if (hit.tool().isEnabled(studioContext)) {
                            hit.tool().execute(studioContext);
                        }
                        openDropdownKey = null;
                        return;
                    }
                }
            }
            if (mouseY >= topBarH) {
                openDropdownKey = null;
                return;
            }
        }

        if (button == 0 && mouseY < topBarH) {
            for (TopBtn btn : topButtons) {
                if (btn.contains(mouseX, mouseY)) {
                    btn.action().run();
                    return;
                }
            }
            return;
        }

        boolean ctrl = isControlDown();
        boolean shift = isShiftDown();
        boolean alt = isAltDown();
        boolean space = isSpaceDown();

        if (browserOpen && browser.mouseClicked(mouseX, mouseY, button, ctrl, shift)) {
            return;
        }
        if (inspectorOpen && inspector.mouseClicked(mouseX, mouseY, button)) {
            return;
        }
        canvas.mouseClicked(mouseX, mouseY, button, space, alt, shift);
    }

    private void handleMouseDrag(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (modalMode != ModalMode.NONE || draggingEntry != null)
            return;
        if (browserOpen && browser.mouseDragged(mouseX, mouseY, button))
            return;
        canvas.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    private void handleMouseUp(double mouseX, double mouseY, int button) {
        if (browserOpen)
            browser.mouseReleased();
        canvas.mouseReleased(mouseX, mouseY, draggingEntry);
        draggingEntry = null;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (modalMode == ModalMode.SHARE_CHAT) {
            shareChatScrollOffset += verticalAmount > 0 ? -1 : 1;
            return true;
        }
        if (modalMode != ModalMode.NONE)
            return true;
        if (browserOpen && browser.mouseScrolled(mouseX, mouseY, verticalAmount))
            return true;
        if (inspectorOpen && inspector.mouseScrolled(mouseX, mouseY, verticalAmount))
            return true;
        if (canvas.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount, isShiftDown(), isAltDown()))
            return true;
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    private boolean handleCompatKey(int keyCode, int modifiers, KeyAction action) {
        if (minecraft == null || MultiVersionCompat.getScreen(minecraft) != this)
            return false;
        if (action != KeyAction.Press && action != KeyAction.Repeat)
            return false;

        if (modalMode != ModalMode.NONE) {
            if (keyCode == InputConstants.KEY_ESCAPE) {
                closeModal();
                return true;
            }
            if (modalMode == ModalMode.ASK_ARRANGE_DIMENSIONS && keyCode == InputConstants.KEY_TAB
                    && autoWField != null && autoHField != null) {
                boolean wWas = autoWField.isFocused();
                autoWField.setFocused(!wWas);
                autoHField.setFocused(wWas);
                setFocused(wWas ? autoHField : autoWField);
                return true;
            }
            if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) {
                if (modalMode == ModalMode.ASK_ARRANGE_DIMENSIONS) {
                    String ws = autoWField != null ? autoWField.getValue().trim() : "";
                    String hs = autoHField != null ? autoHField.getValue().trim() : "";
                    if (ws.isEmpty() && hs.isEmpty()) {
                        launchPixelAutoArrange(null, null);
                    } else {
                        submitKnownArrangeDims();
                    }
                    return true;
                }
                if (modalMode == ModalMode.CONFIRM_AUTO_ARRANGE) {
                    confirmAutoArrange();
                    return true;
                }
                if (modalMode == ModalMode.CREATE_GROUP || modalMode == ModalMode.SAVE_LAYOUT
                        || modalMode == ModalMode.EXPORT_PNG || modalMode == ModalMode.ADD_CUSTOM_TAG) {
                    confirmModal();
                    return true;
                }
            }
            return false;
        }

        if ((widthField != null && widthField.isFocused()) || (heightField != null && heightField.isFocused())) {
            if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) {
                commitGridSizeFields();
                if (widthField != null)
                    widthField.setFocused(false);
                if (heightField != null)
                    heightField.setFocused(false);
                setFocused(null);
                return true;
            }
            if (keyCode == InputConstants.KEY_TAB) {
                boolean wWas = widthField != null && widthField.isFocused();
                commitGridSizeFields();
                if (widthField != null)
                    widthField.setFocused(!wWas);
                if (heightField != null)
                    heightField.setFocused(wWas);
                setFocused(wWas ? heightField : widthField);
                return true;
            }
            if (keyCode == InputConstants.KEY_ESCAPE) {
                if (widthField != null) {
                    widthField.setValue(String.valueOf(canvas.gridW));
                    widthField.setFocused(false);
                }
                if (heightField != null) {
                    heightField.setValue(String.valueOf(canvas.gridH));
                    heightField.setFocused(false);
                }
                setFocused(null);
                return true;
            }
            return false;
        }

        if (searchField != null && searchField.isFocused()) {
            if (keyCode == InputConstants.KEY_ESCAPE) {
                searchField.setFocused(false);
                return true;
            }
            return false;
        }

        boolean ctrl = (modifiers & InputConstants.MOD_CONTROL) != 0 || isControlDown();
        boolean shift = (modifiers & InputConstants.MOD_SHIFT) != 0 || isShiftDown();
        if (ctrl && keyCode == InputConstants.KEY_Z) {
            canvas.undo();
            return true;
        }
        if (ctrl && (keyCode == InputConstants.KEY_Y || (keyCode == InputConstants.KEY_Z && shift))) {
            canvas.redo();
            return true;
        }
        if (ctrl && keyCode == InputConstants.KEY_C) {
            canvas.copySelection();
            return true;
        }
        if (ctrl && keyCode == InputConstants.KEY_V) {
            canvas.pasteSelection();
            return true;
        }
        if (ctrl && keyCode == InputConstants.KEY_A && browserOpen && browser.currentTab == Tab.MAPS) {
            browser.selectAllFiltered();
            return true;
        }
        if (ctrl && keyCode == InputConstants.KEY_F && browserOpen && browser.currentTab == Tab.MAPS
                && searchField != null) {
            searchField.setFocused(true);
            return true;
        }

        switch (keyCode) {
            case InputConstants.KEY_P -> canvas.currentTool = Tool.PLACE;
            case InputConstants.KEY_H -> canvas.currentTool = Tool.PAN;
            case InputConstants.KEY_V -> canvas.currentTool = Tool.MOVE;
            case InputConstants.KEY_S -> canvas.currentTool = Tool.SWAP;
            case InputConstants.KEY_I -> canvas.currentTool = Tool.PICK;
            case InputConstants.KEY_E -> canvas.currentTool = Tool.CLEAR;
            case InputConstants.KEY_R -> {
                if (canvas.currentTool == Tool.ROTATE || canvas.selectedCol >= 0 || canvas.getHoverCol() >= 0) {
                    canvas.rotateSelectedOrHovered();
                } else {
                    canvas.currentTool = Tool.ROTATE;
                }
            }
            case InputConstants.KEY_A -> runAutoArrangeAction();
            case InputConstants.KEY_0 -> canvas.fitToViewport();
            case InputConstants.KEY_DELETE, InputConstants.KEY_BACKSPACE -> canvas.deleteSelection();
            case InputConstants.KEY_UP -> {
                if (canvas.hasActiveMoveSelection() && !isAltDown())
                    canvas.shiftSelectionBox(0, -1);
                else
                    canvas.panBy(0, 48);
            }
            case InputConstants.KEY_DOWN -> {
                if (canvas.hasActiveMoveSelection() && !isAltDown())
                    canvas.shiftSelectionBox(0, 1);
                else
                    canvas.panBy(0, -48);
            }
            case InputConstants.KEY_LEFT -> {
                if (canvas.hasActiveMoveSelection() && !isAltDown())
                    canvas.shiftSelectionBox(-1, 0);
                else
                    canvas.panBy(48, 0);
            }
            case InputConstants.KEY_RIGHT -> {
                if (canvas.hasActiveMoveSelection() && !isAltDown())
                    canvas.shiftSelectionBox(1, 0);
                else
                    canvas.panBy(-48, 0);
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private boolean isControlDown() {
        return MultiVersionCompat.isControlDown();
    }

    private boolean isShiftDown() {
        return MultiVersionCompat.isShiftDown();
    }

    private boolean isAltDown() {
        return MultiVersionCompat.isAltDown();
    }

    private boolean isSpaceDown() {
        return MultiVersionCompat.isKeyDown(InputConstants.KEY_SPACE);
    }

    private boolean isPlacerArmed() {
        return getActiveBlueprint() != null;
    }

    private StudioBlueprint getActiveBlueprint() {
        MapartHelper cfg = MapartHelper.get();
        return cfg == null ? null : cfg.getPlacementManager().getStudioBlueprint();
    }

    private void toggleWorldPlacer() {
        MapartHelper cfg = MapartHelper.get();
        if (cfg == null) {
            onShowToast("MapartHelper module not found.");
            return;
        }
        MapPlacementManager pm = cfg.getPlacementManager();
        if (pm.getStudioBlueprint() != null) {
            pm.clearStudioBlueprint();
            onShowToast("Disarmed Studio World Placer.");
            return;
        }
        if (canvas.countFilled() == 0) {
            onShowToast("Place maps on the NxM grid before arming World Placer.");
            return;
        }
        if (!cfg.isActive()) {
            cfg.toggle();
        }
        String label = MapGroupUtils.getCurrentGroupName();
        StudioBlueprint bp = new StudioBlueprint(canvas.gridW, canvas.gridH, canvas.grid, label);
        if (pm.tryArmBlueprintWithWallCheck(minecraft, bp, false)) {
            onShowToast(bp.isAnchored()
                    ? "Armed & anchored " + bp.width() + "x" + bp.height() + " Studio Blueprint!"
                    : "Armed " + bp.width() + "x" + bp.height()
                            + " Studio Blueprint! Click 1 map frame on wall to verify size & anchor.");
        } else {
            onShowToast("Wall too small for " + bp.width() + "x" + bp.height() + " — check red area on wall!");
        }
    }

    private void runAutoArrangeAction() {
        List<StudioMapEntry> source = browser.getSelectedEntries();
        if (source.size() < 2) {
            source = canvas.getFilledEntriesInOrder();
        }
        if (source.isEmpty()) {
            onShowToast("Select maps in Browser (Ctrl+Click) or place maps on the grid first.");
            return;
        }
        startPixelAutoArrange(source);
    }

    private void startPixelAutoArrange(List<StudioMapEntry> entries) {
        if (entries == null || entries.isEmpty())
            return;
        pendingArrangeSource = new ArrayList<>(entries);
        if (pendingArrangeSource.size() == 1) {
            launchPixelAutoArrange(null, null);
            return;
        }
        if (autoWField != null) {
            autoWField.setValue("");
            autoWField.setFocused(true);
        }
        if (autoHField != null) {
            autoHField.setValue("");
            autoHField.setFocused(false);
        }
        modalMode = ModalMode.ASK_ARRANGE_DIMENSIONS;
        syncTextFieldVisibility();
        if (autoWField != null) {
            setFocused(autoWField);
        }
    }

    private boolean hasValidAutoDimFields() {
        return parsePositiveInt(autoWField) != null && parsePositiveInt(autoHField) != null;
    }

    private static Integer parsePositiveInt(EditBox field) {
        if (field == null)
            return null;
        String s = field.getValue().trim();
        if (s.isEmpty())
            return null;
        try {
            int val = Integer.parseInt(s);
            return val >= 1 ? Math.min(val, CanvasViewport.MAX_GRID_DIM) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void submitKnownArrangeDims() {
        Integer kw = parsePositiveInt(autoWField);
        Integer kh = parsePositiveInt(autoHField);
        if (kw == null || kh == null) {
            onShowToast("Enter valid Width & Height (1-" + CanvasViewport.MAX_GRID_DIM
                    + "), or click Auto-Detect.");
            return;
        }
        launchPixelAutoArrange(kw, kh);
    }

    private void launchPixelAutoArrange(Integer knownW, Integer knownH) {
        List<StudioMapEntry> snapshot = new ArrayList<>(pendingArrangeSource);
        if (snapshot.isEmpty()) {
            closeModal();
            return;
        }
        lastArrangeUsedFixedDims = knownW != null && knownH != null;
        String dimHint = lastArrangeUsedFixedDims ? (knownW + "x" + knownH) : "auto dimensions";
        closeModal();
        onShowToast("Analyzing " + snapshot.size() + " map(s) for " + dimHint + "...");
        pendingArrangeFuture = CompletableFuture.supplyAsync(
                () -> MapGridAutoArranger.solveByPixelContinuity(snapshot, knownW, knownH));
    }

    private void confirmAutoArrange() {
        if (pendingArrangeResult != null) {
            ArrangeResult res = pendingArrangeResult;
            canvas.applyArrangedGrid(res.width(), res.height(), res.grid());
            activeBrushEntry = null;
            onShowToast("Applied " + res.summary());
        }
        closeModal();
    }

    private void runAutoOrientAction() {
        if (catalog == null || canvas.countFilled() == 0)
            return;
        canvas.getHistory().pushBeforeEdit(canvas.gridW, canvas.gridH, canvas.grid);
        int changed = MapGridAutoArranger.autoOrientRotations(canvas.gridW, canvas.gridH, canvas.grid, catalog.byUuid);
        onShowToast(changed > 0 ? "Rotated " + changed + " tile(s) for better edge continuity."
                : "All tile rotations already optimal.");
    }

    private List<StudioMapEntry> getCanvasOrBrowserSelection() {
        List<StudioMapEntry> fromCanvas = canvas.getFilledEntriesInOrder();
        return !fromCanvas.isEmpty() ? fromCanvas : browser.getSelectedEntries();
    }

    private void createGroupOfUnhungCanvasMaps() {
        List<StudioMapEntry> unhung = canvas.getFilledEntriesInOrder().stream()
                .filter(e -> !e.isPlacedInWorld())
                .distinct()
                .toList();
        if (unhung.isEmpty()) {
            onShowToast("All maps on the canvas are already hung nearby (or canvas is empty).");
            return;
        }
        openCreateGroupModal(unhung);
    }

    private void openCreateGroupModal(List<StudioMapEntry> entries) {
        if (entries.isEmpty()) {
            onShowToast("No maps selected or on canvas to group.");
            return;
        }
        modalPendingEntries = entries;
        modalMode = ModalMode.CREATE_GROUP;
        String suggestion = MapStudioRenderUtils.sanitizeFileName(entries.getFirst().getPrimaryName());
        modalField.setValue(suggestion);
        modalField.setFocused(true);
    }

    private void openSaveLayoutModal() {
        modalMode = ModalMode.SAVE_LAYOUT;
        String suggestion = MapGroupUtils.getCurrentGroupName();
        modalField.setValue(suggestion != null ? suggestion : ("layout_" + canvas.gridW + "x" + canvas.gridH));
        modalField.setFocused(true);
    }

    private void openLoadLayoutModal() {
        modalListItems = MapStudioRenderUtils.listSavedLayouts();
        modalMode = ModalMode.LOAD_LAYOUT;
    }

    private void openExportPngModal() {
        if (canvas.countFilled() == 0) {
            onShowToast("Canvas is empty.");
            return;
        }
        modalMode = ModalMode.EXPORT_PNG;
        String base = MapGroupUtils.getCurrentGroupName();
        if (base == null && inspectedEntry != null)
            base = inspectedEntry.getPrimaryName();
        modalField.setValue(MapStudioRenderUtils.sanitizeFileName(base != null ? base : "studio_" + canvas.gridW + "x" + canvas.gridH));
        modalField.setFocused(true);
    }

    private void confirmModal() {
        String input = modalField.getValue().trim();
        if (input.isEmpty()) {
            onShowToast("Enter a valid name.");
            return;
        }
        switch (modalMode) {
            case CREATE_GROUP -> {
                Set<UUID> set = new LinkedHashSet<>();
                for (StudioMapEntry e : modalPendingEntries) {
                    set.add(e.colorsId);
                }
                if (MapGroupUtils.saveGroupBytes(input, MapGroupUtils.encodeGroupSet(set))) {
                    MapGroupUtils.setCurrentGroup(new HashSet<>(set), input);
                    MapStateTracker.invalidateHighlightCaches();
                    if (canvas.countFilled() > 0 && browser.getSelectedEntries().isEmpty()) {
                        try {
                            MapStudioRenderUtils.saveLayout(input, canvas.gridW, canvas.gridH, canvas.grid, input);
                        } catch (Exception ignored) {
                        }
                    }
                    refreshCatalog();
                    onShowToast("Created & activated group '" + input + "' (" + set.size() + " maps)");
                } else {
                    onShowToast("Failed to save group '" + input + "'");
                }
            }
            case SAVE_LAYOUT -> {
                try {
                    Path out = MapStudioRenderUtils.saveLayout(input, canvas.gridW, canvas.gridH, canvas.grid,
                            MapGroupUtils.getCurrentGroupName());
                    onShowToast("Saved layout: " + out.getFileName());
                } catch (Exception e) {
                    onShowToast("Failed to save layout: " + e.getMessage());
                }
            }
            case EXPORT_PNG -> {
                try {
                    Path out = MapStudioRenderUtils.exportGridPng(input, canvas.gridW, canvas.gridH,
                            canvas.grid, catalog.byUuid);
                    onShowToast("Exported PNG: " + out.getFileName());
                } catch (Exception e) {
                    onShowToast("PNG export failed: " + e.getMessage());
                }
            }
            case ADD_CUSTOM_TAG -> {
                String tag = MapTagManager.registerCustomTag(input);
                if (tag != null) {
                    if (pendingCustomTagGroup != null) {
                        MapTagManager.applyTagToGroup(pendingCustomTagGroup.uuids(), tag);
                        onShowToast("Added tag '" + tag + "' to group '" + pendingCustomTagGroup.name() + "'");
                    } else if (pendingCustomTagEntry != null) {
                        if (!MapTagManager.hasTag(pendingCustomTagEntry.colorsId, tag)) {
                            MapTagManager.toggleTag(pendingCustomTagEntry.colorsId, tag);
                        }
                        onShowToast("Added tag '" + tag + "' to " + pendingCustomTagEntry.getPrimaryName());
                    }
                    browser.rebuildFiltered();
                }
                pendingCustomTagEntry = null;
                pendingCustomTagGroup = null;
            }
            default -> {
            }
        }
        closeModal();
    }

    private void loadLayoutByName(String name) {
        try {
            StudioLayoutDto dto = MapStudioRenderUtils.loadLayout(name);
            if (dto == null) {
                onShowToast("Layout not found.");
                return;
            }
            int w = Math.clamp(dto.width, 1, CanvasViewport.MAX_GRID_DIM);
            int h = Math.clamp(dto.height, 1, CanvasViewport.MAX_GRID_DIM);
            GridCell[][] loaded = new GridCell[h][w];
            for (LayoutCellDto lc : dto.cells) {
                if (lc.col >= 0 && lc.col < w && lc.row >= 0 && lc.row < h && lc.uuid != null) {
                    loaded[lc.row][lc.col] = new GridCell(UUID.fromString(lc.uuid), lc.rotSteps, lc.hintName,
                            lc.hintMapId);
                }
            }
            canvas.applyArrangedGrid(w, h, loaded);
            activeBrushEntry = null;
            if (dto.linkedGroup != null && !dto.linkedGroup.isBlank()) {
                onActivateGroup(dto.linkedGroup);
            }
            onShowToast("Loaded layout '" + name + "' (" + w + "x" + h + ")");
        } catch (Exception e) {
            onShowToast("Failed loading layout: " + e.getMessage());
        }
        closeModal();
    }

    private void loadUuidSetToCanvas(Set<UUID> uuids) {
        if (catalog == null || uuids.isEmpty())
            return;
        List<StudioMapEntry> resolved = new ArrayList<>();
        for (UUID id : uuids) {
            StudioMapEntry e = catalog.findEntryForGroupUuid(id);
            if (e != null)
                resolved.add(e);
        }
        if (resolved.isEmpty()) {
            onShowToast("None of those maps are currently loaded or in cache.");
            return;
        }
        onAutoFillFromEntries(resolved);
    }

    private void closeModal() {
        modalMode = ModalMode.NONE;
        modalPendingEntries = List.of();
        pendingArrangeSource = List.of();
        modalListItems = List.of();
        pendingArrangeResult = null;
        if (modalField != null)
            modalField.setFocused(false);
        if (autoWField != null)
            autoWField.setFocused(false);
        if (autoHField != null)
            autoHField.setFocused(false);
        setFocused(null);
    }


    @Override
    public void onSelectPrimaryEntry(StudioMapEntry entry, boolean equipPlaceTool) {
        inspectedEntry = entry;
        inspectedCol = -1;
        inspectedRow = -1;
        inspectedCell = null;
        if (entry != null) {
            activeBrushEntry = entry;
            inspector.setPreviewRot(0);
            if (equipPlaceTool && canvas.currentTool != Tool.MOVE && canvas.currentTool != Tool.SWAP) {
                canvas.currentTool = Tool.PLACE;
            }
        }
    }

    @Override
    public void onStartDragEntry(StudioMapEntry entry) {
        draggingEntry = entry;
    }

    @Override
    public void onAutoFillFromEntries(List<StudioMapEntry> entries) {
        if (entries == null || entries.isEmpty())
            return;
        startPixelAutoArrange(entries);
    }

    @Override
    public void onCreateGroupFromEntries(List<StudioMapEntry> entries) {
        openCreateGroupModal(entries);
    }

    @Override
    public void onAddEntriesToGroup(String groupName, List<StudioMapEntry> entries) {
        if (groupName == null || entries == null || entries.isEmpty())
            return;
        byte[] existing = MapGroupUtils.loadGroupBytes(groupName);
        HashSet<UUID> set = existing != null && existing.length > 0
                ? MapGroupUtils.decodeGroupBytes(existing)
                : new HashSet<>();
        if (set == null)
            set = new HashSet<>();
        int before = set.size();
        for (StudioMapEntry e : entries) {
            set.add(e.colorsId);
        }
        if (MapGroupUtils.saveGroupBytes(groupName, MapGroupUtils.encodeGroupSet(set))) {
            if (groupName.equals(MapGroupUtils.getCurrentGroupName())) {
                MapGroupUtils.setCurrentGroup(set, groupName);
                MapStateTracker.invalidateHighlightCaches();
            }
            refreshCatalog();
            onShowToast("Added " + (set.size() - before) + " map(s) to '" + groupName + "'");
        }
    }

    @Override
    public void onActivateGroup(String groupName) {
        if (groupName == null) {
            MapGroupUtils.setCurrentGroup(null, null);
            MapStateTracker.invalidateHighlightCaches();
            browser.rebuildFiltered();
            onShowToast("Cleared active .mapartgroup");
            return;
        }
        byte[] bytes = MapGroupUtils.loadGroupBytes(groupName);
        HashSet<UUID> set = bytes != null && bytes.length == 0 ? new HashSet<>() : MapGroupUtils.decodeGroupBytes(bytes);
        if (set == null) {
            onShowToast("Failed loading group '" + groupName + "'");
            return;
        }
        MapGroupUtils.setCurrentGroup(set, groupName);
        MapStateTracker.invalidateHighlightCaches();
        browser.rebuildFiltered();
        onShowToast("Activated group '" + groupName + "' (" + set.size() + " maps)");
    }

    @Override
    public void onLoadGroupToCanvas(GroupInfo group) {
        if (group == null)
            return;
        onActivateGroup(group.name());


        try {
            StudioLayoutDto dto = MapStudioRenderUtils.loadLayout(group.name());
            boolean groupMatchesDto = dto != null && dto.cells != null && !dto.cells.isEmpty()
                    && (dto.linkedGroup == null || dto.linkedGroup.isBlank()
                            || dto.linkedGroup.equalsIgnoreCase(group.name()));
            if (groupMatchesDto) {
                int w = Math.clamp(dto.width, 1, CanvasViewport.MAX_GRID_DIM);
                int h = Math.clamp(dto.height, 1, CanvasViewport.MAX_GRID_DIM);
                GridCell[][] loaded = new GridCell[h][w];
                Set<UUID> matchedInLayout = new HashSet<>();
                for (LayoutCellDto lc : dto.cells) {
                    if (lc.col >= 0 && lc.col < w && lc.row >= 0 && lc.row < h && lc.uuid != null) {
                        UUID id = UUID.fromString(lc.uuid);
                        StudioMapEntry resolved = catalog != null ? catalog.findEntryForGroupUuid(id) : null;
                        boolean inGroup = group.uuids().contains(id)
                                || (resolved != null && group.uuids().contains(resolved.colorsId));
                        if (!inGroup && MapGroupUtils.getUnlockedHandling() != MapGroupUtils.UnlockedMapHandling.UNIQUE) {
                            UUID toggled = new UUID(InvUtils.toggleLsb(id.getMostSignificantBits()),
                                    id.getLeastSignificantBits());
                            inGroup = group.uuids().contains(toggled);
                        }
                        if (inGroup) {
                            UUID targetId = resolved != null ? resolved.colorsId : id;
                            loaded[lc.row][lc.col] = new GridCell(targetId, lc.rotSteps, lc.hintName, lc.hintMapId);
                            matchedInLayout.add(targetId);
                        }
                    }
                }
                int minReq = group.resolved().isEmpty() ? 1 : Math.max(1, (int) Math.ceil(group.resolved().size() * 0.5));
                if (matchedInLayout.size() >= minReq) {
                    canvas.applyArrangedGrid(w, h, loaded);
                    activeBrushEntry = null;
                    onShowToast("Loaded saved " + w + "x" + h + " layout for '" + group.name() + "'");
                    return;
                }
            }
        } catch (Exception ignored) {
        }


        WallInfo matchingWall = findMatchingWallForGroup(group);
        if (matchingWall != null) {
            onImportWallToCanvas(matchingWall, false);
            try {
                MapStudioRenderUtils.saveLayout(group.name(), canvas.gridW, canvas.gridH, canvas.grid, group.name());
            } catch (Exception ignored) {
            }
            onShowToast("Matched wall layout (" + matchingWall.width() + "x" + matchingWall.height()
                    + ") for '" + group.name() + "'");
            return;
        }


        if (group.resolved().isEmpty()) {
            onShowToast("No loaded/cached maps resolved in group '" + group.name() + "'");
            return;
        }
        onAutoFillFromEntries(group.resolved());
    }

    private WallInfo findMatchingWallForGroup(GroupInfo group) {
        if (catalog == null || catalog.walls.isEmpty() || group.uuids().isEmpty())
            return null;
        WallInfo best = null;
        double bestScore = 0.0;
        for (WallInfo wall : catalog.walls) {
            int minC = wall.width(), maxC = -1, minR = wall.height(), maxR = -1;
            int matched = 0;
            for (int r = 0; r < wall.height(); ++r) {
                for (int c = 0; c < wall.width(); ++c) {
                    int idx = r * wall.width() + c;
                    if (idx >= wall.cells().size())
                        continue;
                    GridCell cell = wall.cells().get(idx);
                    if (cell != null && cell.colorsId() != null && group.uuids().contains(cell.colorsId())) {
                        matched++;
                        minC = Math.min(minC, c);
                        maxC = Math.max(maxC, c);
                        minR = Math.min(minR, r);
                        maxR = Math.max(maxR, r);
                    }
                }
            }
            if (matched < 2 || maxC < minC || maxR < minR)
                continue;
            int cw = maxC - minC + 1;
            int ch = maxR - minR + 1;
            int croppedFilled = 0;
            List<GridCell> croppedCells = new ArrayList<>(cw * ch);
            List<net.minecraft.core.BlockPos> croppedPos = new ArrayList<>(cw * ch);
            for (int r = minR; r <= maxR; ++r) {
                for (int c = minC; c <= maxC; ++c) {
                    int idx = r * wall.width() + c;
                    GridCell cell = idx < wall.cells().size() ? wall.cells().get(idx) : null;
                    boolean belongs = cell != null && cell.colorsId() != null && group.uuids().contains(cell.colorsId());
                    if (belongs) {
                        croppedFilled++;
                        croppedCells.add(cell);
                    } else {
                        croppedCells.add(null);
                    }
                    if (wall.positions() != null && idx < wall.positions().size()) {
                        croppedPos.add(wall.positions().get(idx));
                    }
                }
            }
            double groupCov = (double) croppedFilled / group.uuids().size();
            double subDensity = (double) croppedFilled / (cw * ch);
            if (groupCov >= 0.70 && subDensity >= 0.50 && (groupCov + subDensity) > bestScore) {
                bestScore = groupCov + subDensity;
                best = new WallInfo(wall.label(), wall.facing(), cw, ch, croppedPos, croppedCells);
            }
        }
        return best;
    }

    @Override
    public void onDeleteGroup(String groupName) {
        if (MapGroupUtils.deleteGroup(groupName)) {
            if (groupName.equals(browser.filterGroupName)) {
                browser.filterGroupName = null;
            }
            MapStateTracker.invalidateHighlightCaches();
            refreshCatalog();
            onShowToast("Deleted group '" + groupName + "'");
        }
    }

    @Override
    public void onCompareGroup(String groupName) {
        compareTargetGroup = groupName;
        modalMode = ModalMode.COMPARE_GROUP;
    }

    @Override
    public void onImportWallToCanvas(WallInfo wall, boolean diffOnly) {
        if (wall == null)
            return;
        if (diffOnly) {
            canvas.setDiffWall(wall);
            onShowToast("Wall Diff enabled against: " + wall.label());
            return;
        }
        GridCell[][] imported = new GridCell[wall.height()][wall.width()];
        for (int r = 0; r < wall.height(); ++r) {
            for (int c = 0; c < wall.width(); ++c) {
                int idx = r * wall.width() + c;
                if (idx < wall.cells().size()) {
                    imported[r][c] = wall.cells().get(idx);
                }
            }
        }
        canvas.applyArrangedGrid(wall.width(), wall.height(), imported);
        activeBrushEntry = null;
        onShowToast("Imported wall (" + wall.width() + "x" + wall.height() + ")");
    }

    @Override
    public void onSwitchServerCache(String serverKey) {
        selectedServerKey = serverKey;
        refreshCatalog();
        onShowToast("Switched cache browser to: " + serverKey);
    }

    @Override
    public StudioMapEntry getActiveBrushEntry() {
        return activeBrushEntry;
    }

    @Override
    public void onInspectCell(int col, int row, GridCell cell, StudioMapEntry entry, boolean setAsBrush) {
        inspectedCol = col;
        inspectedRow = row;
        inspectedCell = cell;
        inspectedEntry = entry;
        if (cell != null) {
            inspector.setPreviewRot(cell.rotSteps());
        }
        if (setAsBrush && entry != null) {
            activeBrushEntry = entry;
            canvas.currentTool = Tool.PLACE;
        }
    }

    @Override
    public void onCanvasChanged() {

        if (inspectedCol >= 0 && inspectedCol < canvas.gridW && inspectedRow >= 0 && inspectedRow < canvas.gridH) {
            inspectedCell = canvas.grid[inspectedRow][inspectedCol];
            if (inspectedCell != null) {
                inspector.setPreviewRot(inspectedCell.rotSteps());
            }
        }
    }

    @Override
    public void onToggleActiveGroupMembership(StudioMapEntry entry) {
        String activeName = MapGroupUtils.getCurrentGroupName();
        HashSet<UUID> cur = MapGroupUtils.getCurrentGroup();
        if (activeName == null || cur == null || entry == null)
            return;
        if (entry.isInActiveGroup()) {
            cur.remove(entry.colorsId);
            cur.remove(entry.toggledLockId);
        } else {
            cur.add(entry.colorsId);
        }
        MapGroupUtils.setCurrentGroup(cur, activeName);
        MapGroupUtils.saveGroupBytes(activeName, MapGroupUtils.encodeGroupSet(cur));
        MapStateTracker.invalidateHighlightCaches();
        refreshCatalog();
        onShowToast("Updated group '" + activeName + "' (" + cur.size() + " maps)");
    }

    @Override
    public void onSelectRelatedArtwork(StudioMapEntry entry) {
        if (catalog == null || entry == null)
            return;
        for (var cluster : catalog.clusters) {
            if (cluster.entries().stream().anyMatch(e -> e.colorsId.equals(entry.colorsId))) {
                browser.currentTab = Tab.MAPS;
                browser.selectEntries(cluster.entries());
                onShowToast("Selected " + cluster.entries().size() + " maps in '" + cluster.title() + "'");
                return;
            }
        }
        onShowToast("No related multi-map set detected for this map.");
    }

    @Override
    public void onExportSingleMap(StudioMapEntry entry, int rotSteps) {
        if (entry == null)
            return;
        try {
            Path out = MapStudioRenderUtils.exportSinglePng(entry.getPrimaryName(), entry, rotSteps);
            onShowToast("Exported: " + out.getFileName());
        } catch (Exception e) {
            onShowToast("Export failed: " + e.getMessage());
        }
    }

    @Override
    public void onShowToast(String message) {
        toastMessage = message;
        toastUntilMs = System.currentTimeMillis() + 3500L;
    }

    @Override
    public void onOpenEntryContextMenu(StudioMapEntry entry, int mx, int my) {
        if (entry == null)
            return;
        tagsSubmenuOpen = false;
        entryContextMenu = new EntryContextMenu(mx, my, entry, null);
    }

    @Override
    public void onOpenGroupContextMenu(GroupInfo group, int mx, int my) {
        if (group == null)
            return;
        tagsSubmenuOpen = false;
        entryContextMenu = new EntryContextMenu(mx, my, null, group);
    }

    @Override
    public void onToggleTag(StudioMapEntry entry, String tag) {
        if (entry == null || tag == null)
            return;
        boolean added = MapTagManager.toggleTag(entry.colorsId, tag);
        renderUtils.resetTextures();
        browser.rebuildFiltered();
        onShowToast((added ? "Added tag " : "Removed tag ") + tag + " on " + entry.getPrimaryName());
    }

    @Override
    public void onAddCustomTag(StudioMapEntry entry) {
        if (entry == null)
            return;
        openAddCustomTagModal(entry, null);
    }

    private void onToggleTagForGroup(GroupInfo group, String tag) {
        if (group == null || tag == null || group.uuids().isEmpty())
            return;
        boolean added = MapTagManager.toggleTagForGroup(group.uuids(), tag);
        renderUtils.resetTextures();
        browser.rebuildFiltered();
        onShowToast((added ? "Applied tag '" : "Removed tag '") + tag + "' across group '" + group.name() + "'");
    }

    private void openAddCustomTagModal(StudioMapEntry entry, GroupInfo group) {
        pendingCustomTagEntry = entry;
        pendingCustomTagGroup = group;
        modalMode = ModalMode.ADD_CUSTOM_TAG;
        if (modalField != null) {
            modalField.setValue("");
            modalField.setFocused(true);
            setFocused(modalField);
        }
    }

    private void deleteGroupEntriesFromMemory(GroupInfo group) {
        if (group == null)
            return;
        int deletedCount = 0;
        for (StudioMapEntry entry : new ArrayList<>(group.resolved())) {
            deleteEntryFromMemory(entry);
            deletedCount++;
        }
        if (deletedCount == 0 && !group.uuids().isEmpty()) {
            for (UUID u : group.uuids()) {
                MapStudioSession.markDeleted(u, null);
            }
        }
        onShowToast("Deleted " + deletedCount + " map(s) from group '" + group.name() + "' from memory.");
    }

    private void deleteEntryFromMemory(StudioMapEntry entry) {
        if (entry == null)
            return;
        MapStudioSession.markDeleted(entry.colorsId, entry.toggledLockId);
        byte[] rawColors = entry.state != null ? entry.state.colors : null;
        String server = selectedServerKey != null && !selectedServerKey.isBlank()
                ? selectedServerKey : InvUtils.getServerKey();
        MapStateCacher.deleteFromMemory(server, entry.knownMapIds, entry.knownNames, rawColors);
        MapGroupUtils.forgetSessionEntries(entry.knownMapIds, entry.colorsId);
        MapStateTracker.forgetMap(entry.colorsId, entry.knownMapIds, entry.knownNames);
        if (catalog != null) {
            catalog.removeEntry(entry.colorsId);
        }
        browser.removeFromSelection(entry.colorsId);
        browser.rebuildFiltered();
        if (activeBrushEntry != null && entry.colorsId.equals(activeBrushEntry.colorsId)) {
            activeBrushEntry = null;
        }
        if (inspectedEntry != null && entry.colorsId.equals(inspectedEntry.colorsId)) {
            inspectedEntry = null;
            inspectedCol = -1;
            inspectedRow = -1;
            inspectedCell = null;
        }
        renderUtils.resetTextures();
        onShowToast("Deleted '" + entry.getPrimaryName() + "' from memory.");
    }

    private void openShareChatModal(StudioMapEntry entry) {
        if (entry == null)
            return;
        shareTargetEntry = entry;
        shareTargetGroup = null;
        List<ShareScopeOption> opts = new ArrayList<>();
        opts.add(new ShareScopeOption("This Map", "SINGLE", null));
        for (String gName : entry.memberOfGroups) {
            opts.add(new ShareScopeOption("Grp: " + gName, "GROUP", gName));
        }
        List<StudioMapEntry> sel = browser.getSelectedEntries();
        if (sel.size() > 1) {
            opts.add(new ShareScopeOption("Selected (" + sel.size() + ")", "SELECTION", null));
        }
        if (canvas.countFilled() > 1) {
            opts.add(new ShareScopeOption("Canvas (" + canvas.gridW + "x" + canvas.gridH + ")", "CANVAS", null));
        }
        shareScopeOptions = opts;
        selectedShareScopeIdx = 0;
        shareChatsList = PlumbillerChatManager.getAllChats();
        shareChatScrollOffset = 0;
        modalMode = ModalMode.SHARE_CHAT;
        if (modalField != null) {
            modalField.setValue("");
            modalField.setFocused(true);
            setFocused(modalField);
        }
    }

    private void openShareChatModalForGroup(GroupInfo group) {
        if (group == null)
            return;
        shareTargetEntry = null;
        shareTargetGroup = group;
        shareScopeOptions = List.of(new ShareScopeOption("Group: " + group.name(), "GROUP", group.name()));
        selectedShareScopeIdx = 0;
        shareChatsList = PlumbillerChatManager.getAllChats();
        shareChatScrollOffset = 0;
        modalMode = ModalMode.SHARE_CHAT;
        if (modalField != null) {
            modalField.setValue("");
            modalField.setFocused(true);
            setFocused(modalField);
        }
    }

    private void executeShareToChat(ChatStorage.StoredChat targetChat) {
        if (targetChat == null || (shareTargetEntry == null && shareTargetGroup == null) || shareScopeOptions.isEmpty())
            return;
        ShareScopeOption opt = shareScopeOptions.get(Math.clamp(selectedShareScopeIdx, 0, shareScopeOptions.size() - 1));
        String note = modalField != null ? modalField.getValue().trim() : "";

        MapSharePayload payload = null;
        if ("SINGLE".equals(opt.kind()) && shareTargetEntry != null) {
            payload = MapShareCodec.buildSingle(shareTargetEntry);
        } else if ("GROUP".equals(opt.kind()) && catalog != null) {
            GroupInfo targetGroup = shareTargetGroup;
            if (targetGroup == null) {
                for (GroupInfo g : catalog.groups) {
                    if (g.name().equals(opt.groupName())) {
                        targetGroup = g;
                        break;
                    }
                }
            }
            if (targetGroup != null) {
                payload = MapShareCodec.buildFromGroup(targetGroup, catalog);
            }
        } else if ("SELECTION".equals(opt.kind()) && shareTargetEntry != null) {
            payload = MapShareCodec.buildFromEntries(shareTargetEntry.getPrimaryName() + " Set",
                    browser.getSelectedEntries());
        } else if ("CANVAS".equals(opt.kind()) && catalog != null) {
            payload = MapShareCodec.buildFromGrid(MapGroupUtils.getCurrentGroupName(),
                    canvas.gridW, canvas.gridH, canvas.grid, catalog.byUuid);
        }

        if (payload == null) {
            onShowToast("Failed to package mapart data for sharing.");
            return;
        }
        closeModal();
        String targetTitle = targetChat.title != null ? targetChat.title : "chat";
        onShowToast("Encrypting & sending to " + targetTitle + "...");
        PlumbillerChatManager.sendMapShare(targetChat, note, payload, null).thenAccept(res -> {
            if (minecraft != null) {
                minecraft.execute(() -> onShowToast(res.ok ? ("Shared MapArt to " + targetTitle + "!") : ("Share failed: " + res.message)));
            }
        });
    }
}
