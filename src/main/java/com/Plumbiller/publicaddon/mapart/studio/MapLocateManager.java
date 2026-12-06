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
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;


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

    public static LocateResult locateInWorld(Minecraft mc, StudioMapEntry entry) {
        if (entry == null)
            return new LocateResult(false, "Invalid mapart entry.");
        Set<UUID> targets = Set.of(entry.colorsId, entry.toggledLockId);
        return locateUuidsInWorld(mc, entry.getPrimaryName(), targets);
    }

    public static LocateResult locateGroupInWorld(Minecraft mc, String groupName, Set<UUID> uuids) {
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

    private static LocateResult locateUuidsInWorld(Minecraft mc, String label, Set<UUID> targetUuids) {
        ensureSubscribed();
        if (mc == null || mc.player == null || mc.level == null || targetUuids == null || targetUuids.isEmpty()) {
            return new LocateResult(false, "World or player not loaded.");
        }

        List<ItemFrame> matchingFrames = new ArrayList<>();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof ItemFrame ife) || !ife.isAlive())
                continue;
            ItemStack held = ife.getItem();
            if (held == null || !held.is(Items.FILLED_MAP))
                continue;
            MapId mapId = held.get(DataComponents.MAP_ID);
            if (mapId == null)
                continue;
            MapItemSavedData state = MapItem.getSavedData(mapId, mc.level);
            if (state == null && MapStateCacher.loadMapStateByName(held, mc.level)) {
                state = MapItem.getSavedData(mapId, mc.level);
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

        List<ItemFrame> visibleFrames = new ArrayList<>();
        ItemFrame nearestVisible = null;
        double bestDistSq = Double.MAX_VALUE;
        for (ItemFrame ife : matchingFrames) {
            if (canPlayerSeeFrame(mc, ife)) {
                visibleFrames.add(ife);
                double dSq = mc.player.distanceToSqr(ife);
                if (dSq < bestDistSq) {
                    bestDistSq = dSq;
                    nearestVisible = ife;
                }
            }
        }

        if (nearestVisible == null) {
            BlockPos bp = matchingFrames.getFirst().blockPosition();
            String coords = String.format("%d, %d, %d", bp.getX(), bp.getY(), bp.getZ());
            MutableComponent chatMsg = Component.literal("Placed at ")
                    .append(makeCoordsChip(coords))
                    .append(Component.literal(", but you cannot see it from here."));
            MultiVersionCompat.displayClientMessage(mc.player, chatMsg, false);
            return new LocateResult(false, "Placed nearby, but you cannot see it from here. (Hover [Coords] in chat)");
        }

        MultiVersionCompat.setScreen(mc, null);
        lookAtFrame(mc, nearestVisible);

        synchronized (highlightedEntityIds) {
            highlightedEntityIds.clear();
            for (ItemFrame f : visibleFrames) {
                highlightedEntityIds.add(f.getId());
            }
            highlightExpiresAtMs = System.currentTimeMillis() + HIGHLIGHT_DURATION_MS;
        }

        BlockPos pos = nearestVisible.blockPosition();
        int dist = (int) Math.round(Math.sqrt(bestDistSq));
        String coords = String.format("%d, %d, %d", pos.getX(), pos.getY(), pos.getZ());
        MutableComponent chatMsg = Component.literal(String.format("Located '%s' at ", label))
                .append(makeCoordsChip(coords))
                .append(Component.literal(String.format(" (%dm away, %d visible frame(s)).", dist, visibleFrames.size())));
        MultiVersionCompat.displayClientMessage(mc.player, chatMsg, false);
        String msg = String.format("Located '%s' (%dm away, %d visible frame(s)).",
                label, dist, visibleFrames.size());
        return new LocateResult(true, msg);
    }

    private static MutableComponent makeCoordsChip(String coordsHoverText) {
        MutableComponent chip = Component.literal("[Coords]").withStyle(ChatFormatting.YELLOW, ChatFormatting.UNDERLINE);
        return chip.withStyle(style -> style
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(coordsHoverText))));
    }

    private static boolean canPlayerSeeFrame(Minecraft mc, ItemFrame ife) {
        if (mc.player.hasLineOfSight(ife))
            return true;
        Vec3 eye = mc.player.getEyePosition();
        Vec3 faceCenter = ife.getBoundingBox().getCenter()
                .add(Vec3.atLowerCornerOf(ife.getNearestViewDirection().getUnitVec3i()).scale(0.06));
        ClipContext ctx = new ClipContext(
                eye,
                faceCenter,
                ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,
                mc.player);
        BlockHitResult hit = mc.level.clip(ctx);
        if (hit.getType() == HitResult.Type.MISS)
            return true;
        if (hit.getBlockPos().equals(ife.blockPosition()))
            return true;
        return hit.getLocation().distanceToSqr(faceCenter) < 0.65;
    }

    private static void lookAtFrame(Minecraft mc, ItemFrame frame) {
        Vec3 eye = mc.player.getEyePosition();
        Vec3 target = frame.getBoundingBox().getCenter();
        double dx = target.x - eye.x;
        double dy = target.y - eye.y;
        double dz = target.z - eye.z;
        double horiz = Math.sqrt(dx * dx + dz * dx);
        float yaw = (float) Mth.wrapDegrees(Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float pitch = (float) Mth.clamp(-Math.toDegrees(Math.atan2(dy, Math.max(1e-6, horiz))), -90.0, 90.0);
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
        mc.player.setYHeadRot(yaw);
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null)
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
            Entity e = mc.level.getEntity(id);
            if (!(e instanceof ItemFrame ife) || !ife.isAlive())
                continue;
            AABB b = ife.getBoundingBox().inflate(0.03);
            event.renderer.box(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ,
                    sideCol, lineCol, ShapeMode.Both, 0);
        }
    }
}
