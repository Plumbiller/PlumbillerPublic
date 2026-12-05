package com.Plumbiller.publicaddon.ui.studio.tools.view;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class ClearDiffTool implements StudioTool {
    @Override public String id() { return "view_clear_diff"; }
    @Override public String label() { return "Exit Wall Diff"; }
    @Override public String hint() { return "Exit World Wall Diff overlay"; }
    @Override public int order() { return 60; }
    @Override public boolean isActive(StudioContext ctx) { return ctx.canvas().getDiffWall() != null; }
    @Override public boolean isEnabled(StudioContext ctx) { return ctx.canvas().getDiffWall() != null; }
    @Override public void execute(StudioContext ctx) { ctx.canvas().setDiffWall(null); }
}
