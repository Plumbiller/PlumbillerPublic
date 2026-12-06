package com.Plumbiller.publicaddon.ui.studio.tools.world;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class BreakCanvasTool implements StudioTool {
    @Override public String id() { return "world_break_canvas"; }
    @Override public String label() { return "Break Canvas"; }
    @Override public String hint() { return "Select Corner 1 & Corner 2 to break empty item frames inside"; }
    @Override public int order() { return 40; }
    @Override public boolean isActive(StudioContext ctx) { return ctx.isBreakCanvasActive(); }
    @Override public void execute(StudioContext ctx) { ctx.toggleBreakCanvas(); }
}
