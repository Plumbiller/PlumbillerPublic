package com.Plumbiller.publicaddon.ui.studio.tools.edit;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class RedoTool implements StudioTool {
    @Override public String id() { return "edit_redo"; }
    @Override public String label() { return "Redo"; }
    @Override public String hint() { return "Redo (Ctrl+Y)"; }
    @Override public int order() { return 20; }
    @Override public boolean isEnabled(StudioContext ctx) { return ctx.canvas().getHistory().canRedo(); }
    @Override public void execute(StudioContext ctx) { ctx.canvas().redo(); }
}
