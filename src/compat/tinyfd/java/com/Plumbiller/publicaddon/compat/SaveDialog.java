package com.Plumbiller.publicaddon.compat;

import java.util.function.Consumer;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

public final class SaveDialog {
    public static void show(String name, Consumer<String> done) {
        try (var stack = MemoryStack.stackPush()) {
            var filter = stack.pointers(stack.UTF8("*.pixels"));
            done.accept(TinyFileDialogs.tinyfd_saveFileDialog("Export cape", name, filter, "Cape and elytra"));
        }
    }
}
