package com.Plumbiller.publicaddon.core.event;

public final class MouseScrollEvent extends Cancellable {
    public final double value;

    public MouseScrollEvent(double value) {
        this.value = value;
    }
}
