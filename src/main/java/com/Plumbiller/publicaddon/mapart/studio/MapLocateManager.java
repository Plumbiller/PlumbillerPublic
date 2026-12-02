package com.Plumbiller.publicaddon.mapart.studio;

import com.Plumbiller.publicaddon.mapart.MapGroupUtils;
import com.Plumbiller.publicaddon.mapart.MapStateCacher;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.StudioMapEntry;
import com.Plumbiller.publicaddon.util.inv.InvUtils;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.MinecraftClient;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.MapIdComponent;
import net.minecraft.entity.Entity;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.item.FilledMapItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.map.MapState;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Locates placed mapart ItemFrameEntities in the world, verifies line of sight,
 * aims the player camera toward them, and renders a temporary 3D highlight.
 */
public final class MapLocateManager {
    private static final long HIGHLIGHT_DURATION_MS = 12_000L;
    private static final MapLocateManager INSTANCE = new MapLocateManager();

    private static boolean subscribed = false;
    private static final List<Integer> highlightedEntityIds = new ArrayList<>();
    private static long highlightExpiresAtMs = 0L;

    public record LocateResult(boolean located, String message) {
    }

    private MapLocateManager() {
    }

    private static void ensureSubscribed() {
        if (!subscribed) {
            subscribed = true;
            MeteorClient.EVENT_BUS.subscribe(INSTANCE);
        }
    }

    public static LocateResult locateInWorld(MinecraftClient mc, StudioMapEntry entry) {
        if (entry == null)
            return new LocateResult(false, "Invalid mapart entry.");
        Set<UUID> targets = Set.of(entry.colorsId, entry.toggledLockId);
        return locateUuidsInWorld(mc, entry.getPrimaryName(), targets);
    }

    public static LocateResult locateGroupInWorld(MinecraftClient mc, String groupName, Set<UUID> uuids) {
        if (uuids == null || uuids.isEmpty())
            return new LocateResult(false, "Group is empty.");
        Set<UUID> expanded = new HashSet<>(uuids.size() * 2);
        for (UUID u : uuids) {
            if (u != null) {
                expanded.add(u);
                expanded.add(new UUID(InvUtils.toggleLsb(u.getMostSignificantBits()), u.getLeastSignificantBits()));
            }
        }
        return locateUuidsInWorld(mc, groupName, expanded);
    }

    private static LocateResult locateUuidsInWorld(MinecraftClient mc, String label, Set<UUID> targetUuids) {
        ensureSubscribed();
        if (mc == null || mc.player == null || mc.world == null || targetUuids == null || targetUuids.isEmpty()) {
            return new LocateResult(false, "World or player not loaded.");
        }

        List<ItemFrameEntity> matchingFrames = new ArrayList<>();
        for (Entity entity : mc.world.getEntities()) {
            if (!(entity instanceof ItemFrameEntity ife) || !ife.isAlive())
                continue;
            ItemStack held = ife.getHeldItemStack();
            if (held == null || !held.isOf(Items.FILLED_MAP))
                continue;
            MapIdComponent mapId = held.get(DataComponentTypes.MAP_ID);
            if (mapId == null)
                continue;
            MapState state = FilledMapItem.getMapState(mapId, mc.world);
            if (state == null && MapStateCacher.loadMapStateByName(held, mc.world)) {
                state = FilledMapItem.getMapState(mapId, mc.world);
            }
            if (state != null) {
                UUID id = MapGroupUtils.getIdForMapState(state, false);
                if (targetUuids.contains(id)) {
                    matchingFrames.add(ife);
                }
            }
        }

        if (matchingFrames.isEmpty()) {
            return new LocateResult(false, "Not placed in any loaded item frame nearby.");
        }

        List<ItemFrameEntity> visibleFrames = new ArrayList<>();
        ItemFrameEntity nearestVisible = null;
        double bestDistSq = Double.MAX_VALUE;
        for (ItemFrameEntity ife : matchingFrames) {
            if (canPlayerSeeFrame(mc, ife)) {
                visibleFrames.add(ife);
                double dSq = mc.player.squaredDistanceTo(ife);
                if (dSq < bestDistSq) {
                    bestDistSq = dSq;
                    nearestVisible = ife;
                }
            }
        }

        if (nearestVisible == null) {
            BlockPos bp = matchingFrames.getFirst().getBlockPos();
            return new LocateResult(false, String.format(
                    "Placed at %d, %d, %d, but you cannot see it from here.",
                    bp.getX(), bp.getY(), bp.getZ()));
        }

        mc.setScreen(null);
        lookAtFrame(mc, nearestVisible);

        synchronized (highlightedEntityIds) {
            highlightedEntityIds.clear();
            for (ItemFrameEntity f : visibleFrames) {
                highlightedEntityIds.add(f.getId());
            }
            highlightExpiresAtMs = System.currentTimeMillis() + HIGHLIGHT_DURATION_MS;
        }

        BlockPos pos = nearestVisible.getBlockPos();
        int dist = (int) Math.round(Math.sqrt(bestDistSq));
        String msg = String.format("Located '%s' at %d, %d, %d (%dm away, %d visible frame(s)).",
                label, pos.getX(), pos.getY(), pos.getZ(), dist, visibleFrames.size());
        ChatUtils.info(msg);
        return new LocateResult(true, msg);
    }

    private static boolean canPlayerSeeFrame(MinecraftClient mc, ItemFrameEntity ife) {
        if (mc.player.canSee(ife))
            return true;
        Vec3d eye = mc.player.getEyePos();
        Vec3d faceCenter = ife.getBoundingBox().getCenter()
                .add(Vec3d.of(ife.getFacing().getVector()).multiply(0.06));
        RaycastContext ctx = new RaycastContext(
                eye,
                faceCenter,
                RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE,
                mc.player);
        BlockHitResult hit = mc.world.raycast(ctx);
        if (hit.getType() == HitResult.Type.MISS)
            return true;
        if (hit.getBlockPos().equals(ife.getBlockPos()))
            return true;
        return hit.getPos().squaredDistanceTo(faceCenter) < 0.65;
    }

    private static void lookAtFrame(MinecraftClient mc, ItemFrameEntity frame) {
        Vec3d eye = mc.player.getEyePos();
        Vec3d target = frame.getBoundingBox().getCenter();
        double dx = target.x - eye.x;
        double dy = target.y - eye.y;
        double dz = target.z - eye.z;
        double horiz = Math.sqrt(dx * dx + dz * dx);
        float yaw = (float) MathHelper.wrapDegrees(Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float pitch = (float) MathHelper.clamp(-Math.toDegrees(Math.atan2(dy, Math.max(1e-6, horiz))), -90.0, 90.0);
        mc.player.setYaw(yaw);
        mc.player.setPitch(pitch);
        mc.player.setHeadYaw(yaw);
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.world == null)
            return;
        long now = System.currentTimeMillis();
        if (now > highlightExpiresAtMs) {
            synchronized (highlightedEntityIds) {
                highlightedEntityIds.clear();
            }
            return;
        }

        List<Integer> ids;
        synchronized (highlightedEntityIds) {
            if (highlightedEntityIds.isEmpty())
                return;
            ids = new ArrayList<>(highlightedEntityIds);
        }

        double pulse = 0.5 + 0.5 * Math.sin(now / 160.0);
        int alphaSide = 45 + (int) Math.round(pulse * 55);
        int alphaLine = 180 + (int) Math.round(pulse * 75);
        Color sideCol = new Color(56, 189, 248, alphaSide);
        Color lineCol = new Color(56, 225, 255, alphaLine);

        for (int id : ids) {
            Entity e = mc.world.getEntityById(id);
            if (!(e instanceof ItemFrameEntity ife) || !ife.isAlive())
                continue;
            Box b = ife.getBoundingBox().expand(0.03);
            event.renderer.box(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ,
                    sideCol, lineCol, ShapeMode.Both, 0);
        }
    }
}
