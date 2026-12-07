package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.core.event.CoreBus;
import com.Plumbiller.publicaddon.core.event.ReceiveMessageEvent;
import net.minecraft.client.GuiMessageTag;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MessageSignature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatComponent.class)
public abstract class CoreChatMixin {
    @Shadow
    public abstract void addMessage(Component message, MessageSignature signature, GuiMessageTag tag);

    @Unique
    private boolean plumbiller$inRecursiveAdd = false;

    @Inject(method = "addMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/MessageSignature;Lnet/minecraft/client/GuiMessageTag;)V", at = @At("HEAD"), cancellable = true)
    private void plumbiller$onAddMessage(Component message, MessageSignature signature, GuiMessageTag tag,
            CallbackInfo ci) {
        if (plumbiller$inRecursiveAdd || message == null)
            return;
        ReceiveMessageEvent event = CoreBus.EVENT_BUS.post(new ReceiveMessageEvent(message, 0));
        if (event == null)
            return;
        if (event.isCancelled()) {
            ci.cancel();
            return;
        }
        if (event.modified && event.getMessage() != null && event.getMessage() != message) {
            ci.cancel();
            plumbiller$inRecursiveAdd = true;
            try {
                addMessage(event.getMessage(), signature, tag);
            } finally {
                plumbiller$inRecursiveAdd = false;
            }
        }
    }
}
