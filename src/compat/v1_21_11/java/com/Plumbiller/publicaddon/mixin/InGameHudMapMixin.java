package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.modules.MapartHelper;
import net.minecraft.client.gui.Gui;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Applies MapartHelper map highlight colors to the held item HUD name (1.21.11).
 */
@Mixin(Gui.class)
public abstract class InGameHudMapMixin {
    @ModifyVariable(method = "renderSelectedItemName", at = @At("STORE"), ordinal = 0)
    private MutableComponent plumbiller$styleHeldItemTooltip(MutableComponent original) {
        if (original == null)
            return null;
        Component current = original;

        MapartHelper mapModule = MapartHelper.get();
        if (mapModule != null) {
            current = mapModule.getHeldItemTooltipText(current);
        }

        return current instanceof MutableComponent mt ? mt : current.copy();
    }
}
