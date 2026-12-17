package com.Plumbiller.publicaddon.modules;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.core.settings.EnumSetting;
import com.Plumbiller.publicaddon.core.settings.BoolSetting;
import com.Plumbiller.publicaddon.core.settings.Setting;
import com.Plumbiller.publicaddon.core.settings.SettingGroup;
import com.Plumbiller.publicaddon.core.systems.Module;
import net.minecraft.world.entity.player.PlayerModelPart;

public final class AntiSkinFlicker extends Module {
    public enum Mode {
        ON, OFF, DEFAULT;

        @Override
        public String toString() {
            return switch (this) {
                case ON -> "On";
                case OFF -> "Off";
                case DEFAULT -> "Default";
            };
        }
    }

    private final SettingGroup parts = settings.createGroup("Parts");
    private final Setting<Boolean> self = settings.getDefaultGroup().add(new BoolSetting.Builder()
            .name("self").description("Apply the overrides to your skin too.").defaultValue(false).build());
    private final Setting<Mode> hat = add("hat", "Hat layer", Mode.DEFAULT);
    private final Setting<Mode> jacket = add("jacket", "Body layer", Mode.DEFAULT);
    private final Setting<Mode> leftSleeve = add("left-sleeve", "Left arm layer", Mode.DEFAULT);
    private final Setting<Mode> rightSleeve = add("right-sleeve", "Right arm layer", Mode.DEFAULT);
    private final Setting<Mode> leftPants = add("left-pants", "Left leg layer", Mode.DEFAULT);
    private final Setting<Mode> rightPants = add("right-pants", "Right leg layer", Mode.DEFAULT);
    private final Setting<Mode> cape = add("cape", "Cape layer", Mode.DEFAULT);

    public AntiSkinFlicker() {
        super(Main.CATEGORY, "anti-skin-flicker",
                "Override the other player's selected 3d skin layers to prevent flickering. Made by _SYSTUMMM");
    }

    private Setting<Mode> add(String name, String description, Mode defaultValue) {
        return parts.add(new EnumSetting.Builder<Mode>()
                .name(name).description(description).defaultValue(defaultValue).build());
    }

    public boolean override(PlayerModelPart part, boolean original) {
        if (!isActive())
            return original;
        Mode mode = switch (part) {
            case HAT -> hat.get();
            case JACKET -> jacket.get();
            case LEFT_SLEEVE -> leftSleeve.get();
            case RIGHT_SLEEVE -> rightSleeve.get();
            case LEFT_PANTS_LEG -> leftPants.get();
            case RIGHT_PANTS_LEG -> rightPants.get();
            case CAPE -> cape.get();
        };
        return switch (mode) {
            case ON -> true;
            case OFF -> false;
            case DEFAULT -> original;
        };
    }

    public boolean affectsSelf() {
        return self.get();
    }
}
