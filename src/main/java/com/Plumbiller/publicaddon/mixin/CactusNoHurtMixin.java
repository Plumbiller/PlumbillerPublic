package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.core.systems.Modules;
import com.Plumbiller.publicaddon.modules.CactusNoHurt;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityCollisionContext.class)
public abstract class CactusNoHurtMixin {
    @Shadow public abstract Entity getEntity();

    @Inject(method = "getCollisionShape", at = @At("HEAD"), cancellable = true)
    private void plumbiller$cactusCollision(BlockState state, CollisionGetter level, BlockPos pos,
            CallbackInfoReturnable<VoxelShape> cir) {
        if (state.is(Blocks.CACTUS) && getEntity() instanceof LocalPlayer && Modules.get().isActive(CactusNoHurt.class)) {
            cir.setReturnValue(Shapes.block());
        }
    }
}
