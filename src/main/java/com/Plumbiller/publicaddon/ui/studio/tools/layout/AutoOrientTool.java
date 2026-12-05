package com.Plumbiller.publicaddon.ui.studio.tools.layout;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class AutoOrientTool implements StudioTool {
    @Override public String id() { return "layout_auto_orient"; }
    @Override public String label() { return "Auto-Orient"; }
    @Override public String hint() { return "Auto-rotate tiles on canvas to maximize edge continuity"; }
    @Override public int order() { return 20; }
    @Override public void execute(StudioContext ctx) { ctx.runAutoOrient(); }
}
