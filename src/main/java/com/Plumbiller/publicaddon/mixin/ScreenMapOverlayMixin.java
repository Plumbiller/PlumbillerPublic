package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.mapart.MapGuiOverlay;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Updates and renders the MapartHelper button overlay across all HandledScreens, including RecipeBookScreens.
 */
@Mixin(Screen.class)
public abstract class ScreenMapOverlayMixin {
    @Inject(method = "render(Lnet/minecraft/client/gui/DrawContext;IIF)V", at = @At("HEAD"))
    private void plumbiller$beforeScreenRender(DrawContext context, int mouseX, int mouseY, float delta,
            CallbackInfo ci) {
        if ((Object) this instanceof HandledScreen<?> hs && hs instanceof HandledScreenAccessor acc) {
            MapGuiOverlay.beforeScreenRender(hs, acc.plumbiller$getX(), acc.plumbiller$getY(),
                    acc.plumbiller$getBackgroundWidth(), mouseX, mouseY);
        }
    }

    @Inject(method = "render(Lnet/minecraft/client/gui/DrawContext;IIF)V", at = @At("TAIL"))
    private void plumbiller$afterScreenRender(DrawContext context, int mouseX, int mouseY, float delta,
            CallbackInfo ci) {
        if ((Object) this instanceof HandledScreen<?> hs) {
            MapGuiOverlay.afterScreenRender(hs, context, mouseX, mouseY);
        }
    }
}
