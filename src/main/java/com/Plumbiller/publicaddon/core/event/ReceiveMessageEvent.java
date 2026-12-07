package com.Plumbiller.publicaddon.core.event;

import net.minecraft.network.chat.Component;

public final class ReceiveMessageEvent extends Cancellable {
    private Component message;
    public int id;
    public boolean modified;

    public ReceiveMessageEvent(Component message, int id) {
        this.message = message;
        this.id = id;
    }

    public Component getMessage() {
        return message;
    }

    public void setMessage(Component message) {
        this.message = message;
        this.modified = true;
    }
}
