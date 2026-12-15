package com.Plumbiller.publicaddon.core.event;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

public final class PlayerMoveEvent {
    public final LocalPlayer player;
    public Vec3 movement;

    public PlayerMoveEvent(LocalPlayer player, Vec3 movement) {
        this.player = player;
        this.movement = movement;
    }
}
