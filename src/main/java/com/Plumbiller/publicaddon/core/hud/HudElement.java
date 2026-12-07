package com.Plumbiller.publicaddon.core.hud;

public abstract class HudElement {
    public final HudElementInfo<?> info;
    public int x = 5;
    public int y = 5;
    public double width = 0;
    public double height = 0;
    public boolean active = true;

    protected HudElement(HudElementInfo<?> info) {
        this.info = info;
    }

    public boolean isInEditor() {
        return false;
    }

    public void setSize(double width, double height) {
        this.width = width;
        this.height = height;
    }

    public abstract void render(HudRenderer renderer);
}
