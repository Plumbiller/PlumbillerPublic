package com.Plumbiller.publicaddon.ui.info;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.core.settings.SettingGroup;
import com.Plumbiller.publicaddon.core.systems.Module;
import java.util.Objects;
import meteordevelopment.meteorclient.settings.Setting;

/** Adapts a small Meteor-only module's settings for the Docs & Config embedded card. */
final class MeteorModuleConfigProxy extends Module {
    private final meteordevelopment.meteorclient.systems.modules.Module delegate;

    MeteorModuleConfigProxy(meteordevelopment.meteorclient.systems.modules.Module delegate) {
        super(Main.CATEGORY, delegate.name, delegate.description);
        this.delegate = delegate;

        boolean firstGroup = true;
        for (meteordevelopment.meteorclient.settings.SettingGroup meteorGroup : delegate.settings) {
            SettingGroup group = firstGroup ? settings.getDefaultGroup() : settings.createGroup(meteorGroup.name);
            firstGroup = false;
            for (Setting<?> setting : meteorGroup) addSetting(group, setting);
        }
    }

    @Override public boolean isActive() {
        return delegate.isActive();
    }

    @Override public void toggle() {
        delegate.toggle();
    }

    void syncFromDelegate() {
        for (meteordevelopment.meteorclient.settings.SettingGroup group : delegate.settings) {
            for (Setting<?> setting : group) {
                com.Plumbiller.publicaddon.core.settings.Setting<?> proxy = settings.get(setting.name);
                if (proxy != null) setFromMeteor(proxy, setting);
            }
        }
    }

    private void addSetting(SettingGroup group, Setting<?> setting) {
        if (setting instanceof meteordevelopment.meteorclient.settings.BoolSetting bool) {
            var proxy = group.add(new com.Plumbiller.publicaddon.core.settings.BoolSetting.Builder()
                    .name(setting.name).description(setting.description).defaultValue(bool.getDefaultValue())
                    .onChanged(bool::set).visible(setting::isVisible).build());
            proxy.set(bool.get());
        } else if (setting instanceof meteordevelopment.meteorclient.settings.IntSetting integer) {
            var proxy = group.add(new com.Plumbiller.publicaddon.core.settings.IntSetting.Builder()
                    .name(setting.name).description(setting.description).defaultValue(integer.getDefaultValue())
                    .range(integer.min, integer.max).sliderRange(integer.sliderMin, integer.sliderMax)
                    .onChanged(integer::set).visible(setting::isVisible).build());
            proxy.set(integer.get());
        } else if (setting instanceof meteordevelopment.meteorclient.settings.DoubleSetting decimal) {
            var proxy = group.add(new com.Plumbiller.publicaddon.core.settings.DoubleSetting.Builder()
                    .name(setting.name).description(setting.description).defaultValue(decimal.getDefaultValue())
                    .range(decimal.min, decimal.max).sliderRange(decimal.sliderMin, decimal.sliderMax)
                    .decimalPlaces(decimal.decimalPlaces).onChanged(decimal::set).visible(setting::isVisible).build());
            proxy.set(decimal.get());
        } else if (setting instanceof meteordevelopment.meteorclient.settings.ColorSetting color) {
            var proxy = group.add(new com.Plumbiller.publicaddon.core.settings.ColorSetting.Builder()
                    .name(setting.name).description(setting.description).defaultValue(toCoreColor(color.getDefaultValue()))
                    .onChanged(value -> color.set(toMeteorColor(value))).visible(setting::isVisible).build());
            proxy.set(toCoreColor(color.get()));
        }
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void setFromMeteor(com.Plumbiller.publicaddon.core.settings.Setting proxy, Setting meteor) {
        Object value = meteor.get();
        if (proxy.get() instanceof com.Plumbiller.publicaddon.core.util.SettingColor && value instanceof meteordevelopment.meteorclient.utils.render.color.SettingColor color) {
            com.Plumbiller.publicaddon.core.util.SettingColor current =
                    (com.Plumbiller.publicaddon.core.util.SettingColor) proxy.get();
            if (current.r != color.r || current.g != color.g || current.b != color.b || current.a != color.a
                    || current.rainbow != color.rainbow) proxy.set(toCoreColor(color));
        } else if (!Objects.equals(proxy.get(), value)) {
            proxy.set(value);
        }
    }

    private static com.Plumbiller.publicaddon.core.util.SettingColor toCoreColor(
            meteordevelopment.meteorclient.utils.render.color.SettingColor color) {
        return new com.Plumbiller.publicaddon.core.util.SettingColor(color.r, color.g, color.b, color.a, color.rainbow);
    }

    private static meteordevelopment.meteorclient.utils.render.color.SettingColor toMeteorColor(
            com.Plumbiller.publicaddon.core.util.SettingColor color) {
        return new meteordevelopment.meteorclient.utils.render.color.SettingColor(color.r, color.g, color.b, color.a, color.rainbow);
    }
}
