package com.Plumbiller.publicaddon.ui.info;

import com.Plumbiller.publicaddon.chat.PlumbillerChatTheme;
import com.Plumbiller.publicaddon.chat.PlumbillerChatTheme.Palette;
import com.Plumbiller.publicaddon.chat.PlumbillerChatTheme.Preset;
import com.Plumbiller.publicaddon.compat.CompatGraphics;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioRenderUtils;
import com.mojang.blaze3d.platform.InputConstants;
import com.Plumbiller.publicaddon.core.settings.*;
import com.Plumbiller.publicaddon.core.systems.Module;
import com.Plumbiller.publicaddon.core.systems.Modules;
import com.Plumbiller.publicaddon.core.util.Keybind;
import com.Plumbiller.publicaddon.core.util.KeyAction;
import com.Plumbiller.publicaddon.core.util.MeteorPresence;
import com.Plumbiller.publicaddon.core.util.SettingColor;
import net.minecraft.client.gui.Font;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Custom-rendered, Meteor-WidgetScreen-free configuration cards for embedded [[ModuleName]] blocks.
 * Supports all Meteor setting types used across PlumbillerPublic (Bool, Int, Double, String, Enum,
 * Color, StringList, ItemList, BlockList, Keybind, plus graceful fallback) with built-in native
 * dropdowns, RGBA + Rainbow color picker modal, and searchable Item/Block picker modals.
 */
public final class InfoConfigRenderer {
    private static final int RELAY_ROW = 14;
    private static final int CAPE_PANEL_HEIGHT = 22 + 20 + RELAY_ROW * com.Plumbiller.publicaddon.modules.CustomCapes.RELAY_FIELDS.size() + 26;
    // Active theme palette (updated each frame from ModInfoScreen)
    private Palette pal = PlumbillerChatTheme.preset(Preset.DISCORD_DARK);

    private int cardBg() { return pal.cardBg; }
    private int cardHeaderBg() { return pal.headerBg; }
    private int cardBorder() { return pal.divider; }
    private int groupHeaderBg() { return pal.sidebarBg; }
    private int rowHoverBg() { return pal.msgHoverBg; }
    private int inputBg() { return pal.inputBg; }
    private int inputBorder() { return pal.divider; }
    private int btnBg() { return pal.cardHoverBg; }
    private int btnHover() { return pal.cardSelectedBg; }
    private int accent() { return pal.accent; }
    private int accentHover() { return pal.accentHover; }
    private int success() { return pal.success; }
    private int danger() { return pal.danger; }
    private int textPrimary() { return pal.textPrimary; }
    private int textSecondary() { return pal.textSecondary; }
    private int textMuted() { return pal.textMuted; }

    public void setPalette(Palette palette) {
        if (palette != null) {
            this.pal = palette;
        }
    }

    private static final int[] COLOR_PRESETS = {
            0xFF38BDF8, 0xFF6366F1, 0xFFA855F7, 0xFFEC4899,
            0xFFEF4444, 0xFFF97316, 0xFFEAB308, 0xFF22C55E,
            0xFF14B8A6, 0xFFFFFFFF, 0xFF94A3B8, 0xFF1E293B
    };

    public interface Host {
        void playClickSound();

        void openInlineEditor(Setting<?> setting, int listIndex, String initialValue,
                int x, int y, int w, int h, Consumer<String> onCommit);

        boolean isInlineEditorActiveFor(Setting<?> setting, int listIndex);

        void updateInlineEditorBounds(int x, int y, int w, int h);

        void closeInlineEditor(boolean commit);

        void showToast(String message);

        void activateModalSearch(String placeholder, String initialValue);

        void deactivateModalSearch();

        String getModalSearchQuery();

        void positionModalSearch(int x, int y, int w, int h);
    }

    private record HitRect(int x, int y, int w, int h, Runnable onLeftClick, Runnable onRightClick) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private record SliderDrag(
            IntSetting intSetting,
            DoubleSetting doubleSetting,
            ColorSetting colorSetting,
            int colorChannel, // 0=R, 1=G, 2=B, 3=A
            int trackX,
            int trackW
    ) {
    }

    private record OpenDropdown(
            EnumSetting<?> setting,
            Object[] values,
            int x,
            int y,
            int w,
            int scrollOffset
    ) {
    }

    private final Host host;

    private final Set<String> collapsedGroups = new HashSet<>();
    private final Map<meteordevelopment.meteorclient.systems.modules.Module, MeteorModuleConfigProxy> meteorModuleProxies = new IdentityHashMap<>();
    private final List<HitRect> contentHits = new ArrayList<>();
    private final List<HitRect> overlayHits = new ArrayList<>();

    private SliderDrag activeDrag = null;
    private OpenDropdown openDropdown = null;
    private KeybindSetting capturingKeybind = null;

    // Color picker modal
    private ColorSetting colorModalSetting = null;

    // Item / Block list picker modal
    private ItemListSetting itemModalSetting = null;
    private BlockListSetting blockModalSetting = null;
    private boolean listModalOnlySelected = false;
    private int listModalScroll = 0;
    private int listModalMaxScroll = 0;

    // Lazily cached sorted item & block registries
    private List<Item> cachedAllItems = null;
    private List<Block> cachedAllBlocks = null;

    private String hoveredTooltip = null;
    private boolean dirtySettings = false;

    public InfoConfigRenderer(Host host) {
        this.host = host;
    }

    public void beginFrame() {
        contentHits.clear();
        overlayHits.clear();
        hoveredTooltip = null;
    }

    public String getHoveredTooltip() {
        return hoveredTooltip;
    }

    public boolean hasActiveOverlay() {
        return colorModalSetting != null || itemModalSetting != null || blockModalSetting != null || openDropdown != null;
    }

    public boolean isCapturingKeybind() {
        return capturingKeybind != null;
    }

    public boolean isDragging() {
        return activeDrag != null;
    }

    public boolean isDirty() {
        return dirtySettings;
    }

    public void closeAllOverlays() {
        openDropdown = null;
        capturingKeybind = null;
        colorModalSetting = null;
        if (itemModalSetting != null || blockModalSetting != null) {
            itemModalSetting = null;
            blockModalSetting = null;
            host.deactivateModalSearch();
        }
        activeDrag = null;
    }

    public void saveIfDirty() {
        if (dirtySettings) {
            try {
                Modules.get().save();
            } catch (Exception ignored) {
            }
            dirtySettings = false;
        }
    }

    public Module findModule(String query) {
        if (query == null || query.isBlank()) {
            return null;
        }
        String clean = query.trim()
                .replace(".java", "")
                .replace(".class", "");
        String normQuery = normalizeKey(clean);

        Module titleMatch = null;
        Module normMatch = null;
        for (Module module : Modules.get().getAll()) {
            if (module.getClass().getSimpleName().equalsIgnoreCase(clean)) {
                return module;
            }
            if (module.name != null && module.name.equalsIgnoreCase(clean)) {
                return module;
            }
            if (module.title != null && module.title.equalsIgnoreCase(clean)) {
                titleMatch = module;
            }
            if (normMatch == null) {
                if (normalizeKey(module.getClass().getSimpleName()).equals(normQuery)
                        || normalizeKey(module.name).equals(normQuery)
                        || normalizeKey(module.title).equals(normQuery)) {
                    normMatch = module;
                }
            }
        }
        if (titleMatch != null || normMatch != null) return titleMatch != null ? titleMatch : normMatch;
        if (!MeteorPresence.isMeteorLoaded()) return null;

        for (meteordevelopment.meteorclient.systems.modules.Module module
                : meteordevelopment.meteorclient.systems.modules.Modules.get().getAll()) {
            if (module.name.equalsIgnoreCase(clean) || module.title.equalsIgnoreCase(clean)
                    || normalizeKey(module.name).equals(normQuery) || normalizeKey(module.title).equals(normQuery)
                    || normalizeKey(module.getClass().getSimpleName()).equals(normQuery)) {
                return meteorModuleProxies.computeIfAbsent(module, MeteorModuleConfigProxy::new);
            }
        }
        return null;
    }

    private static String normalizeKey(String s) {
        if (s == null) {
            return "";
        }
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    /**
     * Renders an embedded [[ModuleName]] configuration card at (x, y) with width w.
     * Returns total rendered height in pixels.
     */
    public int renderModuleCard(CompatGraphics ctx, Font font, String moduleQuery,
            int x, int y, int w, int clipTop, int clipBottom, int mouseX, int mouseY, boolean allowHover) {
        Module module = findModule(moduleQuery);
        if (module == null) {
            int h = 28;
            if (isVisible(y, h, clipTop, clipBottom)) {
                ctx.fill(x, y, x + w, y + h, cardBg());
                MapStudioRenderUtils.drawBorder(ctx, x, y, x + w, y + h, 0xFF7F1D1D, 1);
                ctx.drawString(font, "Module not found: " + moduleQuery, x + 10, y + 10, 0xFFFCA5A5, false);
            }
            return h;
        }

        if (module instanceof MeteorModuleConfigProxy proxy) proxy.syncFromDelegate();

        int totalH = measureModuleCard(module);
        boolean cardVisible = isVisible(y, totalH, clipTop, clipBottom);
        if (!cardVisible) {
            return totalH;
        }

        // Card container
        ctx.fill(x, y, x + w, y + totalH, cardBg());
        MapStudioRenderUtils.drawBorder(ctx, x, y, x + w, y + totalH, cardBorder(), 1);

        int curY = y + 1;
        int innerX = x + 1;
        int innerW = w - 2;

        // Card Header (28px)
        int headerH = 28;
        ctx.fill(innerX, curY, innerX + innerW, curY + headerH, cardHeaderBg());
        ctx.fill(innerX, curY, innerX + 3, curY + headerH, module.isActive() ? success() : accent());

        String titleText = (module.title != null && !module.title.isBlank() ? module.title : formatSettingName(module.name))
                + " Configuration";
        int toggleW = 54;
        int resetAllW = 46;
        int rightBtnsW = toggleW + resetAllW + 18;
        String clippedTitle = font.plainSubstrByWidth(titleText, Math.max(40, innerW - rightBtnsW - 14));
        ctx.drawString(font, clippedTitle, innerX + 10, curY + 10, textPrimary(), false);

        // Toggle Module ON/OFF button
        int toggleX = innerX + innerW - toggleW - resetAllW - 14;
        int toggleY = curY + 5;
        boolean active = module.isActive();
        boolean hToggle = allowHover && inClip(mouseY, clipTop, clipBottom) && inRect(mouseX, mouseY, toggleX, toggleY, toggleW, 18);
        int toggleBg = active ? (hToggle ? 0xFF16A34A : 0xFF15803D) : (hToggle ? btnHover() : btnBg());
        ctx.fill(toggleX, toggleY, toggleX + toggleW, toggleY + 18, toggleBg);
        MapStudioRenderUtils.drawBorder(ctx, toggleX, toggleY, toggleX + toggleW, toggleY + 18,
                active ? success() : inputBorder(), 1);
        String toggleLbl = active ? "ON" : "OFF";
        ctx.drawString(font, toggleLbl, toggleX + (toggleW - font.width(toggleLbl)) / 2, toggleY + 5, 0xFFFFFFFF, false);
        registerContentHit(toggleX, toggleY, toggleW, 18, clipTop, clipBottom, () -> {
            host.playClickSound();
            module.toggle();
            dirtySettings = true;
            host.showToast(module.title + (module.isActive() ? " enabled" : " disabled"));
        }, null);
        if (hToggle) {
            hoveredTooltip = active ? "Click to disable " + module.title : "Click to enable " + module.title;
        }

        // Reset All button
        int resetX = innerX + innerW - resetAllW - 8;
        int resetY = curY + 5;
        boolean hResetAll = allowHover && inClip(mouseY, clipTop, clipBottom) && inRect(mouseX, mouseY, resetX, resetY, resetAllW, 18);
        ctx.fill(resetX, resetY, resetX + resetAllW, resetY + 18, hResetAll ? btnHover() : btnBg());
        MapStudioRenderUtils.drawBorder(ctx, resetX, resetY, resetX + resetAllW, resetY + 18, inputBorder(), 1);
        String resetLbl = "Reset";
        ctx.drawString(font, resetLbl, resetX + (resetAllW - font.width(resetLbl)) / 2, resetY + 5, textSecondary(), false);
        registerContentHit(resetX, resetY, resetAllW, 18, clipTop, clipBottom, () -> {
            host.playClickSound();
            host.closeInlineEditor(false);
            for (SettingGroup g : module.settings) {
                for (Setting<?> s : g) {
                    s.reset();
                }
            }
            dirtySettings = true;
            host.showToast("Reset all settings for " + module.title);
        }, null);
        if (hResetAll) {
            hoveredTooltip = "Reset all settings in " + module.title + " to defaults";
        }

        curY += headerH;
        if (module instanceof com.Plumbiller.publicaddon.modules.CustomCapes capes) {
            ctx.fill(innerX, curY, innerX + innerW, curY + 22, btnBg());
            ctx.drawString(font, "Open Cape Editor", innerX + 10, curY + 7, textPrimary(), false);
            registerContentHit(innerX, curY, innerW, 22, clipTop, clipBottom, capes::edit, null);
            curY += 22;
            ctx.drawString(font, "Relay Information", innerX + 10, curY + 6, accent(), false);
            curY += 20;
            var fields = com.Plumbiller.publicaddon.modules.CustomCapes.RELAY_FIELDS;
            var values = capes.relayInfo();
            int column = Math.min(126, innerW * 2 / 5);
            for (int i = 0; i < fields.size(); i++) {
                String value = values.get(i);
                int color = value.equals("Connected") || value.equals("Authenticated") || value.equals("Sharing")
                        ? success() : textPrimary();
                if (isVisible(curY, RELAY_ROW, clipTop, clipBottom)) {
                    ctx.drawString(font, font.plainSubstrByWidth(fields.get(i), column - 12), innerX + 10, curY + 2, textSecondary(), false);
                    ctx.drawString(font, font.plainSubstrByWidth(value, innerW - column - 8), innerX + column, curY + 2, color, false);
                    if (allowHover && inClip(mouseY, clipTop, clipBottom) && inRect(mouseX, mouseY, innerX, curY, innerW, RELAY_ROW))
                        hoveredTooltip = fields.get(i) + ": " + value;
                }
                curY += RELAY_ROW;
            }
            int width = (innerW - 24) / 2;
            for (int i = 0; i < 2; i++) {
                int bx = innerX + 8 + i * (width + 8);
                String label = i == 0 ? "Reconnect" : "Clear Cache";
                boolean hover = allowHover && inClip(mouseY, clipTop, clipBottom) && inRect(mouseX, mouseY, bx, curY, width, 20);
                ctx.fill(bx, curY, bx + width, curY + 20, hover ? btnHover() : btnBg());
                ctx.drawString(font, label, bx + (width - font.width(label)) / 2, curY + 6, textPrimary(), false);
                registerContentHit(bx, curY, width, 20, clipTop, clipBottom, i == 0 ? capes::reconnect : capes::clearCache, null);
            }
            curY += 26;
        }
        ctx.fill(innerX, curY, innerX + innerW, curY + 1, cardBorder());
        curY += 1;

        // Setting Groups
        for (SettingGroup group : module.settings) {
            List<Setting<?>> visible = getVisibleSettings(group);
            if (visible.isEmpty()) {
                continue;
            }

            String groupKey = module.name + "::" + group.name;
            boolean collapsed = collapsedGroups.contains(groupKey);

            // Group header bar (22px)
            int gh = 22;
            if (isVisible(curY, gh, clipTop, clipBottom)) {
                boolean hGroup = allowHover && inClip(mouseY, clipTop, clipBottom)
                        && inRect(mouseX, mouseY, innerX, curY, innerW, gh);
                ctx.fill(innerX, curY, innerX + innerW, curY + gh, hGroup ? pal.cardHoverBg : groupHeaderBg());
                String chevron = collapsed ? "> " : "v ";
                ctx.drawString(font, chevron + group.name, innerX + 8, curY + 7, accent(), false);
                String countTag = visible.size() + (visible.size() == 1 ? " setting" : " settings");
                ctx.drawString(font, countTag, innerX + innerW - font.width(countTag) - 10, curY + 7, textMuted(), false);

                registerContentHit(innerX, curY, innerW, gh, clipTop, clipBottom, () -> {
                    host.playClickSound();
                    host.closeInlineEditor(true);
                    if (collapsedGroups.contains(groupKey)) {
                        collapsedGroups.remove(groupKey);
                    } else {
                        collapsedGroups.add(groupKey);
                    }
                }, null);
            }
            curY += gh;

            if (!collapsed) {
                for (Setting<?> setting : visible) {
                    int rowH = measureSettingRow(setting);
                    if (isVisible(curY, rowH, clipTop, clipBottom)) {
                        renderSettingRow(ctx, font, setting, innerX, curY, innerW, rowH,
                                clipTop, clipBottom, mouseX, mouseY, allowHover);
                    }
                    curY += rowH;
                }
            }
            ctx.fill(innerX, curY, innerX + innerW, curY + 1, cardBorder());
            curY += 1;
        }

        return totalH;
    }

    private int measureModuleCard(Module module) {
        int h = 1 + 28 + 1; // border + header + divider
        if (module instanceof com.Plumbiller.publicaddon.modules.CustomCapes) h += CAPE_PANEL_HEIGHT;
        for (SettingGroup group : module.settings) {
            List<Setting<?>> visible = getVisibleSettings(group);
            if (visible.isEmpty()) {
                continue;
            }
            h += 22; // group header
            String groupKey = module.name + "::" + group.name;
            if (!collapsedGroups.contains(groupKey)) {
                for (Setting<?> s : visible) {
                    h += measureSettingRow(s);
                }
            }
            h += 1;
        }
        return h + 1; // bottom border
    }

    private int measureSettingRow(Setting<?> setting) {
        if (setting instanceof StringListSetting listSetting) {
            int count = listSetting.get() != null ? listSetting.get().size() : 0;
            // header row (24) + each item (22) + add button row (24) + bottom padding (4)
            return 24 + (count * 22) + 24 + 4;
        }
        return 26;
    }

    private List<Setting<?>> getVisibleSettings(SettingGroup group) {
        List<Setting<?>> visible = new ArrayList<>();
        for (Setting<?> setting : group) {
            try {
                if (setting.isVisible()) {
                    visible.add(setting);
                }
            } catch (Exception ignored) {
            }
        }
        return visible;
    }

    private void renderSettingRow(CompatGraphics ctx, Font font, Setting<?> setting,
            int x, int y, int w, int h, int clipTop, int clipBottom,
            int mouseX, int mouseY, boolean allowHover) {
        boolean rowHover = allowHover && inClip(mouseY, clipTop, clipBottom) && inRect(mouseX, mouseY, x, y, w, 26);
        if (rowHover) {
            ctx.fill(x, y, x + w, y + 26, rowHoverBg());
        }

        int pad = 10;
        int resetSize = 18;
        int resetX = x + w - pad - resetSize;
        int resetY = y + 4;

        // Label on left (up to ~42% of row width)
        int labelMaxW = Math.max(70, (int) (w * 0.42) - pad);
        String label = setting.title;
        String clippedLabel = font.plainSubstrByWidth(label, labelMaxW);
        ctx.drawString(font, clippedLabel, x + pad, y + 9, textPrimary(), false);

        if (rowHover && mouseX < x + pad + labelMaxW + 8 && setting.description != null && !setting.description.isBlank()) {
            hoveredTooltip = setting.description;
        }

        // Control area between label and reset button
        int ctrlX = x + pad + labelMaxW + 8;
        int ctrlW = Math.max(70, resetX - 8 - ctrlX);
        int ctrlY = y + 4;
        int ctrlH = 18;

        if (setting instanceof BoolSetting boolSetting) {
            renderBoolControl(ctx, font, boolSetting, ctrlX, ctrlY, ctrlW, ctrlH, clipTop, clipBottom, mouseX, mouseY, allowHover);
        } else if (setting instanceof IntSetting intSetting) {
            renderIntControl(ctx, font, intSetting, ctrlX, ctrlY, ctrlW, ctrlH, clipTop, clipBottom, mouseX, mouseY, allowHover);
        } else if (setting instanceof DoubleSetting doubleSetting) {
            renderDoubleControl(ctx, font, doubleSetting, ctrlX, ctrlY, ctrlW, ctrlH, clipTop, clipBottom, mouseX, mouseY, allowHover);
        } else if (setting instanceof StringSetting stringSetting) {
            renderStringControl(ctx, font, stringSetting, ctrlX, ctrlY, ctrlW, ctrlH, clipTop, clipBottom, mouseX, mouseY, allowHover);
        } else if (setting instanceof EnumSetting<?> enumSetting) {
            renderEnumControl(ctx, font, enumSetting, ctrlX, ctrlY, ctrlW, ctrlH, clipTop, clipBottom, mouseX, mouseY, allowHover);
        } else if (setting instanceof ColorSetting colorSetting) {
            renderColorControl(ctx, font, colorSetting, ctrlX, ctrlY, ctrlW, ctrlH, clipTop, clipBottom, mouseX, mouseY, allowHover);
        } else if (setting instanceof StringListSetting listSetting) {
            renderStringListControl(ctx, font, listSetting, x, y, w, ctrlX, ctrlY, ctrlW, clipTop, clipBottom, mouseX, mouseY, allowHover);
        } else if (setting instanceof ItemListSetting itemListSetting) {
            renderItemListControl(ctx, font, itemListSetting, ctrlX, ctrlY, ctrlW, ctrlH, clipTop, clipBottom, mouseX, mouseY, allowHover);
        } else if (setting instanceof BlockListSetting blockListSetting) {
            renderBlockListControl(ctx, font, blockListSetting, ctrlX, ctrlY, ctrlW, ctrlH, clipTop, clipBottom, mouseX, mouseY, allowHover);
        } else if (setting instanceof KeybindSetting keybindSetting) {
            renderKeybindControl(ctx, font, keybindSetting, ctrlX, ctrlY, ctrlW, ctrlH, clipTop, clipBottom, mouseX, mouseY, allowHover);
        } else {
            String val = String.valueOf(setting.get());
            ctx.drawString(font, font.plainSubstrByWidth(val, ctrlW), ctrlX, ctrlY + 5, textMuted(), false);
        }

        // Per-setting Reset button
        boolean hReset = allowHover && inClip(mouseY, clipTop, clipBottom)
                && inRect(mouseX, mouseY, resetX, resetY, resetSize, resetSize);
        ctx.fill(resetX, resetY, resetX + resetSize, resetY + resetSize, hReset ? btnHover() : btnBg());
        MapStudioRenderUtils.drawBorder(ctx, resetX, resetY, resetX + resetSize, resetY + resetSize, inputBorder(), 1);
        ctx.drawString(font, "R", resetX + (resetSize - font.width("R")) / 2, resetY + 5,
                hReset ? textPrimary() : textMuted(), false);
        if (hReset) {
            hoveredTooltip = "Reset " + label + " to default";
        }
        registerContentHit(resetX, resetY, resetSize, resetSize, clipTop, clipBottom, () -> {
            host.playClickSound();
            host.closeInlineEditor(false);
            setting.reset();
            dirtySettings = true;
        }, null);
    }

    private void renderBoolControl(CompatGraphics ctx, Font font, BoolSetting setting,
            int x, int y, int w, int h, int clipTop, int clipBottom,
            int mouseX, int mouseY, boolean allowHover) {
        boolean val = Boolean.TRUE.equals(setting.get());
        int swW = 36;
        int swH = 16;
        int swX = x + w - swW;
        int swY = y + (h - swH) / 2;
        boolean hovered = allowHover && inClip(mouseY, clipTop, clipBottom) && inRect(mouseX, mouseY, swX, swY, swW, swH);

        int trackCol = val ? (hovered ? 0xFF16A34A : 0xFF15803D) : (hovered ? 0xFF334155 : 0xFF252D3D);
        ctx.fill(swX, swY, swX + swW, swY + swH, trackCol);
        MapStudioRenderUtils.drawBorder(ctx, swX, swY, swX + swW, swY + swH, val ? success() : inputBorder(), 1);

        int knobW = 14;
        int knobX = val ? (swX + swW - knobW - 2) : (swX + 2);
        ctx.fill(knobX, swY + 2, knobX + knobW, swY + swH - 2, 0xFFF8FAFC);

        String stateLbl = val ? "Enabled" : "Disabled";
        ctx.drawString(font, stateLbl, swX - font.width(stateLbl) - 8, y + 5, val ? success() : textMuted(), false);

        registerContentHit(swX - 48, swY - 1, swW + 48, swH + 2, clipTop, clipBottom, () -> {
            host.playClickSound();
            host.closeInlineEditor(true);
            setting.set(!val);
            dirtySettings = true;
        }, null);
    }

    private void renderIntControl(CompatGraphics ctx, Font font, IntSetting setting,
            int x, int y, int w, int h, int clipTop, int clipBottom,
            int mouseX, int mouseY, boolean allowHover) {
        boolean hasSlider = setting.sliderMax > setting.sliderMin;
        int valBoxW = Math.min(64, Math.max(44, w / 3));
        int valBoxX = x + w - valBoxW;

        if (hasSlider && w > valBoxW + 44) {
            int trackX = x;
            int trackW = valBoxX - 8 - trackX;
            int trackY = y + 7;
            int trackH = 4;
            double ratio = Mth.clamp((double) (setting.get() - setting.sliderMin) / (double) (setting.sliderMax - setting.sliderMin), 0.0, 1.0);
            int fillW = (int) Math.round(trackW * ratio);

            ctx.fill(trackX, trackY, trackX + trackW, trackY + trackH, inputBg());
            MapStudioRenderUtils.drawBorder(ctx, trackX, trackY, trackX + trackW, trackY + trackH, inputBorder(), 1);
            if (fillW > 0) {
                ctx.fill(trackX + 1, trackY + 1, trackX + Math.max(2, fillW), trackY + trackH - 1, accent());
            }
            int thumbX = trackX + Mth.clamp(fillW - 3, 0, Math.max(0, trackW - 6));
            ctx.fill(thumbX, y + 3, thumbX + 6, y + h - 3, 0xFFF8FAFC);

            registerContentHit(trackX - 2, y, trackW + 4, h, clipTop, clipBottom, () -> {
                host.closeInlineEditor(true);
                activeDrag = new SliderDrag(setting, null, null, -1, trackX, trackW);
                applyDrag(mouseX);
            }, null);
        }

        // Value box (click to type exact integer)
        boolean editing = host.isInlineEditorActiveFor(setting, -1);
        if (editing) {
            host.updateInlineEditorBounds(valBoxX, y, valBoxW, h);
        } else {
            boolean hv = allowHover && inClip(mouseY, clipTop, clipBottom) && inRect(mouseX, mouseY, valBoxX, y, valBoxW, h);
            ctx.fill(valBoxX, y, valBoxX + valBoxW, y + h, inputBg());
            MapStudioRenderUtils.drawBorder(ctx, valBoxX, y, valBoxX + valBoxW, y + h, hv ? accent() : inputBorder(), 1);
            String txt = String.valueOf(setting.get());
            ctx.drawString(font, font.plainSubstrByWidth(txt, valBoxW - 8), valBoxX + 4, y + 5, textPrimary(), false);
            registerContentHit(valBoxX, y, valBoxW, h, clipTop, clipBottom, () -> {
                host.playClickSound();
                host.openInlineEditor(setting, -1, String.valueOf(setting.get()), valBoxX, y, valBoxW, h, raw -> {
                    try {
                        int parsed = Integer.parseInt(raw.trim());
                        parsed = Mth.clamp(parsed, setting.min, setting.max);
                        setting.set(parsed);
                        dirtySettings = true;
                    } catch (NumberFormatException ignored) {
                    }
                });
            }, null);
        }
    }

    private void renderDoubleControl(CompatGraphics ctx, Font font, DoubleSetting setting,
            int x, int y, int w, int h, int clipTop, int clipBottom,
            int mouseX, int mouseY, boolean allowHover) {
        boolean hasSlider = setting.sliderMax > setting.sliderMin;
        int valBoxW = Math.min(68, Math.max(48, w / 3));
        int valBoxX = x + w - valBoxW;

        if (hasSlider && w > valBoxW + 44) {
            int trackX = x;
            int trackW = valBoxX - 8 - trackX;
            int trackY = y + 7;
            int trackH = 4;
            double ratio = Mth.clamp((setting.get() - setting.sliderMin) / (setting.sliderMax - setting.sliderMin), 0.0, 1.0);
            int fillW = (int) Math.round(trackW * ratio);

            ctx.fill(trackX, trackY, trackX + trackW, trackY + trackH, inputBg());
            MapStudioRenderUtils.drawBorder(ctx, trackX, trackY, trackX + trackW, trackY + trackH, inputBorder(), 1);
            if (fillW > 0) {
                ctx.fill(trackX + 1, trackY + 1, trackX + Math.max(2, fillW), trackY + trackH - 1, accent());
            }
            int thumbX = trackX + Mth.clamp(fillW - 3, 0, Math.max(0, trackW - 6));
            ctx.fill(thumbX, y + 3, thumbX + 6, y + h - 3, 0xFFF8FAFC);

            registerContentHit(trackX - 2, y, trackW + 4, h, clipTop, clipBottom, () -> {
                host.closeInlineEditor(true);
                activeDrag = new SliderDrag(null, setting, null, -1, trackX, trackW);
                applyDrag(mouseX);
            }, null);
        }

        String formatted = formatDouble(setting.get(), setting.decimalPlaces);
        boolean editing = host.isInlineEditorActiveFor(setting, -1);
        if (editing) {
            host.updateInlineEditorBounds(valBoxX, y, valBoxW, h);
        } else {
            boolean hv = allowHover && inClip(mouseY, clipTop, clipBottom) && inRect(mouseX, mouseY, valBoxX, y, valBoxW, h);
            ctx.fill(valBoxX, y, valBoxX + valBoxW, y + h, inputBg());
            MapStudioRenderUtils.drawBorder(ctx, valBoxX, y, valBoxX + valBoxW, y + h, hv ? accent() : inputBorder(), 1);
            ctx.drawString(font, font.plainSubstrByWidth(formatted, valBoxW - 8), valBoxX + 4, y + 5, textPrimary(), false);
            registerContentHit(valBoxX, y, valBoxW, h, clipTop, clipBottom, () -> {
                host.playClickSound();
                host.openInlineEditor(setting, -1, formatted, valBoxX, y, valBoxW, h, raw -> {
                    try {
                        double parsed = Double.parseDouble(raw.trim().replace(',', '.'));
                        parsed = Mth.clamp(parsed, setting.min, setting.max);
                        setting.set(parsed);
                        dirtySettings = true;
                    } catch (NumberFormatException ignored) {
                    }
                });
            }, null);
        }
    }

    private void renderStringControl(CompatGraphics ctx, Font font, StringSetting setting,
            int x, int y, int w, int h, int clipTop, int clipBottom,
            int mouseX, int mouseY, boolean allowHover) {
        boolean editing = host.isInlineEditorActiveFor(setting, -1);
        if (editing) {
            host.updateInlineEditorBounds(x, y, w, h);
            return;
        }
        boolean hovered = allowHover && inClip(mouseY, clipTop, clipBottom) && inRect(mouseX, mouseY, x, y, w, h);
        ctx.fill(x, y, x + w, y + h, inputBg());
        MapStudioRenderUtils.drawBorder(ctx, x, y, x + w, y + h, hovered ? accent() : inputBorder(), 1);

        String val = setting.get() != null ? setting.get() : "";
        boolean isPlaceholder = val.isEmpty() && setting.placeholder != null && !setting.placeholder.isEmpty();
        String shown = isPlaceholder ? setting.placeholder : val;
        ctx.drawString(font, font.plainSubstrByWidth(shown, w - 10), x + 5, y + 5,
                isPlaceholder ? textMuted() : textPrimary(), false);

        registerContentHit(x, y, w, h, clipTop, clipBottom, () -> {
            host.playClickSound();
            host.openInlineEditor(setting, -1, val, x, y, w, h, raw -> {
                String filtered = raw == null ? "" : raw;
                setting.set(filtered);
                dirtySettings = true;
            });
        }, null);
    }

    private void renderEnumControl(CompatGraphics ctx, Font font, EnumSetting<?> setting,
            int x, int y, int w, int h, int clipTop, int clipBottom,
            int mouseX, int mouseY, boolean allowHover) {
        boolean isOpen = openDropdown != null && openDropdown.setting() == setting;
        boolean hovered = allowHover && inClip(mouseY, clipTop, clipBottom) && inRect(mouseX, mouseY, x, y, w, h);

        ctx.fill(x, y, x + w, y + h, isOpen ? pal.cardSelectedBg : (hovered ? btnHover() : btnBg()));
        MapStudioRenderUtils.drawBorder(ctx, x, y, x + w, y + h, isOpen || hovered ? accent() : inputBorder(), 1);

        String val = setting.get() != null ? setting.get().toString() : "";
        ctx.drawString(font, font.plainSubstrByWidth(val, w - 20), x + 6, y + 5, textPrimary(), false);
        ctx.drawString(font, isOpen ? "^" : "v", x + w - 12, y + 5, accent(), false);

        Object[] constants = setting.get() != null ? setting.get().getClass().getEnumConstants() : null;
        registerContentHit(x, y, w, h, clipTop, clipBottom, () -> {
            host.playClickSound();
            host.closeInlineEditor(true);
            if (isOpen) {
                openDropdown = null;
            } else if (constants != null && constants.length > 0) {
                openDropdown = new OpenDropdown(setting, constants, x, y + h + 2, w, 0);
            }
        }, () -> {
            // Right-click cycles enum quickly!
            if (constants != null && constants.length > 0) {
                host.playClickSound();
                int idx = 0;
                for (int i = 0; i < constants.length; i++) {
                    if (constants[i].equals(setting.get())) {
                        idx = i;
                        break;
                    }
                }
                setEnumValue(setting, constants[(idx + 1) % constants.length]);
                dirtySettings = true;
            }
        });
    }

    private void renderColorControl(CompatGraphics ctx, Font font, ColorSetting setting,
            int x, int y, int w, int h, int clipTop, int clipBottom,
            int mouseX, int mouseY, boolean allowHover) {
        SettingColor col = setting.get();
        int argb = col != null ? toArgb(col) : 0xFFFFFFFF;

        int editW = 48;
        int editX = x + w - editW;
        int swatchW = Math.max(28, Math.min(54, w - editW - 6));
        int swatchX = editX - swatchW - 6;

        MapStudioRenderUtils.drawCheckerboard(ctx, swatchX, y, swatchW, h, 4);
        ctx.fill(swatchX, y, swatchX + swatchW, y + h, argb);
        MapStudioRenderUtils.drawBorder(ctx, swatchX, y, swatchX + swatchW, y + h, inputBorder(), 1);

        if (col != null && col.rainbow) {
            ctx.drawString(font, "RBW", swatchX + 3, y + 5, 0xFFFFFFFF, true);
        }

        String hex = String.format("#%02X%02X%02X", col != null ? col.r : 255, col != null ? col.g : 255, col != null ? col.b : 255);
        if (swatchX - x >= font.width(hex) + 6) {
            ctx.drawString(font, hex, swatchX - font.width(hex) - 6, y + 5, textMuted(), false);
        }

        boolean hovered = allowHover && inClip(mouseY, clipTop, clipBottom) && inRect(mouseX, mouseY, editX, y, editW, h);
        ctx.fill(editX, y, editX + editW, y + h, hovered ? btnHover() : btnBg());
        MapStudioRenderUtils.drawBorder(ctx, editX, y, editX + editW, y + h, hovered ? accent() : inputBorder(), 1);
        ctx.drawString(font, "Edit", editX + (editW - font.width("Edit")) / 2, y + 5, textPrimary(), false);

        Runnable openColor = () -> {
            host.playClickSound();
            host.closeInlineEditor(true);
            openDropdown = null;
            colorModalSetting = setting;
        };
        registerContentHit(swatchX, y, swatchW, h, clipTop, clipBottom, openColor, null);
        registerContentHit(editX, y, editW, h, clipTop, clipBottom, openColor, null);
    }

    private void renderStringListControl(CompatGraphics ctx, Font font, StringListSetting setting,
            int rowX, int rowY, int rowW, int ctrlX, int ctrlY, int ctrlW,
            int clipTop, int clipBottom, int mouseX, int mouseY, boolean allowHover) {
        List<String> list = setting.get();
        int count = list != null ? list.size() : 0;
        String countTxt = count + (count == 1 ? " entry" : " entries");
        ctx.drawString(font, countTxt, ctrlX + ctrlW - font.width(countTxt), ctrlY + 5, textMuted(), false);

        int itemX = rowX + 18;
        int itemW = rowW - 36;
        int curY = rowY + 24;

        if (list != null) {
            for (int i = 0; i < list.size(); i++) {
                int idx = i;
                int itemY = curY;
                String itemVal = list.get(i) != null ? list.get(i) : "";
                int delSize = 18;
                int boxW = Math.max(40, itemW - delSize - 4);
                int delX = itemX + boxW + 4;

                if (isVisible(itemY, 20, clipTop, clipBottom)) {
                    boolean editing = host.isInlineEditorActiveFor(setting, idx);
                    if (editing) {
                        host.updateInlineEditorBounds(itemX, itemY, boxW, 18);
                    } else {
                        boolean hb = allowHover && inClip(mouseY, clipTop, clipBottom)
                                && inRect(mouseX, mouseY, itemX, itemY, boxW, 18);
                        ctx.fill(itemX, itemY, itemX + boxW, itemY + 18, inputBg());
                        MapStudioRenderUtils.drawBorder(ctx, itemX, itemY, itemX + boxW, itemY + 18,
                                hb ? accent() : inputBorder(), 1);
                        String shown = itemVal.isEmpty() ? "(empty)" : itemVal;
                        ctx.drawString(font, font.plainSubstrByWidth(shown, boxW - 10), itemX + 5, itemY + 5,
                                itemVal.isEmpty() ? textMuted() : textPrimary(), false);
                        registerContentHit(itemX, itemY, boxW, 18, clipTop, clipBottom, () -> {
                            host.playClickSound();
                            host.openInlineEditor(setting, idx, itemVal, itemX, itemY, boxW, 18, raw -> {
                                List<String> copy = new ArrayList<>(setting.get());
                                if (idx < copy.size()) {
                                    copy.set(idx, raw == null ? "" : raw);
                                    setting.set(copy);
                                    dirtySettings = true;
                                }
                            });
                        }, null);
                    }

                    boolean hd = allowHover && inClip(mouseY, clipTop, clipBottom)
                            && inRect(mouseX, mouseY, delX, itemY, delSize, 18);
                    ctx.fill(delX, itemY, delX + delSize, itemY + 18, hd ? danger() : btnBg());
                    MapStudioRenderUtils.drawBorder(ctx, delX, itemY, delX + delSize, itemY + 18,
                            hd ? danger() : inputBorder(), 1);
                    ctx.drawString(font, "X", delX + (delSize - font.width("X")) / 2, itemY + 5,
                            hd ? 0xFFFFFFFF : textMuted(), false);
                    registerContentHit(delX, itemY, delSize, 18, clipTop, clipBottom, () -> {
                        host.playClickSound();
                        host.closeInlineEditor(false);
                        List<String> copy = new ArrayList<>(setting.get());
                        if (idx < copy.size()) {
                            copy.remove(idx);
                            setting.set(copy);
                            dirtySettings = true;
                        }
                    }, null);
                }
                curY += 22;
            }
        }

        // "+ Add Entry" button
        int addW = 74;
        if (isVisible(curY, 20, clipTop, clipBottom)) {
            boolean ha = allowHover && inClip(mouseY, clipTop, clipBottom)
                    && inRect(mouseX, mouseY, itemX, curY, addW, 18);
            ctx.fill(itemX, curY, itemX + addW, curY + 18, ha ? btnHover() : btnBg());
            MapStudioRenderUtils.drawBorder(ctx, itemX, curY, itemX + addW, curY + 18, ha ? accent() : inputBorder(), 1);
            String addLbl = "+ Add Entry";
            ctx.drawString(font, addLbl, itemX + (addW - font.width(addLbl)) / 2, curY + 5, accent(), false);
            registerContentHit(itemX, curY, addW, 18, clipTop, clipBottom, () -> {
                host.playClickSound();
                host.closeInlineEditor(true);
                List<String> copy = new ArrayList<>(setting.get());
                copy.add("");
                setting.set(copy);
                dirtySettings = true;
            }, null);
        }
    }

    private void renderItemListControl(CompatGraphics ctx, Font font, ItemListSetting setting,
            int x, int y, int w, int h, int clipTop, int clipBottom,
            int mouseX, int mouseY, boolean allowHover) {
        int count = setting.get() != null ? setting.get().size() : 0;
        int btnW = Math.min(110, w);
        int btnX = x + w - btnW;
        boolean hovered = allowHover && inClip(mouseY, clipTop, clipBottom) && inRect(mouseX, mouseY, btnX, y, btnW, h);

        ctx.fill(btnX, y, btnX + btnW, y + h, hovered ? btnHover() : btnBg());
        MapStudioRenderUtils.drawBorder(ctx, btnX, y, btnX + btnW, y + h, hovered ? accent() : inputBorder(), 1);
        String lbl = "Items (" + count + ")";
        ctx.drawString(font, lbl, btnX + (btnW - font.width(lbl)) / 2, y + 5, textPrimary(), false);

        registerContentHit(btnX, y, btnW, h, clipTop, clipBottom, () -> {
            host.playClickSound();
            host.closeInlineEditor(true);
            openDropdown = null;
            colorModalSetting = null;
            blockModalSetting = null;
            itemModalSetting = setting;
            listModalOnlySelected = false;
            listModalScroll = 0;
            host.activateModalSearch("Search items...", "");
        }, null);
    }

    private void renderBlockListControl(CompatGraphics ctx, Font font, BlockListSetting setting,
            int x, int y, int w, int h, int clipTop, int clipBottom,
            int mouseX, int mouseY, boolean allowHover) {
        int count = setting.get() != null ? setting.get().size() : 0;
        int btnW = Math.min(110, w);
        int btnX = x + w - btnW;
        boolean hovered = allowHover && inClip(mouseY, clipTop, clipBottom) && inRect(mouseX, mouseY, btnX, y, btnW, h);

        ctx.fill(btnX, y, btnX + btnW, y + h, hovered ? btnHover() : btnBg());
        MapStudioRenderUtils.drawBorder(ctx, btnX, y, btnX + btnW, y + h, hovered ? accent() : inputBorder(), 1);
        String lbl = "Blocks (" + count + ")";
        ctx.drawString(font, lbl, btnX + (btnW - font.width(lbl)) / 2, y + 5, textPrimary(), false);

        registerContentHit(btnX, y, btnW, h, clipTop, clipBottom, () -> {
            host.playClickSound();
            host.closeInlineEditor(true);
            openDropdown = null;
            colorModalSetting = null;
            itemModalSetting = null;
            blockModalSetting = setting;
            listModalOnlySelected = false;
            listModalScroll = 0;
            host.activateModalSearch("Search blocks...", "");
        }, null);
    }

    private void renderKeybindControl(CompatGraphics ctx, Font font, KeybindSetting setting,
            int x, int y, int w, int h, int clipTop, int clipBottom,
            int mouseX, int mouseY, boolean allowHover) {
        boolean capturing = capturingKeybind == setting;
        int btnW = Math.min(120, w);
        int btnX = x + w - btnW;
        boolean hovered = allowHover && inClip(mouseY, clipTop, clipBottom) && inRect(mouseX, mouseY, btnX, y, btnW, h);

        ctx.fill(btnX, y, btnX + btnW, y + h, capturing ? pal.cardSelectedBg : (hovered ? btnHover() : btnBg()));
        MapStudioRenderUtils.drawBorder(ctx, btnX, y, btnX + btnW, y + h,
                capturing || hovered ? accent() : inputBorder(), 1);

        String lbl = capturing ? "Press key..." : (setting.get() != null ? setting.get().toString() : "None");
        ctx.drawString(font, font.plainSubstrByWidth(lbl, btnW - 8),
                btnX + (btnW - Math.min(btnW - 8, font.width(lbl))) / 2, y + 5,
                capturing ? accent() : textPrimary(), false);

        registerContentHit(btnX, y, btnW, h, clipTop, clipBottom, () -> {
            host.playClickSound();
            host.closeInlineEditor(true);
            capturingKeybind = capturing ? null : setting;
        }, () -> {
            host.playClickSound();
            setting.set(Keybind.none());
            capturingKeybind = null;
            dirtySettings = true;
        });
    }

    /**
     * Renders open dropdowns and picker modals ABOVE the main scissored content pane.
     */
    public void renderOverlays(CompatGraphics ctx, Font font, int screenW, int screenH, int mouseX, int mouseY) {
        if (openDropdown != null) {
            renderDropdownOverlay(ctx, font, screenW, screenH, mouseX, mouseY);
        }
        if (colorModalSetting != null) {
            renderColorModal(ctx, font, screenW, screenH, mouseX, mouseY);
        }
        if (itemModalSetting != null || blockModalSetting != null) {
            renderListPickerModal(ctx, font, screenW, screenH, mouseX, mouseY);
        }
    }

    private void renderDropdownOverlay(CompatGraphics ctx, Font font, int screenW, int screenH, int mouseX, int mouseY) {
        OpenDropdown dd = openDropdown;
        int itemH = 18;
        int maxVisible = Math.min(dd.values().length, 8);
        int menuH = maxVisible * itemH + 4;
        int menuW = Math.max(dd.w(), 110);
        int menuX = Mth.clamp(dd.x(), 8, Math.max(8, screenW - menuW - 8));
        int menuY = dd.y();
        if (menuY + menuH > screenH - 8) {
            menuY = Math.max(8, dd.y() - menuH - 22);
        }

        ctx.fill(menuX, menuY, menuX + menuW, menuY + menuH, pal.cardBg);
        MapStudioRenderUtils.drawBorder(ctx, menuX, menuY, menuX + menuW, menuY + menuH, accent(), 1);

        int maxScroll = Math.max(0, dd.values().length - maxVisible);
        int scroll = Mth.clamp(dd.scrollOffset(), 0, maxScroll);
        final OpenDropdown activeDd;
        if (scroll != dd.scrollOffset()) {
            activeDd = new OpenDropdown(dd.setting(), dd.values(), dd.x(), dd.y(), dd.w(), scroll);
            openDropdown = activeDd;
        } else {
            activeDd = dd;
        }

        Object current = activeDd.setting().get();
        for (int i = 0; i < maxVisible; i++) {
            int idx = scroll + i;
            Object val = activeDd.values()[idx];
            int iy = menuY + 2 + i * itemH;
            boolean selected = val.equals(current);
            boolean hovered = inRect(mouseX, mouseY, menuX + 1, iy, menuW - 2, itemH);

            if (hovered) {
                ctx.fill(menuX + 1, iy, menuX + menuW - 1, iy + itemH, pal.cardHoverBg);
            } else if (selected) {
                ctx.fill(menuX + 1, iy, menuX + menuW - 1, iy + itemH, pal.cardSelectedBg);
            }

            String txt = font.plainSubstrByWidth(val.toString(), menuW - 14);
            ctx.drawString(font, txt, menuX + 7, iy + 5, selected ? accent() : textPrimary(), false);

            overlayHits.add(new HitRect(menuX + 1, iy, menuW - 2, itemH, () -> {
                host.playClickSound();
                setEnumValue(activeDd.setting(), val);
                dirtySettings = true;
                openDropdown = null;
            }, null));
        }
    }

    private void renderColorModal(CompatGraphics ctx, Font font, int screenW, int screenH, int mouseX, int mouseY) {
        ColorSetting setting = colorModalSetting;
        SettingColor col = setting.get();
        if (col == null) {
            colorModalSetting = null;
            return;
        }

        // Dim backdrop
        ctx.fill(0, 0, screenW, screenH, 0xA0000000);

        int mw = Math.min(340, screenW - 24);
        int mh = 248;
        int mx = (screenW - mw) / 2;
        int my = (screenH - mh) / 2;

        ctx.fill(mx, my, mx + mw, my + mh, cardBg());
        MapStudioRenderUtils.drawBorder(ctx, mx, my, mx + mw, my + mh, accent(), 1);

        // Header
        ctx.fill(mx + 1, my + 1, mx + mw - 1, my + 26, cardHeaderBg());
        String title = "Color: " + formatSettingName(setting.name);
        ctx.drawString(font, font.plainSubstrByWidth(title, mw - 38), mx + 10, my + 9, textPrimary(), false);

        int closeX = mx + mw - 24;
        int closeY = my + 4;
        boolean hClose = inRect(mouseX, mouseY, closeX, closeY, 18, 18);
        ctx.fill(closeX, closeY, closeX + 18, closeY + 18, hClose ? danger() : btnBg());
        ctx.drawString(font, "X", closeX + (18 - font.width("X")) / 2, closeY + 5, 0xFFFFFFFF, false);
        overlayHits.add(new HitRect(closeX, closeY, 18, 18, () -> {
            host.playClickSound();
            colorModalSetting = null;
        }, null));

        // Preview bar
        int px = mx + 12;
        int py = my + 34;
        int pw = mw - 24;
        MapStudioRenderUtils.drawCheckerboard(ctx, px, py, pw, 22, 6);
        ctx.fill(px, py, px + pw, py + 22, toArgb(col));
        MapStudioRenderUtils.drawBorder(ctx, px, py, px + pw, py + 22, inputBorder(), 1);
        String hex = String.format("#%02X%02X%02X%02X", col.r, col.g, col.b, col.a);
        ctx.drawString(font, hex, px + (pw - font.width(hex)) / 2, py + 7, 0xFFFFFFFF, true);

        // RGBA Sliders
        String[] labels = { "R", "G", "B", "A" };
        int[] values = { col.r, col.g, col.b, col.a };
        int[] barCols = { 0xFFEF4444, 0xFF22C55E, 0xFF3B82F6, 0xFFCBD5E1 };

        int sy = py + 30;
        for (int ch = 0; ch < 4; ch++) {
            int channel = ch;
            int val = Mth.clamp(values[ch], 0, 255);
            ctx.drawString(font, labels[ch], px, sy + 4, barCols[ch], false);

            int trackX = px + 18;
            int trackW = pw - 54;
            int trackY = sy + 6;
            ctx.fill(trackX, trackY, trackX + trackW, trackY + 6, inputBg());
            MapStudioRenderUtils.drawBorder(ctx, trackX, trackY, trackX + trackW, trackY + 6, inputBorder(), 1);
            int fillW = (int) Math.round((val / 255.0) * (trackW - 2));
            if (fillW > 0) {
                ctx.fill(trackX + 1, trackY + 1, trackX + 1 + fillW, trackY + 5, barCols[ch]);
            }
            int thumbX = trackX + Mth.clamp(fillW - 2, 0, Math.max(0, trackW - 6));
            ctx.fill(thumbX, sy + 2, thumbX + 6, sy + 14, 0xFFF8FAFC);

            String vTxt = String.valueOf(val);
            ctx.drawString(font, vTxt, px + pw - font.width(vTxt), sy + 4, textSecondary(), false);

            overlayHits.add(new HitRect(trackX - 2, sy, trackW + 4, 16, () -> {
                activeDrag = new SliderDrag(null, null, setting, channel, trackX, trackW);
                applyDrag(mouseX);
            }, null));

            sy += 22;
        }

        // Rainbow toggle
        int rbY = sy + 4;
        ctx.drawString(font, "Rainbow Mode", px, rbY + 4, textPrimary(), false);
        int swW = 36;
        int swX = px + pw - swW;
        boolean hRb = inRect(mouseX, mouseY, swX, rbY, swW, 16);
        ctx.fill(swX, rbY, swX + swW, rbY + 16, col.rainbow ? (hRb ? 0xFF16A34A : 0xFF15803D) : (hRb ? btnHover() : btnBg()));
        MapStudioRenderUtils.drawBorder(ctx, swX, rbY, swX + swW, rbY + 16, col.rainbow ? success() : inputBorder(), 1);
        int knobX = col.rainbow ? (swX + swW - 16) : (swX + 2);
        ctx.fill(knobX, rbY + 2, knobX + 14, rbY + 14, 0xFFF8FAFC);
        overlayHits.add(new HitRect(swX, rbY, swW, 16, () -> {
            host.playClickSound();
            SettingColor next = new SettingColor(col.r, col.g, col.b, col.a, !col.rainbow);
            setting.set(next);
            dirtySettings = true;
        }, null));

        // Swatch presets
        int swRowY = rbY + 24;
        int swGap = 4;
        int cellW = Math.max(14, (pw - swGap * (COLOR_PRESETS.length - 1)) / COLOR_PRESETS.length);
        for (int i = 0; i < COLOR_PRESETS.length; i++) {
            int preset = COLOR_PRESETS[i];
            int cx = px + i * (cellW + swGap);
            boolean hs = inRect(mouseX, mouseY, cx, swRowY, cellW, 16);
            ctx.fill(cx, swRowY, cx + cellW, swRowY + 16, preset);
            MapStudioRenderUtils.drawBorder(ctx, cx, swRowY, cx + cellW, swRowY + 16, hs ? 0xFFFFFFFF : inputBorder(), 1);
            overlayHits.add(new HitRect(cx, swRowY, cellW, 16, () -> {
                host.playClickSound();
                int r = (preset >> 16) & 0xFF;
                int g = (preset >> 8) & 0xFF;
                int b = preset & 0xFF;
                setting.set(new SettingColor(r, g, b, col.a, false));
                dirtySettings = true;
            }, null));
        }

        // Bottom buttons: Reset & Done
        int btnY = my + mh - 28;
        int btnW = 74;
        boolean hRes = inRect(mouseX, mouseY, px, btnY, btnW, 20);
        ctx.fill(px, btnY, px + btnW, btnY + 20, hRes ? btnHover() : btnBg());
        MapStudioRenderUtils.drawBorder(ctx, px, btnY, px + btnW, btnY + 20, inputBorder(), 1);
        ctx.drawString(font, "Reset", px + (btnW - font.width("Reset")) / 2, btnY + 6, textSecondary(), false);
        overlayHits.add(new HitRect(px, btnY, btnW, 20, () -> {
            host.playClickSound();
            setting.reset();
            dirtySettings = true;
        }, null));

        int doneX = px + pw - btnW;
        boolean hDone = inRect(mouseX, mouseY, doneX, btnY, btnW, 20);
        ctx.fill(doneX, btnY, doneX + btnW, btnY + 20, hDone ? accent() : accentHover());
        ctx.drawString(font, "Done", doneX + (btnW - font.width("Done")) / 2, btnY + 6, 0xFFFFFFFF, false);
        overlayHits.add(new HitRect(doneX, btnY, btnW, 20, () -> {
            host.playClickSound();
            colorModalSetting = null;
        }, null));
    }

    private void renderListPickerModal(CompatGraphics ctx, Font font, int screenW, int screenH, int mouseX, int mouseY) {
        boolean isItems = itemModalSetting != null;
        Setting<?> activeSetting = isItems ? itemModalSetting : blockModalSetting;
        if (activeSetting == null) {
            return;
        }

        ctx.fill(0, 0, screenW, screenH, 0xA0000000);

        int mw = Math.min(460, screenW - 24);
        int mh = Math.min(340, screenH - 28);
        int mx = (screenW - mw) / 2;
        int my = (screenH - mh) / 2;

        ctx.fill(mx, my, mx + mw, my + mh, cardBg());
        MapStudioRenderUtils.drawBorder(ctx, mx, my, mx + mw, my + mh, accent(), 1);

        // Header
        ctx.fill(mx + 1, my + 1, mx + mw - 1, my + 26, cardHeaderBg());
        int selectedCount = isItems ? itemModalSetting.get().size() : blockModalSetting.get().size();
        String title = formatSettingName(activeSetting.name) + " (" + selectedCount + " selected)";
        ctx.drawString(font, font.plainSubstrByWidth(title, mw - 38), mx + 10, my + 9, textPrimary(), false);

        int closeX = mx + mw - 24;
        int closeY = my + 4;
        boolean hClose = inRect(mouseX, mouseY, closeX, closeY, 18, 18);
        ctx.fill(closeX, closeY, closeX + 18, closeY + 18, hClose ? danger() : btnBg());
        ctx.drawString(font, "X", closeX + (18 - font.width("X")) / 2, closeY + 5, 0xFFFFFFFF, false);
        overlayHits.add(new HitRect(closeX, closeY, 18, 18, this::closeListModal, null));

        // Search box + All/Selected filter toggle
        int barY = my + 32;
        int filterW = 86;
        int searchW = mw - 24 - filterW - 6;
        ctx.fill(mx + 12, barY, mx + 12 + searchW, barY + 20, inputBg());
        MapStudioRenderUtils.drawBorder(ctx, mx + 12, barY, mx + 12 + searchW, barY + 20, inputBorder(), 1);
        host.positionModalSearch(mx + 16, barY + 5, searchW - 8, 14);

        int filterX = mx + 12 + searchW + 6;
        boolean hFilter = inRect(mouseX, mouseY, filterX, barY, filterW, 20);
        ctx.fill(filterX, barY, filterX + filterW, barY + 20,
                listModalOnlySelected ? 0xFF1D4ED8 : (hFilter ? btnHover() : btnBg()));
        MapStudioRenderUtils.drawBorder(ctx, filterX, barY, filterX + filterW, barY + 20,
                listModalOnlySelected ? accent() : inputBorder(), 1);
        String fLbl = listModalOnlySelected ? "Selected" : "Show All";
        ctx.drawString(font, fLbl, filterX + (filterW - font.width(fLbl)) / 2, barY + 6, textPrimary(), false);
        overlayHits.add(new HitRect(filterX, barY, filterW, 20, () -> {
            host.playClickSound();
            listModalOnlySelected = !listModalOnlySelected;
            listModalScroll = 0;
        }, null));

        // Scrollable list area
        int listX = mx + 12;
        int listY = barY + 26;
        int listW = mw - 24;
        int listH = mh - (listY - my) - 34;

        ctx.fill(listX, listY, listX + listW, listY + listH, inputBg());
        MapStudioRenderUtils.drawBorder(ctx, listX, listY, listX + listW, listY + listH, cardBorder(), 1);

        String query = host.getModalSearchQuery() != null ? host.getModalSearchQuery().trim().toLowerCase(Locale.ROOT) : "";
        int rowH = 22;

        ctx.enableScissor(listX + 1, listY + 1, listX + listW - 1, listY + listH - 1);

        if (isItems) {
            List<Item> all = getAllItems();
            List<Item> selected = itemModalSetting.get();
            List<Item> filtered = new ArrayList<>();
            for (Item item : all) {
                if (listModalOnlySelected && !selected.contains(item)) {
                    continue;
                }
                if (!query.isEmpty()) {
                    String name = item.getName(new ItemStack(item)).getString().toLowerCase(Locale.ROOT);
                    Identifier id = BuiltInRegistries.ITEM.getKey(item);
                    if (!name.contains(query) && !id.toString().toLowerCase(Locale.ROOT).contains(query)) {
                        continue;
                    }
                }
                filtered.add(item);
            }

            listModalMaxScroll = Math.max(0, filtered.size() * rowH - (listH - 4));
            listModalScroll = Mth.clamp(listModalScroll, 0, listModalMaxScroll);

            int firstIdx = Math.max(0, listModalScroll / rowH);
            int lastIdx = Math.min(filtered.size(), firstIdx + (listH / rowH) + 3);
            for (int i = firstIdx; i < lastIdx; i++) {
                Item item = filtered.get(i);
                int ry = listY + 2 + i * rowH - listModalScroll;
                boolean checked = selected.contains(item);
                boolean hovered = inRect(mouseX, mouseY, listX + 2, Math.max(listY + 1, ry),
                        listW - 4, Math.min(listY + listH - 1, ry + rowH) - Math.max(listY + 1, ry));

                if (checked) {
                    ctx.fill(listX + 2, ry, listX + listW - 2, ry + rowH - 1, hovered ? pal.cardSelectedBg : pal.cardHoverBg);
                } else if (hovered) {
                    ctx.fill(listX + 2, ry, listX + listW - 2, ry + rowH - 1, rowHoverBg());
                }

                ItemStack stack = new ItemStack(item);
                ctx.renderItem(stack, listX + 6, ry + 3);
                String name = stack.getHoverName().getString();
                ctx.drawString(font, font.plainSubstrByWidth(name, listW - 56), listX + 26, ry + 7,
                        checked ? accent() : textPrimary(), false);
                ctx.drawString(font, checked ? "[x]" : "[ ]", listX + listW - 22, ry + 7,
                        checked ? success() : textMuted(), false);

                if (ry + rowH > listY + 1 && ry < listY + listH - 1) {
                    int hitTop = Math.max(listY + 1, ry);
                    int hitBottom = Math.min(listY + listH - 1, ry + rowH);
                    overlayHits.add(new HitRect(listX + 2, hitTop, listW - 4, hitBottom - hitTop, () -> {
                        host.playClickSound();
                        List<Item> copy = new ArrayList<>(itemModalSetting.get());
                        if (copy.contains(item)) {
                            copy.remove(item);
                        } else {
                            copy.add(item);
                        }
                        itemModalSetting.set(copy);
                        dirtySettings = true;
                    }, null));
                }
            }
        } else {
            List<Block> all = getAllBlocks();
            List<Block> selected = blockModalSetting.get();
            List<Block> filtered = new ArrayList<>();
            for (Block block : all) {
                if (listModalOnlySelected && !selected.contains(block)) {
                    continue;
                }
                if (!query.isEmpty()) {
                    String name = block.getName().getString().toLowerCase(Locale.ROOT);
                    Identifier id = BuiltInRegistries.BLOCK.getKey(block);
                    if (!name.contains(query) && !id.toString().toLowerCase(Locale.ROOT).contains(query)) {
                        continue;
                    }
                }
                filtered.add(block);
            }

            listModalMaxScroll = Math.max(0, filtered.size() * rowH - (listH - 4));
            listModalScroll = Mth.clamp(listModalScroll, 0, listModalMaxScroll);

            int firstIdx = Math.max(0, listModalScroll / rowH);
            int lastIdx = Math.min(filtered.size(), firstIdx + (listH / rowH) + 3);
            for (int i = firstIdx; i < lastIdx; i++) {
                Block block = filtered.get(i);
                int ry = listY + 2 + i * rowH - listModalScroll;
                boolean checked = selected.contains(block);
                boolean hovered = inRect(mouseX, mouseY, listX + 2, Math.max(listY + 1, ry),
                        listW - 4, Math.min(listY + listH - 1, ry + rowH) - Math.max(listY + 1, ry));

                if (checked) {
                    ctx.fill(listX + 2, ry, listX + listW - 2, ry + rowH - 1, hovered ? pal.cardSelectedBg : pal.cardHoverBg);
                } else if (hovered) {
                    ctx.fill(listX + 2, ry, listX + listW - 2, ry + rowH - 1, rowHoverBg());
                }

                Item asItem = block.asItem();
                if (asItem != Items.AIR) {
                    ctx.renderItem(new ItemStack(asItem), listX + 6, ry + 3);
                }
                String name = block.getName().getString();
                ctx.drawString(font, font.plainSubstrByWidth(name, listW - 56), listX + 26, ry + 7,
                        checked ? accent() : textPrimary(), false);
                ctx.drawString(font, checked ? "[x]" : "[ ]", listX + listW - 22, ry + 7,
                        checked ? success() : textMuted(), false);

                if (ry + rowH > listY + 1 && ry < listY + listH - 1) {
                    int hitTop = Math.max(listY + 1, ry);
                    int hitBottom = Math.min(listY + listH - 1, ry + rowH);
                    overlayHits.add(new HitRect(listX + 2, hitTop, listW - 4, hitBottom - hitTop, () -> {
                        host.playClickSound();
                        List<Block> copy = new ArrayList<>(blockModalSetting.get());
                        if (copy.contains(block)) {
                            copy.remove(block);
                        } else {
                            copy.add(block);
                        }
                        blockModalSetting.set(copy);
                        dirtySettings = true;
                    }, null));
                }
            }
        }

        ctx.disableScissor();

        // Bottom buttons: Clear, Reset, Done
        int btnY = my + mh - 26;
        int btnW = 68;

        boolean hClear = inRect(mouseX, mouseY, listX, btnY, btnW, 18);
        ctx.fill(listX, btnY, listX + btnW, btnY + 18, hClear ? btnHover() : btnBg());
        MapStudioRenderUtils.drawBorder(ctx, listX, btnY, listX + btnW, btnY + 18, inputBorder(), 1);
        ctx.drawString(font, "Clear", listX + (btnW - font.width("Clear")) / 2, btnY + 5, textSecondary(), false);
        overlayHits.add(new HitRect(listX, btnY, btnW, 18, () -> {
            host.playClickSound();
            if (itemModalSetting != null) {
                itemModalSetting.set(new ArrayList<>());
            } else if (blockModalSetting != null) {
                blockModalSetting.set(new ArrayList<>());
            }
            dirtySettings = true;
        }, null));

        int resetX = listX + btnW + 6;
        boolean hReset = inRect(mouseX, mouseY, resetX, btnY, btnW, 18);
        ctx.fill(resetX, btnY, resetX + btnW, btnY + 18, hReset ? btnHover() : btnBg());
        MapStudioRenderUtils.drawBorder(ctx, resetX, btnY, resetX + btnW, btnY + 18, inputBorder(), 1);
        ctx.drawString(font, "Reset", resetX + (btnW - font.width("Reset")) / 2, btnY + 5, textSecondary(), false);
        overlayHits.add(new HitRect(resetX, btnY, btnW, 18, () -> {
            host.playClickSound();
            activeSetting.reset();
            dirtySettings = true;
        }, null));

        int doneX = listX + listW - btnW;
        boolean hDone = inRect(mouseX, mouseY, doneX, btnY, btnW, 18);
        ctx.fill(doneX, btnY, doneX + btnW, btnY + 18, hDone ? accent() : accentHover());
        ctx.drawString(font, "Done", doneX + (btnW - font.width("Done")) / 2, btnY + 5, 0xFFFFFFFF, false);
        overlayHits.add(new HitRect(doneX, btnY, btnW, 18, this::closeListModal, null));
    }

    private void closeListModal() {
        host.playClickSound();
        itemModalSetting = null;
        blockModalSetting = null;
        host.deactivateModalSearch();
    }

    public boolean handleLeftClick(int mouseX, int mouseY) {
        if (hasActiveOverlay()) {
            for (int i = overlayHits.size() - 1; i >= 0; i--) {
                HitRect hr = overlayHits.get(i);
                if (hr.contains(mouseX, mouseY)) {
                    if (hr.onLeftClick() != null) {
                        hr.onLeftClick().run();
                    }
                    return true;
                }
            }
            // Clicking outside dropdown dismisses dropdown
            if (openDropdown != null) {
                openDropdown = null;
                return true;
            }
            // Consume clicks behind modal so underlying page doesn't react
            return true;
        }

        for (int i = contentHits.size() - 1; i >= 0; i--) {
            HitRect hr = contentHits.get(i);
            if (hr.contains(mouseX, mouseY)) {
                if (hr.onLeftClick() != null) {
                    hr.onLeftClick().run();
                }
                return true;
            }
        }
        return false;
    }

    public boolean handleRightClick(int mouseX, int mouseY) {
        if (hasActiveOverlay()) {
            if (openDropdown != null) {
                openDropdown = null;
                return true;
            }
            return true;
        }
        for (int i = contentHits.size() - 1; i >= 0; i--) {
            HitRect hr = contentHits.get(i);
            if (hr.contains(mouseX, mouseY) && hr.onRightClick() != null) {
                hr.onRightClick().run();
                return true;
            }
        }
        return false;
    }

    public void updateDrag(int mouseX, boolean leftMouseDown) {
        if (!leftMouseDown) {
            activeDrag = null;
            return;
        }
        if (activeDrag != null) {
            applyDrag(mouseX);
        }
    }

    public boolean handleScroll(double verticalAmount) {
        if (itemModalSetting != null || blockModalSetting != null) {
            listModalScroll = Mth.clamp(listModalScroll + (int) (-verticalAmount * 26.0), 0, listModalMaxScroll);
            return true;
        }
        if (openDropdown != null) {
            int maxScroll = Math.max(0, openDropdown.values().length - 8);
            int next = Mth.clamp(openDropdown.scrollOffset() + (verticalAmount < 0 ? 1 : -1), 0, maxScroll);
            openDropdown = new OpenDropdown(openDropdown.setting(), openDropdown.values(),
                    openDropdown.x(), openDropdown.y(), openDropdown.w(), next);
            return true;
        }
        return colorModalSetting != null;
    }

    public boolean handleKey(int keyCode, KeyAction action) {
        if (capturingKeybind != null && action == KeyAction.Press) {
            if (keyCode == InputConstants.KEY_ESCAPE) {
                capturingKeybind.set(Keybind.none());
            } else {
                capturingKeybind.set(Keybind.fromKey(keyCode));
            }
            capturingKeybind = null;
            dirtySettings = true;
            return true;
        }
        if (hasActiveOverlay() && action == KeyAction.Press && keyCode == InputConstants.KEY_ESCAPE) {
            closeAllOverlays();
            return true;
        }
        return false;
    }

    private void applyDrag(int mouseX) {
        SliderDrag d = activeDrag;
        if (d == null || d.trackW() <= 0) {
            return;
        }
        double t = Mth.clamp((double) (mouseX - d.trackX()) / (double) d.trackW(), 0.0, 1.0);
        if (d.intSetting() != null) {
            IntSetting s = d.intSetting();
            int val = (int) Math.round(s.sliderMin + t * (s.sliderMax - s.sliderMin));
            val = Mth.clamp(val, s.min, s.max);
            if (!Integer.valueOf(val).equals(s.get())) {
                s.set(val);
                dirtySettings = true;
            }
        } else if (d.doubleSetting() != null) {
            DoubleSetting s = d.doubleSetting();
            double raw = s.sliderMin + t * (s.sliderMax - s.sliderMin);
            double factor = Math.pow(10.0, Math.max(0, Math.min(6, s.decimalPlaces)));
            double val = Math.round(raw * factor) / factor;
            val = Mth.clamp(val, s.min, s.max);
            if (Math.abs(val - s.get()) > 1e-9) {
                s.set(val);
                dirtySettings = true;
            }
        } else if (d.colorSetting() != null) {
            ColorSetting s = d.colorSetting();
            SettingColor cur = s.get();
            if (cur != null) {
                int v = Mth.clamp((int) Math.round(t * 255.0), 0, 255);
                int r = d.colorChannel() == 0 ? v : cur.r;
                int g = d.colorChannel() == 1 ? v : cur.g;
                int b = d.colorChannel() == 2 ? v : cur.b;
                int a = d.colorChannel() == 3 ? v : cur.a;
                s.set(new SettingColor(r, g, b, a, cur.rainbow));
                dirtySettings = true;
            }
        }
    }

    private void registerContentHit(int x, int y, int w, int h, int clipTop, int clipBottom,
            Runnable onLeft, Runnable onRight) {
        int top = Math.max(y, clipTop);
        int bottom = Math.min(y + h, clipBottom);
        if (bottom > top && w > 0) {
            contentHits.add(new HitRect(x, top, w, bottom - top, onLeft, onRight));
        }
    }

    private List<Item> getAllItems() {
        if (cachedAllItems == null) {
            List<Item> items = new ArrayList<>();
            for (Item item : BuiltInRegistries.ITEM) {
                if (item != Items.AIR) {
                    items.add(item);
                }
            }
            items.sort(Comparator.comparing(i -> i.getName(new ItemStack(i)).getString().toLowerCase(Locale.ROOT)));
            cachedAllItems = items;
        }
        return cachedAllItems;
    }

    private List<Block> getAllBlocks() {
        if (cachedAllBlocks == null) {
            List<Block> blocks = new ArrayList<>();
            for (Block block : BuiltInRegistries.BLOCK) {
                if (block != Blocks.AIR && block != Blocks.CAVE_AIR && block != Blocks.VOID_AIR) {
                    blocks.add(block);
                }
            }
            blocks.sort(Comparator.comparing(b -> b.getName().getString().toLowerCase(Locale.ROOT)));
            cachedAllBlocks = blocks;
        }
        return cachedAllBlocks;
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private static void setEnumValue(EnumSetting setting, Object value) {
        if (value instanceof Enum e) {
            setting.set(e);
        }
    }

    private static String formatDouble(double value, int decimalPlaces) {
        int dp = Math.max(0, Math.min(6, decimalPlaces));
        return String.format(Locale.ROOT, "%." + dp + "f", value);
    }

    private static int toArgb(SettingColor col) {
        return ((col.a & 0xFF) << 24)
                | ((col.r & 0xFF) << 16)
                | ((col.g & 0xFF) << 8)
                | (col.b & 0xFF);
    }

    private static String formatSettingName(String name) {
        if (name == null || name.isBlank()) {
            return "";
        }
        StringBuilder result = new StringBuilder();
        boolean capNext = true;
        for (char c : name.toCharArray()) {
            if (c == '-' || c == '_') {
                result.append(' ');
                capNext = true;
            } else if (capNext) {
                result.append(Character.toUpperCase(c));
                capNext = false;
            } else {
                result.append(c);
            }
        }
        return result.toString();
    }

    private static boolean isVisible(int y, int h, int clipTop, int clipBottom) {
        return y + h > clipTop && y < clipBottom;
    }

    private static boolean inClip(int mouseY, int clipTop, int clipBottom) {
        return mouseY >= clipTop && mouseY < clipBottom;
    }

    private static boolean inRect(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}
