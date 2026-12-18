package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.core.systems.Modules;
import com.Plumbiller.publicaddon.modules.AntiSkinFlicker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "meteordevelopment.meteorclient.gui.WidgetScreen", remap = false)
public abstract class MeteorConfigCloseMixin {
    @Inject(method = "onClosed", at = @At("TAIL"), remap = false)
    private void plumbiller$finishConfig(CallbackInfo ci) {
        if (!getClass().getName().equals("meteordevelopment.meteorclient.gui.screens.ModuleScreen")) return;
        var module = Modules.get().get(AntiSkinFlicker.class);
        if (module != null) module.finishEditing();
    }
}
