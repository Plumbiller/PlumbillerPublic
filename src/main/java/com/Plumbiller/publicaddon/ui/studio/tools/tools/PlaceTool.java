package com.Plumbiller.publicaddon.ui.studio.tools.tools;

import com.Plumbiller.publicaddon.ui.studio.CanvasViewport.Tool;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class PlaceTool implements StudioTool {
    @Override public String id() { return "tool_place"; }
    @Override public String label() { return Tool.PLACE.label; }
    @Override public String hint() { return Tool.PLACE.label + " (" + Tool.PLACE.shortcut + "): " + Tool.PLACE.description; }
    @Override public int order() { return 10; }
    @Override public boolean isActive(StudioContext ctx) { return ctx.currentTool() == Tool.PLACE; }
    @Override public void execute(StudioContext ctx) { ctx.setTool(Tool.PLACE); }
}
