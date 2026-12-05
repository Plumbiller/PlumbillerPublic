package com.Plumbiller.publicaddon.ui.studio.tools.layout;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class FitViewportTool implements StudioTool {
    @Override public String id() { return "layout_fit"; }
    @Override public String label() { return "Fit Viewport"; }
    @Override public String hint() { return "Fit NxM canvas in viewport (0)"; }
    @Override public int order() { return 30; }
    @Override public void execute(StudioContext ctx) { ctx.canvas().fitToViewport(); }
}
