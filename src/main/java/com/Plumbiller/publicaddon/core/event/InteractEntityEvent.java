package com.Plumbiller.publicaddon.core.event;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;

public final class InteractEntityEvent extends Cancellable {
    public final Entity entity;
    public final InteractionHand hand;

    public InteractEntityEvent(Entity entity, InteractionHand hand) {
        this.entity = entity;
        this.hand = hand;
    }
}
