package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.core.systems.Modules;
import com.Plumbiller.publicaddon.modules.AutoShoot;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public abstract class AutoShootInputMixin {
    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void plumbiller$blockManualBowUse(CallbackInfo ci) {
        AutoShoot module = Modules.get().get(AutoShoot.class);
        if (module != null && module.shouldBlockPlayerAction()) ci.cancel();
    }

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void plumbiller$blockManualAttack(CallbackInfoReturnable<Boolean> cir) {
        AutoShoot module = Modules.get().get(AutoShoot.class);
        if (module != null && module.shouldBlockPlayerAction()) cir.setReturnValue(false);
    }
}
