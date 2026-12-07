package com.Plumbiller.publicaddon.core.hud;

import com.Plumbiller.publicaddon.compat.CompatGraphics;
import com.Plumbiller.publicaddon.core.util.Color;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;

public final class HudRenderer {
    private final CompatGraphics graphics;
    private final Font font;

    public HudRenderer(CompatGraphics graphics) {
        this.graphics = graphics;
        Minecraft mc = Minecraft.getInstance();
        this.font = mc != null ? mc.font : null;
    }

    public double textWidth(String text, boolean shadow, double scale) {
        if (font == null || text == null)
            return 0.0;
        return font.width(text) * Math.max(0.5, scale);
    }

    public double textHeight(boolean shadow, double scale) {
        if (font == null)
            return 9.0 * Math.max(0.5, scale);
        return font.lineHeight * Math.max(0.5, scale);
    }

    public void quad(double x, double y, double width, double height, Color color) {
        if (graphics == null || color == null || color.a <= 0)
            return;
        int x1 = (int) Math.round(x);
        int y1 = (int) Math.round(y);
        int x2 = (int) Math.round(x + width);
        int y2 = (int) Math.round(y + height);
        graphics.fill(x1, y1, x2, y2, color.getPacked());
    }

    public void text(String text, double x, double y, Color color, boolean shadow, double scale) {
        if (graphics == null || font == null || text == null || color == null)
            return;
        graphics.drawString(font, text, (int) Math.round(x), (int) Math.round(y), color.getPacked(), shadow);
    }
}
