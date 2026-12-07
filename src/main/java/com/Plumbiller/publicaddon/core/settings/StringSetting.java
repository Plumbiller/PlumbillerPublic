package com.Plumbiller.publicaddon.core.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.function.Consumer;

public final class StringSetting extends Setting<String> {
    public final boolean wide;
    public final String placeholder;

    private StringSetting(String name, String description, String defaultValue,
            Consumer<String> onChanged, Consumer<Setting<String>> onModuleActivated, IVisible visible, boolean wide,
            String placeholder) {
        super(name, description, defaultValue != null ? defaultValue : "", onChanged, onModuleActivated, visible);
        this.wide = wide;
        this.placeholder = placeholder != null ? placeholder : "";
    }

    @Override
    protected String parseImpl(String str) {
        return str != null ? str : "";
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(value != null ? value : "");
    }

    @Override
    public void fromJson(JsonElement json) {
        if (json != null && json.isJsonPrimitive()) {
            set(json.getAsString());
        }
    }

    public static final class Builder extends SettingBuilder<Builder, String, StringSetting> {
        private boolean wide = false;
        private String placeholder = "";

        public Builder() {
            this.defaultValue = "";
        }

        public Builder wide() {
            this.wide = true;
            return this;
        }

        public Builder placeholder(String placeholder) {
            this.placeholder = placeholder;
            return this;
        }

        @Override
        public StringSetting build() {
            return new StringSetting(name, description, defaultValue, onChanged, onModuleActivated, visible, wide,
                    placeholder);
        }
    }
}
