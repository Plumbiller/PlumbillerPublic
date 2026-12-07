package com.Plumbiller.publicaddon.core.systems;

import com.Plumbiller.publicaddon.core.event.CoreBus;
import com.Plumbiller.publicaddon.core.settings.Settings;
import com.Plumbiller.publicaddon.core.util.ChatUtils;
import com.Plumbiller.publicaddon.core.util.CoreUtils;
import com.Plumbiller.publicaddon.core.util.Keybind;
import com.Plumbiller.publicaddon.core.util.MeteorPresence;
import net.minecraft.client.Minecraft;

public abstract class Module {
    protected final Minecraft mc = Minecraft.getInstance();
    public final Category category;
    public final String name;
    public final String title;
    public final String description;
    public final Settings settings = new Settings();
    public final Keybind keybind = Keybind.none();
    public boolean runInMainMenu = false;

    private boolean active = false;

    protected Module(Category category, String name, String description) {
        this.category = category;
        this.name = name;
        this.title = CoreUtils.nameToTitle(name);
        this.description = description != null ? description : "";
    }

    public boolean isActive() {
        return active;
    }

    public void toggle() {
        if (!active) {
            active = true;
            CoreBus.EVENT_BUS.subscribe(this);
            settings.onActivated();
            onActivate();
        } else {
            active = false;
            CoreBus.EVENT_BUS.unsubscribe(this);
            onDeactivate();
        }
        if (MeteorPresence.isMeteorLoaded()) {
            MeteorPresence.notifyCoreModuleToggled(this);
        } else {
            ConfigStorage.markDirty();
        }
    }

    public void setActiveSilent(boolean state) {
        if (this.active == state)
            return;
        this.active = state;
        if (state) {
            CoreBus.EVENT_BUS.subscribe(this);
            settings.onActivated();
            onActivate();
        } else {
            CoreBus.EVENT_BUS.unsubscribe(this);
            onDeactivate();
        }
    }

    public void onActivate() {
    }

    public void onDeactivate() {
    }

    public void info(String message, Object... args) {
        ChatUtils.info(title, message, args);
    }

    public void warning(String message, Object... args) {
        ChatUtils.warning(title, message, args);
    }

    public void error(String message, Object... args) {
        ChatUtils.error(title, message, args);
    }
}
