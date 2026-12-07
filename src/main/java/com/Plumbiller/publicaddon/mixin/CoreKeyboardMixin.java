package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.core.event.CoreBus;
import com.Plumbiller.publicaddon.core.event.KeyEvent;
import com.Plumbiller.publicaddon.core.util.KeyAction;
import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
public abstract class CoreKeyboardMixin {
    @Inject(method = "keyPress", at = @At("HEAD"), cancellable = true)
    private void plumbiller$onKeyPress(long window, int action, net.minecraft.client.input.KeyEvent keyEvent,
            CallbackInfo ci) {
        if (keyEvent == null)
            return;
        KeyEvent ev = CoreBus.EVENT_BUS.post(new KeyEvent(keyEvent.key(), keyEvent.modifiers(), KeyAction.get(action)));
        if (ev != null && ev.isCancelled()) {
            ci.cancel();
        }
    }
}
