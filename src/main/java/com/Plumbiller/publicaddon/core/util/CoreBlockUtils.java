package com.Plumbiller.publicaddon.core.util;

import com.Plumbiller.publicaddon.compat.VersionCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;

public final class CoreBlockUtils {
    private CoreBlockUtils() {
    }

    public static boolean breakBlock(BlockPos pos, boolean swing) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.gameMode == null || pos == null)
            return false;
        boolean ok = mc.gameMode.continueDestroyBlock(pos, Direction.UP);
        if (swing) {
            VersionCompat.swingHand(mc.player, InteractionHand.MAIN_HAND);
        }
        return ok;
    }
}
