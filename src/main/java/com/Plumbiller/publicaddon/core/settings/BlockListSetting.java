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
import net.minecraft.world.level.block.Block;

public final class BlockListSetting extends Setting<List<Block>> {
    public final Predicate<Block> filter;

    private BlockListSetting(String name, String description, List<Block> defaultValue,
            Consumer<List<Block>> onChanged, Consumer<Setting<List<Block>>> onModuleActivated, IVisible visible,
            Predicate<Block> filter) {
        super(name, description, defaultValue != null ? new ArrayList<>(defaultValue) : new ArrayList<>(),
                onChanged, onModuleActivated, visible);
        this.filter = filter;
    }

    @Override
    protected List<Block> copyValue(List<Block> v) {
        return v == null ? new ArrayList<>() : new ArrayList<>(v);
    }

    @Override
    protected List<Block> parseImpl(String str) {
        if (str == null || str.isBlank())
            return new ArrayList<>();
        List<Block> out = new ArrayList<>();
        for (String part : str.split(",")) {
            Identifier id = Identifier.tryParse(part.trim());
            if (id != null && BuiltInRegistries.BLOCK.containsKey(id)) {
                Block block = BuiltInRegistries.BLOCK.getValue(id);
                if (filter == null || filter.test(block)) {
                    out.add(block);
                }
            }
        }
        return out;
    }

    @Override
    public JsonElement toJson() {
        JsonArray arr = new JsonArray();
        if (value != null) {
            for (Block block : value) {
                if (block != null) {
                    arr.add(BuiltInRegistries.BLOCK.getKey(block).toString());
                }
            }
        }
        return arr;
    }

    @Override
    public void fromJson(JsonElement json) {
        if (json != null && json.isJsonArray()) {
            List<Block> list = new ArrayList<>();
            for (JsonElement el : json.getAsJsonArray()) {
                if (el.isJsonPrimitive()) {
                    Identifier id = Identifier.tryParse(el.getAsString());
                    if (id != null && BuiltInRegistries.BLOCK.containsKey(id)) {
                        Block block = BuiltInRegistries.BLOCK.getValue(id);
                        if (filter == null || filter.test(block)) {
                            list.add(block);
                        }
                    }
                }
            }
            set(list);
        }
    }

    public static final class Builder extends SettingBuilder<Builder, List<Block>, BlockListSetting> {
        private Predicate<Block> filter;

        public Builder() {
            this.defaultValue = new ArrayList<>();
        }

        public Builder defaultValue(Block... defaults) {
            this.defaultValue = new ArrayList<>(Arrays.asList(defaults));
            return this;
        }

        public Builder filter(Predicate<Block> filter) {
            this.filter = filter;
            return this;
        }

        @Override
        public BlockListSetting build() {
            return new BlockListSetting(name, description, defaultValue, onChanged, onModuleActivated, visible, filter);
        }
    }
}
