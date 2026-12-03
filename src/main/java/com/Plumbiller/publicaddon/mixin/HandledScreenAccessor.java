package com.Plumbiller.publicaddon.mixin;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes HandledScreen layout bounds for MapGuiOverlay.
 */
@Mixin(AbstractContainerScreen.class)
public interface HandledScreenAccessor {
    @Accessor("leftPos")
    int plumbiller$getX();

    @Accessor("topPos")
    int plumbiller$getY();

    @Accessor("imageWidth")
    int plumbiller$getBackgroundWidth();
}
