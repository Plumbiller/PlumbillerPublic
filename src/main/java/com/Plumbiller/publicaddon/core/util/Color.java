package com.Plumbiller.publicaddon.core.util;

public class Color {
    public static final Color WHITE = new Color(255, 255, 255, 255);
    public static final Color LIGHT_GRAY = new Color(192, 192, 192, 255);
    public static final Color GRAY = new Color(128, 128, 128, 255);
    public static final Color DARK_GRAY = new Color(64, 64, 64, 255);
    public static final Color BLACK = new Color(0, 0, 0, 255);
    public static final Color RED = new Color(255, 0, 0, 255);
    public static final Color GREEN = new Color(0, 255, 0, 255);
    public static final Color BLUE = new Color(0, 0, 255, 255);
    public static final Color YELLOW = new Color(255, 255, 0, 255);
    public static final Color CYAN = new Color(0, 255, 255, 255);
    public static final Color MAGENTA = new Color(255, 0, 255, 255);
    public static final Color ORANGE = new Color(255, 165, 0, 255);

    public int r, g, b, a;

    public Color() {
        this(255, 255, 255, 255);
    }

    public Color(int r, int g, int b) {
        this(r, g, b, 255);
    }

    public Color(int r, int g, int b, int a) {
        this.r = clamp(r);
        this.g = clamp(g);
        this.b = clamp(b);
        this.a = clamp(a);
    }

    public Color(int packed) {
        this.a = (packed >>> 24) & 0xFF;
        this.r = (packed >>> 16) & 0xFF;
        this.g = (packed >>> 8) & 0xFF;
        this.b = packed & 0xFF;
    }

    public Color(Color other) {
        this(other.r, other.g, other.b, other.a);
    }

    public Color set(int r, int g, int b, int a) {
        this.r = clamp(r);
        this.g = clamp(g);
        this.b = clamp(b);
        this.a = clamp(a);
        return this;
    }

    public Color set(Color other) {
        return set(other.r, other.g, other.b, other.a);
    }

    public Color a(int alpha) {
        this.a = clamp(alpha);
        return this;
    }

    public Color copy() {
        return new Color(r, g, b, a);
    }

    public int getPacked() {
        return ((a & 0xFF) << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }

    @Override
    public boolean equals(Object o) {
        if (this == o)
            return true;
        if (!(o instanceof Color c))
            return false;
        return r == c.r && g == c.g && b == c.b && a == c.a;
    }

    @Override
    public int hashCode() {
        return getPacked();
    }
}
