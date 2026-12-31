package com.Plumbiller.publicaddon.ui;

import com.Plumbiller.publicaddon.compat.CompatGraphics;
import com.Plumbiller.publicaddon.chat.PlumbillerChatTheme;
import com.Plumbiller.publicaddon.chat.PlumbillerChatTheme.Palette;
import com.Plumbiller.publicaddon.compat.CompatScreen;
import com.Plumbiller.publicaddon.modules.CustomCapes;
import com.Plumbiller.publicaddon.modules.CapeArt;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import java.io.IOException;
import java.nio.file.Path;
import com.Plumbiller.publicaddon.compat.SaveDialog;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.gui.screens.Screen;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class CapeEditor extends CompatScreen {
    private final Screen parent;
    private final Palette pal;
    private final int labelColor, gridLight, gridDark, outsideLight, outsideDark;
    private final CustomCapes module;
    private record Snapshot(CapeArt art, int part, int face, int frame, int automatic) {}
    private final ArrayDeque<Snapshot> history = new ArrayDeque<>();
    private final UUID previewId = UUID.randomUUID();
    private final List<Hit> hits = new ArrayList<>();
    private final List<CapeLibrary.Preset> presets = new ArrayList<>();
    private record Hit(int x, int y, int w, int h, Runnable action) {}
    private CapeArt art;
    private int automatic;
    private java.awt.image.BufferedImage pendingPng;

    private void loadArt(CapeArt design) {
        art = design;
        automatic = 0;
        for (int part : new int[]{0,160,360}) if (art.linked(part)) automatic |= 1 << (part / 160);
    }

    private boolean autoSides() { return (automatic & (1 << (start / 160))) != 0; }

    private void updateSides(byte[] data) {
        if (face != 0) automatic &= ~(1 << (start / 160));
        else if (autoSides()) CapeArt.fillSides(data, start);
    }

    private void toggleSides() {
        remember();
        automatic ^= 1 << (start / 160);
        if (autoSides()) {
            for (byte[] data : track().frames) CapeArt.fillSides(data, start);
            face = 0;
        }
    }
    private int face, frame, sliderX, capeFrame, wingFrame;
    private boolean timeline, onion, framePlaying, framePaused, sliding, choosingMode;
    private long framePlayStart, frameNanos;
    private CapeArt.Track track() { return art.track(start); }
    private byte[] pixels() { return track().frames.get(frame); }
    private int columns() { return CapeArt.width(start, face); }
    private int base() { return CapeArt.editorOffset(start, face); }
    private int gridX() { return left + (10 - columns()) * cell / 2; }
    private int gridY() { return top + (20 - rows()) * cell / 2; }
    private int left, top, cell, start, color = 5, last = -1, panel, right, page, pages;
    private enum PreviewPose { Stand, Walk, Fly, Swim }
    private PreviewPose pose = PreviewPose.Stand;
    private boolean choosingPose, choosingFace, rotating, library, saved;
    private float yaw, pitch;
    private boolean paused;
    private long lastFrame = System.nanoTime(), animationNanos;
    private Hit viewport, poseButton, faceButton, modeButton, saveButton;
    private static final String[] TABS = {"Built-in", "Saved", "Minecraft"};
    private static final int PAGE_SIZE = 52;
    private int tab, scrollRow, maxScroll, travel, grab, thumbTop, thumbHeight;
    private boolean scrolling;
    private Hit rail;
    private CapeLibrary.Preset pendingDelete;
    private EditBox nameBox, searchBox;
    private final List<CapeLibrary.Preset> allPresets = new ArrayList<>();
    private CapeLibrary.Preset renaming;
    private String message = "";

    public CapeEditor(Screen parent, CustomCapes module, CapeArt design) {
        super(Component.literal("Custom Capes"));
        this.parent = parent;
        pal = ModInfoScreen.docsPalette(parent);
        labelColor = PlumbillerChatTheme.mix(pal.accent, pal.textPrimary, 0.52f);
        gridLight = PlumbillerChatTheme.mix(pal.mainBg, pal.textPrimary, 0.24f);
        gridDark = PlumbillerChatTheme.mix(pal.mainBg, pal.textPrimary, 0.16f);
        outsideLight = PlumbillerChatTheme.mix(pal.mainBg, pal.textPrimary, 0.09f);
        outsideDark = PlumbillerChatTheme.mix(pal.mainBg, pal.textPrimary, 0.04f);
        this.module = module;
        loadArt(design);
    }

    @Override
    protected void init() {
        if (nameBox == null) {
            nameBox = new EditBox(font, 0, 0, 80, 16, Component.literal("Cape name"));
            nameBox.setBordered(false);
            nameBox.setTextColor(pal.textPrimary);
            nameBox.setMaxLength(32);
            nameBox.setVisible(false);
        }
        addWidget(nameBox);
        if (searchBox == null) {
            searchBox = new EditBox(font, 0, 0, 100, 18, Component.literal("Search capes"));
            searchBox.setBordered(false);
            searchBox.setTextColor(pal.textPrimary);
            searchBox.setMaxLength(48);

            searchBox.setResponder(value -> {
                if (library) filter(0);
            });
        }
        addWidget(searchBox);
        searchBox.setVisible(library);
        cell = Math.max(4, Math.min(15, Math.min((width - 238) / 10, (height - 84) / 20)));
        int w = Math.min(width - 12, 10 * cell + 346);
        left = (width - w) / 2;
        right = left + w;
        panel = right - 126;
        top = (height - Math.max(160, 20 * cell)) / 2 - 6;
    }

    private static int tint(int color, int alpha) {
        return (color & 0xffffff) | (alpha << 24);
    }

    private void input(CompatGraphics g, EditBox box, String hint, int mx, int my, float delta) {
        int x = box.getX(), y = box.getY();
        int edge = x + box.getWidth() + 4;
        g.fill(x - 4, y - 4, edge, y + 12, box.isFocused() ? pal.accent : pal.textMuted);
        g.fill(x - 3, y - 3, edge - 1, y + 11, pal.inputBg);
        if (box.getValue().isEmpty()) g.drawString(font, hint, x + 1, y, pal.textSecondary, false);
        g.renderWidget(box, mx, my, delta);
    }

    private int rows() { return CapeArt.height(start, face); }

    private void checkbox(CompatGraphics g, int y, String label, boolean checked, Runnable toggle) {
        checkbox(g, left, y, label, checked, toggle);
    }

    private void checkbox(CompatGraphics g, int x, int y, String label, boolean checked, Runnable toggle) {
        g.fill(x, y, x + 11, y + 11, checked ? pal.cardSelectedBg : pal.textMuted);
        if (checked) {
            g.fill(x, y + 10, x + 11, y + 11, pal.accent);
            for (int i = 0; i < 8; i++) {
                int dy = 7 - Math.abs(i - 2);
                g.fill(x + 1 + i, y + dy, x + 3 + i, y + dy + 2, pal.textPrimary);
            }
        } else g.fill(x + 1, y + 1, x + 10, y + 10, pal.inputBg);
        g.drawString(font, label, x + 16, y + 2, pal.textPrimary, false);
        hits.add(new Hit(x, y - 1, 18 + font.width(label), 13, toggle));
    }

    private Hit button(CompatGraphics g, int x, int y, int w, String label, boolean selected, Runnable action) {
        g.fill(x, y, x + w, y + 18, selected ? pal.cardSelectedBg : pal.cardHoverBg);
        if (selected) g.fill(x, y + 16, x + w, y + 18, pal.accent);
        if (font.width(label) > w - 4 && w > 4) {
            var matrix = g.unwrap().pose();
            float scale = (w - 4f) / font.width(label);
            matrix.pushMatrix();
            matrix.translate(x + 2f, y + 9f);
            matrix.scale(scale, scale);
            g.drawString(font, label, 0, -4, pal.textPrimary, false);
            matrix.popMatrix();
        } else g.drawString(font, label, x + (w - font.width(label)) / 2, y + 5, pal.textPrimary, false);
        Hit hit = new Hit(x, y, w, 18, action);
        hits.add(hit);
        return hit;
    }

    @Override
    protected void renderCompat(CompatGraphics g, int mx, int my, float delta) {
        long now = System.nanoTime();
        long elapsed = now - lastFrame;
        if (!paused && !library) animationNanos += elapsed;
        if (framePlaying && !framePaused && !library) frameNanos += elapsed;
        lastFrame = now;
        if (framePlaying && !framePaused && !library) frame = art.index(start, frameNanos - framePlayStart);
        hits.clear();
        viewport = poseButton = faceButton = modeButton = saveButton = null;
        g.fill(0, 0, width, height, minecraft.level == null ? pal.mainBg : tint(pal.railBg, 64));
        int end = top + Math.max(160, cell * 20);
        int middle = left + 10 * cell + 8;
        int w = panel - middle - 8;
        g.fill(left - 5, top - 30, right + 5, top - 3, pal.headerBg);
        g.fill(left - 5, end + 2, right + 5, end + (library ? 29 : 44), pal.headerBg);
        if (library) {
            g.fill(left - 5, top - 3, right + 5, end + 2, pal.mainBg);
            renderLibrary(g, end);
        } else {
            int compact = right - left < 336 ? 14 : 0;
            button(g, left, top - 25, 52 - compact, "Cape", start == 0, () -> select(0));
            button(g, left + 56 - compact, top - 25, 66 - compact, "Left wing", start == 160, () -> select(160));
            button(g, left + 126 - 2 * compact, top - 25, 68 - compact, "Right wing", start == 360, () -> select(360));
            String relayStatus = font.plainSubstrByWidth(module.status(), Math.max(0, right - left - 342));
            g.drawString(font, relayStatus, left + 199, top - 20, labelColor, false);
            button(g, right - 139, top - 25, 44, "Export", false, () -> export(art, "Custom Cape"));
            button(g, right - 93, top - 25, 44, "Import", false, this::pickFile);
            button(g, right - 47, top - 25, 47, "Library", false, () -> open(0, 0));
            g.fill(left - 5, top - 3, middle - 4, end + 2, pal.mainBg);
            g.fill(panel - 4, top - 3, right + 5, end + 2, pal.mainBg);
            canvas(g);
            int previewTop = top + 20;
            int h = end - previewTop - 15;
            viewport = new Hit(middle, previewTop, w, h, () -> rotating = true);
            g.fill(middle, previewTop, middle + w, end - 15, tint(pal.mainBg, 40));
            preview(g, middle, previewTop, w, h);
            poseControls(g, middle, w);
            String hint = "LMB drag: rotate  •  RMB: reset";
            g.fill(middle, end - 14, middle + w, end, tint(pal.headerBg, 235));
            float scale = Math.min(1f, (w - 6f) / font.width(hint));
            var matrix = g.unwrap().pose();
            matrix.pushMatrix();
            matrix.translate(middle + w / 2f, end - 7f);
            matrix.scale(scale, scale);
            g.drawString(font, hint, -font.width(hint) / 2, -4, pal.textPrimary, false);
            matrix.popMatrix();
            if (timeline) renderTimeline(g);
            else {
                for (int i = 1; i < CustomCapes.COLORS.length; i++) {
                    int x = panel + (i - 1) % 6 * 21, y = top + (i - 1) / 6 * 17;
                    if (color == i) g.fill(x - 1, y - 1, x + 19, y + 15, pal.textPrimary);
                    g.fill(x, y, x + 18, y + 14, CustomCapes.COLORS[i]);
                    int index = i;
                    hits.add(new Hit(x, y, 18, 14, () -> color = index));
                }
                if (start != 0) {
                    button(g, panel, top + 89, 61, start == 160 ? "Mirror R" : "Mirror L", false, () -> {
                        remember();
                        CapeArt.mirror(pixels(), start);
                        if (!art.linked(start)) automatic &= ~(1 << (start / 160));
                    });
                }
                button(g, start == 0 ? panel : panel + 65, top + 89, start == 0 ? 126 : 61, "Clear", false, () -> {
                    remember();
                    Arrays.fill(pixels(), base(), base() + rows() * columns(), (byte) 0);
                    updateSides(pixels());
                });
                if (nameBox.isVisible()) {
                    placeName(panel, top + 113, 84);
                    saveButton = button(g, panel + 87, top + 112, 39, "Save", true, () -> finishName(true));
                } else {
                    button(g, panel, top + 112, 126, "Save current cape", false, () -> editName(null));
                }
            }
            g.drawString(font, "Right-click erases", panel + 5, top + 146, pal.textSecondary, false);
            if (timeline) {
                checkbox(g, end + 29, "Sync elytra frame settings with Cape", art.sync, () -> art.sync = !art.sync);
            } else {
                checkbox(g, end + 29, "Auto-fill inside and edges from the outside", autoSides(), this::toggleSides);
            }
            faceControls(g, end + 6);
            button(g, left + 70, end + 6, 58, timeline ? "Palette" : "Frames", timeline, () -> timeline = !timeline);
            button(g, left + 131, end + 6, 40, "Undo", false, this::undo);
            button(g, panel, end + 6, 61, "Cancel", false, this::onClose);
            button(g, panel + 65, end + 6, 61, "Apply", true, () -> apply(art));
        }
        if (nameBox.isVisible()) input(g, nameBox, "Cape name", mx, my, delta);
        if (library) {
            searchBox.setX(left + 4);
            searchBox.setY(end + 11);
            searchBox.setWidth(right - left - 199);
            input(g, searchBox, "Search capes", mx, my, delta);
            g.drawString(font, (page + 1) + " / " + pages, right - 181, end + 11, pal.textPrimary, false);
            if (!message.isEmpty()) g.drawString(font, message, left, end + 29, pal.textPrimary, false);

        }
        else if (!message.isEmpty()) {
            g.fill(middle, end - 14, middle + w, end, pal.headerBg);
            g.drawString(font, font.plainSubstrByWidth(message, w - 4), middle + 2, end - 11, pal.textPrimary, false);
        }
        if (pendingPng != null) {
            hits.clear();
            viewport = null;
            g.unwrap().nextStratum();
            g.fill(0, 0, width, height, tint(pal.railBg, 190));
            int x = width / 2 - 82, y = height / 2 - 54;
            g.fill(x - 6, y - 6, x + 170, y + 108, pal.cardBg);
            g.drawString(font, "Import PNG", x, y, pal.textPrimary, false);
            int row = y + 16;
            for (CapePng.Layout layout : CapePng.Layout.values()) {
                if (!CapePng.supports(pendingPng, layout)) continue;
                String label = switch (layout) {
                    case PICTURE -> "Fit to selected face";
                    case SKIN -> "Use skin back";
                    case CAPE -> "Cape texture (six faces)";
                };
                button(g, x, row, 164, label, false, () -> importPng(layout));
                row += 21;
            }
            button(g, x, row, 164, "Cancel", false, () -> pendingPng = null);
        }
        for (Hit h : hits) {
            if (contains(h, mx, my)) g.fill(h.x, h.y, h.x + h.w, h.y + h.h, tint(pal.accent, 38));
        }
    }

    private void select(int part) {
        if (start == 0) capeFrame = frame;
        else wingFrame = frame;
        frame = Math.min(part == 0 ? capeFrame : wingFrame, art.track(part).frames.size() - 1);
        start = part;
    }

    private void undo() {
        if (history.isEmpty()) return;
        Snapshot prev = history.pop();
        framePlaying = false;
        art = prev.art;
        automatic = prev.automatic;
        start = prev.part;
        face = prev.face;
        frame = prev.frame;
    }

    private boolean drawable(int x, int y) {
        return x >= 0 && x < columns() && y >= 0 && y < rows();
    }

    private boolean onModel(int x, int y) {
        return CapeArt.onModel(start, face, x, y);
    }

    private void canvas(CompatGraphics g) {
        byte[] previous = onion && frame > 0 ? track().frames.get(frame - 1) : null;
        for (int row = 0; row < rows(); row++) for (int col = 0; col < columns(); col++) {
            boolean inside = onModel(col, row);
            int x = gridX() + col * cell, y = gridY() + row * cell;
            int index = CapeArt.editorPixel(start, face, col, row);
            int argb = track().color(pixels()[index]);
            boolean light = (col + row) % 2 == 0;
            int bg = inside ? (light ? gridLight : gridDark) : (light ? outsideLight : outsideDark);
            g.fill(x, y, x + cell - 1, y + cell - 1, argb == 0 ? bg : argb);
            if (previous != null && previous[index] != 0 && previous[index] != pixels()[index])
                g.fill(x, y, x + cell - 1, y + cell - 1, track().color(previous[index]) & 0x60ffffff);
            if (inside) {
                if (!onModel(col - 1, row)) g.fill(x - 1, y - 1, x, y + cell, -1);
                if (!onModel(col + 1, row)) g.fill(x + cell - 1, y - 1, x + cell, y + cell, -1);
                if (!onModel(col, row - 1)) g.fill(x - 1, y - 1, x + cell, y, -1);
                if (!onModel(col, row + 1)) g.fill(x - 1, y + cell - 1, x + cell, y + cell, -1);
            } else {
                int border = pal.accent;
                if (col == 0) g.fill(x - 1, y, x, y + cell, border);
                if (col == columns() - 1) g.fill(x + cell - 1, y, x + cell, y + cell, border);
                if (row == 0) g.fill(x, y - 1, x + cell, y, border);
                if (row == rows() - 1) g.fill(x, y + cell - 1, x + cell, y + cell, border);
            }
        }
    }

    private void changeFrame(int change) {
        var frames = track().frames;
        if (change >= 2 && frames.size() == CapeArt.LIMIT) { message = "32 frame limit"; return; }
        if (change == 0 && frames.size() == 1) return;
        if (Math.abs(change) == 1 && (frame + change < 0 || frame + change >= frames.size())) return;
        remember();
        if (change >= 2) {
            byte[] next = change == 2 ? new byte[track().size] : pixels().clone();
            frames.add(++frame, next);
        } else if (change == 0) {
            frames.remove(frame);
            frame = Math.min(frame, frames.size() - 1);
        } else {
            java.util.Collections.swap(frames, frame, frame + change);
            frame += change;
        }
    }

    private CapeArt.Track timing() { return art.sync ? art.cape : track(); }

    private void renderTimeline(CompatGraphics g) {
        int x = panel, y = top;
        var frames = track().frames;
        button(g, x, y, 20, "", framePlaying && !framePaused, () -> {
            if (!framePlaying) {
                framePlayStart = frameNanos - (frame * 1_000_000_000L + timing().fps - 1) / timing().fps;
                framePlaying = true;
                framePaused = false;
            } else framePaused = !framePaused;
        });
        drawPlaybackIcon(g, x, y, framePlaying && !framePaused);
        g.drawString(font, (frame + 1) + " / " + frames.size(), x + 25, y + 5, pal.textPrimary, false);
        button(g, x, y + 22, 14, "<", false, () -> { framePlaying = false; frame = Math.floorMod(frame - 1, frames.size()); });
        button(g, x + 112, y + 22, 14, ">", false, () -> { framePlaying = false; frame = (frame + 1) % frames.size(); });
        for (int i = frame / 5 * 5; i < Math.min(frames.size(), frame / 5 * 5 + 5); i++) {
            int index = i, px = x + 16 + i % 5 * 19;
            g.fill(px, y + 20, px + 18, y + 42, i == frame ? pal.accent : pal.cardSelectedBg);
            g.fill(px + 1, y + 21, px + 17, y + 41, pal.railBg);
            for (int r = 0; r < rows(); r++) for (int c = 0; c < columns(); c++) {
                int color = frames.get(i)[CapeArt.editorPixel(start, face, c, r)];
                if (color != 0) g.fill(px + 4 + c, y + 21 + r, px + 5 + c, y + 22 + r, track().color(color));
            }
            hits.add(new Hit(px, y + 20, 18, 22, () -> { framePlaying = false; frame = index; }));
        }
        button(g, x, y + 44, 36, "Add", false, () -> changeFrame(2));
        button(g, x + 38, y + 44, 43, "Copy", false, () -> changeFrame(3));
        button(g, x + 83, y + 44, 43, "Delete", false, () -> changeFrame(0));
        button(g, x, y + 64, 61, "Move <", false, () -> changeFrame(-1));
        button(g, x + 65, y + 64, 61, "Move >", false, () -> changeFrame(1));
        sliderX = x + 47;
        g.drawString(font, timing().fps + " FPS", x, y + 88, pal.textPrimary, false);
        g.fill(sliderX, y + 91, sliderX + 78, y + 94, pal.textMuted);
        int knob = sliderX + (timing().fps - 1) * 76 / 29;
        g.fill(knob - 1, y + 86, knob + 3, y + 99, pal.accent);
        hits.add(new Hit(sliderX - 2, y + 84, 82, 17, () -> sliding = true));
        g.drawString(font, "Playback mode:", x, y + 108, pal.textPrimary, false);
        String mode = timing().mode == 1 ? "Ping" : CapeArt.MODES[timing().mode];
        modeButton = dropdown(g, x + 72, y + 103, 54, mode, choosingMode,
                () -> choosingMode = !choosingMode);
        if (choosingMode) {
            g.unwrap().nextStratum();
            int modeY = y + 123;
            g.fill(x + 71, modeY - 1, x + 127, modeY + 57, pal.divider);
            for (int i = 0; i < CapeArt.MODES.length; i++) {
                int option = i;
                button(g, x + 72, modeY + i * 19, 54, CapeArt.MODES[i], timing().mode == i, () -> {
                    timing().mode = option;
                    choosingMode = false;
                });
            }
        }
        checkbox(g, x, y + 123, "Onion skin", onion, () -> onion = !onion);
    }

    private void export(CapeArt design, String name) {
        var snapshot = design.copy();
        String stem = name.replaceAll("[^a-zA-Z0-9 _-]", "_").strip();
        try {
            SaveDialog.show((stem.isEmpty() ? "Cape" : stem) + ".pixels", selected -> {
                if (selected == null) return;
                if (selected.isBlank()) { message = "Save dialog failed"; return; }
                try {
                    CapeLibrary.export(Path.of(selected).toAbsolutePath(), snapshot, name);
                    message = "Cape exported";
                } catch (java.nio.file.FileAlreadyExistsException e) {
                    message = "Name taken. Choose another";
                } catch (IOException | RuntimeException e) {
                    message = "Export failed";
                }
            });
        } catch (RuntimeException | LinkageError e) {
            message = "Save dialog unavailable";
        }
    }

    private void pickFile() {
        var file = chooseFile();
        if (file != null) onFilesDrop(List.of(file));
    }

    private java.nio.file.Path chooseFile() {
        try (var stack = org.lwjgl.system.MemoryStack.stackPush()) {
            var patterns = stack.pointers(stack.UTF8("*.png"), stack.UTF8("*.gif"), stack.UTF8("*.pixels"));
            // TinyFD is optional on newer clients. Keep drag-and-drop available without it.
            var picker = Class.forName("org.lwjgl.util.tinyfd.TinyFileDialogs").getMethod("tinyfd_openFileDialog",
                    CharSequence.class, CharSequence.class, org.lwjgl.PointerBuffer.class, CharSequence.class, boolean.class);
            String file = (String)picker.invoke(null, "Import cape", "", patterns, "PNG, GIF or saved cape", false);
            return file == null ? null : java.nio.file.Path.of(file);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            message = library ? "Picker unavailable" : "Drop file here";
            return null;
        }
    }

    private void importPng(CapePng.Layout layout) {
        remember();
        if (layout == CapePng.Layout.CAPE) {
            select(0);
            face = 0;
            automatic &= ~1;
        }
        CapePng.paint(pendingPng, layout, pixels(), start, face);
        updateSides(pixels());
        pendingPng = null;
        message = "PNG imported";
    }

    @Override
    public void onFilesDrop(List<java.nio.file.Path> paths) {
        if (pendingPng != null || nameBox.isVisible() || library || paths.size() != 1) return;
        var path = paths.getFirst();
        String name = path.toString().toLowerCase(java.util.Locale.ROOT);
        try {
            if (name.endsWith(".pixels")) {
                var preset = CapeLibrary.load(path, 1);
                remember();
                loadArt(preset.art());
                frame = face = capeFrame = wingFrame = 0;
                timeline = track().frames.size() > 1;
                message = "Cape imported";
                return;
            }
            if (name.endsWith(".png")) {
                pendingPng = CapePng.read(path);
                framePlaying = false;
                if (!CapePng.supports(pendingPng, CapePng.Layout.SKIN) && !CapePng.supports(pendingPng, CapePng.Layout.CAPE))
                    importPng(CapePng.Layout.PICTURE);
                return;
            }
            if (!name.endsWith(".gif")) { message = "Unsupported file"; return; }
            var imported = CapeGif.read(path, start, face, track());
            remember();
            track().copyFrom(imported);
            for (byte[] data : track().frames) updateSides(data);
            if (art.sync && start != 0) art.cape.fps = imported.fps;
            frame = 0;
            timeline = true;
            message = "GIF imported";
        } catch (IOException | RuntimeException ex) { message = "Invalid file"; }
    }

    private void preview(CompatGraphics g, int x, int y, int w, int h) {
        if (minecraft.player == null) {
            g.drawString(font, "Join a world", x + 4, y + 8, pal.textPrimary, false);
            return;
        }
        var state = (AvatarRenderState) minecraft.getEntityRenderDispatcher().extractEntity(minecraft.player, 1);
        float t = animationNanos / 1_000_000_000f;
        state.nameTag = null;
        state.bodyRot = state.yRot = state.xRot = 0;
        state.x = state.y = state.z = 0;
        state.distanceToCameraSq = 0;
        state.isCrouching = state.isPassenger = state.isInvisible = state.isSpectator = false;
        state.headEquipment = state.legsEquipment = state.feetEquipment = ItemStack.EMPTY;
        state.leftHandItemState.clear();
        state.rightHandItemState.clear();
        state.chestEquipment = start == 0 ? ItemStack.EMPTY : new ItemStack(Items.ELYTRA);
        state.isFallFlying = pose == PreviewPose.Fly;
        state.isVisuallySwimming = state.isInWater = pose == PreviewPose.Swim;
        state.pose = state.isFallFlying ? Pose.FALL_FLYING : state.isVisuallySwimming ? Pose.SWIMMING : Pose.STANDING;
        state.swimAmount = state.isVisuallySwimming ? 1 : 0;
        state.walkAnimationPos = t * (state.isVisuallySwimming ? 18 : 10);
        state.walkAnimationSpeed = pose == PreviewPose.Walk ? 0.72f : state.swimAmount;
        state.ageInTicks = t * 20;
        state.fallFlyingTimeInTicks = state.isFallFlying ? 12 : 0;
        state.shouldApplyFlyingYRot = false;
        float glide = (float) Math.sin(t * 2.1);
        float stride = (float) Math.sin(state.walkAnimationPos * 1.3324f);
        state.elytraRotX = state.isFallFlying ? 0.35f + 0.05f * glide : 0.26f;
        state.elytraRotY = 0;
        state.elytraRotZ = state.isFallFlying ? -1.24f + 0.12f * (float) Math.sin(t * 3) : -0.26f;
        state.capeLean = switch (pose) {
            case Stand -> 0;
            case Walk -> 12 + 4 * stride;
            case Fly -> 15 + 5 * glide;
            case Swim -> 9 + 4 * (float) Math.sin(t * 8);
        };
        state.capeLean2 = switch (pose) {
            case Stand -> 0;
            case Walk -> 7 * stride;
            case Fly -> 12 * glide;
            case Swim -> 14 * (float)Math.sin(t * 4.35);
        };
        state.capeFlap = 0;
        module.preview(previewId, track(), frame, state);
        // AvatarRenderer leans the body around the feet and translates swimmers before drawing.
        float lean = state.isFallFlying ? state.fallFlyingScale() : state.swimAmount;
        var center = new Vector3f(0, 0.95f, 0);
        if (state.isVisuallySwimming) center.add(0, -1, -0.3f);
        center.rotateX(lean * (float) (Math.PI / 2)).mul(0.9375f);
        float elevation = pitch - lean * 1.05f;
        float bank = state.isFallFlying ? 0.10f * glide : state.swimAmount * 0.12f * (float) Math.sin(t * 4.35);
        var rotation = new Quaternionf().rotateZ((float) Math.PI).rotateX(elevation).rotateY(yaw).rotateZ(bank);
        // The GUI applies translation first, so cancel the rotated center in screen space.
        var offset = rotation.transform(center.negate());
        if (pose == PreviewPose.Walk) offset.y -= 0.025f * stride;
        boolean spread = state.isFallFlying && start != 0;
        float scale = spread ? Math.min(w, h) / 3.6f : Math.min(w / 2.3f, h / 2.4f);
        g.capePreview(state, x, y, w, h, scale, offset, rotation);
    }

    private Hit dropdown(CompatGraphics g, int x, int y, int w, String label, boolean open, Runnable toggle) {
        Hit hit = button(g, x, y, w, "", open, toggle);
        g.drawString(font, label, x + 7, y + 5, pal.textPrimary, false);
        int edge = x + w;
        for (int i = 0; i < 4; i++) {
            int row = y + (open ? 10 - i : 7 + i);
            g.fill(edge - 13 + i, row, edge - 11 + i, row + 2, pal.textPrimary);
            g.fill(edge - 7 - i, row, edge - 5 - i, row + 2, pal.textPrimary);
        }
        return hit;
    }

    private void faceControls(CompatGraphics g, int y) {
        faceButton = dropdown(g, left, y, 67, CapeArt.FACES[face], choosingFace, () -> choosingFace = !choosingFace);
        if (!choosingFace) return;
        g.unwrap().nextStratum();
        int first = y - 1 - CapeArt.FACES.length * 19;
        g.fill(left - 1, first - 1, left + 68, y - 1, pal.divider);
        for (int i = 0; i < CapeArt.FACES.length; i++) {
            int option = i;
            button(g, left, first + 19 * i, 67, CapeArt.FACES[i], face == i, () -> face = option);
        }
    }

    private void poseControls(CompatGraphics g, int x, int w) {
        int edge = x + w - 23;
        poseButton = dropdown(g, x, top, w - 23, pose.name(), choosingPose, () -> choosingPose = !choosingPose);
        button(g, edge + 3, top, 20, "", paused, () -> paused = !paused);
        drawPlaybackIcon(g, edge + 3, top, !paused);
        if (!choosingPose) return;
        g.unwrap().nextStratum();
        int y = top + 20;
        g.fill(x - 1, y - 1, edge + 1, y + 76, pal.divider);
        for (PreviewPose option : PreviewPose.values()) {
            button(g, x, y, w - 23, option.name(), pose == option, () -> {
                pose = option;
                choosingPose = false;
            });
            y += 19;
        }
    }

    private void drawPlaybackIcon(CompatGraphics g, int x, int y, boolean playing) {
        if (!playing) {
            for (int i = 0; i < 7; i++) {
                int half = 4 - i * 2 / 3;
                g.fill(x + 7 + i, y + 9 - half, x + 8 + i, y + 10 + half, pal.textPrimary);
            }
        } else {
            for (int i = 6; i <= 11; i += 5) g.fill(x + i, y + 5, x + i + 3, y + 13, pal.textPrimary);
        }
    }

    private void editName(CapeLibrary.Preset preset) {
        renaming = preset;
        nameBox.setValue(preset == null ? "" : preset.name());

        nameBox.setVisible(true);
        setFocused(nameBox);
        nameBox.setFocused(true);
        nameBox.moveCursorToEnd(false);
        nameBox.setHighlightPos(0);
    }

    private boolean overInput(EditBox box, double mx, double my) {
        return mx >= box.getX() - 4 && mx < box.getX() + box.getWidth() + 4
                && my >= box.getY() - 4 && my < box.getY() + 12;
    }

    private void placeName(int x, int y, int w) {
        nameBox.setX(x + 4);
        nameBox.setY(y + 4);
        nameBox.setWidth(w - 8);
    }

    private boolean finishName(boolean save) {
        String name = nameBox.getValue().strip();
        if (save && !name.isEmpty() && (renaming == null || !name.equals(renaming.name()))) {
            try {
                if (renaming == null) {
                    CapeLibrary.save(null, art, name);
                    message = "Saved to library";
                } else {
                    CapeLibrary.save(renaming.file(), renaming.art(), name);
                    var renamed = new CapeLibrary.Preset(name, renaming.art(), renaming.file());
                    allPresets.set(allPresets.indexOf(renaming), renamed);
                    presets.set(presets.indexOf(renaming), renamed);
                }
            } catch (IOException e) {
                message = "Name save failed";
                return false;
            }
        } else if (save && renaming == null) {
            message = "Enter a cape name";
            return false;
        }
        nameBox.setVisible(false);
        setFocused(null);
        renaming = null;
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (library && searchBox.isFocused() && event.key() == 256) {
            searchBox.setValue("");
            setFocused(null);
            return true;
        }
        if (pendingPng != null && event.key() == 256) {
            pendingPng = null;
            return true;
        }
        if (nameBox.isVisible() && (event.key() == 257 || event.key() == 335 || event.key() == 256)) {
            finishName(event.key() != 256);
            return true;
        }
        if ((choosingPose || choosingFace || choosingMode) && event.key() == 256) {
            choosingPose = choosingFace = choosingMode = false;
            return true;
        }
        return super.keyPressed(event);
    }

    private void leaveLibrary() {
        library = false;
        searchBox.setVisible(false);
        setFocused(null);
    }

    private void open(int selected, int index) {
        if (!library) searchBox.setValue("");
        library = true;
        searchBox.setVisible(true);
        tab = selected;
        saved = tab == 1;
        allPresets.clear();
        try {
            if (tab == 0) allPresets.addAll(CapeLibrary.builtins());
            else if (saved) {
                var paths = CapeLibrary.saved();
                for (int i = 0; i < paths.size(); i++) {
                    try {
                        allPresets.add(CapeLibrary.load(paths.get(i), paths.size() - i));
                    } catch (IOException e) { message = "Unreadable preset"; }
                }
            } else allPresets.addAll(CapeLibrary.bundled());
        } catch (IOException e) { message = "Library unavailable"; }
        filter(index);
    }

    private void filter(int index) {
        pendingDelete = null;
        scrollRow = 0;
        String query = searchBox.getValue().strip().toLowerCase(java.util.Locale.ROOT);
        String[] terms = query.split("\\s+");
        var matches = allPresets.stream().filter(p -> {
            String label = (p.name() + " " + p.genre()).toLowerCase(java.util.Locale.ROOT);
            for (String term : terms) if (!label.contains(term)) return false;
            return true;
        }).toList();
        int total = matches.size();
        pages = Math.max(1, Math.ceilDiv(total, PAGE_SIZE));
        page = Math.clamp(index, 0, pages - 1);
        int first = page * PAGE_SIZE, end = Math.min(first + PAGE_SIZE, total);
        presets.clear();
        presets.addAll(matches.subList(first, end));
    }

    private void scrollTo(double y) {
        scrollRow = Math.clamp((int)Math.round((y - top - grab) * maxScroll / travel), 0, maxScroll);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (!library || vertical == 0) return super.mouseScrolled(x, y, horizontal, vertical);
        if (renaming != null && !finishName(true)) return true;
        scrollRow = Math.clamp(scrollRow - (int) Math.copySign(Math.max(1, Math.abs(vertical)), vertical), 0, maxScroll);
        return true;
    }

    // One reusable texture per visible slot, independent of library size.
    private final List<Thumbnail> thumbnails = new ArrayList<>();

    private final class Thumbnail {
        final Identifier id;
        final DynamicTexture texture;
        byte[] cape, wings;

        Thumbnail(int slot) {
            id = Identifier.fromNamespaceAndPath("publicaddon", "library/" + previewId + "/" + slot);
            texture = new DynamicTexture(id::toString, new NativeImage(34, 20, true));
            minecraft.getTextureManager().register(id, texture);
        }

        void update(CapeArt design, long time) {
            byte[] nextCape = design.cape.frames.get(design.index(0, time));
            byte[] nextWings = design.wings.frames.get(design.index(160, time));
            if (cape == nextCape && wings == nextWings) return;
            if (cape != nextCape) paint(design.cape, nextCape, 0, 0);
            if (wings != nextWings) {
                paint(design.wings, nextWings, 160, 12);
                paint(design.wings, nextWings, 360, 23);
            }
            cape = nextCape;
            wings = nextWings;
            texture.upload();
        }

        void paint(CapeArt.Track track, byte[] pixels, int part, int offset) {
            NativeImage image = texture.getPixels();
            for (int y = 0; y < CapeArt.height(part, 0); y++)
                for (int x = 0; x < 10; x++)
                    image.setPixel(offset + x, y, track.color(pixels[CapeArt.editorPixel(part, 0, x, y)]));
        }
    }

    private void renderLibrary(CompatGraphics g, int end) {
        int slot = Math.min(90, (right - left - 38) / TABS.length);
        for (int i = 0; i < TABS.length; i++) {
            int target = i;
            button(g, left + slot * i, top - 25, slot - 2, TABS[i], tab == i, () -> open(target, 0));
        }
        button(g, right - 37, top - 25, 37, "Back", false, this::leaveLibrary);
        int count = presets.size();
        int visible = Math.max(1, (end - top) / 76);
        int w = (right - left - 12) / 4, h = (end - top) / visible;
        maxScroll = Math.max(0, Math.ceilDiv(count, 4) - visible);
        scrollRow = Math.min(scrollRow, maxScroll);
        rail = null;
        if (maxScroll > 0) {
            thumbHeight = (end - top) * visible / (visible + maxScroll);
            travel = end - top - thumbHeight;
            thumbTop = top + Math.round((float)travel * scrollRow / maxScroll);
            g.fill(right - 10, top, right, end, pal.cardBg);
            g.fill(right - 10, thumbTop, right, thumbTop + thumbHeight, pal.accent);
            rail = new Hit(right - 10, top, 10, end - top, () -> scrolling = true);
            hits.add(rail);
        }
        int size = Math.max(1, Math.min((w - (saved ? 28 : 8)) / 34, (h - (saved ? 46 : 50)) / 20));
        if (count == 0) g.drawString(font, saved && searchBox.getValue().isBlank() ? "No saved capes yet" : "No matching capes", left, top + 10, pal.textPrimary, false);
        long time = System.nanoTime();
        for (int i = scrollRow * 4; i < Math.min(count, (scrollRow + visible) * 4); i++) {
            int x = left + i % 4 * w, y = top + (i / 4 - scrollRow) * h;
            var preset = presets.get(i);
            g.fill(x, y, x + w - 4, y + h - 4, pal.cardBg);
            int index = i - scrollRow * 4;
            if (index == thumbnails.size()) thumbnails.add(new Thumbnail(index));
            Thumbnail thumbnail = thumbnails.get(index);
            thumbnail.update(preset.art(), time);
            g.drawTexture(thumbnail.id, x + (w - (saved ? 20 : 0) - 34 * size) / 2, y + 4, 34 * size, 20 * size);
            int footer = y + h - 24;
            if (pendingDelete != null && pendingDelete.file().equals(preset.file())) {
                button(g, x + 2, footer, w - 48, "Yes", true, () -> {
                    try {
                        java.nio.file.Files.delete(preset.file());
                        message = "Preset deleted";
                        int row = scrollRow;
                        open(1, page);
                        scrollRow = row;
                    } catch (IOException e) { message = "Delete failed"; }
                });
                button(g, x + w - 44, footer, 38, "Cancel", false, () -> pendingDelete = null);
                g.drawString(font, "Delete?", x + 5, footer - 11, pal.danger, false);
                continue;
            }
            if (preset == renaming) {
                placeName(x + 3, footer - 18, w - 10);
            } else {
                String title = preset.name();
                if (!preset.genre().isEmpty()) {
                    g.drawString(font, preset.genre(), x + 5, footer - 21, labelColor, false);
                } else if (tab == 2) {
                    int split = title.indexOf(" / ");
                    g.drawString(font, title.substring(0, split), x + 5, footer - 21, labelColor, false);
                    title = title.substring(split + 3);
                }
                g.drawString(font, font.plainSubstrByWidth(title, w - 14), x + 5, footer - 11, pal.textPrimary, false);
                if (saved) hits.add(new Hit(x + 2, footer - 18, w - 8, 17, () -> editName(preset)));
            }
            int split = (w - 10) / 2;
            button(g, x + 2, footer, split, "Apply", true, () -> apply(preset.art()));
            button(g, x + 4 + split, footer, w - 10 - split, "Export", false, () -> export(preset.art(), preset.name()));
            if (saved) {
                button(g, x + w - 24, y + 2, 18, "X", false, () -> pendingDelete = preset);
            }
            hits.add(new Hit(x, y, w - 4, h - 42, () -> {
                remember();
                loadArt(preset.art().copy());
                frame = face = capeFrame = wingFrame = 0;
                timeline = track().frames.size() > 1;
                leaveLibrary();
            }));
        }
        if (page > 0) button(g, right - 126, end + 6, 60, "Previous", false, () -> filter(page - 1));
        if (page + 1 < pages) button(g, right - 62, end + 6, 62, "Next", false, () -> filter(page + 1));
    }

    private void apply(CapeArt data) {
        try {
            module.save(data);
            onClose();
        } catch (IOException e) { message = "Save failed"; }
    }

    private boolean contains(Hit hit, double x, double y) {
        return x >= hit.x && x < hit.x + hit.w && y >= hit.y && y < hit.y + hit.h;
    }

    @Override
    protected boolean onMouseClickedCompat(double mx, double my, int button, boolean doubled) {
        last = -1;
        message = "";
        rotating = sliding = scrolling = false;
        if (nameBox.isVisible()) {
            if (overInput(nameBox, mx, my)) return true;
            if (saveButton != null && contains(saveButton, mx, my)) {
                if (button == InputConstants.MOUSE_BUTTON_LEFT) finishName(true);
                return true;
            }
            if (!finishName(renaming != null)) return true;
        }
        if (library && overInput(searchBox, mx, my)) {
            setFocused(searchBox);
            searchBox.setFocused(true);
            return true;
        }
        if (library && searchBox.isFocused()) setFocused(null);
        if (button == InputConstants.MOUSE_BUTTON_LEFT) {
            for (Hit hit : hits) {
                if (contains(hit, mx, my)) {
                    if (hit != poseButton) choosingPose = false;
                    if (hit != faceButton) choosingFace = false;
                    if (hit != modeButton) choosingMode = false;
                    hit.action.run();
                    if (sliding) setSpeed(mx);
                    if (hit == rail) {
                        grab = my >= thumbTop && my < thumbTop + thumbHeight ? (int)my - thumbTop : thumbHeight / 2;
                        scrollTo(my);
                    }
                    return true;
                }
            }
        }
        if (pendingPng != null) return true;
        if (choosingPose || choosingFace) {
            choosingPose = choosingFace = choosingMode = false;
            return true;
        }
        if (choosingMode) choosingMode = false;
        if (viewport != null && contains(viewport, mx, my)) {
            if (button == InputConstants.MOUSE_BUTTON_LEFT) viewport.action.run();
            if (button == InputConstants.MOUSE_BUTTON_RIGHT) yaw = pitch = 0;
            return true;
        }
        if (!library && (button == InputConstants.MOUSE_BUTTON_LEFT || button == InputConstants.MOUSE_BUTTON_RIGHT) && draw(mx, my, button)) return true;
        return false;
    }

    @Override
    public void removed() {
        for (Thumbnail thumbnail : thumbnails) minecraft.getTextureManager().release(thumbnail.id);
        thumbnails.clear();
        module.remove(previewId);
        super.removed();
    }

    private void remember() {
        if (history.size() == 48) history.removeLast();
        framePlaying = false;
        history.push(new Snapshot(art.copy(), start, face, frame, automatic));
    }

    private boolean draw(double mx, double my, int button) {
        int x = (int) Math.floor((mx - gridX()) / cell), y = (int) Math.floor((my - gridY()) / cell);
        if (!drawable(x, y)) return false;
        int index = y * columns() + x;
        if (last < 0) {
            remember();
            last = index;
        }
        int dx = x - last % columns(), dy = y - last / columns();
        int steps = Math.max(1, Math.max(Math.abs(dx), Math.abs(dy)));
        for (int i = 1; i <= steps; i++) {
            int col = last % columns() + Math.round((float) dx * i / steps);
            int row = last / columns() + Math.round((float) dy * i / steps);
            if (drawable(col, row)) pixels()[CapeArt.editorPixel(start, face, col, row)] = (byte) (button == InputConstants.MOUSE_BUTTON_RIGHT ? 0 : color);
        }
        updateSides(pixels());
        last = index;
        return true;
    }

    private void setSpeed(double x) {
        timing().fps = Math.clamp(1 + (int)Math.round((x - sliderX) * 29 / 76), 1, 30);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        if (scrolling) { scrollTo(event.y()); return true; }
        if (sliding) { setSpeed(event.x()); return true; }
        if (rotating) {
            yaw += (float) dx * 0.014f;
            pitch = Math.clamp(pitch - (float) dy * 0.010f, -1.2f, 1.2f);
            return true;
        }
        return last >= 0 && draw(event.x(), event.y(), event.button());
    }

    @Override
    protected boolean onMouseReleasedCompat(double x, double y, int button) {
        rotating = sliding = scrolling = false;
        last = -1;
        return true;
    }

    @Override
    public void onClose() {
        MultiVersionCompat.setScreen(parent);
    }
}
