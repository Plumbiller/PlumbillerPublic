package com.Plumbiller.publicaddon.ui.studio.tools.view;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class OrderNumbersTool implements StudioTool {
    @Override public String id() { return "view_order"; }
    @Override public String label() { return "Order Numbers"; }
    @Override public String hint() { return "Show 1..N*M placement sequence numbers"; }
    @Override public int order() { return 50; }
    @Override public boolean isActive(StudioContext ctx) { return ctx.canvas().showOrder; }
    @Override public void execute(StudioContext ctx) { ctx.canvas().showOrder = !ctx.canvas().showOrder; }
}
