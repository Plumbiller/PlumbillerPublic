package com.Plumbiller.publicaddon.modules;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.core.settings.BoolSetting;
import com.Plumbiller.publicaddon.core.settings.Setting;
import com.Plumbiller.publicaddon.core.systems.Module;

public final class Naked extends Module {
    private final Setting<Boolean> self = settings.getDefaultGroup().add(new BoolSetting.Builder()
            .name("self").description("Apply the overrides to your skin too.").defaultValue(false).build());

    public Naked() {
        super(Main.CATEGORY, "Naked", "Hides player armor to make them naked.");
    }

    public boolean affects(int playerId, int selfId) {
        return isActive() && (self.get() || playerId != selfId);
    }
}
