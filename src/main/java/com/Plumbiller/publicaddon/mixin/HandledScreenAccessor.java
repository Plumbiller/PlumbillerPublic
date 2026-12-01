package com.Plumbiller.publicaddon.mixin;

import net.minecraft.client.gui.screen.ingame.HandledScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Exposes HandledScreen layout bounds for MapGuiOverlay.
 */
@Mixin(HandledScreen.class)
public interface HandledScreenAccessor {
    @Accessor("x")
    int plumbiller$getX();

    @Accessor("y")
    int plumbiller$getY();

    @Accessor("backgroundWidth")
    int plumbiller$getBackgroundWidth();
}
