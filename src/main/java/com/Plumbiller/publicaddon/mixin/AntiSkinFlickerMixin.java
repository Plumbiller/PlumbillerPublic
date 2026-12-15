package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.core.systems.Modules;
import com.Plumbiller.publicaddon.modules.AntiSkinFlicker;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Avatar.class)
public abstract class AntiSkinFlickerMixin {
    @Inject(method = "isModelPartShown", at = @At("RETURN"), cancellable = true)
    private void plumbiller$overrideRemoteSkinPart(PlayerModelPart part, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Player player) {
            AntiSkinFlicker module = Modules.get().get(AntiSkinFlicker.class);
            if (module != null && module.isActive()
                    && (player != Minecraft.getInstance().player || module.affectsSelf())) {
                cir.setReturnValue(module.override(part, cir.getReturnValue()));
            }
        }
    }
}
