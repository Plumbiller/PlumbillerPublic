package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.Plumbiller.publicaddon.core.event.CoreBus;
import com.Plumbiller.publicaddon.core.event.OpenScreenEvent;
import com.Plumbiller.publicaddon.core.event.TickEvent;
import com.Plumbiller.publicaddon.core.systems.ConfigStorage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class CoreMinecraftMixin {
    @Inject(method = "tick", at = @At("HEAD"))
    private void plumbiller$onTickPre(CallbackInfo ci) {
        CoreBus.EVENT_BUS.post(TickEvent.Pre.get());
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void plumbiller$onTickPost(CallbackInfo ci) {
        var module = com.Plumbiller.publicaddon.core.systems.Modules.get()
                .get(com.Plumbiller.publicaddon.modules.AntiSkinFlicker.class);
        if (module != null) module.finishRequestedEditing();
        ConfigStorage.tickSave();
        CoreBus.EVENT_BUS.post(TickEvent.Post.get());
    }

    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void plumbiller$onSetScreen(Screen screen, CallbackInfo ci) {
        Screen previous = MultiVersionCompat.getScreen();
        if (previous != null && previous != screen) {
            var module = com.Plumbiller.publicaddon.core.systems.Modules.get()
                    .get(com.Plumbiller.publicaddon.modules.AntiSkinFlicker.class);
            if (module != null) module.finishEditing();
        }
        OpenScreenEvent event = CoreBus.EVENT_BUS.post(new OpenScreenEvent(screen));
        if (event != null && event.isCancelled()) {
            ci.cancel();
        }
    }
}
