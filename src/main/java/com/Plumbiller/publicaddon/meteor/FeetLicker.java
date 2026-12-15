package com.Plumbiller.publicaddon.meteor;

import meteordevelopment.meteorclient.events.entity.player.PlayerMoveEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.mixininterface.IVec3d;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.entity.SortPriority;
import meteordevelopment.meteorclient.utils.entity.TargetUtils;
import meteordevelopment.meteorclient.utils.player.Rotations;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class FeetLicker extends Module {
    private static final double RANGE = Double.POSITIVE_INFINITY;
    private static final double LEAD_TICKS = 2;
    private static final double HEIGHT_ABOVE_FEET = 2;
    private static final double MAX_HORIZONTAL_SPEED = 3;
    private static final double MAX_VERTICAL_SPEED = 1.5;
    private static final int LOST_TIMEOUT = 100;

    private Player target;
    private Vec3 desired = Vec3.ZERO;
    private boolean hasDesired;
    private int takeoffTicks;
    private int lostTicks;
    private double lift;

    public FeetLicker() {
        super(MeteorBridgeAddon.CATEGORY, "feet-licker", "It follows the nearest player to you and starts to lick their feet.");
    }

    @Override public void onActivate() {
        target = null;
        desired = Vec3.ZERO;
        hasDesired = false;
        takeoffTicks = lostTicks = 0;
        lift = 0;
    }

    @Override public void onDeactivate() {
        hasDesired = false;
        target = null;
    }

    @EventHandler private void onTick(TickEvent.Pre event) {
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;
        hasDesired = false;

        if (!player.isFallFlying()) takeoff(player);
        if (target == null || target.isRemoved() || !target.isAlive() || player.distanceTo(target) > RANGE) {
            target = (Player) TargetUtils.get(
    e -> e instanceof Player p && p != player && !TargetUtils.isBadTarget(p, RANGE),
    SortPriority.LowestDistance);
        }
        if (target == null) {
            if (++lostTicks >= LOST_TIMEOUT) {
                info("Target lost, turning off.");
                toggle();
            }
            return;
        }
        lostTicks = 0;

        double vx = target.getX() - target.xo;
        double vy = target.getY() - target.yo;
        double vz = target.getZ() - target.zo;
        double x = target.getX() + vx * LEAD_TICKS;
        double feetY = target.getY() + vy * LEAD_TICKS + HEIGHT_ABOVE_FEET;
        double z = target.getZ() + vz * LEAD_TICKS;

        if (insideBlock(player)) {
            setDesired(0, MAX_VERTICAL_SPEED, 0);
            lift = Math.min(lift + 1, 8);
        } else {
            if (!pathClear(player, x, feetY + lift, z)) lift = Math.min(lift + 0.5, 8);
            else lift = Math.max(0, lift - 0.25);
            steerTo(player, x, feetY + lift, z);
        }

        Rotations.rotate(Rotations.getYaw(new Vec3(target.getX(), target.getY(), target.getZ())),
                Rotations.getPitch(new Vec3(target.getX(), target.getY(), target.getZ())));
    }

    private void takeoff(LocalPlayer player) {
        if (!player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA)) return;
        if (player.onGround()) {
            if (takeoffTicks++ % 10 == 0) {
                player.setSprinting(true);
                player.jumpFromGround();
            }
        } else if (player.getDeltaMovement().y < 0) {
            player.connection.send(new ServerboundPlayerCommandPacket(player,
                    ServerboundPlayerCommandPacket.Action.START_FALL_FLYING));
        }
    }

    private void steerTo(LocalPlayer player, double x, double y, double z) {
        double dx = x - player.getX();
        double dy = y - player.getY();
        double dz = z - player.getZ();
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        double step = Math.min(horizontal, MAX_HORIZONTAL_SPEED);
        double vx = horizontal > 1e-6 ? dx / horizontal * step : 0;
        double vz = horizontal > 1e-6 ? dz / horizontal * step : 0;
        setDesired(vx, Math.max(-MAX_VERTICAL_SPEED, Math.min(MAX_VERTICAL_SPEED, dy)), vz);
    }

    private boolean insideBlock(LocalPlayer player) {
        return !mc.level.noCollision(player, player.getBoundingBox());
    }

    private boolean pathClear(LocalPlayer player, double x, double y, double z) {
        double dx = x - player.getX();
        double dy = y - player.getY();
        double dz = z - player.getZ();
        int samples = Math.max(1, (int) Math.ceil(Math.sqrt(dx * dx + dy * dy + dz * dz) / 0.5));
        AABB box = player.getBoundingBox();
        for (int i = 1; i <= samples; i++) {
            double t = (double) i / samples;
            if (!mc.level.noCollision(player, box.move(dx * t, dy * t, dz * t))) return false;
        }
        return true;
    }

    private void setDesired(double x, double y, double z) {
        desired = new Vec3(x, y, z);
        hasDesired = true;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    private void onMove(PlayerMoveEvent event) {
        LocalPlayer player = mc.player;
        if (!hasDesired || player == null || !player.isFallFlying()) return;

        double x = desired.x;
        double y = Math.max(-MAX_VERTICAL_SPEED, Math.min(MAX_VERTICAL_SPEED, desired.y));
        double z = desired.z;
        double horizontal = Math.sqrt(x * x + z * z);
        if (horizontal > MAX_HORIZONTAL_SPEED) {
            x = x / horizontal * MAX_HORIZONTAL_SPEED;
            z = z / horizontal * MAX_HORIZONTAL_SPEED;
        }

        int chunkX = (int) Math.floor((player.getX() + x) / 16);
        int chunkZ = (int) Math.floor((player.getZ() + z) / 16);
        if (!mc.level.hasChunkAt(new BlockPos(chunkX * 16, player.getBlockY(), chunkZ * 16))) {
            x = 0;
            z = 0;
        }
        ((IVec3d) event.movement).meteor$set(x, y, z);
    }
}
