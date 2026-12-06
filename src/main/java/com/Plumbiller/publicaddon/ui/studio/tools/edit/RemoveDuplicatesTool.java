package com.Plumbiller.publicaddon.ui.studio.tools.edit;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class RemoveDuplicatesTool implements StudioTool {
    @Override public String id() { return "edit_remove_duplicates"; }
    @Override public String label() { return "Remove Duplicates"; }
    @Override public String hint() { return "Clear duplicate map UUIDs from the grid, keeping first occurrence"; }
    @Override public int order() { return 95; }
    @Override public boolean isEnabled(StudioContext ctx) { return ctx.canvas().countFilled() > 0; }
    @Override public void execute(StudioContext ctx) {
        int removed = ctx.canvas().removeDuplicateCells();
        ctx.showToast(removed > 0 ? "Removed " + removed + " duplicate cell(s)"
                : "No duplicate maps found on the grid");
    }
}
