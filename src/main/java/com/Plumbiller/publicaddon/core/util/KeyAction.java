package com.Plumbiller.publicaddon.core.util;

public enum KeyAction {
    Press,
    Repeat,
    Release;

    private static final int GLFW_PRESS = 1;
    private static final int GLFW_REPEAT = 2;

    public static KeyAction get(int action) {
        if (action == GLFW_PRESS)
            return Press;
        if (action == GLFW_REPEAT)
            return Repeat;
        return Release;
    }
}
