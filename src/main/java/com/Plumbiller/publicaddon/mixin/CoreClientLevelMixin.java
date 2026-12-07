package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.core.event.CoreBus;
import com.Plumbiller.publicaddon.core.event.EntityRemovedEvent;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
public abstract class CoreClientLevelMixin {
    @Inject(method = "removeEntity", at = @At("HEAD"))
    private void plumbiller$onRemoveEntity(int entityId, Entity.RemovalReason reason, CallbackInfo ci) {
        ClientLevel self = (ClientLevel) (Object) this;
        Entity entity = self.getEntity(entityId);
        if (entity != null) {
            CoreBus.EVENT_BUS.post(new EntityRemovedEvent(entity));
        }
    }
}
