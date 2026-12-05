package com.Plumbiller.publicaddon.ui.studio.tools.file;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class CreateGroupTool implements StudioTool {
    @Override public String id() { return "file_create_group"; }
    @Override public String label() { return "Create Group from Selection"; }
    @Override public String hint() { return "Create a .group file from canvas or browser selection"; }
    @Override public int order() { return 40; }
    @Override public void execute(StudioContext ctx) { ctx.openCreateGroupModal(); }
}
