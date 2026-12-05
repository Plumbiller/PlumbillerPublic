package com.Plumbiller.publicaddon.ui.studio.tools.view;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class ReadinessTool implements StudioTool {
    @Override public String id() { return "view_ready"; }
    @Override public String label() { return "Readiness"; }
    @Override public String hint() { return "Show Inventory/Shulker/EC/Hung badges"; }
    @Override public int order() { return 40; }
    @Override public boolean isActive(StudioContext ctx) { return ctx.canvas().showReadiness; }
    @Override public void execute(StudioContext ctx) { ctx.canvas().showReadiness = !ctx.canvas().showReadiness; }
}
