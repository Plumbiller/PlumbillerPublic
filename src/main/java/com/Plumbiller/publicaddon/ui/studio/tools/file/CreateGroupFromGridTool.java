package com.Plumbiller.publicaddon.ui.studio.tools.file;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class CreateGroupFromGridTool implements StudioTool {
    @Override public String id() { return "file_create_group_grid"; }
    @Override public String label() { return "Create Group from Grid"; }
    @Override public String hint() { return "Create a .group from the current canvas grid and save its WxH layout"; }
    @Override public int order() { return 35; }
    @Override public boolean isEnabled(StudioContext ctx) { return ctx.canvas().countFilled() > 0; }
    @Override public void execute(StudioContext ctx) { ctx.openCreateGroupFromGridModal(); }
}
