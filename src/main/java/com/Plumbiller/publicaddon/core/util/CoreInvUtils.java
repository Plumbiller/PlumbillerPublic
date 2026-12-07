package com.Plumbiller.publicaddon.core.util;

import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import net.minecraft.client.Minecraft;

public final class CoreInvUtils {
    private static int previousSlot = -1;

    private CoreInvUtils() {
    }

    public static boolean swap(int slot, boolean swapBack) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || slot < 0 || slot > 8)
            return false;
        int current = MultiVersionCompat.getSelectedSlot(mc.player.getInventory());
        if (swapBack && previousSlot == -1) {
            previousSlot = current;
        } else if (!swapBack) {
            previousSlot = -1;
        }
        MultiVersionCompat.setSelectedSlot(mc.player.getInventory(), slot);
        return true;
    }

    public static boolean swapBack() {
        Minecraft mc = Minecraft.getInstance();
        if (previousSlot == -1 || mc == null || mc.player == null)
            return false;
        int slot = previousSlot;
        previousSlot = -1;
        MultiVersionCompat.setSelectedSlot(mc.player.getInventory(), slot);
        return true;
    }
}
