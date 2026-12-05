package com.Plumbiller.publicaddon.ui.studio.tools.view;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class LabelsTool implements StudioTool {
    @Override public String id() { return "view_labels"; }
    @Override public String label() { return "Labels"; }
    @Override public String hint() { return "Toggle coordinates and tile names"; }
    @Override public int order() { return 20; }
    @Override public boolean isActive(StudioContext ctx) { return ctx.canvas().showLabels; }
    @Override public void execute(StudioContext ctx) { ctx.canvas().showLabels = !ctx.canvas().showLabels; }
}
