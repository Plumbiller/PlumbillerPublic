package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.mapart.MapGuiOverlay;
import net.minecraft.client.MouseHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Allows mouse scroll wheel resizing of the MapartHelper button panel while in Edit UI mode.
 */
@Mixin(MouseHandler.class)
public abstract class MouseScrollMixin {
    @Inject(method = "onScroll(JDD)V", at = @At("HEAD"), cancellable = true)
    private void plumbiller$onMouseScroll(long window, double horizontal, double vertical, CallbackInfo ci) {
        if (MapGuiOverlay.onMouseScroll(vertical)) {
            ci.cancel();
        }
    }
}
