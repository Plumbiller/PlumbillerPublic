package com.Plumbiller.publicaddon.ui.studio.tools.world;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class TogglePlacerTool implements StudioTool {
    @Override public String id() { return "world_toggle_placer"; }
    @Override public String label() { return "Arm / Disarm Placer"; }
    @Override public String hint() { return "Arm this NxM layout as a Studio Blueprint for MapPlacementManager"; }
    @Override public int order() { return 10; }
    @Override public boolean isActive(StudioContext ctx) { return ctx.isPlacerArmed(); }
    @Override public void execute(StudioContext ctx) { ctx.toggleWorldPlacer(); }
}
