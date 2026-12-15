package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.core.systems.Modules;
import com.Plumbiller.publicaddon.modules.Naked;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HumanoidArmorLayer.class)
public abstract class NakedMixin {
    @Inject(method = "submit", at = @At("HEAD"), cancellable = true)
    private void plumbiller$hidePlayerArmor(com.mojang.blaze3d.vertex.PoseStack pose,
            net.minecraft.client.renderer.SubmitNodeCollector collector, int light,
            HumanoidRenderState state, float bodyYaw, float tickDelta, CallbackInfo ci) {
        if (state instanceof AvatarRenderState playerState) {
            Naked module = Modules.get().get(Naked.class);
            var self = Minecraft.getInstance().player;
            if (module != null && self != null && module.affects(playerState.id, self.getId())) ci.cancel();
        }
    }
}
