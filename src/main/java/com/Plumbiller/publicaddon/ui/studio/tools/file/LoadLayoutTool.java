package com.Plumbiller.publicaddon.ui.studio.tools.file;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class LoadLayoutTool implements StudioTool {
    @Override public String id() { return "file_load"; }
    @Override public String label() { return "Load Layout"; }
    @Override public String hint() { return "Load a saved NxM canvas layout"; }
    @Override public int order() { return 20; }
    @Override public void execute(StudioContext ctx) { ctx.openLoadLayoutModal(); }
}
