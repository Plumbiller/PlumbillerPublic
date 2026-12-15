package com.Plumbiller.publicaddon.ui.studio;

import com.mojang.blaze3d.platform.InputConstants;
import com.Plumbiller.publicaddon.mapart.MapColorUtils.MapColorData;
import com.Plumbiller.publicaddon.mapart.MapColorUtils.Palette;
import com.Plumbiller.publicaddon.mapart.MapGroupUtils;
import com.Plumbiller.publicaddon.mapart.MapTagManager;
import com.Plumbiller.publicaddon.mapart.MapTagManager.MapTag;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioCatalog;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.FrameRef;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.GridCell;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.MapSource;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.StudioMapEntry;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioRenderUtils;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioRenderUtils.ColorSwatch;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioSession;
import com.Plumbiller.publicaddon.modules.MapartHelper;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import com.Plumbiller.publicaddon.compat.CompatGraphics;
import net.minecraft.world.level.material.MapColor;


public final class InspectorPanel {
    public enum MaskMode {
        NONE("Normal"),
        TRANSPARENT("Transp"),
        STAIRCASE("Stair"),
        WATER("Water"),
        NOOBLINE("Noobline");

        public final String label;

        MaskMode(String label) {
            this.label = label;
        }
    }

    public interface Host {
        void onToggleActiveGroupMembership(StudioMapEntry entry);

        void onSelectRelatedArtwork(StudioMapEntry entry);

        void onExportSingleMap(StudioMapEntry entry, int rotSteps);

        void onToggleTag(StudioMapEntry entry, String tag);

        void onAddCustomTag(StudioMapEntry entry);

        void onShowToast(String message);
    }

    private record HitRect(int x, int y, int w, int h, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final Host host;
    private final MapStudioRenderUtils renderUtils;
    private MapStudioCatalog catalog;

    private MaskMode maskMode = MaskMode.NONE;
    private int previewRot = 0;
    private int scrollY = 0;
    private int contentHeight = 0;
    private boolean draggingScrollbar = false;
    private double scrollbarGrab = 0.0;
    private int x, y, w, h;
    private final List<HitRect> hitRects = new ArrayList<>();
    private String hoveredHint;
    private String hoveredCoordTooltip;
    private byte[] cachedRotSrcRef;
    private int cachedRotSteps = -1;
    private byte[] cachedRotColors;

    public InspectorPanel(Host host, MapStudioRenderUtils renderUtils) {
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

    public void setPreviewRot(int rot) {
        this.previewRot = Math.floorMod(rot, 4);
    }

    public void saveToSession(MapStudioSession s) {
        s.maskMode = maskMode;
        s.previewRot = previewRot;
        s.inspectorScrollY = scrollY;
    }

    public void restoreFromSession(MapStudioSession s) {
        maskMode = s.maskMode != null ? s.maskMode : MaskMode.NONE;
        previewRot = Math.floorMod(s.previewRot, 4);
        scrollY = Math.max(0, s.inspectorScrollY);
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
            StudioMapEntry entry, int cellCol, int cellRow, GridCell cell) {
        hitRects.clear();
        hoveredHint = null;
        hoveredCoordTooltip = null;

        ctx.fill(x, y, x + w, y + h, 0xFF181B24);
        MapStudioRenderUtils.drawBorder(ctx, x, y, x + w, y + h, 0xFF2B3140, 1);

        int pad = 6;
        int innerW = w - pad * 2 - 4;
        ctx.fill(x + 1, y + 1, x + w - 1, y + 18, 0xFF1F2432);
        ctx.drawString(tr, "Map Inspector", x + pad, y + 5, 0xFFF1F5F9, false);
        if (cellCol >= 0 && cellRow >= 0) {
            String cellTag = "(" + cellCol + "," + cellRow + ")";
            ctx.drawString(tr, cellTag, x + w - pad - tr.width(cellTag), y + 5, 0xFF38BDF8, false);
        }

        if (entry == null) {
            ctx.drawString(tr, "Click any map in the", x + pad, y + 28, 0xFF94A3B8, false);
            ctx.drawString(tr, "Browser or Canvas to", x + pad, y + 39, 0xFF94A3B8, false);
            ctx.drawString(tr, "inspect all details.", x + pad, y + 50, 0xFF94A3B8, false);
            contentHeight = 0;
            return;
        }

        int top = y + 20;
        int bottom = y + h - 4;
        ctx.enableScissor(x + 1, top, x + w - 1, bottom);

        int curY = top + 4 - scrollY;
        int startY = curY;


        int previewSize = Math.min(128, Math.max(84, innerW - 12));
        int px = x + (w - previewSize) / 2;
        int py = curY;
        MapStudioRenderUtils.drawCheckerboard(ctx, px, py, previewSize, previewSize, 8);
        MapStudioRenderUtils.drawMapEntry(mc, renderUtils, ctx, entry, previewRot, px, py, previewSize, previewSize);
        if (maskMode != MaskMode.NONE && entry.state != null && entry.state.colors != null) {
            renderMaskOverlay(ctx, entry.state.colors, previewRot, px, py, previewSize);
        }
        if (MapTagManager.hasTag(entry.colorsId, MapTag.NSFW) && MapartHelper.isBlurNsfwActive()) {
            int bw = tr.width("NSFW BLURRED") + 8;
            int bx = px + (previewSize - bw) / 2;
            int by = py + previewSize - 15;
            ctx.fill(bx, by, bx + bw, by + 12, 0xCC7F1D1D);
            ctx.drawString(tr, "NSFW BLURRED", bx + 4, by + 2, 0xFFFCA5A5, false);
        }
        MapStudioRenderUtils.drawBorder(ctx, px - 1, py - 1, px + previewSize + 1, py + previewSize + 1, 0xFF334155, 1);
        curY += previewSize + 4;


        if (mouseY >= top && mouseY < bottom && mouseX >= px && mouseX < px + previewSize
                && mouseY >= py && mouseY < py + previewSize && entry.state != null && entry.state.colors != null) {
            int mapPx = Math.clamp((int) ((mouseX - px) * 128.0 / previewSize), 0, 127);
            int mapPy = Math.clamp((int) ((mouseY - py) * 128.0 / previewSize), 0, 127);
            byte[] rotColors = getRotatedColorsCached(entry.state.colors, previewRot);
            int raw = rotColors[mapPx + mapPy * 128] & 0xFF;
            int colorId = raw / 4;
            int shade = raw % 4;
            String shadeName = switch (shade) {
                case 0 -> "LOW";
                case 1 -> "NORM";
                case 2 -> "HIGH";
                default -> "LOWEST";
            };
            int argb = raw < 4 ? 0x00000000 : MapStudioRenderUtils.abgrToArgb(MapColor.getColorFromPackedId(raw));
            String loupe = String.format("(%d,%d) id:%d %s", mapPx, mapPy, colorId, raw < 4 ? "CLEAR" : shadeName);
            ctx.fill(x + pad, curY, x + pad + 10, curY + 10, raw < 4 ? 0xFF1E293B : (0xFF000000 | argb));
            MapStudioRenderUtils.drawBorder(ctx, x + pad, curY, x + pad + 10, curY + 10, 0xFF94A3B8, 1);
            ctx.drawString(tr, trim(tr, loupe, innerW - 14), x + pad + 14, curY + 1, 0xFF38BDF8, false);
            curY += 13;
        }


        int btnW = (innerW - 10) / 5;
        int bx = x + pad;
        for (MaskMode mm : MaskMode.values()) {
            drawBtn(ctx, tr, bx, curY, btnW, 13, mm.label, maskMode == mm, mouseX, mouseY,
                    () -> maskMode = mm, "Highlight " + mm.label + " pixels on preview");
            bx += btnW + 2;
        }
        curY += 16;

        int half = (innerW - 2) / 2;
        drawBtn(ctx, tr, x + pad, curY, half, 14, "Rot Preview: " + (previewRot * 90) + "°", false, mouseX, mouseY,
                () -> previewRot = (previewRot + 1) % 4, "Rotate preview 90 degrees");
        drawBtn(ctx, tr, x + pad + half + 2, curY, innerW - half - 2, 14, "Export PNG", false, mouseX, mouseY,
                () -> host.onExportSingleMap(entry, previewRot), "Export this single map as PNG");
        curY += 18;


        curY = drawSectionHeader(ctx, tr, x + pad, curY, innerW, "Identity");
        curY = drawKV(ctx, tr, x + pad, curY, innerW, "Name", entry.getPrimaryName(), 0xFFF1F5F9);
        if (entry.knownNames.size() > 1) {
            curY = drawKV(ctx, tr, x + pad, curY, innerW, "Aliases",
                    String.join(", ", entry.knownNames.stream().skip(1).limit(3).toList()), 0xFF94A3B8);
        }
        String ids = entry.knownMapIds.isEmpty() ? "Cached (no live ID)"
                : entry.knownMapIds.stream().map(id -> "#" + id).reduce((a, b) -> a + ", " + b).orElse("");
        curY = drawKV(ctx, tr, x + pad, curY, innerW, "Map IDs", ids, 0xFF38BDF8);
        curY = drawKV(ctx, tr, x + pad, curY, innerW, "UUID", entry.colorsId.toString().substring(0, 18) + "...",
                0xFFCBD5E1);
        drawBtn(ctx, tr, x + pad, curY, half, 13, "Copy UUID", false, mouseX, mouseY, () -> {
            if (mc.keyboardHandler != null)
                mc.keyboardHandler.setClipboard(entry.colorsId.toString());
            host.onShowToast("Copied UUID to clipboard");
        }, "Copy 128-bit map hash UUID");
        drawBtn(ctx, tr, x + pad + half + 2, curY, innerW - half - 2, 13, "Select Set", false, mouseX, mouseY,
                () -> host.onSelectRelatedArtwork(entry), "Select all maps belonging to this artwork");
        curY += 16;

        String dimStr = entry.state != null && entry.state.dimension != null
                ? entry.state.dimension.identifier().toString()
                : "unknown";
        curY = drawKV(ctx, tr, x + pad, curY, innerW, "State",
                (entry.isLocked() ? "Locked" : "UNLOCKED")
                        + " | Scale 1:" + (entry.state != null ? (1 << entry.state.scale) : 1),
                entry.isLocked() ? 0xFF22C55E : 0xFFFACC15);
        curY = drawKV(ctx, tr, x + pad, curY, innerW, "Dim", dimStr, 0xFF94A3B8);
        if (entry.isCachedPlaceholder || entry.isCensored) {
            curY = drawKV(ctx, tr, x + pad, curY, innerW, "Cache",
                    entry.isCensored ? "Censored / Cached Placeholder" : "Loaded from Client Cache",
                    entry.isCensored ? 0xFFEF4444 : 0xFF22D3EE);
        }


        curY = drawSectionHeader(ctx, tr, x + pad, curY + 2, innerW, "Tags");
        List<String> activeTags = MapTagManager.getTagLabels(entry.colorsId);
        String tagText = activeTags.isEmpty() ? "None" : String.join(", ", activeTags);
        int tagSummaryColor = activeTags.stream().anyMatch(t -> MapTag.NSFW.label.equalsIgnoreCase(t)) ? 0xFFF87171
                : (activeTags.stream().anyMatch(t -> MapTag.SFW.label.equalsIgnoreCase(t)) ? 0xFF4ADE80
                        : (activeTags.isEmpty() ? 0xFF94A3B8 : 0xFF38BDF8));
        curY = drawKV(ctx, tr, x + pad, curY, innerW, "Tags", tagText, tagSummaryColor);

        List<String> available = new ArrayList<>(MapTagManager.getAllAvailableTags());
        available.add("+ Add");
        int tx = x + pad;
        for (String tag : available) {
            boolean isAddBtn = "+ Add".equals(tag);
            boolean has = !isAddBtn && MapTagManager.hasTag(entry.colorsId, tag);
            String label = isAddBtn ? "+ Add" : ((has ? "✓ " : "") + tag);
            int bw = Math.max(30, tr.width(label) + 8);
            if (tx > x + pad && tx + bw > x + pad + innerW) {
                tx = x + pad;
                curY += 15;
            }
            drawBtn(ctx, tr, tx, curY, bw, 13, label, has, mouseX, mouseY,
                    isAddBtn ? () -> host.onAddCustomTag(entry) : () -> host.onToggleTag(entry, tag),
                    isAddBtn ? "Create & apply a custom tag" : ("Toggle " + tag + " tag on this mapart"));
            tx += bw + 2;
        }
        curY += 16;


        MapColorData data = entry.getColorData();
        if (data != null) {
            curY = drawSectionHeader(ctx, tr, x + pad, curY + 2, innerW, "Mapart Analysis");
            int nonTrans = Math.max(0, 16384 - data.numTransparent());
            String pal = data.palette().name().toLowerCase(Locale.ROOT).replace('_', '-');
            if (data.numCarpet() > 0 && nonTrans > 0) {
                pal += " (" + Math.ceilDiv(data.numCarpet() * 100, nonTrans) + "% carpet)";
            }
            curY = drawKV(ctx, tr, x + pad, curY, innerW, "Palette", pal,
                    data.palette() == Palette.CARPET ? 0xFF4ADE80
                            : data.palette() == Palette.PISTON_CLEAR ? 0xFF38BDF8 : 0xFFE2E8F0);

            String geom = data.height() == 0 ? "Flat (0)"
                    : String.format("Staircased h=%d (%d%%)", data.height(),
                            nonTrans > 0 ? Math.ceilDiv(data.numStaircase() * 100, nonTrans) : 0);
            curY = drawKV(ctx, tr, x + pad, curY, innerW, "Geometry", geom, 0xFFE2E8F0);
            curY = drawKV(ctx, tr, x + pad, curY, innerW, "Colors",
                    data.uniqueColors() + " shades (" + data.uniqueColorIds() + " blocks)", 0xFF4ADE80);

            if (data.waterLevels() > 0) {
                curY = drawKV(ctx, tr, x + pad, curY, innerW, "Water",
                        data.waterLevels() + " depths (" + data.numWet() + " px)", 0xFF60A5FA);
            }
            if (data.numTransparent() > 0) {
                curY = drawKV(ctx, tr, x + pad, curY, innerW, "Transp",
                        data.numTransparent() + " px (" + (data.numTransparent() * 100 / 16384) + "%)", 0xFF22D3EE);
            }
            if (data.numSuppressed() > 0) {
                curY = drawKV(ctx, tr, x + pad, curY, innerW, "Void Shadow",
                        data.numSuppressed() + " px", 0xFFC084FC);
            }
            if (data.noobline() || entry.isMonoColor) {
                String flags = (data.noobline() ? "Noobline " : "") + (entry.isMonoColor ? "Mono-Color" : "");
                curY = drawKV(ctx, tr, x + pad, curY, innerW, "Flags", flags.trim(), 0xFFF87171);
            }


            List<ColorSwatch> swatches = entry.getTopSwatches();
            if (!swatches.isEmpty()) {
                int swSize = Math.max(8, (innerW - 22) / 12);
                int sx = x + pad;
                for (ColorSwatch sw : swatches) {
                    ctx.fill(sx, curY, sx + swSize, curY + 10, 0xFF000000 | sw.argb());
                    MapStudioRenderUtils.drawBorder(ctx, sx, curY, sx + swSize, curY + 10, 0xFF334155, 1);
                    if (mouseY >= top && mouseY < bottom && mouseX >= sx && mouseX < sx + swSize
                            && mouseY >= curY && mouseY < curY + 10) {
                        hoveredHint = String.format("ColorId %d (shade %d): %d px (%.1f%%)",
                                sw.colorId(), sw.brightnessId(), sw.count(), sw.count() * 100.0 / 16384.0);
                    }
                    sx += swSize + 2;
                }
                curY += 14;
            }
        }


        curY = drawSectionHeader(ctx, tr, x + pad, curY + 2, innerW, "Presence & Locations");
        String srcList = entry.sources.stream().map(MapSource::label).reduce((a, b) -> a + ", " + b).orElse("None");
        curY = drawKV(ctx, tr, x + pad, curY, innerW, "Sources", srcList, 0xFFCBD5E1);
        curY = drawKV(ctx, tr, x + pad, curY, innerW, "Readiness", entry.getReadiness().label(),
                entry.getReadiness().color());

        if (!entry.itemFrames.isEmpty()) {
            int maxFrames = Math.min(4, entry.itemFrames.size());
            String coordsTag = "[Coords]";
            int coordsTagW = tr.width(coordsTag);
            for (int i = 0; i < maxFrames; ++i) {
                FrameRef fr = entry.itemFrames.get(i);
                String prefix = "Frame " + (i + 1) + ": ";
                int pw = tr.width(prefix);
                int cx = x + pad + pw;
                boolean hov = mouseY >= top && mouseY < bottom
                        && mouseX >= cx - 1 && mouseX < cx + coordsTagW + 1
                        && mouseY >= curY - 1 && mouseY < curY + 10;
                ctx.drawString(tr, prefix, x + pad, curY, 0xFF64748B, false);
                ctx.drawString(tr, coordsTag, cx, curY, hov ? 0xFFFDE047 : 0xFFFACC15, false);
                String rest = String.format(" %s r%d", fr.facing().name(), fr.rotation() % 4);
                int restMaxW = Math.max(10, innerW - pw - coordsTagW);
                ctx.drawString(tr, trim(tr, rest, restMaxW), cx + coordsTagW, curY, 0xFFC084FC, false);
                if (hov) {
                    hoveredCoordTooltip = String.format("Coords: %d, %d, %d",
                            fr.pos().getX(), fr.pos().getY(), fr.pos().getZ());
                }
                curY += 11;
            }
            if (entry.itemFrames.size() > maxFrames) {
                ctx.drawString(tr, "+ " + (entry.itemFrames.size() - maxFrames) + " more frames", x + pad, curY,
                        0xFF94A3B8, false);
                curY += 11;
            }
        }


        curY = drawSectionHeader(ctx, tr, x + pad, curY + 2, innerW, "Groups");
        String activeGroup = MapGroupUtils.getCurrentGroupName();
        if (activeGroup != null) {
            boolean inActive = entry.isInActiveGroup();
            drawBtn(ctx, tr, x + pad, curY, innerW, 14,
                    inActive ? "- Remove from '" + activeGroup + "'" : "+ Add to '" + activeGroup + "'",
                    inActive, mouseX, mouseY, () -> host.onToggleActiveGroupMembership(entry),
                    "Toggle this map in the currently active .mapartgroup");
            curY += 17;
        }
        String memberList = entry.memberOfGroups.isEmpty() ? "None"
                : String.join(", ", entry.memberOfGroups);
        curY = drawKV(ctx, tr, x + pad, curY, innerW, "In Groups", memberList, 0xFF94A3B8);

        contentHeight = (curY - startY) + 8;
        ctx.disableScissor();
        renderScrollbar(ctx, top, bottom);
    }

    private byte[] getRotatedColorsCached(byte[] colors, int rotSteps) {
        int rot = Math.floorMod(rotSteps, 4);
        if (rot == 0 || colors == null)
            return colors;
        if (cachedRotSrcRef == colors && cachedRotSteps == rot && cachedRotColors != null)
            return cachedRotColors;
        cachedRotSrcRef = colors;
        cachedRotSteps = rot;
        cachedRotColors = MapStudioRenderUtils.rotatedCopy(colors, rot);
        return cachedRotColors;
    }

    private void renderMaskOverlay(CompatGraphics ctx, byte[] colors, int rotSteps, int px, int py, int previewSize) {
        byte[] rot = getRotatedColorsCached(colors, rotSteps);
        double step = previewSize / 64.0;
        for (int my = 0; my < 128; my += 2) {
            for (int mx = 0; mx < 128; mx += 2) {
                int raw = rot[mx + my * 128] & 0xFF;
                boolean match = switch (maskMode) {
                    case TRANSPARENT -> raw < 4;
                    case STAIRCASE -> raw >= 4 && ((raw % 4) == 0 || (raw % 4) == 2);
                    case WATER -> (raw / 4) == 12;
                    case NOOBLINE -> my == 0 && raw >= 4;
                    default -> false;
                };
                if (match) {
                    int sx = px + (int) Math.floor((mx / 2) * step);
                    int sy = py + (int) Math.floor((my / 2) * step);
                    int ex = px + (int) Math.ceil(((mx / 2) + 1) * step);
                    int ey = py + (int) Math.ceil(((my / 2) + 1) * step);
                    ctx.fill(sx, sy, Math.max(sx + 1, ex), Math.max(sy + 1, ey), 0xAAFF00FF);
                }
            }
        }
    }

    private void renderScrollbar(CompatGraphics ctx, int top, int bottom) {
        int viewH = bottom - top;
        scrollY = Math.clamp(scrollY, 0, maxScroll());
        if (contentHeight <= viewH || viewH <= 0)
            return;
        int barX = x + w - 5;
        ctx.fill(barX, top, barX + 3, bottom, 0xFF111319);
        int thumbH = thumbHeight();
        int thumbY = top + (int) ((double) scrollY / (contentHeight - viewH) * (viewH - thumbH));
        ctx.fill(barX, thumbY, barX + 3, thumbY + thumbH, 0xFF475569);
    }

    private int listTop() {
        return y + 20;
    }

    private int viewHeight() {
        return Math.max(1, h - 24);
    }

    private int maxScroll() {
        return Math.max(0, contentHeight - viewHeight());
    }

    private int thumbHeight() {
        return Math.max(16, (int) ((double) viewHeight() * viewHeight() / Math.max(1, contentHeight)));
    }

    private void dragScrollbarTo(double my) {
        int track = viewHeight() - thumbHeight();
        if (track <= 0)
            return;
        double frac = Math.clamp((my - scrollbarGrab - listTop()) / track, 0.0, 1.0);
        scrollY = (int) Math.round(frac * maxScroll());
    }

    public boolean mouseDragged(double my, int button) {
        if (!draggingScrollbar || button != InputConstants.MOUSE_BUTTON_LEFT)
            return false;
        dragScrollbarTo(my);
        return true;
    }

    public void mouseReleased() {
        draggingScrollbar = false;
    }

    private int drawSectionHeader(CompatGraphics ctx, Font tr, int hx, int hy, int hw, String title) {
        ctx.fill(hx, hy, hx + hw, hy + 12, 0xFF202532);
        ctx.drawString(tr, title, hx + 3, hy + 2, 0xFF38BDF8, false);
        return hy + 14;
    }

    private int drawKV(CompatGraphics ctx, Font tr, int kx, int ky, int kw, String key, String val, int valColor) {
        String prefix = key + ": ";
        int pw = tr.width(prefix);
        ctx.drawString(tr, prefix, kx, ky, 0xFF64748B, false);
        ctx.drawString(tr, trim(tr, val, Math.max(20, kw - pw)), kx + pw, ky, valColor, false);
        return ky + 11;
    }

    private void drawBtn(CompatGraphics ctx, Font tr, int bx, int by, int bw, int bh, String text,
            boolean active, int mx, int my, Runnable onClick, String hint) {
        boolean hov = mx >= bx && mx < bx + bw && my >= by && my < by + bh;
        if (hov)
            hoveredHint = hint;
        ctx.fill(bx, by, bx + bw, by + bh, active ? 0xFF0369A1 : (hov ? 0xFF2B3347 : 0xFF202532));
        MapStudioRenderUtils.drawBorder(ctx, bx, by, bx + bw, by + bh, active ? 0xFF38BDF8 : 0xFF333C50, 1);
        String t = trim(tr, text, bw - 4);
        ctx.drawString(tr, t, bx + (bw - tr.width(t)) / 2, by + 3, active ? 0xFFFFFFFF : 0xFFCBD5E1, false);
        hitRects.add(new HitRect(bx, by, bw, bh, onClick));
    }

    public boolean mouseClicked(double mx, double my, int button) {
        if (!contains(mx, my) || button != InputConstants.MOUSE_BUTTON_LEFT)
            return false;
        // Buttons scrolled out of the panel stay out of reach.
        if (my < listTop() || my >= listTop() + viewHeight())
            return true;
        if (mx >= x + w - 7 && maxScroll() > 0) {
            int thumbH = thumbHeight();
            double thumbY = listTop() + (double) scrollY / maxScroll() * (viewHeight() - thumbH);
            boolean onThumb = my >= thumbY - 1 && my <= thumbY + thumbH;
            scrollbarGrab = onThumb ? my - thumbY : thumbH / 2.0;
            draggingScrollbar = true;
            if (!onThumb)
                dragScrollbarTo(my);
            return true;
        }
        for (int i = hitRects.size() - 1; i >= 0; --i) {
            HitRect hr = hitRects.get(i);
            if (hr.contains(mx, my)) {
                hr.action().run();
                return true;
            }
        }
        return true;
    }

    public boolean mouseScrolled(double mx, double my, double verticalAmount) {
        if (!contains(mx, my))
            return false;
        scrollY -= (int) Math.round(verticalAmount * 24.0);
        scrollY = Math.clamp(scrollY, 0, maxScroll());
        return true;
    }

    private static String trim(Font tr, String s, int maxW) {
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
