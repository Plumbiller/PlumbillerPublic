package com.Plumbiller.publicaddon.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.object.equipment.ElytraModel;
import net.minecraft.client.renderer.entity.layers.WingsLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(WingsLayer.class)
public abstract class CustomWingsMixin {
    @Unique private ElytraModel plumbiller$wings;

    @ModifyExpressionValue(method = "submit", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/entity/layers/WingsLayer;elytraModel:Lnet/minecraft/client/model/object/equipment/ElytraModel;"))
    private ElytraModel plumbiller$separateWings(ElytraModel original,
            @Local(argsOnly = true) HumanoidRenderState state) {
        if (!(state instanceof AvatarRenderState avatar) || avatar.skin.elytra() == null) return original;
        var id = avatar.skin.elytra().texturePath();
        if (!id.getNamespace().equals("publicaddon") || !id.getPath().startsWith("wings/")) return original;
        if (plumbiller$wings == null) {
            var mesh = new MeshDefinition();
            var size = new CubeDeformation(1);
            mesh.getRoot().addOrReplaceChild("left_wing", CubeListBuilder.create().texOffs(0, 0)
                    .addBox(-10, 0, 0, 10, 20, 2, size), PartPose.offset(5, 0, 0));
            mesh.getRoot().addOrReplaceChild("right_wing", CubeListBuilder.create().texOffs(24, 0)
                    .mirror().addBox(0, 0, 0, 10, 20, 2, size), PartPose.offset(-5, 0, 0));
            plumbiller$wings = new ElytraModel(LayerDefinition.create(mesh, 64, 32).bakeRoot());
        }
        return plumbiller$wings;
    }
}
