package com.Plumbiller.publicaddon.ui.studio.tools.edit;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class TransposeTool implements StudioTool {
    @Override public String id() { return "edit_transpose"; }
    @Override public String label() { return "Transpose"; }
    @Override public String hint() { return "Transpose grid dimensions and cells (swap rows & columns)"; }
    @Override public int order() { return 50; }
    @Override public boolean isEnabled(StudioContext ctx) { return ctx.canvas().countFilled() > 0; }
    @Override public void execute(StudioContext ctx) {
        ctx.canvas().transposeGrid();
        ctx.showToast("Transposed grid to " + ctx.canvas().gridW + "x" + ctx.canvas().gridH);
    }
}
