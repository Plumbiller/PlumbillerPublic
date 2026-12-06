package com.Plumbiller.publicaddon.ui.studio.tools.edit;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class RotateGridCWTool implements StudioTool {
    @Override public String id() { return "edit_rotate_grid_cw"; }
    @Override public String label() { return "Rotate Grid 90° CW"; }
    @Override public String hint() { return "Rotate the entire mapart layout and all tiles 90° clockwise"; }
    @Override public int order() { return 65; }
    @Override public boolean isEnabled(StudioContext ctx) { return ctx.canvas().countFilled() > 0; }
    @Override public void execute(StudioContext ctx) {
        ctx.canvas().rotateGridCW();
        ctx.showToast("Rotated entire grid 90° CW (" + ctx.canvas().gridW + "x" + ctx.canvas().gridH + ")");
    }
}
