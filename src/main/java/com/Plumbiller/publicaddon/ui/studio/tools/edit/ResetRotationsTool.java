package com.Plumbiller.publicaddon.ui.studio.tools.edit;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class ResetRotationsTool implements StudioTool {
    @Override public String id() { return "edit_reset_rotations"; }
    @Override public String label() { return "Reset All Rotations"; }
    @Override public String hint() { return "Reset every map tile in the grid back to 0° rotation"; }
    @Override public int order() { return 68; }
    @Override public boolean isEnabled(StudioContext ctx) { return ctx.canvas().countFilled() > 0; }
    @Override public void execute(StudioContext ctx) {
        int changed = ctx.canvas().resetAllRotations();
        ctx.showToast(changed > 0 ? "Reset rotation on " + changed + " tile(s) to 0°"
                : "All tiles are already at 0°");
    }
}
