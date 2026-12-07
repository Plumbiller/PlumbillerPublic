package com.Plumbiller.publicaddon.core.settings;

import com.Plumbiller.publicaddon.core.util.Keybind;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.function.Consumer;

public final class KeybindSetting extends Setting<Keybind> {
    public final Runnable action;

    private KeybindSetting(String name, String description, Keybind defaultValue,
            Consumer<Keybind> onChanged, Consumer<Setting<Keybind>> onModuleActivated, IVisible visible,
            Runnable action) {
        super(name, description, defaultValue != null ? defaultValue : Keybind.none(), onChanged, onModuleActivated,
                visible);
        this.action = action;
    }

    @Override
    protected Keybind copyValue(Keybind v) {
        return v == null ? Keybind.none() : v.copy();
    }

    @Override
    protected Keybind parseImpl(String str) {
        return null;
    }

    @Override
    public JsonElement toJson() {
        Keybind k = value != null ? value : Keybind.none();
        JsonObject o = new JsonObject();
        o.addProperty("isKey", k.isKey());
        o.addProperty("value", k.getValue());
        o.addProperty("modifiers", k.getModifiers());
        return o;
    }

    @Override
    public void fromJson(JsonElement json) {
        if (json != null && json.isJsonObject()) {
            JsonObject o = json.getAsJsonObject();
            boolean isKey = !o.has("isKey") || o.get("isKey").getAsBoolean();
            int val = o.has("value") ? o.get("value").getAsInt() : -1;
            int mods = o.has("modifiers") ? o.get("modifiers").getAsInt() : 0;
            Keybind k = Keybind.none();
            k.set(isKey, val, mods);
            set(k);
        }
    }

    public static final class Builder extends SettingBuilder<Builder, Keybind, KeybindSetting> {
        private Runnable action;

        public Builder() {
            this.defaultValue = Keybind.none();
        }

        public Builder action(Runnable action) {
            this.action = action;
            return this;
        }

        @Override
        public KeybindSetting build() {
            return new KeybindSetting(name, description, defaultValue, onChanged, onModuleActivated, visible, action);
        }
    }
}
