package com.Plumbiller.publicaddon.ui.studio.tools.world;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class CheckMissingTool implements StudioTool {
    @Override public String id() { return "world_check_missing"; }
    @Override public String label() { return "Check Missing Pieces"; }
    @Override public String hint() { return "Highlight which grid tiles are missing from nearby walls or your inventory/bundles"; }
    @Override public int order() { return 50; }
    @Override public boolean isEnabled(StudioContext ctx) { return ctx.canvas().countFilled() > 0; }
    @Override public void execute(StudioContext ctx) { ctx.checkMissingPieces(); }
}
