package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.compat.CompatGraphics;
import com.Plumbiller.publicaddon.mapart.MapGuiOverlay;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Updates and renders the MapartHelper button overlay across all HandledScreens (26.x).
 */
@Mixin(Screen.class)
public abstract class ScreenMapOverlayMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V", at = @At("HEAD"))
    private void plumbiller$beforeScreenRender(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta,
            CallbackInfo ci) {
        if ((Object) this instanceof AbstractContainerScreen<?> hs && hs instanceof HandledScreenAccessor acc) {
            MapGuiOverlay.beforeScreenRender(hs, acc.plumbiller$getX(), acc.plumbiller$getY(),
                    acc.plumbiller$getBackgroundWidth(), mouseX, mouseY);
        }
    }

    @Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V", at = @At("TAIL"))
    private void plumbiller$afterScreenRender(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta,
            CallbackInfo ci) {
        if ((Object) this instanceof AbstractContainerScreen<?> hs) {
            MapGuiOverlay.afterScreenRender(hs, new CompatGraphics(context), mouseX, mouseY);
        }
    }
}
