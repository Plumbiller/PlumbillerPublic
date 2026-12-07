package com.Plumbiller.publicaddon.core.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public final class EnumSetting<T extends Enum<?>> extends Setting<T> {
    private final T[] values;
    private final List<String> suggestions;

    @SuppressWarnings("unchecked")
    private EnumSetting(String name, String description, T defaultValue,
            Consumer<T> onChanged, Consumer<Setting<T>> onModuleActivated, IVisible visible) {
        super(name, description, defaultValue, onChanged, onModuleActivated, visible);
        this.values = (T[]) defaultValue.getDeclaringClass().getEnumConstants();
        this.suggestions = new ArrayList<>(values.length);
        for (T v : values) {
            suggestions.add(v.name());
        }
    }

    public T[] getValues() {
        return values;
    }

    public List<String> getSuggestions() {
        return suggestions;
    }

    @Override
    protected T parseImpl(String str) {
        if (str == null)
            return null;
        for (T v : values) {
            if (v.name().equalsIgnoreCase(str) || v.toString().equalsIgnoreCase(str)) {
                return v;
            }
        }
        return null;
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(value != null ? value.name() : "");
    }

    @Override
    public void fromJson(JsonElement json) {
        if (json != null && json.isJsonPrimitive()) {
            T parsed = parseImpl(json.getAsString());
            if (parsed != null)
                set(parsed);
        }
    }

    public static final class Builder<T extends Enum<?>> extends SettingBuilder<Builder<T>, T, EnumSetting<T>> {
        @Override
        public EnumSetting<T> build() {
            return new EnumSetting<>(name, description, defaultValue, onChanged, onModuleActivated, visible);
        }
    }
}
