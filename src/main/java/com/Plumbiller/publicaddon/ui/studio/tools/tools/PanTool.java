package com.Plumbiller.publicaddon.ui.studio.tools.tools;

import com.Plumbiller.publicaddon.ui.studio.CanvasViewport.Tool;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class PanTool implements StudioTool {
    @Override public String id() { return "tool_pan"; }
    @Override public String label() { return Tool.PAN.label; }
    @Override public String hint() { return Tool.PAN.label + " (" + Tool.PAN.shortcut + "): " + Tool.PAN.description; }
    @Override public int order() { return 20; }
    @Override public boolean isActive(StudioContext ctx) { return ctx.currentTool() == Tool.PAN; }
    @Override public void execute(StudioContext ctx) { ctx.setTool(Tool.PAN); }
}
