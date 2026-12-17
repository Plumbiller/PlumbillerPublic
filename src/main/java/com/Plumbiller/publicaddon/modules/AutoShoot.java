package com.Plumbiller.publicaddon.modules;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.core.event.AttackEntityEvent;
import com.Plumbiller.publicaddon.core.event.EventHandler;
import com.Plumbiller.publicaddon.core.event.Render3DEvent;
import com.Plumbiller.publicaddon.core.event.TickEvent;
import com.Plumbiller.publicaddon.core.settings.BoolSetting;
import com.Plumbiller.publicaddon.core.settings.ColorSetting;
import com.Plumbiller.publicaddon.core.settings.DoubleSetting;
import com.Plumbiller.publicaddon.core.settings.IntSetting;
import com.Plumbiller.publicaddon.core.settings.Setting;
import com.Plumbiller.publicaddon.core.settings.SettingGroup;
import com.Plumbiller.publicaddon.core.systems.Module;
import com.Plumbiller.publicaddon.core.util.SettingColor;
import com.Plumbiller.publicaddon.core.util.ShapeMode;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.phys.Vec3;

public final class AutoShoot extends Module {
    private final SettingGroup general = settings.getDefaultGroup();
    private final SettingGroup render = settings.createGroup("Render");
    private final Setting<Double> searchRange = general.add(new DoubleSetting.Builder().name("search-range")
            .description("Maximum distance to look for active targets.").defaultValue(32.0).range(4, 64)
            .sliderRange(8, 64).build());
    private final Setting<Integer> scanInterval = general.add(new IntSetting.Builder().name("scan-interval")
            .description("Ticks between searches for an active target.").defaultValue(5).range(1, 40).sliderRange(1, 15)
            .build());
    private final Setting<Integer> bowDrawTicks = general.add(new IntSetting.Builder().name("bow-draw-ticks")
            .description("Ticks to draw before firing; 20 is a full draw.").defaultValue(20).range(1, 20)
            .sliderRange(1, 20).build());
    private final Setting<Boolean> renderTarget = render.add(new BoolSetting.Builder().name("render-target")
            .description("Highlights the currently active target block.").defaultValue(true).build());
    private final Setting<SettingColor> targetColor = render.add(new ColorSetting.Builder().name("target-color")
            .defaultValue(new SettingColor(255, 65, 55, 170)).visible(renderTarget::get).build());

    private BlockPos target;
    private int scanCooldown, shotCooldown;
    private boolean moduleUsingItem;
    private float cachedPitch, cachedSpeed = -1;
    private BlockPos cachedAimTarget;
    private Vec3 cachedAimOrigin;

    public AutoShoot() {
        super(Main.CATEGORY, "auto-shoot",
                "Automatic shooting in the shooting arena in the 6b6t lobby. Made by _SYSTUMMM");
    }

    public boolean shouldBlockMouseInput() {
        return isActive() && (moduleUsingItem || shotCooldown > 0);
    }

    public boolean shouldBlockPlayerAction() {
        return isActive() && target != null && mc.player != null && mc.player.getMainHandItem().is(Items.BOW);
    }

    public String infoString() {
        return target == null ? "Searching" : target.getX() + ", " + target.getY() + ", " + target.getZ();
    }

    @Override
    public void onActivate() {
        target = cachedAimTarget = null;
        cachedAimOrigin = null;
        cachedSpeed = -1;
        scanCooldown = shotCooldown = 0;
        moduleUsingItem = false;
    }

    @Override
    public void onDeactivate() {
        stopAutoUse();
        target = cachedAimTarget = null;
        cachedAimOrigin = null;
        cachedSpeed = -1;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (mc.player == null || mc.level == null || mc.gameMode == null)
            return;
        if (scanCooldown > 0)
            scanCooldown--;
        if (shotCooldown > 0)
            shotCooldown--;
        if (!isActiveTarget(target) || scanCooldown == 0) {
            target = findNearestActiveTarget();
            scanCooldown = scanInterval.get();
            if (target == null || !target.equals(cachedAimTarget))
                clearAimCache();
        }
        if (target == null) {
            stopAutoUse();
            return;
        }
        aimAt(target);
        updateAutoFire();
        if (moduleUsingItem)
            mc.options.keyUse.setDown(true);
    }

    @EventHandler
    private void onAttack(AttackEntityEvent event) {
        if (shouldBlockPlayerAction())
            event.cancel();
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (!renderTarget.get() || target == null)
            return;
        SettingColor color = targetColor.get();
        color.update();
        event.renderer.box(target, color, color, ShapeMode.Both, 0);
    }

    private BlockPos findNearestActiveTarget() {
        BlockPos center = mc.player.blockPosition();
        int radius = (int) Math.ceil(searchRange.get());
        double maxDistanceSquared = searchRange.get() * searchRange.get();
        BlockPos nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (int x = center.getX() - radius; x <= center.getX() + radius; x++)
            for (int y = center.getY() - radius; y <= center.getY() + radius; y++)
                for (int z = center.getZ() - radius; z <= center.getZ() + radius; z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    if (!mc.level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)
                            || !mc.level.getBlockState(pos).is(Blocks.TARGET))
                        continue;
                    var lamp = mc.level.getBlockState(pos.above());
                    if (!lamp.is(Blocks.REDSTONE_LAMP) || !lamp.getValue(RedstoneLampBlock.LIT))
                        continue;
                    double distance = mc.player.distanceToSqr(Vec3.atCenterOf(pos));
                    if (distance <= maxDistanceSquared && distance < nearestDistance) {
                        nearest = pos.immutable();
                        nearestDistance = distance;
                    }
                }
        return nearest;
    }

    private boolean isActiveTarget(BlockPos pos) {
        if (pos == null || mc.level == null || !mc.level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)
                || !mc.level.getBlockState(pos).is(Blocks.TARGET))
            return false;
        var lamp = mc.level.getBlockState(pos.above());
        return lamp.is(Blocks.REDSTONE_LAMP) && lamp.getValue(RedstoneLampBlock.LIT);
    }

    private void aimAt(BlockPos pos) {
        Vec3 origin = mc.player.getEyePosition(), bullseye = Vec3.atCenterOf(pos);
        float speed = 3.0f * BowItem.getPowerForTime(bowDrawTicks.get());
        if (!pos.equals(cachedAimTarget) || cachedAimOrigin == null || cachedAimOrigin.distanceToSqr(origin) > 0.04
                || Math.abs(speed - cachedSpeed) > 0.001f) {
            cachedPitch = solvePitch(origin, bullseye, getYaw(origin, bullseye), speed);
            cachedAimTarget = pos.immutable();
            cachedAimOrigin = origin;
            cachedSpeed = speed;
        }
        float yaw = getYaw(origin, bullseye);
        mc.player.setYRot(yaw);
        mc.player.setXRot(cachedPitch);
        mc.player.setYHeadRot(yaw);
    }

    private float solvePitch(Vec3 origin, Vec3 point, float yaw, float speed) {
        double horizontal = Math.hypot(point.x - origin.x, point.z - origin.z);
        if (horizontal < 0.5)
            return getPitch(origin, point);
        float best = getPitch(origin, point);
        double error = Double.MAX_VALUE;
        for (float pitch = -80; pitch <= 80; pitch += 0.5f) {
            double score = trajectoryHeightError(origin, point, yaw, pitch, speed, horizontal)
                    + Math.abs(pitch) * 0.0005;
            if (score < error) {
                error = score;
                best = pitch;
            }
        }
        float refined = best;
        for (float pitch = best - 0.5f; pitch <= best + 0.5f; pitch += 0.05f) {
            double score = trajectoryHeightError(origin, point, yaw, pitch, speed, horizontal)
                    + Math.abs(pitch) * 0.0005;
            if (score < error) {
                error = score;
                refined = pitch;
            }
        }
        return refined;
    }

    private double trajectoryHeightError(Vec3 origin, Vec3 point, float yaw, float pitch, float speed,
            double targetHorizontal) {
        Vec3 position = origin, velocity = Vec3.directionFromRotation(pitch, yaw).scale(speed);
        double previousHorizontal = 0, previousY = origin.y;
        for (int tick = 0; tick < 100; tick++) {
            position = position.add(velocity);
            double horizontal = Math.hypot(position.x - origin.x, position.z - origin.z);
            if (horizontal >= targetHorizontal) {
                double segment = horizontal - previousHorizontal;
                double fraction = segment < 1e-5 ? 0 : (targetHorizontal - previousHorizontal) / segment;
                return Math.abs(Mth.lerp(fraction, previousY, position.y) - point.y);
            }
            previousHorizontal = horizontal;
            previousY = position.y;
            velocity = velocity.scale(0.99).add(0, -0.05, 0);
        }
        return Double.MAX_VALUE;
    }

    private void updateAutoFire() {
        ItemStack held = mc.player.getMainHandItem();
        if (!held.is(Items.BOW)) {
            stopAutoUse();
            return;
        }
        if (moduleUsingItem) {
            if (mc.player.isUsingItem() && mc.player.getUseItem().is(Items.BOW)) {
                if (mc.player.getTicksUsingItem() >= bowDrawTicks.get()) {
                    mc.gameMode.releaseUsingItem(mc.player);
                    mc.options.keyUse.setDown(false);
                    moduleUsingItem = false;
                    shotCooldown = 3;
                }
                return;
            }
            moduleUsingItem = false;
        }
        if (!mc.player.isUsingItem() && shotCooldown == 0 && hasArrow()) {
            mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
            moduleUsingItem = mc.player.isUsingItem() && mc.player.getUseItem().is(Items.BOW);
        }
    }

    private void stopAutoUse() {
        if (moduleUsingItem)
            mc.options.keyUse.setDown(false);
        if (moduleUsingItem && mc.player != null && mc.gameMode != null && mc.player.isUsingItem()
                && mc.player.getUseItem().is(Items.BOW))
            mc.gameMode.releaseUsingItem(mc.player);
        moduleUsingItem = false;
    }

    private boolean hasArrow() {
        if (mc.player.getAbilities().instabuild)
            return true;
        Inventory inventory = mc.player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.is(Items.ARROW) || stack.is(Items.TIPPED_ARROW) || stack.is(Items.SPECTRAL_ARROW))
                return true;
        }
        return false;
    }

    private float getYaw(Vec3 from, Vec3 to) {
        return (float) (Math.toDegrees(Math.atan2(to.z - from.z, to.x - from.x)) - 90);
    }

    private float getPitch(Vec3 from, Vec3 to) {
        return (float) -Math.toDegrees(Math.atan2(to.y - from.y, Math.hypot(to.x - from.x, to.z - from.z)));
    }

    private void clearAimCache() {
        cachedAimTarget = null;
        cachedAimOrigin = null;
        cachedSpeed = -1;
    }
}
