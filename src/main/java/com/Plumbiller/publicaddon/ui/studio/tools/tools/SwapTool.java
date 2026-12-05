package com.Plumbiller.publicaddon.ui.studio.tools.tools;

import com.Plumbiller.publicaddon.ui.studio.CanvasViewport.Tool;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class SwapTool implements StudioTool {
    @Override public String id() { return "tool_swap"; }
    @Override public String label() { return Tool.SWAP.label; }
    @Override public String hint() { return Tool.SWAP.label + " (" + Tool.SWAP.shortcut + "): " + Tool.SWAP.description; }
    @Override public int order() { return 40; }
    @Override public boolean isActive(StudioContext ctx) { return ctx.currentTool() == Tool.SWAP; }
    @Override public void execute(StudioContext ctx) { ctx.setTool(Tool.SWAP); }
}
