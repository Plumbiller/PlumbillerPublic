package com.Plumbiller.publicaddon.compat;

import com.Plumbiller.publicaddon.core.event.CoreBus;
import com.Plumbiller.publicaddon.core.event.EventHandler;
import com.Plumbiller.publicaddon.core.event.KeyEvent;
import com.Plumbiller.publicaddon.core.util.KeyAction;


public final class CompatKeyHandler {
    @FunctionalInterface
    public interface KeyCallback {
        boolean onKey(int keyCode, int modifiers, KeyAction action);
    }

    private final KeyCallback callback;
    private boolean registered = false;

    public CompatKeyHandler(KeyCallback callback) {
        this.callback = callback;
    }

    public void register() {
        if (!registered) {
            CoreBus.EVENT_BUS.subscribe(this);
            registered = true;
        }
    }

    public void unregister() {
        if (registered) {
            CoreBus.EVENT_BUS.unsubscribe(this);
            registered = false;
        }
    }

    @EventHandler
    private void onKey(KeyEvent event) {
        if (callback != null && callback.onKey(event.key(), event.modifiers(), event.action)) {
            event.cancel();
        }
    }
}
