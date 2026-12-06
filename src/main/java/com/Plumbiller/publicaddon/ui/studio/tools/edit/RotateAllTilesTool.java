package com.Plumbiller.publicaddon.ui.studio.tools.edit;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class RotateAllTilesTool implements StudioTool {
    @Override public String id() { return "edit_rotate_all"; }
    @Override public String label() { return "Rotate All 90°"; }
    @Override public String hint() { return "Rotate every map in the grid 90° clockwise in place"; }
    @Override public int order() { return 60; }
    @Override public boolean isEnabled(StudioContext ctx) { return ctx.canvas().countFilled() > 0; }
    @Override public void execute(StudioContext ctx) {
        ctx.canvas().rotateAllTiles(1);
        ctx.showToast("Rotated all maps 90° clockwise");
    }
}
