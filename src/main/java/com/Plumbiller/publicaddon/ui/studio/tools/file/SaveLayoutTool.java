package com.Plumbiller.publicaddon.ui.studio.tools.file;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class SaveLayoutTool implements StudioTool {
    @Override public String id() { return "file_save"; }
    @Override public String label() { return "Save Layout"; }
    @Override public String hint() { return "Save NxM canvas layout to disk (.json)"; }
    @Override public int order() { return 10; }
    @Override public void execute(StudioContext ctx) { ctx.openSaveLayoutModal(); }
}
