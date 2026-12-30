package com.Plumbiller.publicaddon.compat;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;


public final class CompatGraphics {
    public static final String TAB_RENDER_METHOD = "extractRenderState";

    private final GuiGraphicsExtractor raw;

    public CompatGraphics(GuiGraphicsExtractor raw) {
        this.raw = raw;
    }

    public GuiGraphicsExtractor unwrap() {
        return raw;
    }

    public void fill(int x1, int y1, int x2, int y2, int color) {
        raw.fill(x1, y1, x2, y2, color);
    }

    public void drawString(Font font, String text, int x, int y, int color, boolean shadow) {
        raw.text(font, text, x, y, color, shadow);
    }

    public void drawString(Font font, Component text, int x, int y, int color, boolean shadow) {
        raw.text(font, text, x, y, color, shadow);
    }

    public void drawString(Font font, FormattedCharSequence text, int x, int y, int color, boolean shadow) {
        raw.text(font, text, x, y, color, shadow);
    }

    public void enableScissor(int x1, int y1, int x2, int y2) {
        raw.enableScissor(x1, y1, x2, y2);
    }

    public void disableScissor() {
        raw.disableScissor();
    }

    public void drawTexture(Identifier texture, int x, int y, int width, int height) {
        raw.blit(texture, x, y, x + width, y + height, 0.0f, 1.0f, 0.0f, 1.0f);
    }

    public void renderItem(ItemStack stack, int x, int y) {
        raw.item(stack, x, y);
    }

    public void renderWidget(AbstractWidget widget, int mouseX, int mouseY, float delta) {
        if (widget != null) {
            widget.extractRenderState(raw, mouseX, mouseY, delta);
        }
    }

    public void capePreview(net.minecraft.client.renderer.entity.state.AvatarRenderState state,
            int x, int y, int w, int h, float scale, org.joml.Vector3f offset, org.joml.Quaternionf rotation) {
        raw.entity(state, scale, offset, rotation,
                new org.joml.Quaternionf(), x, y, x + w, y + h);
    }
}
