package com.Plumbiller.publicaddon.ui.studio.tools;

import com.Plumbiller.publicaddon.ui.studio.CanvasViewport;
import com.Plumbiller.publicaddon.ui.studio.CanvasViewport.Tool;

/**
 * Execution context passed to {@link StudioTool} implementations.
 */
public interface StudioContext {
    CanvasViewport canvas();

    Tool currentTool();

    void setTool(Tool tool);

    void runAutoArrange();

    void runAutoOrient();

    void refreshCatalog();

    void openCreateGroupModal();

    void createGroupOfUnhungCanvasMaps();

    void openSaveLayoutModal();

    void openLoadLayoutModal();

    void openExportPngModal();

    boolean isPlacerArmed();

    void toggleWorldPlacer();

    void showToast(String message);
}
