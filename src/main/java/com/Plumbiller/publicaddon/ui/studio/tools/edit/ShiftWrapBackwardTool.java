package com.Plumbiller.publicaddon.ui.studio.tools.edit;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class ShiftWrapBackwardTool implements StudioTool {
    @Override public String id() { return "edit_shift_wrap_back"; }
    @Override public String label() { return "Shift Cells -1 (Wrap)"; }
    @Override public String hint() { return "Shift all grid cells backward by 1 slot (wraps first to last)"; }
    @Override public int order() { return 86; }
    @Override public boolean isEnabled(StudioContext ctx) { return ctx.canvas().countFilled() > 0; }
    @Override public void execute(StudioContext ctx) {
        ctx.canvas().shiftGridLinear(-1);
        ctx.showToast("Shifted all cells -1 (wrap)");
    }
}
