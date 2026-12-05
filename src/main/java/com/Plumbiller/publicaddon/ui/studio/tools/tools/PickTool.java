package com.Plumbiller.publicaddon.ui.studio.tools.tools;

import com.Plumbiller.publicaddon.ui.studio.CanvasViewport.Tool;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class PickTool implements StudioTool {
    @Override public String id() { return "tool_pick"; }
    @Override public String label() { return Tool.PICK.label; }
    @Override public String hint() { return Tool.PICK.label + " (" + Tool.PICK.shortcut + "): " + Tool.PICK.description; }
    @Override public int order() { return 50; }
    @Override public boolean isActive(StudioContext ctx) { return ctx.currentTool() == Tool.PICK; }
    @Override public void execute(StudioContext ctx) { ctx.setTool(Tool.PICK); }
}
