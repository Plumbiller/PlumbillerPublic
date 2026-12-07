package com.Plumbiller.publicaddon.core.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import java.util.function.Consumer;

public final class DoubleSetting extends Setting<Double> {
    public final double min;
    public final double max;
    public final double sliderMin;
    public final double sliderMax;
    public final int decimalPlaces;
    public final boolean noSlider;

    private DoubleSetting(String name, String description, Double defaultValue,
            Consumer<Double> onChanged, Consumer<Setting<Double>> onModuleActivated, IVisible visible,
            double min, double max, double sliderMin, double sliderMax, int decimalPlaces, boolean noSlider) {
        super(name, description, defaultValue != null ? defaultValue : 0.0, onChanged, onModuleActivated, visible);
        this.min = min;
        this.max = max;
        this.sliderMin = sliderMin;
        this.sliderMax = sliderMax;
        this.decimalPlaces = decimalPlaces;
        this.noSlider = noSlider;
    }

    @Override
    protected boolean isValueValid(Double value) {
        return value != null && !Double.isNaN(value) && value >= min && value <= max;
    }

    @Override
    protected Double parseImpl(String str) {
        try {
            return Double.parseDouble(str.trim());
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(value != null ? value : 0.0);
    }

    @Override
    public void fromJson(JsonElement json) {
        if (json != null && json.isJsonPrimitive()) {
            set(json.getAsDouble());
        }
    }

    public static final class Builder extends SettingBuilder<Builder, Double, DoubleSetting> {
        private double min = Double.NEGATIVE_INFINITY;
        private double max = Double.POSITIVE_INFINITY;
        private double sliderMin = 0.0;
        private double sliderMax = 10.0;
        private int decimalPlaces = 3;
        private boolean noSlider = false;

        public Builder() {
            this.defaultValue = 0.0;
        }

        public Builder min(double min) {
            this.min = min;
            return this;
        }

        public Builder max(double max) {
            this.max = max;
            return this;
        }

        public Builder range(double min, double max) {
            this.min = min;
            this.max = max;
            return this;
        }

        public Builder sliderMin(double sliderMin) {
            this.sliderMin = sliderMin;
            return this;
        }

        public Builder sliderMax(double sliderMax) {
            this.sliderMax = sliderMax;
            return this;
        }

        public Builder sliderRange(double min, double max) {
            this.sliderMin = min;
            this.sliderMax = max;
            return this;
        }

        public Builder decimalPlaces(int decimalPlaces) {
            this.decimalPlaces = decimalPlaces;
            return this;
        }

        public Builder noSlider() {
            this.noSlider = true;
            return this;
        }

        @Override
        public DoubleSetting build() {
            double sMin = Math.max(sliderMin, min);
            double sMax = Math.min(sliderMax, max);
            if (sMax < sMin)
                sMax = sMin;
            return new DoubleSetting(name, description, defaultValue, onChanged, onModuleActivated, visible,
                    min, max, sMin, sMax, decimalPlaces, noSlider);
        }
    }
}
