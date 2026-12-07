package com.Plumbiller.publicaddon.core.hud;

import com.Plumbiller.publicaddon.compat.CompatGraphics;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.Minecraft;

public final class Hud implements Iterable<HudElement> {
    private static final Hud INSTANCE = new Hud();

    private final List<HudElementInfo<?>> infos = new ArrayList<>();
    private final List<HudElement> elements = new ArrayList<>();

    private Hud() {
    }

    public static Hud get() {
        return INSTANCE;
    }

    public void register(HudElementInfo<?> info) {
        if (info != null && !infos.contains(info)) {
            infos.add(info);
        }
    }

    public <T extends HudElement> T add(HudElementInfo<T> info, int x, int y, XAnchor xAnchor, YAnchor yAnchor) {
        T el = info.create();
        el.x = x;
        el.y = y;
        elements.add(el);
        return el;
    }

    public void renderAll(CompatGraphics graphics) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || MultiVersionCompat.isHudHidden(mc) || mc.level == null || mc.player == null)
            return;
        HudRenderer renderer = new HudRenderer(graphics);
        for (HudElement el : elements) {
            if (el.active) {
                el.render(renderer);
            }
        }
    }

    @Override
    public Iterator<HudElement> iterator() {
        return elements.iterator();
    }
}
