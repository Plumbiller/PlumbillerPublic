package com.Plumbiller.publicaddon.core.util;

public final class TickRate {
    public static final TickRate INSTANCE = new TickRate();

    private float tickRate = 20.0f;

    private TickRate() {
    }

    public float getTickRate() {
        return tickRate;
    }

    public void setTickRate(float tps) {
        this.tickRate = Math.max(0.0f, Math.min(20.0f, tps));
    }
}
