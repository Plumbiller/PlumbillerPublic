package com.Plumbiller.publicaddon.compat;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Base Screen bridging Screen.render (1.21.11) and Screen.extractRenderState (26.x).
 */
public abstract class CompatScreen extends Screen {
    protected CompatScreen(Component title) {
        super(title);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        renderCompat(new CompatGraphics(graphics), mouseX, mouseY, delta);
    }

    protected final void renderSuper(CompatGraphics ctx, int mouseX, int mouseY, float delta) {
        super.extractRenderState(ctx.unwrap(), mouseX, mouseY, delta);
    }

    protected abstract void renderCompat(CompatGraphics ctx, int mouseX, int mouseY, float delta);
}
