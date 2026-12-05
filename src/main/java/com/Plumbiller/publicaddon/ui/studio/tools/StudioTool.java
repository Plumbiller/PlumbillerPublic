package com.Plumbiller.publicaddon.ui.studio.tools;

/**
 * A single modular tool or action discovered from a subfolder under
 * {@code com.Plumbiller.publicaddon.ui.studio.tools.<category>}.
 */
public interface StudioTool {
    String id();

    String label();

    String hint();

    default int order() {
        return 100;
    }

    default boolean isActive(StudioContext ctx) {
        return false;
    }

    default boolean isEnabled(StudioContext ctx) {
        return true;
    }

    default boolean isAccent(StudioContext ctx) {
        return false;
    }

    void execute(StudioContext ctx);
}
