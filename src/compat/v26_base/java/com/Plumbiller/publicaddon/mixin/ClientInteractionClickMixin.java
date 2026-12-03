package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.util.inv.ClickUtils;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts client slot clicks for the mapart GUI click-rate limiter (26.x).
 */
@Mixin(MultiPlayerGameMode.class)
public abstract class ClientInteractionClickMixin {
    @Inject(method = "handleContainerInput", at = @At("HEAD"), cancellable = true)
    private void plumbiller$onClickSlotHead(int syncId, int slotId, int button, ContainerInput actionType,
            Player player, CallbackInfo ci) {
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
