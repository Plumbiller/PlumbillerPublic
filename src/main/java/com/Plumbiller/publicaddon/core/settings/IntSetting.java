package com.Plumbiller.publicaddon.core.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.function.Consumer;

public final class IntSetting extends Setting<Integer> {
    public final int min;
    public final int max;
    public final int sliderMin;
    public final int sliderMax;
    public final boolean noSlider;

    private IntSetting(String name, String description, Integer defaultValue,
            Consumer<Integer> onChanged, Consumer<Setting<Integer>> onModuleActivated, IVisible visible,
            int min, int max, int sliderMin, int sliderMax, boolean noSlider) {
        super(name, description, defaultValue != null ? defaultValue : 0, onChanged, onModuleActivated, visible);
        this.min = min;
        this.max = max;
        this.sliderMin = sliderMin;
        this.sliderMax = sliderMax;
        this.noSlider = noSlider;
    }

    @Override
    protected boolean isValueValid(Integer value) {
        return value != null && value >= min && value <= max;
    }

    @Override
    protected Integer parseImpl(String str) {
        try {
            return Integer.parseInt(str.trim());
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(value != null ? value : 0);
    }

    @Override
    public void fromJson(JsonElement json) {
        if (json != null && json.isJsonPrimitive()) {
            set(json.getAsInt());
        }
    }

    public static final class Builder extends SettingBuilder<Builder, Integer, IntSetting> {
        private int min = Integer.MIN_VALUE;
        private int max = Integer.MAX_VALUE;
        private int sliderMin = 0;
        private int sliderMax = 10;
        private boolean noSlider = false;

        public Builder() {
            this.defaultValue = 0;
        }

        public Builder min(int min) {
            this.min = min;
            return this;
        }

        public Builder max(int max) {
            this.max = max;
            return this;
        }

        public Builder range(int min, int max) {
            this.min = min;
            this.max = max;
            return this;
        }

        public Builder sliderMin(int sliderMin) {
            this.sliderMin = sliderMin;
            return this;
        }

        public Builder sliderMax(int sliderMax) {
            this.sliderMax = sliderMax;
            return this;
        }

        public Builder sliderRange(int min, int max) {
            this.sliderMin = min;
            this.sliderMax = max;
            return this;
        }

        public Builder noSlider() {
            this.noSlider = true;
            return this;
        }

        @Override
        public IntSetting build() {
            int sMin = Math.max(sliderMin, min);
            int sMax = Math.min(sliderMax, max);
            if (sMax < sMin)
                sMax = sMin;
            return new IntSetting(name, description, defaultValue, onChanged, onModuleActivated, visible,
                    min, max, sMin, sMax, noSlider);
        }
    }
}
