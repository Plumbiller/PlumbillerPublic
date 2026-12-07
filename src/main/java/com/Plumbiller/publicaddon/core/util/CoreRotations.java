package com.Plumbiller.publicaddon.core.util;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public final class CoreRotations {
    private CoreRotations() {
    }

    public static double getYaw(BlockPos pos) {
        return getYaw(Vec3.atCenterOf(pos));
    }

    public static double getYaw(Vec3 target) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null)
            return 0.0;
        Vec3 eye = mc.player.getEyePosition();
        double dx = target.x - eye.x;
        double dz = target.z - eye.z;
        return Mth.wrapDegrees(Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
    }

    public static double getPitch(BlockPos pos) {
        return getPitch(Vec3.atCenterOf(pos));
    }

    public static double getPitch(Vec3 target) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null)
            return 0.0;
        Vec3 eye = mc.player.getEyePosition();
        double dx = target.x - eye.x;
        double dy = target.y - eye.y;
        double dz = target.z - eye.z;
        double dist = Math.sqrt(dx * dx + dz * dz);
        return Mth.clamp(-Math.toDegrees(Math.atan2(dy, dist)), -90.0, 90.0);
    }

    public static void rotate(double yaw, double pitch, Runnable action) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null && mc.player.connection != null) {
            mc.player.connection.send(new ServerboundMovePlayerPacket.Rot(
                    (float) yaw, (float) pitch, mc.player.onGround(), mc.player.horizontalCollision));
        }
        if (action != null) {
            action.run();
        }
    }
}
