package com.Plumbiller.publicaddon.compat;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.meteor.KeyInputEvent;
import meteordevelopment.meteorclient.utils.misc.input.KeyAction;
import meteordevelopment.orbit.EventHandler;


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
            MeteorClient.EVENT_BUS.subscribe(this);
            registered = true;
        }
    }

    public void unregister() {
        if (registered) {
            MeteorClient.EVENT_BUS.unsubscribe(this);
            registered = false;
        }
    }

    @EventHandler
    private void onKey(KeyInputEvent event) {
        if (callback != null && callback.onKey(event.key(), event.modifiers(), event.action)) {
            event.cancel();
        }
    }
}
