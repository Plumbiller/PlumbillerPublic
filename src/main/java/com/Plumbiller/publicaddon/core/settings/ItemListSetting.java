package com.Plumbiller.publicaddon.core.settings;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;

public final class ItemListSetting extends Setting<List<Item>> {
    public final Predicate<Item> filter;

    private ItemListSetting(String name, String description, List<Item> defaultValue,
            Consumer<List<Item>> onChanged, Consumer<Setting<List<Item>>> onModuleActivated, IVisible visible,
            Predicate<Item> filter) {
        super(name, description, defaultValue != null ? new ArrayList<>(defaultValue) : new ArrayList<>(),
                onChanged, onModuleActivated, visible);
        this.filter = filter;
    }

    @Override
    protected List<Item> copyValue(List<Item> v) {
        return v == null ? new ArrayList<>() : new ArrayList<>(v);
    }

    @Override
    protected List<Item> parseImpl(String str) {
        if (str == null || str.isBlank())
            return new ArrayList<>();
        List<Item> out = new ArrayList<>();
        for (String part : str.split(",")) {
            Identifier id = Identifier.tryParse(part.trim());
            if (id != null && BuiltInRegistries.ITEM.containsKey(id)) {
                Item item = BuiltInRegistries.ITEM.getValue(id);
                if (filter == null || filter.test(item)) {
                    out.add(item);
                }
            }
        }
        return out;
    }

    @Override
    public JsonElement toJson() {
        JsonArray arr = new JsonArray();
        if (value != null) {
            for (Item item : value) {
                if (item != null) {
                    arr.add(BuiltInRegistries.ITEM.getKey(item).toString());
                }
            }
        }
        return arr;
    }

    @Override
    public void fromJson(JsonElement json) {
        if (json != null && json.isJsonArray()) {
            List<Item> list = new ArrayList<>();
            for (JsonElement el : json.getAsJsonArray()) {
                if (el.isJsonPrimitive()) {
                    Identifier id = Identifier.tryParse(el.getAsString());
                    if (id != null && BuiltInRegistries.ITEM.containsKey(id)) {
                        Item item = BuiltInRegistries.ITEM.getValue(id);
                        if (filter == null || filter.test(item)) {
                            list.add(item);
                        }
                    }
                }
            }
            set(list);
        }
    }

    public static final class Builder extends SettingBuilder<Builder, List<Item>, ItemListSetting> {
        private Predicate<Item> filter;

        public Builder() {
            this.defaultValue = new ArrayList<>();
        }

        public Builder defaultValue(Item... defaults) {
            this.defaultValue = new ArrayList<>(Arrays.asList(defaults));
            return this;
        }

        public Builder filter(Predicate<Item> filter) {
            this.filter = filter;
            return this;
        }

        @Override
        public ItemListSetting build() {
            return new ItemListSetting(name, description, defaultValue, onChanged, onModuleActivated, visible, filter);
        }
    }
}
