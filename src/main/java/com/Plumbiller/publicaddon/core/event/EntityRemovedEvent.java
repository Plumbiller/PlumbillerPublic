package com.Plumbiller.publicaddon.core.event;

import net.minecraft.world.entity.Entity;

public final class EntityRemovedEvent {
    public final Entity entity;

    public EntityRemovedEvent(Entity entity) {
        this.entity = entity;
    }
}
