package com.Plumbiller.publicaddon.ui.studio.tools.tools;

import com.Plumbiller.publicaddon.ui.studio.CanvasViewport.Tool;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class RotateTool implements StudioTool {
    @Override public String id() { return "tool_rotate"; }
    @Override public String label() { return Tool.ROTATE.label; }
    @Override public String hint() { return Tool.ROTATE.label + " (" + Tool.ROTATE.shortcut + "): " + Tool.ROTATE.description; }
    @Override public int order() { return 70; }
    @Override public boolean isActive(StudioContext ctx) { return ctx.currentTool() == Tool.ROTATE; }
    @Override public void execute(StudioContext ctx) { ctx.setTool(Tool.ROTATE); }
}
