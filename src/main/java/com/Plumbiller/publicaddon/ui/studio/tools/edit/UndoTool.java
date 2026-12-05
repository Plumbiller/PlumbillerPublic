package com.Plumbiller.publicaddon.ui.studio.tools.edit;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class UndoTool implements StudioTool {
    @Override public String id() { return "edit_undo"; }
    @Override public String label() { return "Undo"; }
    @Override public String hint() { return "Undo (Ctrl+Z)"; }
    @Override public int order() { return 10; }
    @Override public boolean isEnabled(StudioContext ctx) { return ctx.canvas().getHistory().canUndo(); }
    @Override public void execute(StudioContext ctx) { ctx.canvas().undo(); }
}
