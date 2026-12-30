package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.core.systems.Modules;
import com.Plumbiller.publicaddon.modules.CustomCapes;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AvatarRenderer.class)
public abstract class CustomCapeMixin {
    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
            at = @At("TAIL"))
    private void plumbiller$customCape(Avatar player, AvatarRenderState state, float delta, CallbackInfo ci) {
        CustomCapes capes = Modules.get().get(CustomCapes.class);
        if (capes != null && capes.isActive() && player instanceof AbstractClientPlayer) {
            capes.apply(player.getUUID(), state);
        }
    }
}
