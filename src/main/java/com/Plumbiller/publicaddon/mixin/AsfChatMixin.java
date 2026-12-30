package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.compat.VersionCompat;
import com.Plumbiller.publicaddon.core.systems.Commands;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ChatScreen.class, priority = 2000)
public abstract class AsfChatMixin {
    @Inject(method = "handleChatInput", at = @At("HEAD"), cancellable = true)
    private void plumbiller$asf(String message, boolean addToHistory, CallbackInfo ci) {
        if (message.equals(".asf") || message.startsWith(".asf ")) {
            if (addToHistory) VersionCompat.addRecentChat(message);
            Commands.tryDispatch(message);
            ci.cancel();
        }
    }
}
