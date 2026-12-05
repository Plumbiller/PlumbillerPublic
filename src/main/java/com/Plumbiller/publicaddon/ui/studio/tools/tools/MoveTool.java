package com.Plumbiller.publicaddon.ui.studio.tools.tools;

import com.Plumbiller.publicaddon.ui.studio.CanvasViewport.Tool;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class MoveTool implements StudioTool {
    @Override public String id() { return "tool_move"; }
    @Override public String label() { return Tool.MOVE.label; }
    @Override public String hint() { return Tool.MOVE.label + " (" + Tool.MOVE.shortcut + "): " + Tool.MOVE.description; }
    @Override public int order() { return 30; }
    @Override public boolean isActive(StudioContext ctx) { return ctx.currentTool() == Tool.MOVE; }
    @Override public void execute(StudioContext ctx) { ctx.setTool(Tool.MOVE); }
}
