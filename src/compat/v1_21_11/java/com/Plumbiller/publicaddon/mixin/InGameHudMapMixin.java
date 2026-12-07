package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.compat.CompatGraphics;
import com.Plumbiller.publicaddon.core.hud.Hud;
import com.Plumbiller.publicaddon.core.util.MeteorPresence;
import com.Plumbiller.publicaddon.modules.MapartHelper;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;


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

    @Inject(method = "render", at = @At("TAIL"))
    private void plumbiller$renderStandaloneHud(GuiGraphics guiGraphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (!MeteorPresence.isMeteorLoaded()) {
            Hud.get().renderAll(new CompatGraphics(guiGraphics));
        }
    }
}
