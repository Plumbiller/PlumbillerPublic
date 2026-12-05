package com.Plumbiller.publicaddon.ui.studio.tools.edit;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class TrimBordersTool implements StudioTool {
    @Override public String id() { return "edit_trim"; }
    @Override public String label() { return "Trim Borders"; }
    @Override public String hint() { return "Trim empty outer rows/columns"; }
    @Override public int order() { return 30; }
    @Override public void execute(StudioContext ctx) { ctx.canvas().trimEmptyBorders(); }
}
