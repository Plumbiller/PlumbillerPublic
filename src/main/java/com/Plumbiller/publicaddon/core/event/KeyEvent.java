package com.Plumbiller.publicaddon.core.event;

import com.Plumbiller.publicaddon.core.util.KeyAction;

public final class KeyEvent extends Cancellable {
    private final int key;
    private final int modifiers;
    public final KeyAction action;

    public KeyEvent(int key, int modifiers, KeyAction action) {
        this.key = key;
        this.modifiers = modifiers;
        this.action = action;
    }

    public int key() {
        return key;
    }

    public int modifiers() {
        return modifiers;
    }
}
