package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.mapart.MapGuiOverlay;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds and renders repositionable/scalable MapartHelper action buttons on supported HandledScreens.
 */
@Mixin(HandledScreen.class)
public abstract class HandledScreenMapButtonsMixin extends Screen {
    @Shadow
    protected int backgroundWidth;
    @Shadow
    protected int x;
    @Shadow
    protected int y;

    protected HandledScreenMapButtonsMixin(Text title) {
        super(title);
    }

    @Inject(method = "init()V", at = @At("TAIL"))
    private void plumbiller$initMapButtons(CallbackInfo ci) {
        MapGuiOverlay.onScreenInit((HandledScreen<?>) (Object) this, this.x, this.y, this.backgroundWidth,
                this::addDrawableChild);
    }
}
