package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.compat.CompatGraphics;
import com.Plumbiller.publicaddon.mapart.MapGuiOverlay;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Updates and renders the MapartHelper button overlay across all HandledScreens (1.21.11).
 */
@Mixin(Screen.class)
public abstract class ScreenMapOverlayMixin {
    @Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V", at = @At("HEAD"))
    private void plumbiller$beforeScreenRender(GuiGraphics context, int mouseX, int mouseY, float delta,
            CallbackInfo ci) {
        if ((Object) this instanceof AbstractContainerScreen<?> hs && hs instanceof HandledScreenAccessor acc) {
            MapGuiOverlay.beforeScreenRender(hs, acc.plumbiller$getX(), acc.plumbiller$getY(),
                    acc.plumbiller$getBackgroundWidth(), mouseX, mouseY);
        }
    }

    @Inject(method = "render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V", at = @At("TAIL"))
    private void plumbiller$afterScreenRender(GuiGraphics context, int mouseX, int mouseY, float delta,
            CallbackInfo ci) {
        if ((Object) this instanceof AbstractContainerScreen<?> hs) {
            MapGuiOverlay.afterScreenRender(hs, new CompatGraphics(context), mouseX, mouseY);
        }
    }
}
