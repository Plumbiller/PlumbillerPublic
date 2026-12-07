package com.Plumbiller.publicaddon.core.util;

public class SettingColor extends Color {
    public boolean rainbow;

    public SettingColor() {
        super();
    }

    public SettingColor(int r, int g, int b) {
        super(r, g, b, 255);
    }

    public SettingColor(int r, int g, int b, int a) {
        super(r, g, b, a);
    }

    public SettingColor(int r, int g, int b, boolean rainbow) {
        super(r, g, b, 255);
        this.rainbow = rainbow;
    }

    public SettingColor(int r, int g, int b, int a, boolean rainbow) {
        super(r, g, b, a);
        this.rainbow = rainbow;
    }

    public SettingColor(SettingColor other) {
        super(other.r, other.g, other.b, other.a);
        this.rainbow = other.rainbow;
    }

    public SettingColor set(SettingColor other) {
        super.set(other);
        this.rainbow = other.rainbow;
        return this;
    }

    @Override
    public SettingColor copy() {
        return new SettingColor(this);
    }

    public void update() {
        if (rainbow) {
            float hue = (System.currentTimeMillis() % 4000L) / 4000.0f;
            int rgb = java.awt.Color.HSBtoRGB(hue, 0.85f, 1.0f);
            this.r = (rgb >>> 16) & 0xFF;
            this.g = (rgb >>> 8) & 0xFF;
            this.b = rgb & 0xFF;
        }
    }
}
