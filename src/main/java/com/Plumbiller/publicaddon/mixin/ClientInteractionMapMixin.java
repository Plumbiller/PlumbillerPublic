package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.modules.MapartHelper;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Intercepts item frame interactions (offhand placement prevention & world corner selection) before packets are sent.
 */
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
        }
    }

    @Inject(method = "attack", at = @At("HEAD"), cancellable = true)
    private void plumbiller$onAttackEntityHead(Player player, Entity target, CallbackInfo ci) {
        if (MapartHelper.handleClientAttackEntityHead(player, target)) {
            ci.cancel();
        }
    }
}
