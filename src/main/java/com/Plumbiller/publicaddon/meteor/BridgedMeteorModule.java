package com.Plumbiller.publicaddon.meteor;

import com.Plumbiller.publicaddon.chat.ChatStorage;
import com.Plumbiller.publicaddon.chat.PlumbillerChatManager;
import com.Plumbiller.publicaddon.core.settings.*;
import com.Plumbiller.publicaddon.core.util.ChatUtils;
import com.Plumbiller.publicaddon.modules.BetterTabFix;
import com.Plumbiller.publicaddon.modules.PlumbillerChat;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import meteordevelopment.meteorclient.gui.GuiTheme;
import meteordevelopment.meteorclient.gui.widgets.WWidget;
import meteordevelopment.meteorclient.gui.widgets.containers.WHorizontalList;
import meteordevelopment.meteorclient.gui.widgets.pressable.WButton;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.render.BetterTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

public abstract class BridgedMeteorModule extends Module {
    public final com.Plumbiller.publicaddon.core.systems.Module core;

    private final Map<Setting<?>, meteordevelopment.meteorclient.settings.Setting<?>> coreToMeteor = new IdentityHashMap<>();
    private final Map<Setting<?>, Runnable> pushCoreToMeteor = new IdentityHashMap<>();
    private final List<Runnable> pullMeteorToCore = new ArrayList<>();
    private boolean syncing = false;

    public BridgedMeteorModule(Category category, com.Plumbiller.publicaddon.core.systems.Module core) {
        super(category, core.name, core.description);
        this.core = core;
        this.runInMainMenu = core.runInMainMenu;

        boolean first = true;
        for (SettingGroup coreGroup : core.settings) {
            meteordevelopment.meteorclient.settings.SettingGroup mGroup = first
                    ? this.settings.getDefaultGroup()
                    : this.settings.createGroup(coreGroup.name, coreGroup.sectionExpanded);
            first = false;

            for (Setting<?> coreSetting : coreGroup) {
                bridgeSetting(mGroup, coreSetting);
            }
        }
    }

    @Override
    public void onActivate() {
        if (core instanceof BetterTabFix) {
            BetterTab bt = Modules.get().get(BetterTab.class);
            if (bt != null && bt.isActive()) {
                bt.toggle();
                error("BetterTab and BetterTabFix are not compatible. BetterTab module was disabled.");
            }
        }
        if (syncing)
            return;
        syncing = true;
        try {
            core.setActiveSilent(true);
        } finally {
            syncing = false;
        }
        // Only if core.onActivate() intentionally self-toggled off (e.g. PlumbillerChat opening its GUI)
        if (!core.isActive() && this.isActive()) {
            syncActiveFromCore();
        }
    }

    @Override
    public void onDeactivate() {
        if (syncing)
            return;
        syncing = true;
        try {
            core.setActiveSilent(false);
        } finally {
            syncing = false;
        }
        // Never call syncActiveFromCore() here: Meteor calls onDeactivate() BEFORE setting
        // this.active = false AND during GameLeftEvent while intentionally keeping this.active = true
        // so active modules persist across restarts.
    }

    @Override
    public Module fromTag(net.minecraft.nbt.CompoundTag tag) {
        Module result = super.fromTag(tag);
        syncing = true;
        try {
            for (Runnable pull : pullMeteorToCore) {
                pull.run();
            }
            if (this.isActive() && (this.runInMainMenu || com.Plumbiller.publicaddon.core.util.CoreUtils.canUpdate())) {
                core.setActiveSilent(true);
            }
        } finally {
            syncing = false;
        }
        return result;
    }

    public void syncActiveFromCore() {
        if (syncing)
            return;
        if (this.isActive() != core.isActive()) {
            syncing = true;
            try {
                this.toggle();
            } finally {
                syncing = false;
            }
        }
    }

    public void syncSettingFromCore(Setting<?> coreSetting) {
        if (syncing)
            return;
        Runnable push = pushCoreToMeteor.get(coreSetting);
        if (push != null) {
            syncing = true;
            try {
                push.run();
            } finally {
                syncing = false;
            }
        }
    }

    public boolean ownsCoreSetting(Setting<?> coreSetting) {
        return coreToMeteor.containsKey(coreSetting);
    }

    @Override
    public WWidget getWidget(GuiTheme theme) {
        if (core instanceof PlumbillerChat chatMod) {
            WHorizontalList row = theme.horizontalList();
            WButton openChat = row.add(theme.button("Open PlumbillerChat")).expandX().widget();
            openChat.action = () -> PlumbillerChatManager.openChatOrSetup(chatMod);

            WButton backupKey = row.add(theme.button("Backup Key")).widget();
            backupKey.action = () -> {
                ChatStorage.LocalIdentity id = PlumbillerChatManager.getIdentity();
                if (id == null) {
                    ChatUtils.warning("No PlumbillerChat RSA identity generated yet.");
                    return;
                }
                Path out = ChatStorage.exportIdentityBackup(id);
                if (out != null) {
                    ChatUtils.info("Exported PlumbillerChat key backup to %s", out.toAbsolutePath());
                } else {
                    ChatUtils.error("Failed to export PlumbillerChat key backup.");
                }
            };
            return row;
        }
        return super.getWidget(theme);
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private void bridgeSetting(meteordevelopment.meteorclient.settings.SettingGroup mGroup, Setting<?> coreSetting) {
        if (coreSetting instanceof BoolSetting cs) {
            var ms = mGroup.add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                    .name(cs.name)
                    .description(cs.description)
                    .defaultValue(cs.getDefaultValue())
                    .visible(cs::isVisible)
                    .onChanged(v -> {
                        if (!syncing) {
                            syncing = true;
                            try {
                                cs.set(v);
                            } finally {
                                syncing = false;
                            }
                        }
                    })
                    .build());
            coreToMeteor.put(cs, ms);
            pushCoreToMeteor.put(cs, () -> ms.set(cs.get()));
            pullMeteorToCore.add(() -> cs.set(ms.get()));
        } else if (coreSetting instanceof IntSetting cs) {
            var b = new meteordevelopment.meteorclient.settings.IntSetting.Builder()
                    .name(cs.name)
                    .description(cs.description)
                    .defaultValue(cs.getDefaultValue())
                    .min(cs.min)
                    .max(cs.max)
                    .sliderRange(cs.sliderMin, cs.sliderMax)
                    .visible(cs::isVisible)
                    .onChanged(v -> {
                        if (!syncing) {
                            syncing = true;
                            try {
                                cs.set(v);
                            } finally {
                                syncing = false;
                            }
                        }
                    });
            if (cs.noSlider)
                b.noSlider();
            var ms = mGroup.add(b.build());
            coreToMeteor.put(cs, ms);
            pushCoreToMeteor.put(cs, () -> ms.set(cs.get()));
            pullMeteorToCore.add(() -> cs.set(ms.get()));
        } else if (coreSetting instanceof DoubleSetting cs) {
            var b = new meteordevelopment.meteorclient.settings.DoubleSetting.Builder()
                    .name(cs.name)
                    .description(cs.description)
                    .defaultValue(cs.getDefaultValue())
                    .min(cs.min)
                    .max(cs.max)
                    .sliderRange(cs.sliderMin, cs.sliderMax)
                    .decimalPlaces(cs.decimalPlaces)
                    .visible(cs::isVisible)
                    .onChanged(v -> {
                        if (!syncing) {
                            syncing = true;
                            try {
                                cs.set(v);
                            } finally {
                                syncing = false;
                            }
                        }
                    });
            if (cs.noSlider)
                b.noSlider();
            var ms = mGroup.add(b.build());
            coreToMeteor.put(cs, ms);
            pushCoreToMeteor.put(cs, () -> ms.set(cs.get()));
            pullMeteorToCore.add(() -> cs.set(ms.get()));
        } else if (coreSetting instanceof StringSetting cs) {
            var b = new meteordevelopment.meteorclient.settings.StringSetting.Builder()
                    .name(cs.name)
                    .description(cs.description)
                    .defaultValue(cs.getDefaultValue())
                    .visible(cs::isVisible)
                    .onChanged(v -> {
                        if (!syncing) {
                            syncing = true;
                            try {
                                cs.set(v);
                            } finally {
                                syncing = false;
                            }
                            syncSettingFromCore(cs);
                        }
                    });
            if (cs.wide)
                b.wide();
            if (!cs.placeholder.isEmpty())
                b.placeholder(cs.placeholder);
            var ms = mGroup.add(b.build());
            coreToMeteor.put(cs, ms);
            pushCoreToMeteor.put(cs, () -> ms.set(cs.get()));
            pullMeteorToCore.add(() -> cs.set(ms.get()));
        } else if (coreSetting instanceof EnumSetting<?> cs) {
            bridgeEnumSetting(mGroup, cs);
        } else if (coreSetting instanceof ColorSetting cs) {
            var def = cs.getDefaultValue();
            var ms = mGroup.add(new meteordevelopment.meteorclient.settings.ColorSetting.Builder()
                    .name(cs.name)
                    .description(cs.description)
                    .defaultValue(new meteordevelopment.meteorclient.utils.render.color.SettingColor(
                            def.r, def.g, def.b, def.a, def.rainbow))
                    .visible(cs::isVisible)
                    .onChanged(v -> {
                        if (!syncing && v != null) {
                            syncing = true;
                            try {
                                cs.set(new com.Plumbiller.publicaddon.core.util.SettingColor(
                                        v.r, v.g, v.b, v.a, v.rainbow));
                            } finally {
                                syncing = false;
                            }
                        }
                    })
                    .build());
            coreToMeteor.put(cs, ms);
            pushCoreToMeteor.put(cs, () -> {
                var c = cs.get();
                if (c != null) {
                    ms.set(new meteordevelopment.meteorclient.utils.render.color.SettingColor(
                            c.r, c.g, c.b, c.a, c.rainbow));
                }
            });
            pullMeteorToCore.add(() -> {
                var v = ms.get();
                if (v != null) {
                    cs.set(new com.Plumbiller.publicaddon.core.util.SettingColor(v.r, v.g, v.b, v.a, v.rainbow));
                }
            });
        } else if (coreSetting instanceof KeybindSetting cs) {
            var def = cs.getDefaultValue();
            meteordevelopment.meteorclient.utils.misc.Keybind mDef = def.isSet()
                    ? (def.isKey()
                            ? meteordevelopment.meteorclient.utils.misc.Keybind.fromKey(def.getValue())
                            : meteordevelopment.meteorclient.utils.misc.Keybind.fromButton(def.getValue()))
                    : meteordevelopment.meteorclient.utils.misc.Keybind.none();
            var b = new meteordevelopment.meteorclient.settings.KeybindSetting.Builder()
                    .name(cs.name)
                    .description(cs.description)
                    .defaultValue(mDef)
                    .visible(cs::isVisible)
                    .onChanged(v -> {
                        if (!syncing && v != null) {
                            syncing = true;
                            try {
                                com.Plumbiller.publicaddon.core.util.Keybind ck = com.Plumbiller.publicaddon.core.util.Keybind
                                        .none();
                                if (v.isSet()) {
                                    ck.set(v.isKey(), v.getValue(), 0);
                                }
                                cs.set(ck);
                            } finally {
                                syncing = false;
                            }
                        }
                    });
            if (cs.action != null)
                b.action(cs.action);
            var ms = mGroup.add(b.build());
            coreToMeteor.put(cs, ms);
            pushCoreToMeteor.put(cs, () -> {
                var ck = cs.get();
                if (ck != null && ck.isSet()) {
                    ms.set(ck.isKey()
                            ? meteordevelopment.meteorclient.utils.misc.Keybind.fromKey(ck.getValue())
                            : meteordevelopment.meteorclient.utils.misc.Keybind.fromButton(ck.getValue()));
                } else {
                    ms.set(meteordevelopment.meteorclient.utils.misc.Keybind.none());
                }
            });
            pullMeteorToCore.add(() -> {
                var v = ms.get();
                com.Plumbiller.publicaddon.core.util.Keybind ck = com.Plumbiller.publicaddon.core.util.Keybind.none();
                if (v != null && v.isSet()) {
                    ck.set(v.isKey(), v.getValue(), 0);
                }
                cs.set(ck);
            });
        } else if (coreSetting instanceof StringListSetting cs) {
            var ms = mGroup.add(new meteordevelopment.meteorclient.settings.StringListSetting.Builder()
                    .name(cs.name)
                    .description(cs.description)
                    .defaultValue(new ArrayList<>(cs.getDefaultValue()))
                    .visible(cs::isVisible)
                    .onChanged(v -> {
                        if (!syncing && v != null) {
                            syncing = true;
                            try {
                                cs.set(new ArrayList<>(v));
                            } finally {
                                syncing = false;
                            }
                        }
                    })
                    .build());
            coreToMeteor.put(cs, ms);
            pushCoreToMeteor.put(cs, () -> ms.set(new ArrayList<>(cs.get())));
            pullMeteorToCore.add(() -> {
                if (ms.get() != null)
                    cs.set(new ArrayList<>(ms.get()));
            });
        } else if (coreSetting instanceof ItemListSetting cs) {
            var b = new meteordevelopment.meteorclient.settings.ItemListSetting.Builder()
                    .name(cs.name)
                    .description(cs.description)
                    .defaultValue(new ArrayList<Item>(cs.getDefaultValue()))
                    .visible(cs::isVisible)
                    .onChanged(v -> {
                        if (!syncing && v != null) {
                            syncing = true;
                            try {
                                cs.set(new ArrayList<>(v));
                            } finally {
                                syncing = false;
                            }
                        }
                    });
            if (cs.filter != null)
                b.filter(cs.filter);
            var ms = mGroup.add(b.build());
            coreToMeteor.put(cs, ms);
            pushCoreToMeteor.put(cs, () -> ms.set(new ArrayList<>(cs.get())));
            pullMeteorToCore.add(() -> {
                if (ms.get() != null)
                    cs.set(new ArrayList<>(ms.get()));
            });
        } else if (coreSetting instanceof BlockListSetting cs) {
            var b = new meteordevelopment.meteorclient.settings.BlockListSetting.Builder()
                    .name(cs.name)
                    .description(cs.description)
                    .defaultValue(new ArrayList<Block>(cs.getDefaultValue()))
                    .visible(cs::isVisible)
                    .onChanged(v -> {
                        if (!syncing && v != null) {
                            syncing = true;
                            try {
                                cs.set(new ArrayList<>(v));
                            } finally {
                                syncing = false;
                            }
                        }
                    });
            if (cs.filter != null)
                b.filter(cs.filter);
            var ms = mGroup.add(b.build());
            coreToMeteor.put(cs, ms);
            pushCoreToMeteor.put(cs, () -> ms.set(new ArrayList<>(cs.get())));
            pullMeteorToCore.add(() -> {
                if (ms.get() != null)
                    cs.set(new ArrayList<>(ms.get()));
            });
        }
    }

    @SuppressWarnings("unchecked")
    private <E extends Enum<E>> void bridgeEnumSetting(
            meteordevelopment.meteorclient.settings.SettingGroup mGroup,
            EnumSetting<?> rawSetting) {
        EnumSetting<E> cs = (EnumSetting<E>) rawSetting;
        var ms = mGroup.add(new meteordevelopment.meteorclient.settings.EnumSetting.Builder<E>()
                .name(cs.name)
                .description(cs.description)
                .defaultValue(cs.getDefaultValue())
                .visible(cs::isVisible)
                .onChanged(v -> {
                    if (!syncing) {
                        syncing = true;
                        try {
                            cs.set(v);
                        } finally {
                            syncing = false;
                        }
                    }
                })
                .build());
        if (!cs.title.equals(com.Plumbiller.publicaddon.core.util.CoreUtils.nameToTitle(cs.name)))
            ((com.Plumbiller.publicaddon.mixin.MeteorSettingTitleAccessor) ms).plumbiller$setTitle(cs.title);
        coreToMeteor.put(cs, ms);
        pushCoreToMeteor.put(cs, () -> ms.set(cs.get()));
        pullMeteorToCore.add(() -> cs.set(ms.get()));
    }
}
