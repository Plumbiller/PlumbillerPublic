package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.modules.MapartHelper;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Applies MapartHelper map highlight colors to the held item HUD name.
 */
@Mixin(InGameHud.class)
public abstract class InGameHudMapMixin {
    @ModifyVariable(method = "renderHeldItemTooltip", at = @At("STORE"), ordinal = 0)
    private MutableText plumbiller$styleHeldItemTooltip(MutableText original) {
        if (original == null)
            return null;
        Text current = original;

        MapartHelper mapModule = MapartHelper.get();
        if (mapModule != null) {
            current = mapModule.getHeldItemTooltipText(current);
        }

        return current instanceof MutableText mt ? mt : current.copy();
    }
}
