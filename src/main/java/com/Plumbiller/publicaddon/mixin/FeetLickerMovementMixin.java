package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.core.event.CoreBus;
import com.Plumbiller.publicaddon.core.event.PlayerMoveEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Entity.class)
public abstract class FeetLickerMovementMixin {
    @ModifyVariable(method = "move", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private Vec3 plumbiller$onPlayerMove(Vec3 movement) {
        if (!((Object) this instanceof LocalPlayer player)) return movement;
        PlayerMoveEvent event = CoreBus.EVENT_BUS.post(new PlayerMoveEvent(player, movement));
        return event.movement;
    }
}
