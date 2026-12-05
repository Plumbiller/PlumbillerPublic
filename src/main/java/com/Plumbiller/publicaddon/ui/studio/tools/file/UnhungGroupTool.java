package com.Plumbiller.publicaddon.ui.studio.tools.file;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class UnhungGroupTool implements StudioTool {
    @Override public String id() { return "file_unhung_group"; }
    @Override public String label() { return "Create Group of Unhung Maps"; }
    @Override public String hint() { return "Create/activate a group containing only canvas maps not yet hung nearby"; }
    @Override public int order() { return 50; }
    @Override public void execute(StudioContext ctx) { ctx.createGroupOfUnhungCanvasMaps(); }
}
