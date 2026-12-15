package com.Plumbiller.publicaddon.meteor;

import meteordevelopment.meteorclient.events.entity.player.DoItemUseEvent;
import meteordevelopment.meteorclient.events.entity.player.DoAttackEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.ColorSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class TargetShooter extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<Double> searchRange = sgGeneral.add(new DoubleSetting.Builder()
            .name("search-range").description("Maximum distance to look for active targets.")
            .defaultValue(32).range(4, 64).sliderRange(8, 64).build());
    private final Setting<Integer> scanInterval = sgGeneral.add(new IntSetting.Builder()
            .name("scan-interval").description("Ticks between searches for an active target.")
            .defaultValue(5).range(1, 40).sliderRange(1, 15).build());
    private final Setting<Integer> bowDrawTicks = sgGeneral.add(new IntSetting.Builder()
            .name("bow-draw-ticks").description("Ticks to draw before firing; 20 is a full draw.")
            .defaultValue(20).range(1, 20).sliderRange(1, 20).build());
    private final Setting<Boolean> renderTarget = sgRender.add(new BoolSetting.Builder()
            .name("render-target").description("Highlights the currently active target block.")
            .defaultValue(true).build());
    private final Setting<SettingColor> targetColor = sgRender.add(new ColorSetting.Builder()
            .name("target-color").defaultValue(new SettingColor(255, 65, 55, 170))
            .visible(renderTarget::get).build());

    private BlockPos target;
    private int scanCooldown;
    private int shotCooldown;
    private boolean moduleUsingItem;
    private float cachedPitch;
    private float cachedSpeed = -1;
    private BlockPos cachedAimTarget;
    private Vec3 cachedAimOrigin;

    public TargetShooter() {
        super(MeteorBridgeAddon.CATEGORY, "auto-shoot",
                "Automatic shooting in the shooting arena in the 6b6t lobby.");
    }

    public boolean shouldBlockMouseInput() {
        return isActive() && (moduleUsingItem || shotCooldown > 0);
    }

    @Override public void onActivate() {
        target = cachedAimTarget = null;
        cachedAimOrigin = null;
        cachedSpeed = -1;
        scanCooldown = shotCooldown = 0;
        moduleUsingItem = false;
    }

    @Override public void onDeactivate() {
        stopAutoUse();
        target = cachedAimTarget = null;
        cachedAimOrigin = null;
        cachedSpeed = -1;
    }

    @EventHandler private void onTick(TickEvent.Pre event) {
        if (mc.player == null || mc.level == null || mc.gameMode == null) return;
        if (scanCooldown > 0) scanCooldown--;
        if (shotCooldown > 0) shotCooldown--;

        if (!isActiveTarget(target) || scanCooldown == 0) {
            target = findNearestActiveTarget();
            scanCooldown = scanInterval.get();
            if (target == null || !target.equals(cachedAimTarget)) clearAimCache();
        }
        if (target == null) {
            stopAutoUse();
            return;
        }

        aimAt(target);
        updateAutoFire();
        if (moduleUsingItem) mc.options.keyUse.setDown(true);
    }

    @EventHandler private void onDoItemUse(DoItemUseEvent event) {
        if (isControllingShot()) event.cancel();
    }

    @EventHandler private void onDoAttack(DoAttackEvent event) {
        if (isControllingShot()) event.cancel();
    }

    private boolean isControllingShot() {
        if (!isActive() || target == null || mc.player == null) return false;
        ItemStack held = mc.player.getMainHandItem();
        return held.is(Items.BOW);
    }

    @EventHandler private void onRender(Render3DEvent event) {
        if (!renderTarget.get() || target == null) return;
        SettingColor color = targetColor.get();
        event.renderer.box(new AABB(target), color, color, ShapeMode.Both, 0);
    }

    private BlockPos findNearestActiveTarget() {
        BlockPos center = mc.player.blockPosition();
        int radius = (int) Math.ceil(searchRange.get());
        double maxDistanceSquared = searchRange.get() * searchRange.get();
        BlockPos nearest = null;
        double nearestDistance = Double.MAX_VALUE;

        for (int x = center.getX() - radius; x <= center.getX() + radius; x++) {
            for (int y = center.getY() - radius; y <= center.getY() + radius; y++) {
                for (int z = center.getZ() - radius; z <= center.getZ() + radius; z++) {
                    BlockPos pos = new BlockPos(x, y, z);
                    if (!mc.level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4) || !mc.level.getBlockState(pos).is(Blocks.TARGET)) continue;
                    var lamp = mc.level.getBlockState(pos.above());
                    if (!lamp.is(Blocks.REDSTONE_LAMP) || !lamp.getValue(RedstoneLampBlock.LIT)) continue;
                    double distance = mc.player.distanceToSqr(Vec3.atCenterOf(pos));
                    if (distance > maxDistanceSquared || distance >= nearestDistance) continue;
                    nearest = pos.immutable();
                    nearestDistance = distance;
                }
            }
        }
        return nearest;
    }

    private boolean isActiveTarget(BlockPos pos) {
        if (pos == null || mc.level == null || !mc.level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) return false;
        if (!mc.level.getBlockState(pos).is(Blocks.TARGET)) return false;
        var lamp = mc.level.getBlockState(pos.above());
        return lamp.is(Blocks.REDSTONE_LAMP) && lamp.getValue(RedstoneLampBlock.LIT);
    }

    private void aimAt(BlockPos pos) {
        Vec3 origin = mc.player.getEyePosition();
        Vec3 bullseye = Vec3.atCenterOf(pos);
        ItemStack held = mc.player.getMainHandItem();
        float speed = 3.0f * BowItem.getPowerForTime(bowDrawTicks.get());

        if (!pos.equals(cachedAimTarget) || cachedAimOrigin == null
                || cachedAimOrigin.distanceToSqr(origin) > 0.04 || Math.abs(speed - cachedSpeed) > 0.001f) {
            float yaw = getYaw(origin, bullseye);
            cachedPitch = solvePitch(origin, bullseye, yaw, speed);
            cachedAimTarget = pos.immutable();
            cachedAimOrigin = origin;
            cachedSpeed = speed;
        }
        float yaw = getYaw(origin, bullseye);
        mc.player.setYRot(yaw);
        mc.player.setXRot(cachedPitch);
        mc.player.setYHeadRot(yaw);
    }

    private float solvePitch(Vec3 origin, Vec3 targetPos, float yaw, float speed) {
        double horizontalDistance = Math.sqrt(Math.pow(targetPos.x - origin.x, 2) + Math.pow(targetPos.z - origin.z, 2));
        if (horizontalDistance < 0.5) return getPitch(origin, targetPos);
        float bestPitch = getPitch(origin, targetPos);
        double bestError = Double.MAX_VALUE;
        for (float pitch = -80; pitch <= 80; pitch += 0.5f) {
            double score = trajectoryHeightError(origin, targetPos, yaw, pitch, speed, horizontalDistance) + Math.abs(pitch) * 0.0005;
            if (score < bestError) { bestError = score; bestPitch = pitch; }
        }
        float refinedPitch = bestPitch;
        for (float pitch = bestPitch - 0.5f; pitch <= bestPitch + 0.5f; pitch += 0.05f) {
            double score = trajectoryHeightError(origin, targetPos, yaw, pitch, speed, horizontalDistance) + Math.abs(pitch) * 0.0005;
            if (score < bestError) { bestError = score; refinedPitch = pitch; }
        }
        return refinedPitch;
    }

    private double trajectoryHeightError(Vec3 origin, Vec3 targetPos, float yaw, float pitch, float speed, double targetHorizontal) {
        Vec3 position = origin;
        Vec3 velocity = Vec3.directionFromRotation(pitch, yaw).scale(speed);
        double previousHorizontal = 0;
        double previousY = origin.y;
        for (int tick = 0; tick < 100; tick++) {
            position = position.add(velocity);
            double horizontal = Math.sqrt(Math.pow(position.x - origin.x, 2) + Math.pow(position.z - origin.z, 2));
            if (horizontal >= targetHorizontal) {
                double segment = horizontal - previousHorizontal;
                double fraction = segment < 1.0e-5 ? 0 : (targetHorizontal - previousHorizontal) / segment;
                return Math.abs(Mth.lerp(fraction, previousY, position.y) - targetPos.y);
            }
            previousHorizontal = horizontal;
            previousY = position.y;
            velocity = velocity.scale(0.99).add(0, -0.05, 0);
        }
        return Double.MAX_VALUE;
    }

    private void updateAutoFire() {
        ItemStack held = mc.player.getMainHandItem();
        if (held.is(Items.BOW)) {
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
            return;
        }
        stopAutoUse();
    }

    private void stopAutoUse() {
        if (moduleUsingItem) mc.options.keyUse.setDown(false);
        if (moduleUsingItem && mc.player != null && mc.gameMode != null && mc.player.isUsingItem()
                && mc.player.getUseItem().is(Items.BOW)) {
            mc.gameMode.releaseUsingItem(mc.player);
        }
        moduleUsingItem = false;
    }

    private boolean hasArrow() {
        if (mc.player.getAbilities().instabuild) return true;
        Inventory inventory = mc.player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.is(Items.ARROW) || stack.is(Items.TIPPED_ARROW) || stack.is(Items.SPECTRAL_ARROW)) return true;
        }
        return false;
    }

    private float getYaw(Vec3 from, Vec3 to) {
        return (float) (Math.toDegrees(Math.atan2(to.z - from.z, to.x - from.x)) - 90.0);
    }

    private float getPitch(Vec3 from, Vec3 to) {
        double dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
        return (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
    }

    private void clearAimCache() {
        cachedAimTarget = null;
        cachedAimOrigin = null;
        cachedSpeed = -1;
    }

    @Override public String getInfoString() {
        return target == null ? "Searching" : target.getX() + ", " + target.getY() + ", " + target.getZ();
    }
}
