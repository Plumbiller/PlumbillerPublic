package com.Plumbiller.publicaddon.compat;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;


public abstract class CompatScreen extends Screen {
    protected CompatScreen(Component title) {
        super(title);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
        renderCompat(new CompatGraphics(graphics), mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        boolean handled = super.mouseClicked(event, doubled);
        if (onMouseClickedCompat(event.x(), event.y(), event.button(), doubled)) {
            return true;
        }
        return handled;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (onMouseReleasedCompat(event.x(), event.y(), event.button())) {
            return true;
        }
        return super.mouseReleased(event);
    }

    protected final void renderSuper(CompatGraphics ctx, int mouseX, int mouseY, float delta) {
        super.extractRenderState(ctx.unwrap(), mouseX, mouseY, delta);
    }

    protected boolean onMouseClickedCompat(double mouseX, double mouseY, int button, boolean doubled) {
        return false;
    }

    protected boolean onMouseReleasedCompat(double mouseX, double mouseY, int button) {
        return false;
    }

    protected abstract void renderCompat(CompatGraphics ctx, int mouseX, int mouseY, float delta);
}
