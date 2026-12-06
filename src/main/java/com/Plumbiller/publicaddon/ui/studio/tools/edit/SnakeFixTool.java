package com.Plumbiller.publicaddon.ui.studio.tools.edit;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class SnakeFixTool implements StudioTool {
    @Override public String id() { return "edit_snake_fix"; }
    @Override public String label() { return "Snake / Zig-Zag Fix"; }
    @Override public String hint() { return "Reverse every odd row (for serpentine-numbered maparts)"; }
    @Override public int order() { return 90; }
    @Override public boolean isEnabled(StudioContext ctx) {
        return ctx.canvas().gridH >= 2 && ctx.canvas().gridW >= 2 && ctx.canvas().countFilled() > 0;
    }
    @Override public void execute(StudioContext ctx) {
        ctx.canvas().reverseOddRows();
        ctx.showToast("Reversed odd rows (snake/zig-zag fix)");
    }
}
