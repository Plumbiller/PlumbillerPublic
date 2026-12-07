package com.Plumbiller.publicaddon.core.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.function.Consumer;

public final class BoolSetting extends Setting<Boolean> {
    private BoolSetting(String name, String description, Boolean defaultValue,
            Consumer<Boolean> onChanged, Consumer<Setting<Boolean>> onModuleActivated, IVisible visible) {
        super(name, description, defaultValue != null ? defaultValue : false, onChanged, onModuleActivated, visible);
    }

    @Override
    protected Boolean parseImpl(String str) {
        if (str == null)
            return null;
        if (str.equalsIgnoreCase("true") || str.equalsIgnoreCase("on") || str.equals("1"))
            return true;
        if (str.equalsIgnoreCase("false") || str.equalsIgnoreCase("off") || str.equals("0"))
            return false;
        return null;
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(Boolean.TRUE.equals(value));
    }

    @Override
    public void fromJson(JsonElement json) {
        if (json != null && json.isJsonPrimitive()) {
            set(json.getAsBoolean());
        }
    }

    public static final class Builder extends SettingBuilder<Builder, Boolean, BoolSetting> {
        public Builder() {
            this.defaultValue = false;
        }

        @Override
        public BoolSetting build() {
            return new BoolSetting(name, description, defaultValue, onChanged, onModuleActivated, visible);
        }
    }
}
