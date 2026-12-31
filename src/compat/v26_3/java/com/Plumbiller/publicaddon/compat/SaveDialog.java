package com.Plumbiller.publicaddon.compat;

import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import org.lwjgl.sdl.SDLDialog;
import org.lwjgl.sdl.SDL_DialogFileCallback;
import org.lwjgl.system.MemoryUtil;

public final class SaveDialog {
    private static Consumer<String> pending;
    private static final SDL_DialogFileCallback CALLBACK = SDL_DialogFileCallback.create((data, files, filter) -> {
        long first = files == 0 ? 0 : MemoryUtil.memGetAddress(files);
        String path = files == 0 ? "" : first == 0 ? null : MemoryUtil.memUTF8(first);
        Minecraft.getInstance().execute(() -> {
            var done = pending;
            pending = null;
            done.accept(path);
        });
    });

    public static void show(String name, Consumer<String> done) {
        if (pending != null) return;
        pending = done;
        SDLDialog.SDL_ShowSaveFileDialog(CALLBACK, 0, Minecraft.getInstance().getWindow().handle(), null, name);
    }
}
