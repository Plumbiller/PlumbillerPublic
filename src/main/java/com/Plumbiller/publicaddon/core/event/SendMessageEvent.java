package com.Plumbiller.publicaddon.core.event;

public final class SendMessageEvent extends Cancellable {
    public String message;

    public SendMessageEvent(String message) {
        this.message = message;
    }
}
