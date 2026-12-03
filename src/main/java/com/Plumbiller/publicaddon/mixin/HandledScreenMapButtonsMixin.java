package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.mapart.MapGuiOverlay;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds and renders repositionable/scalable MapartHelper action buttons on supported HandledScreens.
 */
@Mixin(AbstractContainerScreen.class)
public abstract class HandledScreenMapButtonsMixin extends Screen {
    @Shadow
    protected int imageWidth;
    @Shadow
    protected int leftPos;
    @Shadow
    protected int topPos;

    protected HandledScreenMapButtonsMixin(Component title) {
        super(title);
    }

    @Inject(method = "init()V", at = @At("TAIL"))
    private void plumbiller$initMapButtons(CallbackInfo ci) {
        MapGuiOverlay.onScreenInit((AbstractContainerScreen<?>) (Object) this, this.leftPos, this.topPos, this.imageWidth,
                this::addRenderableWidget);
    }
}
