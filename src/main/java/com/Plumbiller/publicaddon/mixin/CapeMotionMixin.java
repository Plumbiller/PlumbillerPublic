package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.core.systems.Modules;
import com.Plumbiller.publicaddon.modules.CustomCapes;
import com.Plumbiller.publicaddon.ui.CapeMotion;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.layers.CapeLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(CapeLayer.class)
public abstract class CapeMotionMixin {
    @Shadow @Final private HumanoidModel<AvatarRenderState> model;

    // Vanilla has already checked visibility and applied the chestplate offset here.
    @Inject(method = "submit", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/entity/layers/CapeLayer;model:Lnet/minecraft/client/model/HumanoidModel;"),
            cancellable = true)
    private void plumbiller$motion(PoseStack stack, SubmitNodeCollector collector, int light, AvatarRenderState state,
                                    float yaw, float pitch, CallbackInfo ci) {
        if (state.skin.cape() == null) return;
        Identifier texture = state.skin.cape().texturePath();
        if (!texture.getNamespace().equals("publicaddon") || !texture.getPath().startsWith("capes/")) return;
        CustomCapes capes = Modules.get().get(CustomCapes.class);
        if (capes == null) return;
        CapeMotion motion = capes.motion(texture);
        if (motion == null) return;
        model.setupAnim(state);
        var mesh = motion.sample(state, model, capes.capeWeight.get().floatValue(), capes.wind.get());
        model.body.translateAndRotate(stack);
        stack.translate(0, 0, 2f / 16);
        collector.submitCustomGeometry(stack, RenderTypes.entityCutout(texture),
                (pose, vertices) -> mesh.draw(pose, vertices, light));
        stack.popPose();
        ci.cancel();
    }
}
