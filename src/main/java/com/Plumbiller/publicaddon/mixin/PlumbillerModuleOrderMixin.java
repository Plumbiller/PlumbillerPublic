package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.meteor.MeteorBridgeAddon;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Comparator;
import java.util.List;

@Mixin(Modules.class)
public abstract class PlumbillerModuleOrderMixin {
    @Shadow public abstract List<Module> getGroup(meteordevelopment.meteorclient.systems.modules.Category category);

    @Inject(method = "sortModules", at = @At("RETURN"))
    private void plumbiller$orderModules(CallbackInfo ci) {
        getGroup(MeteorBridgeAddon.CATEGORY).sort(Comparator.comparingInt(
                module -> com.Plumbiller.publicaddon.core.util.ModuleOrder.rank(module.name)));
    }
}
