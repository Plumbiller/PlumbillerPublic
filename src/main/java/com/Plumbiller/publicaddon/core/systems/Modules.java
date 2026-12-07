package com.Plumbiller.publicaddon.core.systems;

import com.Plumbiller.publicaddon.core.event.CoreBus;
import com.Plumbiller.publicaddon.core.event.EventHandler;
import com.Plumbiller.publicaddon.core.event.KeyEvent;
import com.Plumbiller.publicaddon.core.settings.KeybindSetting;
import com.Plumbiller.publicaddon.core.settings.Setting;
import com.Plumbiller.publicaddon.core.settings.SettingGroup;
import com.Plumbiller.publicaddon.core.util.KeyAction;
import com.Plumbiller.publicaddon.core.util.Keybind;
import com.Plumbiller.publicaddon.core.util.MeteorPresence;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;

public final class Modules {
    private static final Modules INSTANCE = new Modules();

    private final List<Category> categories = new ArrayList<>();
    private final Map<Class<? extends Module>, Module> byClass = new LinkedHashMap<>();
    private final List<Module> all = new ArrayList<>();

    private Modules() {
        CoreBus.EVENT_BUS.subscribe(this);
    }

    public static Modules get() {
        return INSTANCE;
    }

    public static void registerCategory(Category category) {
        if (category != null && !INSTANCE.categories.contains(category)) {
            INSTANCE.categories.add(category);
        }
    }

    public void add(Module module) {
        if (module == null)
            return;
        byClass.put(module.getClass(), module);
        all.add(module);
    }

    @SuppressWarnings("unchecked")
    public <T extends Module> T get(Class<T> clazz) {
        return (T) byClass.get(clazz);
    }

    public Module get(String name) {
        if (name == null)
            return null;
        for (Module m : all) {
            if (m.name.equalsIgnoreCase(name) || m.title.equalsIgnoreCase(name)) {
                return m;
            }
        }
        return null;
    }

    public Collection<Module> getAll() {
        return all;
    }

    public List<Module> getGroup(Category category) {
        List<Module> out = new ArrayList<>();
        for (Module m : all) {
            if (m.category == category)
                out.add(m);
        }
        return out;
    }

    public boolean isActive(Class<? extends Module> clazz) {
        Module m = get(clazz);
        return m != null && m.isActive();
    }

    public void save() {
        if (MeteorPresence.isMeteorLoaded()) {
            MeteorPresence.saveMeteorConfig();
        } else {
            ConfigStorage.saveNow();
        }
    }

    @EventHandler
    private void onKey(KeyEvent event) {
        if (MeteorPresence.isMeteorLoaded() || event.action != KeyAction.Press)
            return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || MultiVersionCompat.getScreen(mc) != null)
            return;

        for (Module m : all) {
            if (m.keybind.matches(true, event.key(), event.modifiers())) {
                m.toggle();
            }
            for (SettingGroup g : m.settings) {
                for (Setting<?> s : g) {
                    if (s instanceof KeybindSetting ks && ks.action != null) {
                        Keybind kb = ks.get();
                        if (kb != null && kb.matches(true, event.key(), event.modifiers())) {
                            ks.action.run();
                        }
                    }
                }
            }
        }
    }
}
