package com.Plumbiller.publicaddon.ui.studio.tools.world;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class AutoRenameTool implements StudioTool {
    @Override public String id() { return "world_auto_rename"; }
    @Override public String label() { return "AutoRename"; }
    @Override public String hint() { return "Rename maps on the grid using the nearest anvil"; }
    @Override public int order() { return 45; }
    @Override public void execute(StudioContext ctx) { ctx.openAutoRenameModal(); }
}
