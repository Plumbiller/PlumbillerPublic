package com.Plumbiller.publicaddon.core.settings;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public final class SettingGroup implements Iterable<Setting<?>> {
    public final String name;
    public boolean sectionExpanded;
    public final List<Setting<?>> settings = new ArrayList<>();

    public SettingGroup(String name, boolean sectionExpanded) {
        this.name = name != null ? name : "General";
        this.sectionExpanded = sectionExpanded;
    }

    public <T> Setting<T> add(Setting<T> setting) {
        settings.add(setting);
        return setting;
    }

    public Setting<?> get(String name) {
        for (Setting<?> s : settings) {
            if (s.name.equalsIgnoreCase(name))
                return s;
        }
        return null;
    }

    @Override
    public Iterator<Setting<?>> iterator() {
        return settings.iterator();
    }
}
