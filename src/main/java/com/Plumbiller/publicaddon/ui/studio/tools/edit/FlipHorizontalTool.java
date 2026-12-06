package com.Plumbiller.publicaddon.ui.studio.tools.edit;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class FlipHorizontalTool implements StudioTool {
    @Override public String id() { return "edit_flip_horizontal"; }
    @Override public String label() { return "Flip Horizontally"; }
    @Override public String hint() { return "Mirror grid columns left-to-right"; }
    @Override public int order() { return 80; }
    @Override public boolean isEnabled(StudioContext ctx) { return ctx.canvas().countFilled() > 0; }
    @Override public void execute(StudioContext ctx) {
        ctx.canvas().flipGrid(false);
        ctx.showToast("Flipped grid horizontally");
    }
}
