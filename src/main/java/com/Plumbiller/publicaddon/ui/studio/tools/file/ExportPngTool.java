package com.Plumbiller.publicaddon.ui.studio.tools.file;

import com.Plumbiller.publicaddon.ui.studio.tools.StudioContext;
import com.Plumbiller.publicaddon.ui.studio.tools.StudioTool;

public class ExportPngTool implements StudioTool {
    @Override public String id() { return "file_export_png"; }
    @Override public String label() { return "Export as PNG"; }
    @Override public String hint() { return "Export stitched 128*N x 128*M PNG"; }
    @Override public int order() { return 30; }
    @Override public void execute(StudioContext ctx) { ctx.openExportPngModal(); }
}
