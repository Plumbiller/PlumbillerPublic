package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.util.inv.ClickUtils;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.screen.slot.SlotActionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts client slot clicks for the mapart GUI click-rate limiter.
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
}
