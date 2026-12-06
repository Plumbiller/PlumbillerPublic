package com.Plumbiller.publicaddon.ui.studio.tools.world;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class PlaceCanvasTool implements StudioTool {
    @Override public String id() { return "world_place_canvas"; }
    @Override public String label() { return "Place Canvas"; }
    @Override public String hint() { return "Place item frames at Corner 1 & Corner 2 to auto-fill the canvas with item frames"; }
    @Override public int order() { return 20; }
    @Override public boolean isActive(StudioContext ctx) { return ctx.isCanvasPlacerActive(); }
    @Override public void execute(StudioContext ctx) { ctx.toggleCanvasPlacer(); }
}
