package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.core.event.AttackEntityEvent;
import com.Plumbiller.publicaddon.core.event.CoreBus;
import com.Plumbiller.publicaddon.core.event.InteractBlockEvent;
import com.Plumbiller.publicaddon.core.event.InteractEntityEvent;
import com.Plumbiller.publicaddon.modules.MapartHelper;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;


@Mixin(MultiPlayerGameMode.class)
public abstract class ClientInteractionMapMixin {
    @Inject(method = "interactAt", at = @At("HEAD"), cancellable = true)
    private void plumbiller$onInteractEntityAtLocationHead(Player player, Entity entity,
            EntityHitResult hitResult, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        if (MapartHelper.handleClientInteractEntityHead(player, entity, hand, true)) {
            cir.setReturnValue(InteractionResult.CONSUME);
        }
    }

    @Inject(method = "interact", at = @At("HEAD"), cancellable = true)
    private void plumbiller$onInteractEntityHead(Player player, Entity entity, InteractionHand hand,
            CallbackInfoReturnable<InteractionResult> cir) {
        if (MapartHelper.handleClientInteractEntityHead(player, entity, hand, false)) {
            cir.setReturnValue(InteractionResult.CONSUME);
            return;
        }
        InteractEntityEvent ev = CoreBus.EVENT_BUS.post(new InteractEntityEvent(entity, hand));
        if (ev != null && ev.isCancelled()) {
            cir.setReturnValue(InteractionResult.FAIL);
        }
    }

    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void plumbiller$onAttackEntityHead(Player player, Entity target, CallbackInfo ci) {
        if (MapartHelper.handleClientAttackEntityHead(player, target)) {
            ci.cancel();
            return;
        }
        AttackEntityEvent ev = CoreBus.EVENT_BUS.post(new AttackEntityEvent(target));
        if (ev != null && ev.isCancelled()) {
            ci.cancel();
        }
    }

    @Inject(method = "useItemOn", at = @At("HEAD"), cancellable = true)
    private void plumbiller$onUseItemOn(LocalPlayer player, InteractionHand hand, BlockHitResult result,
            CallbackInfoReturnable<InteractionResult> cir) {
        InteractBlockEvent ev = CoreBus.EVENT_BUS.post(new InteractBlockEvent(hand, result));
        if (ev != null && ev.isCancelled()) {
            cir.setReturnValue(InteractionResult.FAIL);
        }
    }
}
