package com.Plumbiller.publicaddon.core.settings;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

public final class StringListSetting extends Setting<List<String>> {
    private StringListSetting(String name, String description, List<String> defaultValue,
            Consumer<List<String>> onChanged, Consumer<Setting<List<String>>> onModuleActivated, IVisible visible) {
        super(name, description, defaultValue != null ? new ArrayList<>(defaultValue) : new ArrayList<>(),
                onChanged, onModuleActivated, visible);
    }

    @Override
    protected List<String> copyValue(List<String> v) {
        return v == null ? new ArrayList<>() : new ArrayList<>(v);
    }

    @Override
    protected List<String> parseImpl(String str) {
        if (str == null || str.isBlank())
            return new ArrayList<>();
        return new ArrayList<>(Arrays.asList(str.split(",")));
    }

    @Override
    public JsonElement toJson() {
        JsonArray arr = new JsonArray();
        if (value != null) {
            for (String s : value) {
                arr.add(s);
            }
        }
        return arr;
    }

    @Override
    public void fromJson(JsonElement json) {
        if (json != null && json.isJsonArray()) {
            List<String> list = new ArrayList<>();
            for (JsonElement el : json.getAsJsonArray()) {
                if (el.isJsonPrimitive()) {
                    list.add(el.getAsString());
                }
            }
            set(list);
        }
    }

    public static final class Builder extends SettingBuilder<Builder, List<String>, StringListSetting> {
        public Builder() {
            this.defaultValue = new ArrayList<>();
        }

        public Builder defaultValue(String... defaults) {
            this.defaultValue = new ArrayList<>(Arrays.asList(defaults));
            return this;
        }

        public Builder renderer(Class<?> ignored) {
            return this;
        }

        @Override
        public StringListSetting build() {
            return new StringListSetting(name, description, defaultValue, onChanged, onModuleActivated, visible);
        }
    }
}
