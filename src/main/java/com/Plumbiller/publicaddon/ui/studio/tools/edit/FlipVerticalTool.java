package com.Plumbiller.publicaddon.ui.studio.tools.edit;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class FlipVerticalTool implements StudioTool {
    @Override public String id() { return "edit_flip_vertical"; }
    @Override public String label() { return "Flip Vertically"; }
    @Override public String hint() { return "Mirror grid rows top-to-bottom"; }
    @Override public int order() { return 70; }
    @Override public boolean isEnabled(StudioContext ctx) { return ctx.canvas().countFilled() > 0; }
    @Override public void execute(StudioContext ctx) {
        ctx.canvas().flipGrid(true);
        ctx.showToast("Flipped grid vertically");
    }
}
