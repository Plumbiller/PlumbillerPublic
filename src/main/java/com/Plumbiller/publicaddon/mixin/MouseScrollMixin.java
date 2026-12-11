package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.core.event.CoreBus;
import com.Plumbiller.publicaddon.core.event.MouseScrollEvent;
import com.Plumbiller.publicaddon.mapart.MapGuiOverlay;
import com.Plumbiller.publicaddon.meteor.TargetShooter;
import net.minecraft.client.MouseHandler;
import meteordevelopment.meteorclient.systems.modules.Modules;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;


@Mixin(MouseHandler.class)
public abstract class MouseScrollMixin {
    @Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
    private void plumbiller$blockTargetShooterMouseLook(double timeDelta, CallbackInfo ci) {
        Modules modules = Modules.get();
        TargetShooter targetShooter = modules == null ? null : modules.get(TargetShooter.class);
        if (targetShooter != null && targetShooter.shouldBlockMouseInput()) ci.cancel();
    }

    @Inject(method = "onScroll(JDD)V", at = @At("HEAD"), cancellable = true)
    private void plumbiller$onMouseScroll(long window, double horizontal, double vertical, CallbackInfo ci) {
        if (MapGuiOverlay.onMouseScroll(vertical)) {
            ci.cancel();
            return;
        }
        MouseScrollEvent event = CoreBus.EVENT_BUS.post(new MouseScrollEvent(vertical));
        if (event != null && event.isCancelled()) {
            ci.cancel();
        }
    }
}
