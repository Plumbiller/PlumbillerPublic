package com.Plumbiller.publicaddon.modules;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.Plumbiller.publicaddon.core.event.EventHandler;
import com.Plumbiller.publicaddon.core.event.Render3DEvent;
import com.Plumbiller.publicaddon.core.event.TickEvent;
import com.Plumbiller.publicaddon.core.settings.BlockListSetting;
import com.Plumbiller.publicaddon.core.settings.BoolSetting;
import com.Plumbiller.publicaddon.core.settings.ColorSetting;
import com.Plumbiller.publicaddon.core.settings.DoubleSetting;
import com.Plumbiller.publicaddon.core.settings.EnumSetting;
import com.Plumbiller.publicaddon.core.settings.IntSetting;
import com.Plumbiller.publicaddon.core.settings.Setting;
import com.Plumbiller.publicaddon.core.settings.SettingGroup;
import com.Plumbiller.publicaddon.core.systems.Module;
import com.Plumbiller.publicaddon.core.util.CoreRotations;
import com.Plumbiller.publicaddon.core.util.CoreUtils;
import com.Plumbiller.publicaddon.core.util.SettingColor;
import com.Plumbiller.publicaddon.core.util.ShapeMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.tags.BlockTags;
import meteordevelopment.meteorclient.utils.player.InvUtils;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class AutoBeacon extends Module {
    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<Integer> height = sgGeneral.add(new IntSetting.Builder()
            .name("height")
            .description("Number of beacon base layers to build.")
            .defaultValue(4)
            .range(1, 4)
            .sliderRange(1, 4)
            .build());

    private final Setting<List<Block>> blocks = sgGeneral.add(new BlockListSetting.Builder()
            .name("blocks")
            .description("Beacon base blocks to use, in priority order.")
            .defaultValue(Blocks.IRON_BLOCK, Blocks.GOLD_BLOCK, Blocks.EMERALD_BLOCK, Blocks.DIAMOND_BLOCK,
                    Blocks.NETHERITE_BLOCK)
            .filter(AutoBeacon::isBeaconBaseBlock)
            .build());

    private final Setting<Double> searchRange = sgGeneral.add(new DoubleSetting.Builder()
            .name("search-range")
            .description("Maximum distance for detecting the nearest beacon.")
            .defaultValue(12.0)
            .range(2, 32)
            .sliderRange(4, 20)
            .build());

    private final Setting<Double> placeRange = sgGeneral.add(new DoubleSetting.Builder()
            .name("place-range")
            .description("Maximum distance from your eyes to a placement face.")
            .defaultValue(4.6)
            .range(1, 6)
            .sliderRange(2, 5.5)
            .build());

    private final Setting<Integer> blocksPerTick = sgGeneral.add(new IntSetting.Builder()
            .name("blocks-per-tick")
            .description("Maximum blocks placed in each burst.")
            .defaultValue(1)
            .range(1, 64)
            .sliderRange(1, 20)
            .build());

    private final Setting<Integer> placeDelay = sgGeneral.add(new IntSetting.Builder()
            .name("place-delay")
            .description("Ticks to wait between placement bursts.")
            .defaultValue(1)
            .range(0, 20)
            .sliderRange(0, 10)
            .build());

    private final Setting<Boolean> rotate = sgGeneral.add(new BoolSetting.Builder()
            .name("rotate")
            .description("Rotates server side when enabled and visibly rotates the client camera when disabled.")
            .defaultValue(true)
            .build());

    private final Setting<Boolean> swing = sgGeneral.add(new BoolSetting.Builder()
            .name("swing")
            .description("Swings your hand after placing a block.")
            .defaultValue(true)
            .build());

    private final Setting<Boolean> hideCoordinates = sgGeneral.add(new BoolSetting.Builder()
            .name("hide-coordinates")
            .description("Show beacon coordinates only when hovering over [Coords] in chat.")
            .defaultValue(true)
            .build());

    private final Setting<Boolean> renderPlan = sgRender.add(new BoolSetting.Builder()
            .name("render-plan")
            .description("Renders missing positions in the selected beacon pyramid.")
            .defaultValue(true)
            .build());

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
            .name("shape-mode")
            .description("How planned blocks are rendered.")
            .defaultValue(ShapeMode.Lines)
            .visible(renderPlan::get)
            .build());

    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder()
            .name("side-color")
            .description("Side color for missing base blocks.")
            .defaultValue(new SettingColor(40, 190, 220, 35))
            .visible(() -> renderPlan.get() && shapeMode.get().sides())
            .build());

    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
            .name("line-color")
            .description("Line color for missing base blocks.")
            .defaultValue(new SettingColor(40, 190, 220, 180))
            .visible(() -> renderPlan.get() && shapeMode.get().lines())
            .build());

    private final com.Plumbiller.publicaddon.core.util.Color renderSideColor = new com.Plumbiller.publicaddon.core.util.Color();
    private final com.Plumbiller.publicaddon.core.util.Color renderLineColor = new com.Plumbiller.publicaddon.core.util.Color();
    private final Set<BlockPos> completedBeacons = new HashSet<>();
    private BlockPos beaconPos;
    private BlockPos currentTarget;
    private int remaining;
    private int scanCooldown;
    private int placeCooldown;
    private int warningCooldown;

    public AutoBeacon() {
        super(Main.CATEGORY, "auto-beacon", "Builds the beacon pyramid below the nearest beacon. By _SYSTUMMM");
    }

    @Override
    public void onActivate() {
        beaconPos = null;
        currentTarget = null;
        completedBeacons.clear();
        remaining = scanCooldown = placeCooldown = warningCooldown = 0;
    }

    @Override
    public void onDeactivate() {
        beaconPos = null;
        currentTarget = null;
        completedBeacons.clear();
        remaining = 0;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (!CoreUtils.canUpdate() || mc.player == null || mc.level == null || mc.gameMode == null)
            return;

        if (scanCooldown > 0)
            scanCooldown--;
        if (placeCooldown > 0)
            placeCooldown--;
        if (warningCooldown > 0)
            warningCooldown--;

        if (scanCooldown <= 0 || !isBeaconUsable(beaconPos)) {
            BlockPos found = findNearestBeacon();
            if (found != null && !found.equals(beaconPos))
                sendCoordsInfo("Using beacon at ", found, ".");
            beaconPos = found;
            scanCooldown = 10;
        }

        if (beaconPos == null) {
            currentTarget = null;
            remaining = 0;
            return;
        }

        remaining = countRemaining();
        if (remaining == 0) {
            sendCoordsInfo("Beacon at ", beaconPos, " finished; searching for another.");
            completedBeacons.add(beaconPos.immutable());
            beaconPos = null;
            currentTarget = null;
            remaining = 0;
            scanCooldown = 0;
            return;
        }

        if (blocks.get().isEmpty()) {
            warnOnce("Select at least one beacon base block.");
            return;
        }

        currentTarget = findNextTarget(Set.of());
        if (currentTarget == null || placeCooldown > 0)
            return;
        if (!ensureAllowedBlockSelected()) {
            warnOnce("No selected beacon base blocks are available in your inventory.");
            return;
        }

        int placed = 0;
        Set<BlockPos> attempted = new HashSet<>();
        while (placed < blocksPerTick.get()) {
            BlockPos target = findNextTarget(attempted);
            if (target == null)
                break;
            if (!ensureAllowedBlockSelected()) {
                warnOnce("No selected beacon base blocks are available in your inventory.");
                break;
            }
            attempted.add(target);
            currentTarget = target;
            if (place(target))
                placed++;
        }
        if (placed > 0)
            placeCooldown = placeDelay.get();
    }

    @EventHandler
    private void onRender3D(Render3DEvent event) {
        if (!renderPlan.get() || beaconPos == null || mc.level == null)
            return;
        renderSideColor.set(sideColor.get());
        renderLineColor.set(lineColor.get());
        for (BlockPos pos : getPyramidPositions()) {
            if (!isComplete(pos))
                event.renderer.box(pos, renderSideColor, renderLineColor, shapeMode.get(), 0);
        }
    }

    private BlockPos findNearestBeacon() {
        BlockPos center = mc.player.blockPosition();
        int radius = (int) Math.ceil(searchRange.get());
        double maxDistanceSquared = searchRange.get() * searchRange.get();
        BlockPos closest = null;
        double closestDistance = Double.MAX_VALUE;
        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();
        for (int x = -radius; x <= radius; x++) {
            for (int y = -radius; y <= radius; y++) {
                for (int z = -radius; z <= radius; z++) {
                    mutable.set(center.getX() + x, center.getY() + y, center.getZ() + z);
                    if (!mc.level.getBlockState(mutable).is(Blocks.BEACON) || completedBeacons.contains(mutable))
                        continue;
                    double distance = mc.player.distanceToSqr(Vec3.atCenterOf(mutable));
                    if (distance > maxDistanceSquared || distance >= closestDistance)
                        continue;
                    closestDistance = distance;
                    closest = mutable.immutable();
                }
            }
        }
        return closest;
    }

    private boolean isBeaconUsable(BlockPos pos) {
        return pos != null && mc.level.getBlockState(pos).is(Blocks.BEACON)
                && mc.player.distanceToSqr(Vec3.atCenterOf(pos)) <= searchRange.get() * searchRange.get();
    }

    private List<BlockPos> getPyramidPositions() {
        List<BlockPos> positions = new ArrayList<>();
        if (beaconPos == null)
            return positions;
        for (int layer = 1; layer <= height.get(); layer++) {
            int y = beaconPos.getY() - layer;
            for (int x = -layer; x <= layer; x++) {
                for (int z = -layer; z <= layer; z++) {
                    positions.add(new BlockPos(beaconPos.getX() + x, y, beaconPos.getZ() + z));
                }
            }
        }
        return positions;
    }

    private int countRemaining() {
        int count = 0;
        for (BlockPos pos : getPyramidPositions())
            if (!isComplete(pos))
                count++;
        return count;
    }

    private BlockPos findNextTarget(Set<BlockPos> excluded) {
        List<BlockPos> candidates = new ArrayList<>();
        for (BlockPos pos : getPyramidPositions()) {
            if (excluded.contains(pos) || isComplete(pos))
                continue;
            BlockState state = mc.level.getBlockState(pos);
            if (!state.isAir() && !state.canBeReplaced())
                continue;
            PlaceContext context = findPlaceContext(pos);
            if (context == null
                    || mc.player.getEyePosition().distanceToSqr(context.hitPos) > placeRange.get() * placeRange.get())
                continue;
            candidates.add(pos);
        }
        candidates.sort(Comparator.comparingInt((BlockPos pos) -> beaconPos.getY() - pos.getY())
                .thenComparingDouble(pos -> mc.player.distanceToSqr(Vec3.atCenterOf(pos))));
        return candidates.isEmpty() ? null : candidates.get(0);
    }

    private boolean place(BlockPos pos) {
        PlaceContext context = findPlaceContext(pos);
        if (context == null)
            return false;
        if (rotate.get()) {
            CoreRotations.rotate(CoreRotations.getYaw(context.hitPos), CoreRotations.getPitch(context.hitPos),
                    () -> interact(context));
            return true;
        }
        float yaw = (float) CoreRotations.getYaw(context.hitPos);
        float pitch = (float) CoreRotations.getPitch(context.hitPos);
        mc.player.setYRot(yaw);
        mc.player.setXRot(pitch);
        mc.player.setYHeadRot(yaw);
        mc.player.setYBodyRot(yaw);
        return interact(context);
    }

    private boolean interact(PlaceContext context) {
        if (mc.level.getBlockState(context.hitResult.getBlockPos()).is(Blocks.BEACON))
            return false;
        InteractionResult result = mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, context.hitResult);
        if (!result.consumesAction())
            return false;
        if (swing.get()) {
            try {
                mc.player.getClass().getMethod("swing", InteractionHand.class).invoke(mc.player, InteractionHand.MAIN_HAND);
            } catch (Exception ignored) {
            }
        }
        return true;
    }

    private PlaceContext findPlaceContext(BlockPos pos) {
        for (Direction direction : Direction.values()) {
            BlockPos neighbor = pos.relative(direction);
            BlockState state = mc.level.getBlockState(neighbor);
            if (state.isAir() || state.canBeReplaced() || state.is(Blocks.BEACON))
                continue;
            Direction face = direction.getOpposite();
            Vec3 hitPos = Vec3.atCenterOf(neighbor).add(face.getStepX() * 0.5, face.getStepY() * 0.5,
                    face.getStepZ() * 0.5);
            return new PlaceContext(new BlockHitResult(hitPos, face, neighbor, false), hitPos);
        }
        Vec3 hitPos = Vec3.atCenterOf(pos);
        return new PlaceContext(new BlockHitResult(hitPos, Direction.UP, pos, false), hitPos);
    }

    private boolean ensureAllowedBlockSelected() {
        ItemStack selected = mc.player.getMainHandItem();
        if (selected.getItem() instanceof BlockItem blockItem && blocks.get().contains(blockItem.getBlock()))
            return true;
        for (Block block : blocks.get()) {
            for (int slot = 0; slot < 9; slot++) {
                if (mc.player.getInventory().getItem(slot).is(block.asItem())) {
                    mc.player.getInventory().setSelectedSlot(slot);
                    return true;
                }
            }
        }
        for (Block block : blocks.get()) {
            for (int slot = 9; slot < 36; slot++) {
                if (!mc.player.getInventory().getItem(slot).is(block.asItem()))
                    continue;
                InvUtils.move().from(slot).toHotbar(mc.player.getInventory().getSelectedSlot());
                return mc.player.getMainHandItem().is(block.asItem());
            }
        }
        return false;
    }

    private boolean isComplete(BlockPos pos) {
        return mc.level.getBlockState(pos).is(BlockTags.BEACON_BASE_BLOCKS);
    }

    private static boolean isBeaconBaseBlock(Block block) {
        return block != null && block.asItem() != Items.AIR
                && block.defaultBlockState().is(BlockTags.BEACON_BASE_BLOCKS);
    }

    private void warnOnce(String message) {
        if (warningCooldown > 0)
            return;
        warning(message);
        warningCooldown = 100;
    }

    private void sendCoordsInfo(String prefix, BlockPos pos, String suffix) {
        if (mc.player == null)
            return;
        String coordinates = formatPos(pos);
        if (!hideCoordinates.get()) {
            info(prefix + coordinates + suffix);
            return;
        }
        MutableComponent chatMsg = Component.literal(prefix)
                .append(makeCoordsChip(coordinates))
                .append(Component.literal(suffix));
        MultiVersionCompat.displayClientMessage(mc.player, chatMsg, false);
    }

    private static MutableComponent makeCoordsChip(String coordsHoverText) {
        MutableComponent chip = Component.literal("[Coords]").withStyle(ChatFormatting.YELLOW, ChatFormatting.UNDERLINE);
        return chip.withStyle(style -> style
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(coordsHoverText))));
    }

    private String formatPos(BlockPos pos) {
        return pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
    }

    public String getInfoString() {
        return beaconPos == null ? "No beacon" : height.get() + " | " + remaining;
    }

    private record PlaceContext(BlockHitResult hitResult, Vec3 hitPos) {
    }
}
