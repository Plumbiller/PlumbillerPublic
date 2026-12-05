package com.Plumbiller.publicaddon.ui.studio.tools.file;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class RefreshCatalogTool implements StudioTool {
    @Override public String id() { return "file_refresh"; }
    @Override public String label() { return "Refresh Catalog"; }
    @Override public String hint() { return "Rescan world, inventory, item frames, and disk caches"; }
    @Override public int order() { return 60; }
    @Override public void execute(StudioContext ctx) {
        ctx.refreshCatalog();
        ctx.showToast("Refreshing world & cache catalog...");
    }
}
