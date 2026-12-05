package com.Plumbiller.publicaddon.ui.studio.tools.edit;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class ClearGridTool implements StudioTool {
    @Override public String id() { return "edit_clear_grid"; }
    @Override public String label() { return "Clear Grid"; }
    @Override public String hint() { return "Clear all cells from the grid"; }
    @Override public int order() { return 40; }
    @Override public void execute(StudioContext ctx) { ctx.canvas().clearGrid(); }
}
