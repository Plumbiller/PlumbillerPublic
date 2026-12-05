package com.Plumbiller.publicaddon.ui.studio.tools.view;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class SeamsTool implements StudioTool {
    @Override public String id() { return "view_seams"; }
    @Override public String label() { return "Seams"; }
    @Override public String hint() { return "Highlight pixel seam continuity between neighbors"; }
    @Override public int order() { return 30; }
    @Override public boolean isActive(StudioContext ctx) { return ctx.canvas().showSeams; }
    @Override public void execute(StudioContext ctx) { ctx.canvas().showSeams = !ctx.canvas().showSeams; }
}
