package com.Plumbiller.publicaddon.ui.studio.tools.tools;

import com.Plumbiller.publicaddon.ui.studio.CanvasViewport.Tool;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class ClearCellTool implements StudioTool {
    @Override public String id() { return "tool_clear_cell"; }
    @Override public String label() { return "Clear Cell"; }
    @Override public String hint() { return "Clear Cell (" + Tool.CLEAR.shortcut + "): " + Tool.CLEAR.description; }
    @Override public int order() { return 60; }
    @Override public boolean isActive(StudioContext ctx) { return ctx.currentTool() == Tool.CLEAR; }
    @Override public void execute(StudioContext ctx) { ctx.setTool(Tool.CLEAR); }
}
