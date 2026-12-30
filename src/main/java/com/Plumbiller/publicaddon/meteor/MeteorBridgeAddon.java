package com.Plumbiller.publicaddon.meteor;

import com.Plumbiller.publicaddon.Main;
import meteordevelopment.meteorclient.gui.widgets.WLabel;
import meteordevelopment.meteorclient.gui.widgets.containers.WTable;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import com.Plumbiller.publicaddon.compat.BridgedMeteorCommand;
import com.Plumbiller.publicaddon.core.event.CoreBus;
import com.Plumbiller.publicaddon.core.event.Render3DEvent;
import com.Plumbiller.publicaddon.core.event.Renderer3D;
import com.Plumbiller.publicaddon.core.settings.Setting;
import com.Plumbiller.publicaddon.core.systems.Command;
import com.Plumbiller.publicaddon.core.systems.Commands;
import com.Plumbiller.publicaddon.core.systems.Module;
import com.Plumbiller.publicaddon.core.systems.Modules;
import com.Plumbiller.publicaddon.core.util.Color;
import com.Plumbiller.publicaddon.core.util.MeteorPresence;
import com.Plumbiller.publicaddon.core.util.ShapeMode;
import com.Plumbiller.publicaddon.modules.AutoBeacon;
import com.Plumbiller.publicaddon.modules.AutoShoot;
import com.Plumbiller.publicaddon.modules.CactusNoHurt;
import com.Plumbiller.publicaddon.modules.CustomCapes;
import com.Plumbiller.publicaddon.modules.FeetLicker;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.addons.GithubRepo;
import meteordevelopment.meteorclient.addons.MeteorAddon;
import meteordevelopment.meteorclient.systems.config.Config;
import meteordevelopment.meteorclient.systems.friends.Friends;
import meteordevelopment.meteorclient.systems.hud.Hud;
import meteordevelopment.meteorclient.systems.hud.HudGroup;
import meteordevelopment.meteorclient.systems.hud.XAnchor;
import meteordevelopment.meteorclient.systems.hud.YAnchor;
import meteordevelopment.meteorclient.systems.modules.Category;
import meteordevelopment.meteorclient.utils.PostInit;

public final class MeteorBridgeAddon extends MeteorAddon {
    public static final Category CATEGORY = new Category("PlumbillerPublic");
    public static final HudGroup HUD_GROUP = new HudGroup("PlumbillerPublic");

    private static final Map<Module, BridgedMeteorModule> MODULE_MAP = new IdentityHashMap<>();
    private static final List<BridgedMeteorModule> ALL_BRIDGED = new ArrayList<>();

    @Override
    public void onInitialize() {
        Main.ensureCoreInitialized();
        Main.LOG.info("Bridging PlumbillerPublic modules, commands, and HUDs into Meteor Client");

        registerBridged(new AutoRenameMeteor(Modules.get().get(com.Plumbiller.publicaddon.modules.AutoRename.class)));
        registerBridged(new RestrictedAreasMeteor(Modules.get().get(com.Plumbiller.publicaddon.modules.RestrictedAreas.class)));
        registerBridged(new BetterTabFixMeteor(Modules.get().get(com.Plumbiller.publicaddon.modules.BetterTabFix.class)));
        registerBridged(new SkinFlickerMeteor(Modules.get().get(com.Plumbiller.publicaddon.modules.SkinFlicker.class)));
        registerBridged(new AntiSkinFlickerMeteor(Modules.get().get(com.Plumbiller.publicaddon.modules.AntiSkinFlicker.class)));
        registerBridged(new NakedMeteor(Modules.get().get(com.Plumbiller.publicaddon.modules.Naked.class)));
        registerBridged(new WhisperLoggerMeteor(Modules.get().get(com.Plumbiller.publicaddon.modules.WhisperLogger.class)));
        registerBridged(new IgnoreMeteor(Modules.get().get(com.Plumbiller.publicaddon.modules.Ignore.class)));
        registerBridged(new MapartHelperMeteor(Modules.get().get(com.Plumbiller.publicaddon.modules.MapartHelper.class)));
        registerBridged(new PlumbillerChatMeteor(Modules.get().get(com.Plumbiller.publicaddon.modules.PlumbillerChat.class)));
        registerBridged(new DisplayFutureItemsMeteor(Modules.get().get(com.Plumbiller.publicaddon.modules.DisplayFutureItems.class)));
        registerBridged(new SpleefMeteor(Modules.get().get(com.Plumbiller.publicaddon.modules.Spleef.class)));
        registerBridged(new AutoBeaconMeteor(Modules.get().get(com.Plumbiller.publicaddon.modules.AutoBeacon.class)));
        registerBridged(new ChatHighlightMeteor(Modules.get().get(com.Plumbiller.publicaddon.modules.ChatHighlight.class)));
        registerBridged(new AutoShootMeteor(Modules.get().get(AutoShoot.class)));
        registerBridged(new FeetLickerMeteor(Modules.get().get(FeetLicker.class)));
        registerBridged(new CactusNoHurtMeteor(Modules.get().get(CactusNoHurt.class)));
        registerBridged(new CustomCapesMeteor(Modules.get().get(CustomCapes.class)));

        for (Command coreCmd : Commands.getAll()) {
            meteordevelopment.meteorclient.commands.Commands.add(new BridgedMeteorCommand(coreCmd));
        }

        Hud.get().register(BridgedRestrictedAreaHud.INFO);
        Hud.get().register(BridgedPlumbillerChatHud.INFO);

        MeteorClient.EVENT_BUS.subscribe(new MeteorRender3DForwarder());

        MeteorPresence.registerBridge(
                name -> Friends.get() != null && Friends.get().get(name) != null,
                () -> {
                    var fc = Config.get().friendColor.get();
                    return fc != null ? new Color(fc.r, fc.g, fc.b, fc.a) : new Color(0, 255, 180);
                },
                coreMod -> {
                    BridgedMeteorModule bm = MODULE_MAP.get(coreMod);
                    if (bm != null)
                        bm.syncActiveFromCore();
                },
                (Setting<?> coreSetting) -> {
                    for (BridgedMeteorModule bm : ALL_BRIDGED) {
                        if (bm.ownsCoreSetting(coreSetting)) {
                            bm.syncSettingFromCore(coreSetting);
                            break;
                        }
                    }
                },
                () -> meteordevelopment.meteorclient.systems.modules.Modules.get().save());
    }

    @PostInit
    public static void postInit() {
        boolean hasRestrictedArea = false;
        boolean hasPlumbillerChatHud = false;
        for (var element : Hud.get()) {
            if (element instanceof BridgedRestrictedAreaHud) {
                hasRestrictedArea = true;
            }
            if (element instanceof BridgedPlumbillerChatHud) {
                hasPlumbillerChatHud = true;
            }
        }
        if (!hasRestrictedArea) {
            Hud.get().add(BridgedRestrictedAreaHud.INFO, 5, 190, XAnchor.Left, YAnchor.Top);
        }
        if (!hasPlumbillerChatHud) {
            Hud.get().add(BridgedPlumbillerChatHud.INFO, 5, 210, XAnchor.Left, YAnchor.Top);
        }
    }

    @Override
    public void onRegisterCategories() {
        meteordevelopment.meteorclient.systems.modules.Modules.registerCategory(CATEGORY);
    }

    @Override
    public String getPackage() {
        return "com.Plumbiller.publicaddon.meteor";
    }

    @Override
    public GithubRepo getRepo() {
        return new GithubRepo("Plumbiller", "public-addon");
    }

    private static void registerBridged(BridgedMeteorModule bridged) {
        if (bridged == null || bridged.core == null)
            return;
        MODULE_MAP.put(bridged.core, bridged);
        ALL_BRIDGED.add(bridged);
        meteordevelopment.meteorclient.systems.modules.Modules.get().add(bridged);
    }

    public static final class MeteorRender3DForwarder {
        @meteordevelopment.orbit.EventHandler
        private void onRender3D(meteordevelopment.meteorclient.events.render.Render3DEvent event) {
            if (event == null || event.renderer == null)
                return;
            Renderer3D adapter = new Renderer3D() {
                @Override
                public void box(double x1, double y1, double z1, double x2, double y2, double z2,
                        Color sideColor, Color lineColor, ShapeMode shapeMode, int excludeDir) {
                    event.renderer.box(x1, y1, z1, x2, y2, z2, toMeteorColor(sideColor), toMeteorColor(lineColor),
                            toMeteorShape(shapeMode), excludeDir);
                }

                @Override
                public void line(double x1, double y1, double z1, double x2, double y2, double z2, Color color) {
                    event.renderer.line(x1, y1, z1, x2, y2, z2, toMeteorColor(color));
                }

                @Override
                public void quadVertical(double x1, double y1, double z1, double x2, double y2, double z2,
                        Color color) {
                    event.renderer.quadVertical(x1, y1, z1, x2, y2, z2, toMeteorColor(color));
                }

                @Override
                public void quadHorizontal(double x1, double y, double z1, double x2, double z2, Color color) {
                    event.renderer.quadHorizontal(x1, y, z1, x2, z2, toMeteorColor(color));
                }
            };
            CoreBus.EVENT_BUS.post(new Render3DEvent(event.matrices, adapter, event.tickDelta,
                    event.offsetX, event.offsetY, event.offsetZ));
        }

        private static meteordevelopment.meteorclient.utils.render.color.Color toMeteorColor(Color c) {
            return c == null
                    ? new meteordevelopment.meteorclient.utils.render.color.Color(0, 0, 0, 0)
                    : new meteordevelopment.meteorclient.utils.render.color.Color(c.r, c.g, c.b, c.a);
        }

        private static meteordevelopment.meteorclient.renderer.ShapeMode toMeteorShape(ShapeMode m) {
            if (m == null)
                return meteordevelopment.meteorclient.renderer.ShapeMode.Both;
            return switch (m) {
                case Lines -> meteordevelopment.meteorclient.renderer.ShapeMode.Lines;
                case Sides -> meteordevelopment.meteorclient.renderer.ShapeMode.Sides;
                case Both -> meteordevelopment.meteorclient.renderer.ShapeMode.Both;
            };
        }
    }

    // Distinct concrete subclasses so Meteor's Map<Class<? extends Module>, Module> registers every module uniquely.
    public static final class AutoRenameMeteor extends BridgedMeteorModule {
        public AutoRenameMeteor(Module core) { super(CATEGORY, core); }
    }

    public static final class RestrictedAreasMeteor extends BridgedMeteorModule {
        public RestrictedAreasMeteor(Module core) { super(CATEGORY, core); }
    }

    public static final class BetterTabFixMeteor extends BridgedMeteorModule {
        public BetterTabFixMeteor(Module core) { super(CATEGORY, core); }
    }

    public static final class SkinFlickerMeteor extends BridgedMeteorModule {
        public SkinFlickerMeteor(Module core) { super(CATEGORY, core); }
    }

    public static final class AntiSkinFlickerMeteor extends BridgedMeteorModule {
        public AntiSkinFlickerMeteor(Module core) { super(CATEGORY, core); }
    }

    public static final class NakedMeteor extends BridgedMeteorModule {
        public NakedMeteor(Module core) { super(CATEGORY, core); }
    }

    public static final class WhisperLoggerMeteor extends BridgedMeteorModule {
        public WhisperLoggerMeteor(Module core) { super(CATEGORY, core); }
    }

    public static final class IgnoreMeteor extends BridgedMeteorModule {
        public IgnoreMeteor(Module core) { super(CATEGORY, core); }
    }

    public static final class MapartHelperMeteor extends BridgedMeteorModule {
        public MapartHelperMeteor(Module core) { super(CATEGORY, core); }
    }

    public static final class PlumbillerChatMeteor extends BridgedMeteorModule {
        public PlumbillerChatMeteor(Module core) { super(CATEGORY, core); }
    }

    public static final class DisplayFutureItemsMeteor extends BridgedMeteorModule {
        public DisplayFutureItemsMeteor(Module core) { super(CATEGORY, core); }
    }

    public static final class SpleefMeteor extends BridgedMeteorModule {
        public SpleefMeteor(Module core) { super(CATEGORY, core); }
    }

    public static final class AutoBeaconMeteor extends BridgedMeteorModule {
        public AutoBeaconMeteor(Module core) { super(CATEGORY, core); }

        @Override
        public String getInfoString() {
            return ((AutoBeacon) core).getInfoString();
        }
    }

    public static final class ChatHighlightMeteor extends BridgedMeteorModule {
        public ChatHighlightMeteor(Module core) { super(CATEGORY, core); }
    }

    public static final class AutoShootMeteor extends BridgedMeteorModule {
        public AutoShootMeteor(Module core) { super(CATEGORY, core); }
        @Override public String getInfoString() { return ((AutoShoot) core).infoString(); }
    }

    public static final class FeetLickerMeteor extends BridgedMeteorModule {
        public FeetLickerMeteor(Module core) { super(CATEGORY, core); }
    }

    public static final class CustomCapesMeteor extends BridgedMeteorModule {
        public CustomCapesMeteor(Module core) { super(CATEGORY, core); }

        @Override
        public meteordevelopment.meteorclient.gui.widgets.WWidget getWidget(meteordevelopment.meteorclient.gui.GuiTheme theme) {
            var capes = (CustomCapes) core;
            var panel = theme.verticalList();
            panel.add(theme.button("Open Cape Editor")).expandX().widget().action = capes::edit;
            panel.add(theme.horizontalSeparator("Relay Information")).expandX();
            var labels = new WLabel[CustomCapes.RELAY_FIELDS.size()];
            var table = panel.add(new WTable() {
                private java.util.List<String> previous;

                @Override
                public boolean render(GuiRenderer renderer, double x, double y, double delta) {
                    var values = capes.relayInfo();
                    if (values != previous) {
                        for (int i = 0; i < labels.length; i++) {
                            if (previous == null || !previous.get(i).equals(values.get(i))) labels[i].set(values.get(i));
                        }
                        previous = values;
                    }
                    return super.render(renderer, x, y, delta);
                }
            }).expandX().widget();
            for (int i = 0; i < labels.length; i++) {
                table.add(theme.label(CustomCapes.RELAY_FIELDS.get(i)));
                labels[i] = table.add(theme.label(capes.relayInfo().get(i))).widget();
                table.row();
            }
            var actions = panel.add(theme.horizontalList()).expandX().widget();
            actions.add(theme.button("Reconnect")).expandX().widget().action = capes::reconnect;
            actions.add(theme.button("Clear Cache")).expandX().widget().action = capes::clearCache;
            return panel;
        }
    }

    public static final class CactusNoHurtMeteor extends BridgedMeteorModule {
        public CactusNoHurtMeteor(Module core) {
            super(CATEGORY, core);
            settings.getDefaultGroup().add(new meteordevelopment.meteorclient.settings.BoolSetting.Builder()
                    .name("e")
                    .description("Meteor dosent like modules without a config so it crashed for some people, so here we go with a config that does absolutely nothing.")
                    .defaultValue(false)
                    .build());
        }
    }
}
