package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.modules.MapartHelper;
import com.Plumbiller.publicaddon.util.inv.ClickUtils;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Intercepts client slot clicks for the mapart GUI click-rate limiter and cancels
 * item frame interactions (offhand placement prevention & world corner selection) before packets are sent.
 */
@Mixin(ClientPlayerInteractionManager.class)
public abstract class ClientInteractionMapMixin {
    @Inject(method = "clickSlot", at = @At("HEAD"), cancellable = true)
    private void plumbiller$onClickSlotHead(int syncId, int slotId, int button, SlotActionType actionType,
            PlayerEntity player, CallbackInfo ci) {
        if (!ClickUtils.isThisClickBotted()) {
            if (ClickUtils.shouldBlockUserInputsDuringOp() && ClickUtils.hasOngoingClicks()) {
                ci.cancel();
                return;
            }
            if (ClickUtils.shouldLimitUserInputs() && !ClickUtils.recordClick(false)) {
                ci.cancel();
            }
        }
    }

    @Inject(method = "interactEntityAtLocation", at = @At("HEAD"), cancellable = true)
    private void plumbiller$onInteractEntityAtLocationHead(PlayerEntity player, Entity entity,
            EntityHitResult hitResult, Hand hand, CallbackInfoReturnable<ActionResult> cir) {
        if (MapartHelper.handleClientInteractEntityHead(player, entity, hand, true)) {
            cir.setReturnValue(ActionResult.CONSUME);
        }
    }

    @Inject(method = "interactEntity", at = @At("HEAD"), cancellable = true)
    private void plumbiller$onInteractEntityHead(PlayerEntity player, Entity entity, Hand hand,
            CallbackInfoReturnable<ActionResult> cir) {
        if (MapartHelper.handleClientInteractEntityHead(player, entity, hand, false)) {
            cir.setReturnValue(ActionResult.CONSUME);
        }
    }

    @Inject(method = "attackEntity", at = @At("HEAD"), cancellable = true)
    private void plumbiller$onAttackEntityHead(PlayerEntity player, Entity target, CallbackInfo ci) {
        if (MapartHelper.handleClientAttackEntityHead(player, target)) {
            ci.cancel();
        }
    }
}
