package com.Plumbiller.publicaddon.ui.studio.tools.world;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class UnhangTool implements StudioTool {
    @Override public String id() { return "world_unhang"; }
    @Override public String label() { return "Unhang"; }
    @Override public String hint() { return "Select Corner 1 & Corner 2 on item frames to auto-unhang all maparts inside"; }
    @Override public int order() { return 30; }
    @Override public boolean isActive(StudioContext ctx) { return ctx.isWorldUnhangActive(); }
    @Override public void execute(StudioContext ctx) { ctx.toggleWorldUnhang(); }
}
