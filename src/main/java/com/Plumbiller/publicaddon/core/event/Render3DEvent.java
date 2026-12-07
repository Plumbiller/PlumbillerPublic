package com.Plumbiller.publicaddon.core.event;

import com.mojang.blaze3d.vertex.PoseStack;

public final class Render3DEvent {
    public final PoseStack matrices;
    public final Renderer3D renderer;
    public final float tickDelta;
    public final double offsetX;
    public final double offsetY;
    public final double offsetZ;

    public Render3DEvent(PoseStack matrices, Renderer3D renderer, float tickDelta,
            double offsetX, double offsetY, double offsetZ) {
        this.matrices = matrices;
        this.renderer = renderer;
        this.tickDelta = tickDelta;
        this.offsetX = offsetX;
        this.offsetY = offsetY;
        this.offsetZ = offsetZ;
    }
}
