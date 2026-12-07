package com.Plumbiller.publicaddon.core.settings;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public final class Settings implements Iterable<SettingGroup> {
    public final List<SettingGroup> groups = new ArrayList<>();

    public SettingGroup getDefaultGroup() {
        if (groups.isEmpty()) {
            return createGroup("General");
        }
        return groups.get(0);
    }

    public SettingGroup createGroup(String name, boolean expanded) {
        SettingGroup group = new SettingGroup(name, expanded);
        groups.add(group);
        return group;
    }

    public SettingGroup createGroup(String name) {
        return createGroup(name, true);
    }

    public Setting<?> get(String name) {
        for (SettingGroup g : groups) {
            Setting<?> s = g.get(name);
            if (s != null)
                return s;
        }
        return null;
    }

    public void onActivated() {
        for (SettingGroup g : groups) {
            for (Setting<?> s : g) {
                s.onActivated();
            }
        }
    }

    public JsonObject toJson() {
        JsonObject root = new JsonObject();
        for (SettingGroup g : groups) {
            for (Setting<?> s : g) {
                JsonElement el = s.toJson();
                if (el != null) {
                    root.add(s.name, el);
                }
            }
        }
        return root;
    }

    public void fromJson(JsonObject root) {
        if (root == null)
            return;
        for (SettingGroup g : groups) {
            for (Setting<?> s : g) {
                if (root.has(s.name)) {
                    try {
                        s.fromJson(root.get(s.name));
                    } catch (Exception ignored) {
                    }
                }
            }
        }
    }

    @Override
    public Iterator<SettingGroup> iterator() {
        return groups.iterator();
    }
}
