package com.Plumbiller.publicaddon.core.util;

import com.Plumbiller.publicaddon.core.settings.Setting;
import com.Plumbiller.publicaddon.core.systems.Module;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.fabricmc.loader.api.FabricLoader;

/**
 * Zero-Meteor-import bridge hooks. Safe to load when Meteor Client is not installed.
 */
public final class MeteorPresence {
    private static final boolean METEOR_LOADED = FabricLoader.getInstance().isModLoaded("meteor-client");

    private static volatile Predicate<String> friendCheck;
    private static volatile Supplier<Color> friendColorSupplier;
    private static volatile Consumer<Module> onCoreModuleToggled;
    private static volatile Consumer<Setting<?>> onCoreSettingChanged;
    private static volatile Runnable saveMeteorCallback;

    private MeteorPresence() {
    }

    public static boolean isMeteorLoaded() {
        return METEOR_LOADED;
    }

    public static void registerBridge(
            Predicate<String> friendCheck,
            Supplier<Color> friendColorSupplier,
            Consumer<Module> onCoreModuleToggled,
            Consumer<Setting<?>> onCoreSettingChanged,
            Runnable saveMeteorCallback) {
        MeteorPresence.friendCheck = friendCheck;
        MeteorPresence.friendColorSupplier = friendColorSupplier;
        MeteorPresence.onCoreModuleToggled = onCoreModuleToggled;
        MeteorPresence.onCoreSettingChanged = onCoreSettingChanged;
        MeteorPresence.saveMeteorCallback = saveMeteorCallback;
    }

    public static boolean isMeteorFriend(String name) {
        Predicate<String> fn = friendCheck;
        return fn != null && name != null && fn.test(name);
    }

    public static Color getFriendColor() {
        Supplier<Color> fn = friendColorSupplier;
        if (fn != null) {
            Color c = fn.get();
            if (c != null)
                return c;
        }
        return new Color(0, 255, 180);
    }

    public static void notifyCoreModuleToggled(Module module) {
        Consumer<Module> fn = onCoreModuleToggled;
        if (fn != null && module != null) {
            fn.accept(module);
        }
    }

    public static void notifyCoreSettingChanged(Setting<?> setting) {
        Consumer<Setting<?>> fn = onCoreSettingChanged;
        if (fn != null && setting != null) {
            fn.accept(setting);
        }
    }

    public static void saveMeteorConfig() {
        Runnable fn = saveMeteorCallback;
        if (fn != null) {
            fn.run();
        }
    }
}
