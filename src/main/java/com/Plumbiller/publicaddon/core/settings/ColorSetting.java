package com.Plumbiller.publicaddon.core.settings;

import com.Plumbiller.publicaddon.core.util.SettingColor;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.function.Consumer;

public final class ColorSetting extends Setting<SettingColor> {
    private ColorSetting(String name, String description, SettingColor defaultValue,
            Consumer<SettingColor> onChanged, Consumer<Setting<SettingColor>> onModuleActivated, IVisible visible) {
        super(name, description, defaultValue != null ? defaultValue : new SettingColor(), onChanged, onModuleActivated,
                visible);
    }

    @Override
    protected SettingColor copyValue(SettingColor v) {
        return v == null ? new SettingColor() : v.copy();
    }

    @Override
    protected SettingColor parseImpl(String str) {
        if (str == null)
            return null;
        String[] parts = str.trim().split("\\s+");
        if (parts.length == 3 || parts.length == 4) {
            try {
                int r = Integer.parseInt(parts[0]);
                int g = Integer.parseInt(parts[1]);
                int b = Integer.parseInt(parts[2]);
                int a = parts.length == 4 ? Integer.parseInt(parts[3]) : 255;
                return new SettingColor(r, g, b, a);
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    @Override
    public JsonElement toJson() {
        SettingColor c = value != null ? value : new SettingColor();
        JsonObject o = new JsonObject();
        o.addProperty("r", c.r);
        o.addProperty("g", c.g);
        o.addProperty("b", c.b);
        o.addProperty("a", c.a);
        o.addProperty("rainbow", c.rainbow);
        return o;
    }

    @Override
    public void fromJson(JsonElement json) {
        if (json != null && json.isJsonObject()) {
            JsonObject o = json.getAsJsonObject();
            int r = o.has("r") ? o.get("r").getAsInt() : 255;
            int g = o.has("g") ? o.get("g").getAsInt() : 255;
            int b = o.has("b") ? o.get("b").getAsInt() : 255;
            int a = o.has("a") ? o.get("a").getAsInt() : 255;
            boolean rainbow = o.has("rainbow") && o.get("rainbow").getAsBoolean();
            set(new SettingColor(r, g, b, a, rainbow));
        }
    }

    public static final class Builder extends SettingBuilder<Builder, SettingColor, ColorSetting> {
        public Builder() {
            this.defaultValue = new SettingColor();
        }

        @Override
        public ColorSetting build() {
            return new ColorSetting(name, description, defaultValue, onChanged, onModuleActivated, visible);
        }
    }
}
