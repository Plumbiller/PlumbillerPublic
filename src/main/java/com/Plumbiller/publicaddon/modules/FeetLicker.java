package com.Plumbiller.publicaddon.modules;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.core.event.EventHandler;
import com.Plumbiller.publicaddon.core.event.EventPriority;
import com.Plumbiller.publicaddon.core.event.PlayerMoveEvent;
import com.Plumbiller.publicaddon.core.event.TickEvent;
import com.Plumbiller.publicaddon.core.systems.Module;
import com.Plumbiller.publicaddon.core.settings.BoolSetting;
import com.Plumbiller.publicaddon.core.settings.Setting;
import com.Plumbiller.publicaddon.core.util.Friends;
import com.Plumbiller.publicaddon.core.util.CoreRotations;
import java.util.Comparator;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class FeetLicker extends Module {
    private final Setting<Boolean> ignoreFriends = settings.getDefaultGroup().add(new BoolSetting.Builder()
            .name("ignore-friends").description("Do not follow friends.").defaultValue(true).build());
    private static final double LEAD_TICKS = 2, HEIGHT_ABOVE_FEET = 2, MAX_HORIZONTAL_SPEED = 3,
            MAX_VERTICAL_SPEED = 1.5;
    private static final int LOST_TIMEOUT = 100;
    private Player target;
    private Vec3 desired = Vec3.ZERO;
    private boolean hasDesired;
    private int takeoffTicks, lostTicks;
    private double lift;

    public FeetLicker() {
        super(Main.CATEGORY, "feet-licker",
                "It follows the nearest player to you and starts to lick their feet. Made by _SYSTUMMM");
    }

    @Override
    public void onActivate() {
        target = null;
        desired = Vec3.ZERO;
        hasDesired = false;
        takeoffTicks = lostTicks = 0;
        lift = 0;
    }

    @Override
    public void onDeactivate() {
        hasDesired = false;
        target = null;
    }

    @EventHandler
    private void onTick(TickEvent.Pre event) {
        LocalPlayer player = mc.player;
        hasDesired = false;
        if (player == null || mc.level == null)
            return;
        if (!player.isFallFlying())
            takeoff(player);
        if (target == null || target.isRemoved() || !target.isAlive() || ignoreFriends.get() && Friends.get().isFriend(target)) {
            target = mc.level.players().stream().filter(p -> p != player && p.isAlive() && !p.isRemoved()
                    && (!ignoreFriends.get() || !Friends.get().isFriend(p)))
                    .min(Comparator.comparingDouble(player::distanceToSqr)).orElse(null);
        }
        if (target == null) {
            if (++lostTicks >= LOST_TIMEOUT) {
                info("Target lost, turning off.");
                toggle();
            }
            return;
        }
        lostTicks = 0;
        double x = target.getX() + (target.getX() - target.xo) * LEAD_TICKS;
        double y = target.getY() + (target.getY() - target.yo) * LEAD_TICKS + HEIGHT_ABOVE_FEET;
        double z = target.getZ() + (target.getZ() - target.zo) * LEAD_TICKS;
        if (!mc.level.noCollision(player, player.getBoundingBox())) {
            setDesired(0, MAX_VERTICAL_SPEED, 0);
            lift = Math.min(lift + 1, 8);
        } else {
            if (!pathClear(player, x, y + lift, z))
                lift = Math.min(lift + 0.5, 8);
            else
                lift = Math.max(0, lift - 0.25);
            steerTo(player, x, y + lift, z);
        }
        Vec3 lookAt = new Vec3(target.getX(), target.getY() + 0.1, target.getZ());
        float yaw = (float) CoreRotations.getYaw(lookAt);
        float pitch = (float) CoreRotations.getPitch(lookAt);
        player.setYRot(yaw);
        player.setXRot(pitch);
        CoreRotations.rotate(yaw, pitch, null);
    }

    private void takeoff(LocalPlayer player) {
        if (!player.getItemBySlot(EquipmentSlot.CHEST).is(Items.ELYTRA))
            return;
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
        double dx = x - player.getX(), dy = y - player.getY(), dz = z - player.getZ();
        double horizontal = Math.hypot(dx, dz), step = Math.min(horizontal, MAX_HORIZONTAL_SPEED);
        setDesired(horizontal > 1e-6 ? dx / horizontal * step : 0,
                Math.max(-MAX_VERTICAL_SPEED, Math.min(MAX_VERTICAL_SPEED, dy)),
                horizontal > 1e-6 ? dz / horizontal * step : 0);
    }

    private boolean pathClear(LocalPlayer player, double x, double y, double z) {
        double dx = x - player.getX(), dy = y - player.getY(), dz = z - player.getZ();
        int samples = Math.max(1, (int) Math.ceil(Math.sqrt(dx * dx + dy * dy + dz * dz) / 0.5));
        AABB box = player.getBoundingBox();
        for (int i = 1; i <= samples; i++) {
            double t = (double) i / samples;
            if (!mc.level.noCollision(player, box.move(dx * t, dy * t, dz * t)))
                return false;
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
        if (!hasDesired || player == null || event.player != player || !player.isFallFlying())
            return;
        double x = desired.x, y = Math.max(-MAX_VERTICAL_SPEED, Math.min(MAX_VERTICAL_SPEED, desired.y)), z = desired.z;
        double horizontal = Math.hypot(x, z);
        if (horizontal > MAX_HORIZONTAL_SPEED) {
            x = x / horizontal * MAX_HORIZONTAL_SPEED;
            z = z / horizontal * MAX_HORIZONTAL_SPEED;
        }
        int chunkX = (int) Math.floor((player.getX() + x) / 16), chunkZ = (int) Math.floor((player.getZ() + z) / 16);
        if (!mc.level.hasChunk(chunkX, chunkZ)) {
            x = 0;
            z = 0;
        }
        event.movement = new Vec3(x, y, z);
    }
}
