package com.Plumbiller.publicaddon.core.event;

import net.minecraft.world.entity.Entity;

public final class AttackEntityEvent extends Cancellable {
    public final Entity entity;

    public AttackEntityEvent(Entity entity) {
        this.entity = entity;
    }
}
