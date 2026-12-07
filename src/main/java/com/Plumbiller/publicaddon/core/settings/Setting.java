package com.Plumbiller.publicaddon.core.settings;

import com.Plumbiller.publicaddon.core.systems.ConfigStorage;
import com.Plumbiller.publicaddon.core.util.CoreUtils;
import com.Plumbiller.publicaddon.core.util.MeteorPresence;
import com.google.gson.JsonElement;
import java.util.function.Consumer;

public abstract class Setting<T> {
    public final String name;
    public final String title;
    public final String description;
    public final IVisible visible;
    protected final T defaultValue;
    protected T value;
    private final Consumer<T> onChanged;
    private final Consumer<Setting<T>> onModuleActivated;

    protected Setting(String name, String description, T defaultValue,
            Consumer<T> onChanged, Consumer<Setting<T>> onModuleActivated, IVisible visible) {
        this.name = name != null ? name : "";
        this.title = CoreUtils.nameToTitle(this.name);
        this.description = description != null ? description : "";
        this.defaultValue = defaultValue;
        this.value = copyValue(defaultValue);
        this.onChanged = onChanged;
        this.onModuleActivated = onModuleActivated;
        this.visible = visible;
    }

    protected T copyValue(T v) {
        return v;
    }

    public T get() {
        return value;
    }

    public T getDefaultValue() {
        return defaultValue;
    }

    public boolean set(T value) {
        if (!isValueValid(value))
            return false;
        this.value = value;
        onChanged();
        return true;
    }

    public void reset() {
        set(copyValue(defaultValue));
    }

    public void onChanged() {
        if (onChanged != null) {
            onChanged.accept(value);
        }
        if (MeteorPresence.isMeteorLoaded()) {
            MeteorPresence.notifyCoreSettingChanged(this);
        } else {
            ConfigStorage.markDirty();
        }
    }

    public void onActivated() {
        if (onModuleActivated != null) {
            onModuleActivated.accept(this);
        }
    }

    public boolean isVisible() {
        return visible == null || visible.isVisible();
    }

    protected boolean isValueValid(T value) {
        return true;
    }

    public boolean parse(String str) {
        T parsed = parseImpl(str);
        if (parsed != null && isValueValid(parsed)) {
            set(parsed);
            return true;
        }
        return false;
    }

    protected abstract T parseImpl(String str);

    public abstract JsonElement toJson();

    public abstract void fromJson(JsonElement json);

    public static abstract class SettingBuilder<B extends SettingBuilder<B, V, S>, V, S extends Setting<V>> {
        protected String name = "undefined";
        protected String description = "";
        protected V defaultValue;
        protected Consumer<V> onChanged;
        protected Consumer<Setting<V>> onModuleActivated;
        protected IVisible visible;

        @SuppressWarnings("unchecked")
        protected B self() {
            return (B) this;
        }

        public B name(String name) {
            this.name = name;
            return self();
        }

        public B description(String description) {
            this.description = description;
            return self();
        }

        public B defaultValue(V defaultValue) {
            this.defaultValue = defaultValue;
            return self();
        }

        public B onChanged(Consumer<V> onChanged) {
            this.onChanged = onChanged;
            return self();
        }

        public B onModuleActivated(Consumer<Setting<V>> onModuleActivated) {
            this.onModuleActivated = onModuleActivated;
            return self();
        }

        public B visible(IVisible visible) {
            this.visible = visible;
            return self();
        }

        public abstract S build();
    }
}
