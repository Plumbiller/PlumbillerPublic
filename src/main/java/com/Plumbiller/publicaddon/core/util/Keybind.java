package com.Plumbiller.publicaddon.core.util;

import com.mojang.blaze3d.platform.InputConstants;

public final class Keybind {
    private static final int KEY_UNKNOWN = -1;

    private boolean isKey;
    private int value;
    private int modifiers;

    private Keybind(boolean isKey, int value, int modifiers) {
        this.isKey = isKey;
        this.value = value;
        this.modifiers = modifiers;
    }

    public static Keybind none() {
        return new Keybind(true, KEY_UNKNOWN, 0);
    }

    public static Keybind fromKey(int key) {
        return new Keybind(true, key, 0);
    }

    public static Keybind fromButton(int button) {
        return new Keybind(false, button, 0);
    }

    public boolean isSet() {
        return value != KEY_UNKNOWN && value >= 0;
    }

    public boolean isKey() {
        return isKey;
    }

    public int getValue() {
        return value;
    }

    public int getModifiers() {
        return modifiers;
    }

    public void set(boolean isKey, int value, int modifiers) {
        this.isKey = isKey;
        this.value = value;
        this.modifiers = modifiers;
    }

    public void set(Keybind other) {
        if (other == null) {
            this.isKey = true;
            this.value = KEY_UNKNOWN;
            this.modifiers = 0;
        } else {
            this.isKey = other.isKey;
            this.value = other.value;
            this.modifiers = other.modifiers;
        }
    }

    public Keybind copy() {
        return new Keybind(isKey, value, modifiers);
    }

    public boolean matches(boolean isKey, int value, int modifiers) {
        if (!isSet() || this.isKey != isKey || this.value != value)
            return false;
        return this.modifiers == 0 || (modifiers & this.modifiers) == this.modifiers;
    }

    @Override
    public String toString() {
        if (!isSet())
            return "None";
        if (!isKey)
            return "Mouse " + (value + 1);
        InputConstants.Key key = InputConstants.getKey(new net.minecraft.client.input.KeyEvent(value, 0, 0));
        String name = key != null ? key.getDisplayName().getString() : null;
        return name == null || name.isBlank() ? ("Key " + value) : name;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o)
            return true;
        if (!(o instanceof Keybind k))
            return false;
        return isKey == k.isKey && value == k.value && modifiers == k.modifiers;
    }

    @Override
    public int hashCode() {
        return (isKey ? 31 : 0) + value * 17 + modifiers;
    }
}
