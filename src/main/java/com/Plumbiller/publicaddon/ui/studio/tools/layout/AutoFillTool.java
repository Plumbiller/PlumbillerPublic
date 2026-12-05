package com.Plumbiller.publicaddon.ui.studio.tools.layout;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class AutoFillTool implements StudioTool {
    @Override public String id() { return "layout_auto_fill"; }
    @Override public String label() { return "Auto-Fill"; }
    @Override public String hint() { return "Calculate NxM dimensions & layout by pixel continuity (A)"; }
    @Override public int order() { return 10; }
    @Override public void execute(StudioContext ctx) { ctx.runAutoArrange(); }
}
