package com.Plumbiller.publicaddon.ui;

import com.Plumbiller.publicaddon.chat.PlumbillerChatTheme;
import com.Plumbiller.publicaddon.chat.PlumbillerChatTheme.Palette;
import com.Plumbiller.publicaddon.chat.PlumbillerChatTheme.Preset;
import com.Plumbiller.publicaddon.compat.CompatGraphics;
import com.Plumbiller.publicaddon.compat.CompatScreen;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioRenderUtils;
import com.Plumbiller.publicaddon.modules.PlumbillerChat;
import com.Plumbiller.publicaddon.ui.info.InfoConfigRenderer;
import com.Plumbiller.publicaddon.ui.info.InfoDocRepository;
import com.Plumbiller.publicaddon.ui.info.InfoDocRepository.DocEntry;
import com.Plumbiller.publicaddon.ui.info.InfoDocRepository.DocLibrary;
import com.Plumbiller.publicaddon.ui.info.InfoDocRepository.DocSubTab;
import com.Plumbiller.publicaddon.ui.info.InfoDocRepository.DocTab;
import com.Plumbiller.publicaddon.ui.info.InfoImageCache;
import com.Plumbiller.publicaddon.ui.info.InfoImageCache.CachedImage;
import com.Plumbiller.publicaddon.ui.info.InfoMarkdownParser;
import com.Plumbiller.publicaddon.ui.info.InfoMarkdownParser.*;
import com.Plumbiller.publicaddon.util.FileManager;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.mojang.blaze3d.platform.InputConstants;
import com.Plumbiller.publicaddon.core.settings.Setting;
import com.Plumbiller.publicaddon.core.systems.Modules;
import com.Plumbiller.publicaddon.core.util.KeyAction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;


public class ModInfoScreen extends CompatScreen implements InfoConfigRenderer.Host {
    private static final String THEME_PREF_FILE = "info_theme.txt";

    private static final int HEADER_H = 38;
    private static final int SUBTAB_H = 28;
    private static final int FOOTER_H = 18;

    private Preset activeThemePreset = Preset.DISCORD_DARK;
    private Palette pal = PlumbillerChatTheme.preset(Preset.DISCORD_DARK);
    private boolean themeMenuOpen = false;
    private int themeBtnX, themeBtnY, themeBtnW, themeBtnH;
    private final List<HitRect> themeMenuHits = new ArrayList<>();

    private int backdropBg() {
        return (0xD8 << 24) | (pal.railBg & 0x00FFFFFF);
    }

    private int shellBg() {
        return pal.mainBg;
    }

    private int shellBorder() {
        return pal.divider;
    }

    private int headerBg() {
        return pal.headerBg;
    }

    private int subtabBg() {
        return pal.sidebarBg;
    }

    private int sidebarBg() {
        return pal.sidebarBg;
    }

    private int footerBg() {
        return pal.railBg;
    }

    private int divider() {
        return pal.divider;
    }

    private int tabHoverBg() {
        return pal.cardHoverBg;
    }

    private int tabActiveBg() {
        return pal.cardSelectedBg;
    }

    private int entryHoverBg() {
        return pal.cardHoverBg;
    }

    private int entryActiveBg() {
        return pal.cardSelectedBg;
    }

    private int codeBg() {
        return pal.inputBg;
    }

    private int quoteBg() {
        return pal.cardBg;
    }

    private int inputBg() {
        return pal.inputBg;
    }

    private int inputBorder() {
        return pal.divider;
    }

    private int btnBg() {
        return pal.cardBg;
    }

    private int btnHover() {
        return pal.cardHoverBg;
    }

    private int accent() {
        return pal.accent;
    }

    private int accentSoft() {
        return pal.myName;
    }

    private int danger() {
        return pal.danger;
    }

    private int textPrimary() {
        return pal.textPrimary;
    }

    private int textSecondary() {
        return pal.textSecondary;
    }

    private int textMuted() {
        return pal.textMuted;
    }

    private record HitRect(int x, int y, int w, int h, Runnable onLeft, Runnable onRight) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final Screen parent;
    private final InfoConfigRenderer configRenderer;
    private final InfoImageCache imageCache = new InfoImageCache();

    private DocLibrary library;
    private final Map<String, List<DocBlock>> parsedDocCache = new HashMap<>();


    private int selectedTabIdx = 0;
    private int selectedSubTabIdx = 0;
    private String selectedEntryId = null;


    private int contentScroll = 0;
    private int contentMaxScroll = 0;
    private int sidebarScroll = 0;
    private int sidebarMaxScroll = 0;


    private boolean draggingContentScroll = false;
    private int scrollDragStartY = 0;
    private int scrollDragStartOffset = 0;
    private int lastContentThumbTrackH = 1;


    private EditBox sidebarSearchBox;
    private EditBox inlineEditBox;
    private EditBox modalSearchBox;


    private Setting<?> inlineSetting = null;
    private int inlineListIndex = -1;
    private Consumer<String> inlineOnCommit = null;
    private boolean inlineBoundsUpdatedThisFrame = false;


    private final List<HitRect> chromeHits = new ArrayList<>();
    private final List<HitRect> sidebarHits = new ArrayList<>();
    private final List<HitRect> contentHits = new ArrayList<>();


    private int sidebarX, sidebarY, sidebarW, sidebarH;
    private int contentX, contentY, contentW, contentH;
    private int scrollbarX, scrollbarY, scrollbarH;
    private boolean sidebarVisible = false;


    private String hoveredTooltip = null;
    private String toastMessage = null;
    private long toastUntilMs = 0L;

    public ModInfoScreen(Screen parent) {
        super(Component.literal("PlumbillerPublic Info"));
        this.parent = parent;
        this.configRenderer = new InfoConfigRenderer(this);
        this.activeThemePreset = loadSavedThemePreset();
        refreshPalette();
        this.library = InfoDocRepository.load();
        ensureValidSelection();
    }

    private static Preset loadSavedThemePreset() {
        try {
            Path file = FileManager.getAddonFolder().resolve(THEME_PREF_FILE);
            if (Files.isRegularFile(file)) {
                String raw = Files.readString(file, StandardCharsets.UTF_8).trim();
                for (Preset p : Preset.values()) {
                    if (p.name().equalsIgnoreCase(raw) || p.toString().equalsIgnoreCase(raw)) {
                        return p;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return Preset.DISCORD_DARK;
    }

    private static void saveThemePreset(Preset preset) {
        if (preset == null) {
            return;
        }
        try {
            Path file = FileManager.getAddonFolder().resolve(THEME_PREF_FILE);
            Files.writeString(file, preset.name(), StandardCharsets.UTF_8);
        } catch (Exception ignored) {
        }
    }

    private static PlumbillerChat getChatModule() {
        try {
            return Modules.get().get(PlumbillerChat.class);
        } catch (Exception ignored) {
            return null;
        }
    }

    static Palette docsPalette(Screen parent) {
        if (parent instanceof ModInfoScreen docs) return docs.pal;
        return PlumbillerChatTheme.resolvePreset(loadSavedThemePreset(), getChatModule());
    }

    private void refreshPalette() {
        this.pal = PlumbillerChatTheme.resolvePreset(activeThemePreset, getChatModule());
        this.configRenderer.setPalette(this.pal);
        syncEditBoxColors();
    }

    private void setThemePreset(Preset preset, boolean notify) {
        if (preset == null) {
            return;
        }
        this.activeThemePreset = preset;
        saveThemePreset(preset);
        refreshPalette();
        this.parsedDocCache.clear();
        if (notify) {
            showToast("Theme: " + preset);
        }
    }

    private void cycleThemePreset() {
        Preset[] all = Preset.values();
        int next = (activeThemePreset.ordinal() + 1) % all.length;
        setThemePreset(all[next], true);
    }

    private void syncEditBoxColors() {
        if (sidebarSearchBox != null) {
            sidebarSearchBox.setTextColor(pal.textPrimary);
        }
        if (inlineEditBox != null) {
            inlineEditBox.setTextColor(pal.textPrimary);
        }
        if (modalSearchBox != null) {
            modalSearchBox.setTextColor(pal.textPrimary);
        }
    }

    @Override
    protected void init() {
        super.init();

        String prevSideSearch = sidebarSearchBox != null ? sidebarSearchBox.getValue() : "";
        sidebarSearchBox = new EditBox(this.font, 0, 0, 120, 14, Component.literal("Filter"));
        sidebarSearchBox.setMaxLength(64);
        sidebarSearchBox.setBordered(false);
        sidebarSearchBox.setValue(prevSideSearch);
        sidebarSearchBox.setResponder(v -> sidebarScroll = 0);
        addWidget(sidebarSearchBox);

        inlineEditBox = new EditBox(this.font, 0, 0, 120, 14, Component.literal("Value"));
        inlineEditBox.setMaxLength(256);
        inlineEditBox.setBordered(false);
        inlineEditBox.setVisible(false);
        inlineEditBox.setEditable(false);
        addWidget(inlineEditBox);

        modalSearchBox = new EditBox(this.font, 0, 0, 180, 14, Component.literal("Search"));
        modalSearchBox.setMaxLength(64);
        modalSearchBox.setBordered(false);
        modalSearchBox.setVisible(false);
        modalSearchBox.setEditable(false);
        addWidget(modalSearchBox);


        closeInlineEditor(false);
        configRenderer.closeAllOverlays();
        themeMenuOpen = false;
        syncEditBoxColors();
    }

    @Override
    public void removed() {
        closeInlineEditor(true);
        configRenderer.saveIfDirty();
        imageCache.dispose();
        super.removed();
    }

    @Override
    public void onClose() {
        closeInlineEditor(true);
        configRenderer.closeAllOverlays();
        configRenderer.saveIfDirty();
        if (this.minecraft != null) {
            MultiVersionCompat.setScreen(this.minecraft, parent);
        }
    }

    private DocTab getActiveTab() {
        if (library == null || library.tabs().isEmpty()) {
            return null;
        }
        selectedTabIdx = Mth.clamp(selectedTabIdx, 0, library.tabs().size() - 1);
        return library.tabs().get(selectedTabIdx);
    }

    private DocSubTab getActiveSubTab() {
        DocTab tab = getActiveTab();
        if (tab == null || tab.subTabs().isEmpty()) {
            return null;
        }
        selectedSubTabIdx = Mth.clamp(selectedSubTabIdx, 0, tab.subTabs().size() - 1);
        return tab.subTabs().get(selectedSubTabIdx);
    }

    private List<DocEntry> getFilteredEntries(DocSubTab subTab) {
        if (subTab == null) {
            return List.of();
        }
        String query = sidebarSearchBox != null ? sidebarSearchBox.getValue().trim().toLowerCase(Locale.ROOT) : "";
        if (query.isEmpty()) {
            return subTab.entries();
        }
        List<DocEntry> out = new ArrayList<>();
        for (DocEntry entry : subTab.entries()) {
            if (entry.title().toLowerCase(Locale.ROOT).contains(query)
                    || entry.groupLabel().toLowerCase(Locale.ROOT).contains(query)
                    || entry.subtitle().toLowerCase(Locale.ROOT).contains(query)
                    || entry.rawMarkdown().toLowerCase(Locale.ROOT).contains(query)) {
                out.add(entry);
            }
        }
        return out;
    }

    private DocEntry getActiveEntry() {
        DocSubTab subTab = getActiveSubTab();
        if (subTab == null || subTab.entries().isEmpty()) {
            return null;
        }
        if (selectedEntryId != null) {
            for (DocEntry e : subTab.entries()) {
                if (e.id().equals(selectedEntryId)) {
                    return e;
                }
            }
        }
        DocEntry first = subTab.entries().get(0);
        selectedEntryId = first.id();
        return first;
    }

    private void ensureValidSelection() {
        DocTab tab = getActiveTab();
        if (tab == null) {
            selectedEntryId = null;
            return;
        }
        DocSubTab sub = getActiveSubTab();
        if (sub == null || sub.entries().isEmpty()) {
            selectedEntryId = null;
            return;
        }
        boolean found = false;
        if (selectedEntryId != null) {
            for (DocEntry e : sub.entries()) {
                if (e.id().equals(selectedEntryId)) {
                    found = true;
                    break;
                }
            }
        }
        if (!found) {
            selectedEntryId = sub.entries().get(0).id();
        }
    }

    private void selectTab(int index) {
        if (library == null || index < 0 || index >= library.tabs().size()) {
            return;
        }
        if (selectedTabIdx != index) {
            closeInlineEditor(true);
            configRenderer.closeAllOverlays();
            selectedTabIdx = index;
            selectedSubTabIdx = 0;
            selectedEntryId = null;
            contentScroll = 0;
            sidebarScroll = 0;
            if (sidebarSearchBox != null) {
                sidebarSearchBox.setValue("");
            }
            ensureValidSelection();
        }
    }

    private void selectSubTab(int index) {
        DocTab tab = getActiveTab();
        if (tab == null || index < 0 || index >= tab.subTabs().size()) {
            return;
        }
        if (selectedSubTabIdx != index) {
            closeInlineEditor(true);
            configRenderer.closeAllOverlays();
            selectedSubTabIdx = index;
            selectedEntryId = null;
            contentScroll = 0;
            sidebarScroll = 0;
            if (sidebarSearchBox != null) {
                sidebarSearchBox.setValue("");
            }
            ensureValidSelection();
        }
    }

    private void selectEntry(DocEntry entry) {
        if (entry == null) {
            return;
        }
        if (!entry.id().equals(selectedEntryId)) {
            closeInlineEditor(true);
            configRenderer.closeAllOverlays();
            selectedEntryId = entry.id();
            contentScroll = 0;
        }
    }

    private List<DocBlock> getParsedBlocks(DocEntry entry) {
        if (entry == null) {
            return List.of();
        }
        return parsedDocCache.computeIfAbsent(entry.id(), k -> InfoMarkdownParser.parse(entry.rawMarkdown(), pal));
    }

    @Override
    protected void renderCompat(CompatGraphics ctx, int mouseX, int mouseY, float delta) {
        chromeHits.clear();
        sidebarHits.clear();
        contentHits.clear();
        themeMenuHits.clear();
        hoveredTooltip = null;
        inlineBoundsUpdatedThisFrame = false;
        refreshPalette();
        configRenderer.beginFrame();


        ctx.fill(0, 0, this.width, this.height, backdropBg());


        int marginX = Math.min(20, Math.max(6, this.width / 32));
        int marginY = Math.min(16, Math.max(6, this.height / 32));
        int shellW = Math.min(this.width - marginX * 2, 1080);
        int shellH = this.height - marginY * 2;
        int shellX = (this.width - shellW) / 2;
        int shellY = marginY;


        ctx.fill(shellX, shellY, shellX + shellW, shellY + shellH, shellBg());
        MapStudioRenderUtils.drawBorder(ctx, shellX, shellY, shellX + shellW, shellY + shellH, shellBorder(), 1);

        boolean allowBaseHover = !configRenderer.hasActiveOverlay() && !themeMenuOpen && !draggingContentScroll;


        renderHeader(ctx, shellX + 1, shellY + 1, shellW - 2, HEADER_H, mouseX, mouseY, allowBaseHover);

        int bodyTop = shellY + 1 + HEADER_H;
        ctx.fill(shellX + 1, bodyTop, shellX + shellW - 1, bodyTop + 1, divider());
        bodyTop += 1;


        DocTab activeTab = getActiveTab();
        if (activeTab != null && activeTab.hasSubTabs()) {
            renderSubTabBar(ctx, activeTab, shellX + 1, bodyTop, shellW - 2, SUBTAB_H, mouseX, mouseY, allowBaseHover);
            bodyTop += SUBTAB_H;
            ctx.fill(shellX + 1, bodyTop, shellX + shellW - 1, bodyTop + 1, divider());
            bodyTop += 1;
        }


        int footerY = shellY + shellH - 1 - FOOTER_H;
        int bodyBottom = footerY - 1;
        int bodyH = Math.max(40, bodyBottom - bodyTop);


        DocSubTab activeSubTab = getActiveSubTab();
        sidebarVisible = activeSubTab != null && activeSubTab.entries().size() > 1;
        if (sidebarVisible) {
            sidebarW = Mth.clamp((int) (shellW * 0.25), 134, 215);
            sidebarX = shellX + 1;
            sidebarY = bodyTop;
            sidebarH = bodyH;

            renderSidebar(ctx, activeSubTab, sidebarX, sidebarY, sidebarW, sidebarH, mouseX, mouseY, allowBaseHover,
                    delta);
            ctx.fill(sidebarX + sidebarW, bodyTop, sidebarX + sidebarW + 1, bodyBottom, divider());

            contentX = sidebarX + sidebarW + 1;
            contentW = (shellX + shellW - 1) - contentX;
        } else {
            if (sidebarSearchBox != null) {
                sidebarSearchBox.setVisible(false);
                sidebarSearchBox.setEditable(false);
                sidebarSearchBox.setFocused(false);
            }
            contentX = shellX + 1;
            contentW = shellW - 2;
        }
        contentY = bodyTop;
        contentH = bodyH;


        DocEntry activeEntry = getActiveEntry();
        renderDocumentPane(ctx, activeTab, activeSubTab, activeEntry,
                contentX, contentY, contentW, contentH, mouseX, mouseY, allowBaseHover, delta);


        if (inlineSetting != null && !inlineBoundsUpdatedThisFrame && inlineEditBox != null) {
            inlineEditBox.setVisible(false);
        }


        ctx.fill(shellX + 1, footerY - 1, shellX + shellW - 1, footerY, divider());
        renderFooter(ctx, activeEntry, shellX + 1, footerY, shellW - 2, FOOTER_H);


        if (themeMenuOpen) {
            renderThemeMenuOverlay(ctx, mouseX, mouseY);
        }
        configRenderer.renderOverlays(ctx, this.font, this.width, this.height, mouseX, mouseY);
        if (modalSearchBox != null && modalSearchBox.isVisible()) {
            ctx.renderWidget(modalSearchBox, mouseX, mouseY, delta);
            if (!modalSearchBox.isFocused() && modalSearchBox.getValue().isEmpty()) {
                ctx.drawString(this.font, "Type to filter...", modalSearchBox.getX(), modalSearchBox.getY() + 1,
                        textMuted(), false);
            }
        }


        String tip = configRenderer.getHoveredTooltip() != null ? configRenderer.getHoveredTooltip() : hoveredTooltip;
        if (tip != null && !tip.isBlank()) {
            renderTooltip(ctx, tip, mouseX, mouseY);
        }
    }

    private void renderHeader(CompatGraphics ctx, int x, int y, int w, int h,
            int mouseX, int mouseY, boolean allowHover) {
        ctx.fill(x, y, x + w, y + h, headerBg());
        ctx.fill(x, y, x + 3, y + h, accent());


        String brand = "PlumbillerPublic";
        int brandX = x + 12;
        ctx.drawString(this.font, brand, brandX, y + 10, textPrimary(), false);
        ctx.drawString(this.font, "Docs & Config", brandX, y + 21, textMuted(), false);


        int btnH = 22;
        int closeW = 22;
        int closeX = x + w - 8 - closeW;
        int btnY = y + (h - btnH) / 2;
        boolean hClose = allowHover && inRect(mouseX, mouseY, closeX, btnY, closeW, btnH);
        ctx.fill(closeX, btnY, closeX + closeW, btnY + btnH, hClose ? danger() : btnBg());
        MapStudioRenderUtils.drawBorder(ctx, closeX, btnY, closeX + closeW, btnY + btnH,
                hClose ? danger() : inputBorder(), 1);
        ctx.drawString(this.font, "X", closeX + (closeW - this.font.width("X")) / 2, btnY + 7,
                hClose ? 0xFFFFFFFF : textSecondary(), false);
        if (hClose) {
            hoveredTooltip = "Close (ESC)";
        }
        chromeHits.add(new HitRect(closeX, btnY, closeW, btnH, () -> {
            playClickSound();
            onClose();
        }, null));

        String themeLbl = "Theme";
        int swatchW = 8;
        themeBtnW = swatchW + 6 + this.font.width(themeLbl) + 14;
        themeBtnX = closeX - 6 - themeBtnW;
        themeBtnY = btnY;
        themeBtnH = btnH;
        boolean hTheme = (allowHover || themeMenuOpen)
                && inRect(mouseX, mouseY, themeBtnX, themeBtnY, themeBtnW, themeBtnH);
        ctx.fill(themeBtnX, themeBtnY, themeBtnX + themeBtnW, themeBtnY + themeBtnH,
                themeMenuOpen ? tabActiveBg() : (hTheme ? btnHover() : btnBg()));
        MapStudioRenderUtils.drawBorder(ctx, themeBtnX, themeBtnY, themeBtnX + themeBtnW, themeBtnY + themeBtnH,
                themeMenuOpen || hTheme ? accent() : inputBorder(), 1);

        int dotX = themeBtnX + 6;
        int dotY = themeBtnY + (themeBtnH - swatchW) / 2;
        ctx.fill(dotX, dotY, dotX + swatchW, dotY + swatchW, accent());
        MapStudioRenderUtils.drawBorder(ctx, dotX, dotY, dotX + swatchW, dotY + swatchW, textPrimary(), 1);
        ctx.drawString(this.font, themeLbl, dotX + swatchW + 5, themeBtnY + 7,
                themeMenuOpen || hTheme ? textPrimary() : textSecondary(), false);
        if (hTheme && !themeMenuOpen) {
            hoveredTooltip = "Theme: " + activeThemePreset + "  |  Left-click: choose  |  Right-click: next";
        }
        chromeHits.add(new HitRect(themeBtnX, themeBtnY, themeBtnW, themeBtnH, () -> {
            playClickSound();
            closeInlineEditor(true);
            configRenderer.closeAllOverlays();
            themeMenuOpen = !themeMenuOpen;
        }, () -> {
            playClickSound();
            themeMenuOpen = false;
            cycleThemePreset();
        }));


        if (library == null || library.tabs().isEmpty()) {
            return;
        }
        int tabStartX = brandX + Math.max(this.font.width(brand), this.font.width("Docs & Config")) + 20;
        int tabMaxX = themeBtnX - 10;
        int availW = Math.max(60, tabMaxX - tabStartX);

        int tabCount = library.tabs().size();
        int gap = 6;
        int curX = tabStartX;
        int tabH = 24;
        int tabY = y + (h - tabH) / 2;


        int[] widths = new int[tabCount];
        int totalNatW = 0;
        for (int i = 0; i < tabCount; i++) {
            widths[i] = Math.max(54, this.font.width(library.tabs().get(i).title()) + 20);
            totalNatW += widths[i];
        }
        totalNatW += gap * Math.max(0, tabCount - 1);
        double scale = totalNatW > availW
                ? (double) (availW - gap * Math.max(0, tabCount - 1))
                        / Math.max(1, totalNatW - gap * Math.max(0, tabCount - 1))
                : 1.0;

        for (int i = 0; i < tabCount; i++) {
            int idx = i;
            DocTab tab = library.tabs().get(i);
            int tw = Math.max(36, (int) Math.floor(widths[i] * scale));
            if (curX + tw > tabMaxX) {
                tw = tabMaxX - curX;
            }
            if (tw < 24) {
                break;
            }

            boolean active = (i == selectedTabIdx);
            boolean hovered = allowHover && inRect(mouseX, mouseY, curX, tabY, tw, tabH);

            int bg = active ? tabActiveBg() : (hovered ? tabHoverBg() : btnBg());
            ctx.fill(curX, tabY, curX + tw, tabY + tabH, bg);
            MapStudioRenderUtils.drawBorder(ctx, curX, tabY, curX + tw, tabY + tabH,
                    active ? accent() : (hovered ? accentSoft() : divider()), 1);
            if (active) {
                ctx.fill(curX + 1, tabY + tabH - 2, curX + tw - 1, tabY + tabH, accent());
            }

            String lbl = this.font.plainSubstrByWidth(tab.title(), tw - 10);
            ctx.drawString(this.font, lbl, curX + (tw - this.font.width(lbl)) / 2, tabY + 8,
                    active ? textPrimary() : (hovered ? textPrimary() : textSecondary()), false);

            chromeHits.add(new HitRect(curX, tabY, tw, tabH, () -> {
                playClickSound();
                selectTab(idx);
            }, null));

            curX += tw + gap;
        }
    }

    private void renderThemeMenuOverlay(CompatGraphics ctx, int mouseX, int mouseY) {
        Preset[] presets = Preset.values();
        PlumbillerChat chatMod = getChatModule();
        int itemH = 22;
        int maxLabelW = 100;
        for (Preset p : presets) {
            maxLabelW = Math.max(maxLabelW, this.font.width(p.toString()));
        }
        int menuW = Math.max(158, maxLabelW + 42);
        int menuH = presets.length * itemH + 6;
        int menuX = Mth.clamp(themeBtnX + themeBtnW - menuW, 8, Math.max(8, this.width - menuW - 8));
        int menuY = themeBtnY + themeBtnH + 4;
        if (menuY + menuH > this.height - 8) {
            menuY = Math.max(8, this.height - menuH - 8);
        }

        ctx.fill(menuX, menuY, menuX + menuW, menuY + menuH, pal.sidebarBg);
        MapStudioRenderUtils.drawBorder(ctx, menuX, menuY, menuX + menuW, menuY + menuH, accent(), 1);

        for (int i = 0; i < presets.length; i++) {
            Preset preset = presets[i];
            Palette previewPal = PlumbillerChatTheme.resolvePreset(preset, chatMod);
            int iy = menuY + 3 + i * itemH;
            boolean selected = preset == activeThemePreset;
            boolean hovered = inRect(mouseX, mouseY, menuX + 2, iy, menuW - 4, itemH);

            if (hovered) {
                ctx.fill(menuX + 2, iy, menuX + menuW - 2, iy + itemH, pal.cardHoverBg);
            } else if (selected) {
                ctx.fill(menuX + 2, iy, menuX + menuW - 2, iy + itemH, pal.cardSelectedBg);
            }


            int swX = menuX + 7;
            int swY = iy + 5;
            int leftSw = preset == Preset.CUSTOM ? previewPal.accent : previewPal.mainBg;
            int rightSw = preset == Preset.CUSTOM ? previewPal.accentHover : previewPal.accent;
            ctx.fill(swX, swY, swX + 6, swY + 12, leftSw);
            ctx.fill(swX + 6, swY, swX + 12, swY + 12, rightSw);
            MapStudioRenderUtils.drawBorder(ctx, swX, swY, swX + 12, swY + 12, divider(), 1);

            String name = this.font.plainSubstrByWidth(preset.toString(), menuW - 38);
            ctx.drawString(this.font, name, swX + 17, iy + 7,
                    selected ? accent() : textPrimary(), false);

            if (selected) {
                ctx.drawString(this.font, "*", menuX + menuW - 12, iy + 7, accent(), false);
            }

            themeMenuHits.add(new HitRect(menuX + 2, iy, menuW - 4, itemH, () -> {
                playClickSound();
                setThemePreset(preset, true);
                themeMenuOpen = false;
            }, null));
        }
    }

    private void renderSubTabBar(CompatGraphics ctx, DocTab tab, int x, int y, int w, int h,
            int mouseX, int mouseY, boolean allowHover) {
        ctx.fill(x, y, x + w, y + h, subtabBg());

        int curX = x + 12;
        int pillH = 20;
        int pillY = y + (h - pillH) / 2;
        int gap = 6;

        for (int i = 0; i < tab.subTabs().size(); i++) {
            int idx = i;
            DocSubTab sub = tab.subTabs().get(i);
            String label = sub.title();
            int pw = Math.max(48, this.font.width(label) + 18);
            if (curX + pw > x + w - 10) {
                break;
            }

            boolean active = (i == selectedSubTabIdx);
            boolean hovered = allowHover && inRect(mouseX, mouseY, curX, pillY, pw, pillH);

            int bg = active ? tabActiveBg() : (hovered ? tabHoverBg() : btnBg());
            ctx.fill(curX, pillY, curX + pw, pillY + pillH, bg);
            MapStudioRenderUtils.drawBorder(ctx, curX, pillY, curX + pw, pillY + pillH,
                    active ? accent() : (hovered ? accentSoft() : divider()), 1);
            ctx.drawString(this.font, label, curX + (pw - this.font.width(label)) / 2, pillY + 6,
                    active ? accentSoft() : (hovered ? textPrimary() : textSecondary()), false);

            chromeHits.add(new HitRect(curX, pillY, pw, pillH, () -> {
                playClickSound();
                selectSubTab(idx);
            }, null));

            curX += pw + gap;
        }
    }

    private void renderSidebar(CompatGraphics ctx, DocSubTab subTab, int x, int y, int w, int h,
            int mouseX, int mouseY, boolean allowHover, float delta) {
        ctx.fill(x, y, x + w, y + h, sidebarBg());


        int searchPad = 8;
        int searchY = y + 8;
        int searchH = 20;
        int searchW = w - searchPad * 2;
        ctx.fill(x + searchPad, searchY, x + searchPad + searchW, searchY + searchH, inputBg());
        MapStudioRenderUtils.drawBorder(ctx, x + searchPad, searchY, x + searchPad + searchW, searchY + searchH,
                sidebarSearchBox != null && sidebarSearchBox.isFocused() ? accent() : inputBorder(), 1);

        if (sidebarSearchBox != null) {
            sidebarSearchBox.setVisible(true);
            sidebarSearchBox.setEditable(true);
            sidebarSearchBox.setX(x + searchPad + 5);
            sidebarSearchBox.setY(searchY + 6);
            sidebarSearchBox.setWidth(searchW - 10);
            ctx.renderWidget(sidebarSearchBox, mouseX, mouseY, delta);
            if (!sidebarSearchBox.isFocused() && sidebarSearchBox.getValue().isEmpty()) {
                ctx.drawString(this.font, "Filter entries...", x + searchPad + 5, searchY + 6, textMuted(), false);
            }
            sidebarHits.add(new HitRect(x + searchPad, searchY, searchW, searchH, () -> {
                focusEditBox(sidebarSearchBox);
            }, null));
        }

        List<DocEntry> entries = getFilteredEntries(subTab);
        int listTop = searchY + searchH + 6;
        int listBottom = y + h - 4;
        int listH = Math.max(10, listBottom - listTop);


        int totalH = 0;
        String prevGroup = null;
        for (DocEntry entry : entries) {
            if (!entry.groupLabel().isEmpty() && !entry.groupLabel().equals(prevGroup)) {
                totalH += 18;
                prevGroup = entry.groupLabel();
            }
            totalH += 24;
        }

        sidebarMaxScroll = Math.max(0, totalH - listH);
        sidebarScroll = Mth.clamp(sidebarScroll, 0, sidebarMaxScroll);

        ctx.enableScissor(x, listTop, x + w, listBottom);

        if (entries.isEmpty()) {
            ctx.drawString(this.font, "No matching entries", x + 10, listTop + 10, textMuted(), false);
        } else {
            int curY = listTop - sidebarScroll;
            String lastGroup = null;
            int itemW = w - (sidebarMaxScroll > 0 ? 16 : 12);

            for (DocEntry entry : entries) {
                if (!entry.groupLabel().isEmpty() && !entry.groupLabel().equals(lastGroup)) {
                    if (curY + 18 > listTop && curY < listBottom) {
                        String gTxt = this.font.plainSubstrByWidth(entry.groupLabel().toUpperCase(Locale.ROOT), itemW);
                        ctx.drawString(this.font, gTxt, x + 10, curY + 6, textMuted(), false);
                    }
                    curY += 18;
                    lastGroup = entry.groupLabel();
                }

                int rowH = 22;
                if (curY + rowH > listTop && curY < listBottom) {
                    boolean active = entry.id().equals(selectedEntryId);
                    int clipTop = Math.max(curY, listTop);
                    int clipBottom = Math.min(curY + rowH, listBottom);
                    boolean hovered = allowHover && inRect(mouseX, mouseY, x + 6, clipTop, itemW, clipBottom - clipTop);

                    if (active) {
                        ctx.fill(x + 6, curY, x + 6 + itemW, curY + rowH, entryActiveBg());
                        ctx.fill(x + 6, curY, x + 8, curY + rowH, accent());
                    } else if (hovered) {
                        ctx.fill(x + 6, curY, x + 6 + itemW, curY + rowH, entryHoverBg());
                    }

                    String title = this.font.plainSubstrByWidth(entry.title(), itemW - 14);
                    ctx.drawString(this.font, title, x + 14, curY + 7,
                            active ? textPrimary() : (hovered ? textPrimary() : textSecondary()), false);

                    if (clipBottom > clipTop) {
                        sidebarHits.add(new HitRect(x + 6, clipTop, itemW, clipBottom - clipTop, () -> {
                            playClickSound();
                            selectEntry(entry);
                        }, null));
                    }
                }
                curY += 24;
            }
        }

        ctx.disableScissor();


        if (sidebarMaxScroll > 0) {
            int sbX = x + w - 5;
            int thumbH = Math.max(18, (int) ((double) listH * listH / (listH + sidebarMaxScroll)));
            int thumbY = listTop + (int) ((double) (listH - thumbH) * sidebarScroll / sidebarMaxScroll);
            ctx.fill(sbX, listTop, sbX + 3, listBottom, pal.sidebarBg);
            ctx.fill(sbX, thumbY, sbX + 3, thumbY + thumbH, pal.textMuted);
        }
    }

    private void renderDocumentPane(CompatGraphics ctx, DocTab tab, DocSubTab subTab, DocEntry entry,
            int x, int y, int w, int h, int mouseX, int mouseY, boolean allowHover, float delta) {
        ctx.fill(x, y, x + w, y + h, shellBg());

        if (entry == null) {
            String msg = (library == null || library.isEmpty())
                    ? "No documentation markdown files found under assets/publicaddon/info/"
                    : "Select an entry to view its documentation.";
            List<FormattedCharSequence> wrapped = this.font.split(Component.literal(msg), Math.max(80, w - 40));
            int cy = y + 24;
            for (FormattedCharSequence seq : wrapped) {
                ctx.drawString(this.font, seq, x + 20, cy, textMuted(), false);
                cy += this.font.lineHeight + 3;
            }
            contentMaxScroll = 0;
            contentScroll = 0;
            return;
        }

        int padX = Math.min(24, Math.max(12, w / 28));
        int scrollBarAreaW = 10;
        int docX = x + padX;
        int docW = Math.max(100, w - padX * 2 - scrollBarAreaW);

        int clipTop = y + 2;
        int clipBottom = y + h - 2;

        ctx.enableScissor(x, clipTop, x + w - scrollBarAreaW, clipBottom);

        int startY = clipTop + 12 - contentScroll;
        int curY = startY;


        if (tab != null && !tab.isSingleDocument()) {
            StringBuilder crumb = new StringBuilder(tab.title());
            if (tab.hasSubTabs() && subTab != null) {
                crumb.append("  /  ").append(subTab.title());
            }
            if (!entry.groupLabel().isEmpty()) {
                crumb.append("  /  ").append(entry.groupLabel());
            }
            crumb.append("  /  ").append(entry.title());
            if (isVisible(curY, 14, clipTop, clipBottom)) {
                ctx.drawString(this.font, this.font.plainSubstrByWidth(crumb.toString(), docW),
                        docX, curY, textMuted(), false);
            }
            curY += 14;

            if (!entry.subtitle().isBlank()) {
                List<FormattedCharSequence> subLines = this.font.split(Component.literal(entry.subtitle()), docW);
                for (FormattedCharSequence line : subLines) {
                    if (isVisible(curY, this.font.lineHeight + 2, clipTop, clipBottom)) {
                        ctx.drawString(this.font, line, docX, curY, accentSoft(), false);
                    }
                    curY += this.font.lineHeight + 2;
                }
            }
            curY += 4;
        }


        List<DocBlock> blocks = getParsedBlocks(entry);
        int lineStep = this.font.lineHeight + 3;

        for (DocBlock block : blocks) {
            if (block instanceof HeadingBlock hb) {
                curY += (hb.level() == 1 ? 8 : 5);
                int accentBarW = hb.level() == 1 ? 3 : 0;
                int textX = docX + (accentBarW > 0 ? 8 : 0);
                int textW = Math.max(60, docW - (accentBarW > 0 ? 8 : 0));
                List<FormattedCharSequence> lines = this.font.split(hb.text(), textW);
                int blockH = Math.max(1, lines.size()) * lineStep;

                if (isVisible(curY, blockH + 6, clipTop, clipBottom)) {
                    if (accentBarW > 0) {
                        ctx.fill(docX, curY - 1, docX + accentBarW, curY + blockH - 1, accent());
                    }
                    int ly = curY;
                    for (FormattedCharSequence seq : lines) {
                        ctx.drawString(this.font, seq, textX, ly, 0xFFFFFFFF, false);
                        ly += lineStep;
                    }
                    registerLinkHitIfPresent(hb.links(), textX, curY, textW, blockH, clipTop, clipBottom, mouseX,
                            mouseY, allowHover);
                }
                curY += blockH;
                if (hb.level() == 1) {
                    curY += 2;
                    if (isVisible(curY, 2, clipTop, clipBottom)) {
                        ctx.fill(docX, curY, docX + docW, curY + 1, divider());
                    }
                    curY += 6;
                } else {
                    curY += 3;
                }
            } else if (block instanceof ParagraphBlock pb) {
                List<FormattedCharSequence> lines = this.font.split(pb.text(), docW);
                int blockH = Math.max(1, lines.size()) * lineStep;
                if (isVisible(curY, blockH, clipTop, clipBottom)) {
                    int ly = curY;
                    for (FormattedCharSequence seq : lines) {
                        ctx.drawString(this.font, seq, docX, ly, 0xFFFFFFFF, false);
                        ly += lineStep;
                    }
                    registerLinkHitIfPresent(pb.links(), docX, curY, docW, blockH, clipTop, clipBottom, mouseX, mouseY,
                            allowHover);
                }
                curY += blockH + 1;
            } else if (block instanceof BulletBlock bb) {
                int indentPx = 8 + bb.indentLevel() * 14;
                int markerW = Math.max(10, this.font.width(bb.marker()) + 5);
                int textX = docX + indentPx + markerW;
                int textW = Math.max(60, docW - indentPx - markerW);
                List<FormattedCharSequence> lines = this.font.split(bb.text(), textW);
                int blockH = Math.max(1, lines.size()) * lineStep;

                if (isVisible(curY, blockH, clipTop, clipBottom)) {
                    ctx.drawString(this.font, bb.marker(), docX + indentPx, curY, accent(), false);
                    int ly = curY;
                    for (FormattedCharSequence seq : lines) {
                        ctx.drawString(this.font, seq, textX, ly, 0xFFFFFFFF, false);
                        ly += lineStep;
                    }
                    registerLinkHitIfPresent(bb.links(), textX, curY, textW, blockH, clipTop, clipBottom, mouseX,
                            mouseY, allowHover);
                }
                curY += blockH + 2;
            } else if (block instanceof QuoteBlock qb) {
                int pad = 8;
                int textW = Math.max(60, docW - pad * 2 - 4);
                List<FormattedCharSequence> lines = this.font.split(qb.text(), textW);
                int blockH = Math.max(1, lines.size()) * lineStep + 10;

                if (isVisible(curY, blockH, clipTop, clipBottom)) {
                    ctx.fill(docX, curY, docX + docW, curY + blockH, quoteBg());
                    ctx.fill(docX, curY, docX + 3, curY + blockH, accent());
                    int ly = curY + 5;
                    for (FormattedCharSequence seq : lines) {
                        ctx.drawString(this.font, seq, docX + pad + 3, ly, 0xFFFFFFFF, false);
                        ly += lineStep;
                    }
                    registerLinkHitIfPresent(qb.links(), docX + pad + 3, curY + 5, textW, blockH - 10,
                            clipTop, clipBottom, mouseX, mouseY, allowHover);
                }
                curY += blockH + 6;
            } else if (block instanceof CodeBlock cb) {
                curY += 3;
                int codePad = 8;
                int codeTextW = Math.max(60, docW - codePad * 2);
                List<FormattedCharSequence> wrappedLines = new ArrayList<>();
                for (String rawLine : cb.lines()) {
                    if (rawLine.isEmpty()) {
                        wrappedLines.add(FormattedCharSequence.EMPTY);
                    } else {
                        wrappedLines.addAll(this.font.split(Component.literal(rawLine), codeTextW));
                    }
                }
                int headerH = 18;
                int bodyH = Math.max(1, wrappedLines.size()) * (this.font.lineHeight + 2) + 10;
                int totalH = headerH + bodyH;

                if (isVisible(curY, totalH, clipTop, clipBottom)) {
                    ctx.fill(docX, curY, docX + docW, curY + totalH, codeBg());
                    MapStudioRenderUtils.drawBorder(ctx, docX, curY, docX + docW, curY + totalH, divider(), 1);
                    ctx.fill(docX + 1, curY + 1, docX + docW - 1, curY + headerH, pal.headerBg);
                    String langLbl = cb.language().isEmpty() ? "code" : cb.language();
                    ctx.drawString(this.font, langLbl, docX + 8, curY + 5, textMuted(), false);

                    int copyW = 40;
                    int copyX = docX + docW - copyW - 4;
                    int copyY = curY + 2;
                    boolean hCopy = allowHover && mouseY >= clipTop && mouseY < clipBottom
                            && inRect(mouseX, mouseY, copyX, copyY, copyW, 14);
                    ctx.fill(copyX, copyY, copyX + copyW, copyY + 14, hCopy ? btnHover() : btnBg());
                    ctx.drawString(this.font, "Copy", copyX + (copyW - this.font.width("Copy")) / 2, copyY + 3,
                            hCopy ? accent() : textSecondary(), false);
                    registerContentHit(copyX, copyY, copyW, 14, clipTop, clipBottom, () -> {
                        playClickSound();
                        copyToClipboard(String.join("\n", cb.lines()));
                        showToast("Copied code block to clipboard");
                    }, null);

                    int ly = curY + headerH + 5;
                    for (FormattedCharSequence seq : wrappedLines) {
                        ctx.drawString(this.font, seq, docX + codePad, ly, accentSoft(), false);
                        ly += this.font.lineHeight + 2;
                    }
                }
                curY += totalH + 6;
            } else if (block instanceof SeparatorBlock) {
                curY += 6;
                if (isVisible(curY, 2, clipTop, clipBottom)) {
                    ctx.fill(docX, curY, docX + docW, curY + 1, divider());
                }
                curY += 8;
            } else if (block instanceof SpacerBlock sb) {
                curY += sb.heightPx();
            } else if (block instanceof ImageBlock ib) {
                CachedImage img = imageCache.getOrLoad(ib.target());
                if (img != null) {
                    int maxW = Math.min(docW, 560);
                    int maxH = 260;
                    double scale = Math.min(1.0, Math.min((double) maxW / img.width(), (double) maxH / img.height()));
                    int drawW = Math.max(16, (int) Math.round(img.width() * scale));
                    int drawH = Math.max(16, (int) Math.round(img.height() * scale));
                    int captionH = ib.alt().isBlank() ? 0 : (this.font.lineHeight + 4);
                    int totalH = drawH + 8 + captionH;

                    if (isVisible(curY, totalH, clipTop, clipBottom)) {
                        int ix = docX;
                        ctx.fill(ix, curY, ix + drawW + 4, curY + drawH + 4, codeBg());
                        MapStudioRenderUtils.drawBorder(ctx, ix, curY, ix + drawW + 4, curY + drawH + 4, divider(), 1);
                        ctx.drawTexture(img.textureId(), ix + 2, curY + 2, drawW, drawH);
                        if (!ib.alt().isBlank()) {
                            ctx.drawString(this.font, this.font.plainSubstrByWidth(ib.alt(), docW),
                                    ix, curY + drawH + 6, textMuted(), false);
                        }
                    }
                    curY += totalH + 6;
                }
            } else if (block instanceof ModuleConfigBlock mcb) {
                curY += 6;
                int cardH = configRenderer.renderModuleCard(
                        ctx, this.font, mcb.moduleQuery(),
                        docX, curY, docW, clipTop, clipBottom, mouseX, mouseY, allowHover);
                curY += cardH + 8;
            }
        }


        if (inlineSetting != null && inlineBoundsUpdatedThisFrame && inlineEditBox != null
                && inlineEditBox.isVisible()) {
            int bx = inlineEditBox.getX() - 4;
            int by = inlineEditBox.getY() - 5;
            int bw = inlineEditBox.getWidth() + 8;
            int bh = 18;
            ctx.fill(bx, by, bx + bw, by + bh, inputBg());
            MapStudioRenderUtils.drawBorder(ctx, bx, by, bx + bw, by + bh, accent(), 1);
            ctx.renderWidget(inlineEditBox, mouseX, mouseY, delta);
        }

        ctx.disableScissor();


        int totalDocH = (curY - startY) + 20;
        int viewportH = Math.max(10, clipBottom - clipTop);
        contentMaxScroll = Math.max(0, totalDocH - viewportH);
        contentScroll = Mth.clamp(contentScroll, 0, contentMaxScroll);


        scrollbarX = x + w - 7;
        scrollbarY = clipTop + 4;
        scrollbarH = Math.max(20, viewportH - 8);
        if (contentMaxScroll > 0) {
            ctx.fill(scrollbarX, scrollbarY, scrollbarX + 4, scrollbarY + scrollbarH, pal.sidebarBg);
            int thumbH = Math.max(22, (int) ((double) scrollbarH * viewportH / (viewportH + contentMaxScroll)));
            int trackH = Math.max(1, scrollbarH - thumbH);
            lastContentThumbTrackH = trackH;
            int thumbY = scrollbarY + (int) ((double) trackH * contentScroll / contentMaxScroll);
            boolean hThumb = allowHover && inRect(mouseX, mouseY, scrollbarX - 3, thumbY, 10, thumbH);
            ctx.fill(scrollbarX, thumbY, scrollbarX + 4, thumbY + thumbH,
                    draggingContentScroll || hThumb ? accent() : pal.textMuted);
        }
    }

    private void renderFooter(CompatGraphics ctx, DocEntry activeEntry, int x, int y, int w, int h) {
        ctx.fill(x, y, x + w, y + h, footerBg());

        long now = System.currentTimeMillis();
        if (toastMessage != null && now < toastUntilMs) {
            ctx.drawString(this.font, toastMessage, x + 10, y + 5, accentSoft(), false);
        } else {
            String leftText = activeEntry != null
                    ? "assets/publicaddon/info/" + activeEntry.relativePath()
                    : "assets/publicaddon/info/";
            ctx.drawString(this.font, this.font.plainSubstrByWidth(leftText, Math.max(60, w - 160)),
                    x + 10, y + 5, textMuted(), false);
        }


        int total = library != null ? library.totalEntries() : 0;
        String rightText = activeThemePreset + "  •  " + total + (total == 1 ? " doc" : " docs") + "  •  ESC to close";
        ctx.drawString(this.font, rightText, x + w - this.font.width(rightText) - 10, y + 5, textMuted(), false);
    }

    private void renderTooltip(CompatGraphics ctx, String text, int mouseX, int mouseY) {
        int maxW = Math.min(280, Math.max(120, this.width - 24));
        List<FormattedCharSequence> lines = this.font.split(Component.literal(text), maxW);
        if (lines.isEmpty()) {
            return;
        }
        int boxW = 0;
        for (FormattedCharSequence line : lines) {
            boxW = Math.max(boxW, this.font.width(line));
        }
        boxW += 12;
        int boxH = lines.size() * (this.font.lineHeight + 2) + 8;

        int tx = mouseX + 12;
        int ty = mouseY + 12;
        if (tx + boxW > this.width - 6) {
            tx = Math.max(6, mouseX - boxW - 8);
        }
        if (ty + boxH > this.height - 6) {
            ty = Math.max(6, mouseY - boxH - 8);
        }

        ctx.fill(tx, ty, tx + boxW, ty + boxH, pal.sidebarBg);
        MapStudioRenderUtils.drawBorder(ctx, tx, ty, tx + boxW, ty + boxH, accent(), 1);
        int ly = ty + 5;
        for (FormattedCharSequence line : lines) {
            ctx.drawString(this.font, line, tx + 6, ly, textPrimary(), false);
            ly += this.font.lineHeight + 2;
        }
    }

    private void registerLinkHitIfPresent(List<LinkRef> links, int x, int y, int w, int h,
            int clipTop, int clipBottom, int mouseX, int mouseY, boolean allowHover) {
        if (links == null || links.isEmpty()) {
            return;
        }
        String url = links.get(0).url();
        int top = Math.max(y, clipTop);
        int bottom = Math.min(y + h, clipBottom);
        if (bottom <= top) {
            return;
        }
        if (allowHover && inRect(mouseX, mouseY, x, top, w, bottom - top)) {
            hoveredTooltip = "Left-click: Open " + url + "  |  Right-click: Copy URL";
        }
        contentHits.add(new HitRect(x, top, w, bottom - top, () -> {
            playClickSound();
            openUrl(url);
        }, () -> {
            playClickSound();
            copyToClipboard(url);
            showToast("Copied URL to clipboard");
        }));
    }

    private void registerContentHit(int x, int y, int w, int h, int clipTop, int clipBottom,
            Runnable onLeft, Runnable onRight) {
        int top = Math.max(y, clipTop);
        int bottom = Math.min(y + h, clipBottom);
        if (bottom > top && w > 0) {
            contentHits.add(new HitRect(x, top, w, bottom - top, onLeft, onRight));
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        int mouseX = (int) event.x();
        int mouseY = (int) event.y();
        int button = event.button();

        if (button == InputConstants.MOUSE_BUTTON_LEFT) {


            if (modalSearchBox != null && modalSearchBox.isVisible()
                    && inRect(mouseX, mouseY, modalSearchBox.getX() - 4, modalSearchBox.getY() - 5,
                            modalSearchBox.getWidth() + 8, 20)) {
                focusEditBox(modalSearchBox);
                super.mouseClicked(event, doubleClick);
                return true;
            }
            if (!configRenderer.hasActiveOverlay() && inlineSetting != null && inlineEditBox != null
                    && inlineEditBox.isVisible()
                    && inRect(mouseX, mouseY, inlineEditBox.getX() - 4, inlineEditBox.getY() - 5,
                            inlineEditBox.getWidth() + 8, 18)) {
                focusEditBox(inlineEditBox);
                super.mouseClicked(event, doubleClick);
                return true;
            }
            if (!configRenderer.hasActiveOverlay() && sidebarVisible && sidebarSearchBox != null
                    && sidebarSearchBox.isVisible()
                    && inRect(mouseX, mouseY, sidebarSearchBox.getX() - 5, sidebarSearchBox.getY() - 6,
                            sidebarSearchBox.getWidth() + 10, 20)) {
                closeInlineEditor(true);
                focusEditBox(sidebarSearchBox);
                super.mouseClicked(event, doubleClick);
                return true;
            }

            onLeftClick(mouseX, mouseY);
            return true;
        }

        if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
            onRightClick(mouseX, mouseY);
            return true;
        }

        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        int mouseX = (int) event.x();
        int mouseY = (int) event.y();

        if (configRenderer.isDragging()) {
            configRenderer.updateDrag(mouseX, true);
            return true;
        }
        if (draggingContentScroll && contentMaxScroll > 0) {
            int dy = mouseY - scrollDragStartY;
            int deltaScroll = (int) Math.round((double) dy * contentMaxScroll / Math.max(1, lastContentThumbTrackH));
            contentScroll = Mth.clamp(scrollDragStartOffset + deltaScroll, 0, contentMaxScroll);
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) {
            draggingContentScroll = false;
            configRenderer.updateDrag((int) event.x(), false);
        }
        return super.mouseReleased(event);
    }

    private void onLeftClick(int mouseX, int mouseY) {

        if (themeMenuOpen) {
            for (int i = themeMenuHits.size() - 1; i >= 0; i--) {
                HitRect hr = themeMenuHits.get(i);
                if (hr.contains(mouseX, mouseY) && hr.onLeft() != null) {
                    hr.onLeft().run();
                    return;
                }
            }


            themeMenuOpen = false;
            if (inRect(mouseX, mouseY, themeBtnX, themeBtnY, themeBtnW, themeBtnH)) {
                playClickSound();
                return;
            }
            return;
        }


        if (configRenderer.hasActiveOverlay()) {
            configRenderer.handleLeftClick(mouseX, mouseY);
            return;
        }


        if (inlineSetting != null) {
            closeInlineEditor(true);
        }


        if (contentMaxScroll > 0 && inRect(mouseX, mouseY, scrollbarX - 4, scrollbarY, 12, scrollbarH)) {
            draggingContentScroll = true;
            scrollDragStartY = mouseY;
            scrollDragStartOffset = contentScroll;
            clearEditBoxFocus();
            return;
        }


        for (int i = chromeHits.size() - 1; i >= 0; i--) {
            HitRect hr = chromeHits.get(i);
            if (hr.contains(mouseX, mouseY) && hr.onLeft() != null) {
                clearEditBoxFocus();
                hr.onLeft().run();
                return;
            }
        }


        for (int i = sidebarHits.size() - 1; i >= 0; i--) {
            HitRect hr = sidebarHits.get(i);
            if (hr.contains(mouseX, mouseY) && hr.onLeft() != null) {
                hr.onLeft().run();
                return;
            }
        }


        if (configRenderer.handleLeftClick(mouseX, mouseY)) {
            return;
        }


        for (int i = contentHits.size() - 1; i >= 0; i--) {
            HitRect hr = contentHits.get(i);
            if (hr.contains(mouseX, mouseY) && hr.onLeft() != null) {
                clearEditBoxFocus();
                hr.onLeft().run();
                return;
            }
        }

        clearEditBoxFocus();
    }

    private void onRightClick(int mouseX, int mouseY) {
        if (themeMenuOpen) {
            themeMenuOpen = false;
            return;
        }

        for (int i = chromeHits.size() - 1; i >= 0; i--) {
            HitRect hr = chromeHits.get(i);
            if (hr.contains(mouseX, mouseY) && hr.onRight() != null) {
                hr.onRight().run();
                return;
            }
        }
        if (configRenderer.handleRightClick(mouseX, mouseY)) {
            return;
        }
        for (int i = contentHits.size() - 1; i >= 0; i--) {
            HitRect hr = contentHits.get(i);
            if (hr.contains(mouseX, mouseY) && hr.onRight() != null) {
                hr.onRight().run();
                return;
            }
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        if (themeMenuOpen) {
            return true;
        }
        if (configRenderer.hasActiveOverlay()) {
            return configRenderer.handleScroll(verticalAmount);
        }
        if (sidebarVisible && inRect((int) mouseX, (int) mouseY, sidebarX, sidebarY, sidebarW, sidebarH)) {
            sidebarScroll = Mth.clamp(sidebarScroll + (int) (-verticalAmount * 24.0), 0, sidebarMaxScroll);
            return true;
        }
        if (inRect((int) mouseX, (int) mouseY, contentX, contentY, contentW, contentH)) {
            contentScroll = Mth.clamp(contentScroll + (int) (-verticalAmount * 28.0), 0, contentMaxScroll);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = event.key();


        if (themeMenuOpen && keyCode == InputConstants.KEY_ESCAPE) {
            themeMenuOpen = false;
            return true;
        }


        if (configRenderer.handleKey(keyCode, KeyAction.Press)) {
            return true;
        }


        if (inlineSetting != null && inlineEditBox != null && inlineEditBox.isFocused()) {
            if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_NUMPADENTER) {
                closeInlineEditor(true);
                return true;
            }
            if (keyCode == InputConstants.KEY_ESCAPE) {
                closeInlineEditor(false);
                return true;
            }
            return super.keyPressed(event);
        }


        if (modalSearchBox != null && modalSearchBox.isFocused()) {
            return super.keyPressed(event);
        }


        if (sidebarSearchBox != null && sidebarSearchBox.isFocused()) {
            if (keyCode == InputConstants.KEY_ESCAPE) {
                sidebarSearchBox.setFocused(false);
                this.setFocused(null);
                return true;
            }
            return super.keyPressed(event);
        }


        if (keyCode == InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }


        if (keyCode == InputConstants.KEY_DOWN) {
            contentScroll = Mth.clamp(contentScroll + 28, 0, contentMaxScroll);
            return true;
        }
        if (keyCode == InputConstants.KEY_UP) {
            contentScroll = Mth.clamp(contentScroll - 28, 0, contentMaxScroll);
            return true;
        }
        if (keyCode == InputConstants.KEY_PAGEDOWN) {
            contentScroll = Mth.clamp(contentScroll + Math.max(80, contentH - 40), 0, contentMaxScroll);
            return true;
        }
        if (keyCode == InputConstants.KEY_PAGEUP) {
            contentScroll = Mth.clamp(contentScroll - Math.max(80, contentH - 40), 0, contentMaxScroll);
            return true;
        }
        if (keyCode == InputConstants.KEY_HOME) {
            contentScroll = 0;
            return true;
        }
        if (keyCode == InputConstants.KEY_END) {
            contentScroll = contentMaxScroll;
            return true;
        }

        return super.keyPressed(event);
    }

    private void focusEditBox(EditBox target) {
        if (sidebarSearchBox != null && sidebarSearchBox != target) {
            sidebarSearchBox.setFocused(false);
        }
        if (inlineEditBox != null && inlineEditBox != target) {
            inlineEditBox.setFocused(false);
        }
        if (modalSearchBox != null && modalSearchBox != target) {
            modalSearchBox.setFocused(false);
        }
        if (target != null) {
            this.setFocused(target);
            target.setFocused(true);
        }
    }

    private void clearEditBoxFocus() {
        focusEditBox(null);
        this.setFocused(null);
    }

    private void openUrl(String url) {
        try {
            MultiVersionCompat.openUri(URI.create(url));
            showToast("Opened link in browser");
        } catch (Exception e) {
            copyToClipboard(url);
            showToast("Could not open browser; copied URL instead");
        }
    }

    private void copyToClipboard(String text) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.keyboardHandler != null) {
            mc.keyboardHandler.setClipboard(text);
        }
    }


    @Override
    public void playClickSound() {
        if (this.minecraft != null) {
            this.minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
    }

    @Override
    public void openInlineEditor(Setting<?> setting, int listIndex, String initialValue,
            int x, int y, int w, int h, Consumer<String> onCommit) {
        closeInlineEditor(true);
        if (inlineEditBox == null) {
            return;
        }
        inlineSetting = setting;
        inlineListIndex = listIndex;
        inlineOnCommit = onCommit;
        inlineEditBox.setValue(initialValue != null ? initialValue : "");
        inlineEditBox.moveCursorToEnd(false);
        inlineEditBox.setVisible(true);
        inlineEditBox.setEditable(true);
        updateInlineEditorBounds(x, y, w, h);
        focusEditBox(inlineEditBox);
    }

    @Override
    public boolean isInlineEditorActiveFor(Setting<?> setting, int listIndex) {
        return inlineSetting == setting && inlineListIndex == listIndex;
    }

    @Override
    public void updateInlineEditorBounds(int x, int y, int w, int h) {
        if (inlineEditBox != null) {
            inlineEditBox.setX(x + 4);
            inlineEditBox.setY(y + 5);
            inlineEditBox.setWidth(Math.max(20, w - 8));
            inlineEditBox.setVisible(true);
            inlineBoundsUpdatedThisFrame = true;
        }
    }

    @Override
    public void closeInlineEditor(boolean commit) {
        if (inlineSetting != null) {
            Consumer<String> commitCb = inlineOnCommit;
            String value = inlineEditBox != null ? inlineEditBox.getValue() : "";
            inlineSetting = null;
            inlineListIndex = -1;
            inlineOnCommit = null;
            if (inlineEditBox != null) {
                inlineEditBox.setFocused(false);
                inlineEditBox.setVisible(false);
                inlineEditBox.setEditable(false);
            }
            if (commit && commitCb != null) {
                commitCb.accept(value);
            }
        }
    }

    @Override
    public void showToast(String message) {
        this.toastMessage = message;
        this.toastUntilMs = System.currentTimeMillis() + 3000L;
    }

    @Override
    public void activateModalSearch(String placeholder, String initialValue) {
        if (modalSearchBox != null) {
            modalSearchBox.setValue(initialValue != null ? initialValue : "");
            modalSearchBox.setVisible(true);
            modalSearchBox.setEditable(true);
            focusEditBox(modalSearchBox);
        }
    }

    @Override
    public void deactivateModalSearch() {
        if (modalSearchBox != null) {
            modalSearchBox.setFocused(false);
            modalSearchBox.setVisible(false);
            modalSearchBox.setEditable(false);
            modalSearchBox.setValue("");
        }
    }

    @Override
    public String getModalSearchQuery() {
        return modalSearchBox != null ? modalSearchBox.getValue() : "";
    }

    @Override
    public void positionModalSearch(int x, int y, int w, int h) {
        if (modalSearchBox != null) {
            modalSearchBox.setX(x);
            modalSearchBox.setY(y);
            modalSearchBox.setWidth(Math.max(40, w));
        }
    }

    private static boolean isVisible(int y, int h, int clipTop, int clipBottom) {
        return y + h > clipTop && y < clipBottom;
    }

    private static boolean inRect(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}
