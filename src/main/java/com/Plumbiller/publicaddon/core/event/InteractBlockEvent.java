package com.Plumbiller.publicaddon.core.event;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;

public final class InteractBlockEvent extends Cancellable {
    public final InteractionHand hand;
    public final BlockHitResult result;

    public InteractBlockEvent(InteractionHand hand, BlockHitResult result) {
        this.hand = hand;
        this.result = result;
    }
}
