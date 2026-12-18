package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.core.event.CoreBus;
import com.Plumbiller.publicaddon.core.event.GameJoinedEvent;
import com.Plumbiller.publicaddon.core.event.GameLeftEvent;
import com.Plumbiller.publicaddon.core.event.SendMessageEvent;
import com.Plumbiller.publicaddon.core.systems.Command;
import com.Plumbiller.publicaddon.core.systems.Commands;
import com.Plumbiller.publicaddon.core.systems.ConfigStorage;
import com.Plumbiller.publicaddon.core.util.MeteorPresence;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.protocol.game.ClientboundCommandsPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class CoreClientPacketListenerMixin {
    @Shadow
    private CommandDispatcher<SharedSuggestionProvider> commands;

    @Inject(method = "sendChat", at = @At("HEAD"), cancellable = true)
    private void plumbiller$onSendChat(String message, CallbackInfo ci) {
        SendMessageEvent event = CoreBus.EVENT_BUS.post(new SendMessageEvent(message));
        if (event != null && event.isCancelled()) {
            ci.cancel();
        }
    }

    @Inject(method = "sendCommand", at = @At("HEAD"), cancellable = true)
    private void plumbiller$onSendCommand(String command, CallbackInfo ci) {
        if (!MeteorPresence.isMeteorLoaded()
                && Commands.tryDispatchCommand(command)) {
            ci.cancel();
        }
    }

    @Inject(method = "handleCommands", at = @At("TAIL"))
    private void plumbiller$onHandleCommands(ClientboundCommandsPacket packet, CallbackInfo ci) {
        if (this.commands != null) {
            for (Command cmd : Commands.getAll()) {
                if (!MeteorPresence.isMeteorLoaded())
                    cmd.registerTo(this.commands);
            }
        }
    }

    @Inject(method = "handleLogin", at = @At("TAIL"))
    private void plumbiller$onGameJoined(ClientboundLoginPacket packet, CallbackInfo ci) {
        CoreBus.EVENT_BUS.post(GameJoinedEvent.get());
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void plumbiller$onGameLeft(CallbackInfo ci) {
        ConfigStorage.saveNow();
        CoreBus.EVENT_BUS.post(GameLeftEvent.get());
    }
}
