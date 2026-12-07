package com.Plumbiller.publicaddon.core.event;

import net.minecraft.client.gui.screens.Screen;

public final class OpenScreenEvent extends Cancellable {
    public Screen screen;

    public OpenScreenEvent(Screen screen) {
        this.screen = screen;
    }
}
