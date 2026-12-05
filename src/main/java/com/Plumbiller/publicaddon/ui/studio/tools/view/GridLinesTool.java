package com.Plumbiller.publicaddon.ui.studio.tools.view;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class GridLinesTool implements StudioTool {
    @Override public String id() { return "view_grid"; }
    @Override public String label() { return "Grid Lines"; }
    @Override public String hint() { return "Toggle cell grid lines"; }
    @Override public int order() { return 10; }
    @Override public boolean isActive(StudioContext ctx) { return ctx.canvas().showGridLines; }
    @Override public void execute(StudioContext ctx) { ctx.canvas().showGridLines = !ctx.canvas().showGridLines; }
}
