package com.Plumbiller.publicaddon.mapart.studio;

import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.Plumbiller.publicaddon.util.inv.ClickUtils;
import com.Plumbiller.publicaddon.core.util.CoreUtils;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundRenameItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Automatically renames mapart maps (loose in inventory or inside bundles)
 * using the nearest anvil in range.
 */
public final class MapAutoRenameManager {
    private static final int ANVIL_INPUT_SLOT = 0;
    private static final int ANVIL_OUTPUT_SLOT = 2;
    private static final int MAIN_INVENTORY_START = 3;
    private static final int HOTBAR_START = 30;
    private static final int HOTBAR_SIZE = 9;
    private static final int MAX_WAIT_TICKS = 40;
    private static final double ANVIL_REACH = 4.5;

    private enum Stage {
        IDLE,
        OPENING_ANVIL,
        READY,
        WAITING_FOR_ITEM_IN_SLOT_0,
        WAITING_OUTPUT,
        RETURNING
    }

    private record RenameTask(int invSlot, int bundleIndex, String targetName) {
        boolean isBundle() {
            return bundleIndex >= 0;
        }
    }

    private static Stage stage = Stage.IDLE;
    private static Map<UUID, String> targetNamesByColorsId = new HashMap<>();
    private static RenameTask currentTask = null;
    private static int waitTicks = 0;
    private static int delayTicks = 0;
    private static int renamedCount = 0;

    private MapAutoRenameManager() {}

    public static boolean isActive() {
        return stage != Stage.IDLE;
    }

    public static void start(Minecraft mc, Map<UUID, String> colorsIdToName) {
        if (mc == null || mc.player == null || mc.level == null || mc.gameMode == null) {
            return;
        }
        if (colorsIdToName == null || colorsIdToName.isEmpty()) {
            notifyPlayer(mc, "No maps to rename.");
            return;
        }

        BlockPos anvilPos = findNearestAnvil(mc);
        if (anvilPos == null) {
            notifyPlayer(mc, "No anvil found within reach (4.5 blocks).");
            return;
        }

        targetNamesByColorsId = new HashMap<>(colorsIdToName);
        currentTask = null;
        waitTicks = 0;
        delayTicks = 0;
        renamedCount = 0;
        stage = Stage.OPENING_ANVIL;

        Vec3 hitVec = Vec3.atCenterOf(anvilPos);
        BlockHitResult hit = new BlockHitResult(hitVec, Direction.UP, anvilPos, false);
        mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
    }

    public static void cancel() {
        stage = Stage.IDLE;
        currentTask = null;
        targetNamesByColorsId.clear();
        waitTicks = 0;
        delayTicks = 0;
        renamedCount = 0;
    }

    public static void tick(Minecraft mc) {
        if (stage == Stage.IDLE) {
            return;
        }
        if (!CoreUtils.canUpdate() || mc.player == null || mc.gameMode == null || mc.level == null) {
            cancel();
            return;
        }

        if (stage == Stage.OPENING_ANVIL) {
            if (mc.player.containerMenu instanceof AnvilMenu) {
                stage = Stage.READY;
                waitTicks = 0;
            } else {
                waitTicks++;
                if (waitTicks > MAX_WAIT_TICKS) {
                    notifyPlayer(mc, "Timed out waiting for anvil to open.");
                    cancel();
                }
            }
            return;
        }

        if (!(mc.player.containerMenu instanceof AnvilMenu handler)) {
            cancel();
            return;
        }

        if (delayTicks > 0) {
            delayTicks--;
            return;
        }

        switch (stage) {
            case READY -> tryStartNextRename(mc, handler);
            case WAITING_FOR_ITEM_IN_SLOT_0 -> waitForItemInSlot0(mc, handler);
            case WAITING_OUTPUT -> waitForOutput(mc, handler);
            case RETURNING -> returnRenamedItem(mc, handler);
            default -> {}
        }
    }

    private static void tryStartNextRename(Minecraft mc, AnvilMenu handler) {
        if (!handler.getCarried().isEmpty() || handler.getSlot(ANVIL_INPUT_SLOT).hasItem()
                || handler.getSlot(ANVIL_OUTPUT_SLOT).hasItem()) {
            return;
        }

        RenameTask next = findNextTask(mc);
        if (next == null) {
            mc.player.closeContainer();
            notifyPlayer(mc, "AutoRename finished (" + renamedCount + " map(s) renamed).");
            cancel();
            return;
        }

        currentTask = next;
        if (moveToInput(mc, handler, next)) {
            stage = Stage.WAITING_FOR_ITEM_IN_SLOT_0;
            waitTicks = 0;
        } else {
            currentTask = null;
        }
    }

    private static RenameTask findNextTask(Minecraft mc) {
        for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (stack.isEmpty()) continue;

            if (stack.is(Items.FILLED_MAP)) {
                String targetName = getTargetNameIfNeedsRename(mc, stack);
                if (targetName != null) {
                    return new RenameTask(i, -1, targetName);
                }
            } else {
                BundleContents contents = stack.get(DataComponents.BUNDLE_CONTENTS);
                if (contents != null && !contents.isEmpty()) {
                    List<ItemStack> items = MultiVersionCompat.bundleItemsList(contents);
                    for (int j = 0; j < items.size(); j++) {
                        ItemStack inner = items.get(j);
                        if (inner.is(Items.FILLED_MAP)) {
                            String targetName = getTargetNameIfNeedsRename(mc, inner);
                            if (targetName != null) {
                                return new RenameTask(i, j, targetName);
                            }
                        }
                    }
                }
            }
        }
        return null;
    }

    private static String getTargetNameIfNeedsRename(Minecraft mc, ItemStack stack) {
        var mapId = stack.get(DataComponents.MAP_ID);
        if (mapId == null || mc.level == null) return null;
        MapItemSavedData data = mc.level.getMapData(mapId);
        if (data == null || data.colors == null) return null;
        UUID colorsId = UUID.nameUUIDFromBytes(data.colors);
        String targetName = targetNamesByColorsId.get(colorsId);
        if (targetName == null || targetName.isEmpty()) return null;
        if (targetName.equals(stack.getHoverName().getString())) return null;
        return targetName;
    }

    private static void waitForItemInSlot0(Minecraft mc, AnvilMenu handler) {
        waitTicks++;
        if (handler.getSlot(ANVIL_INPUT_SLOT).hasItem()) {
            if (mc.player.connection != null) {
                mc.player.connection.send(new ServerboundRenameItemPacket(currentTask.targetName));
            }
            stage = Stage.WAITING_OUTPUT;
            waitTicks = 0;
        } else if (waitTicks > MAX_WAIT_TICKS) {
            currentTask = null;
            stage = Stage.READY;
        }
    }

    private static void waitForOutput(Minecraft mc, AnvilMenu handler) {
        waitTicks++;
        if (handler.getSlot(ANVIL_OUTPUT_SLOT).hasItem()) {
            stage = Stage.RETURNING;
            delayTicks = 1;
        } else if (waitTicks > MAX_WAIT_TICKS || !handler.getSlot(ANVIL_INPUT_SLOT).hasItem()) {
            moveInputBack(mc, handler);
            currentTask = null;
            stage = Stage.READY;
        }
    }

    private static void returnRenamedItem(Minecraft mc, AnvilMenu handler) {
        click(mc, handler, ANVIL_OUTPUT_SLOT, 0);
        if (currentTask != null) {
            int handlerSlot = toHandlerSlot(currentTask.invSlot);
            if (handlerSlot != -1) {
                click(mc, handler, handlerSlot, 0);
            }
            renamedCount++;
        }
        delayTicks = 1;
        currentTask = null;
        stage = Stage.READY;
    }

    private static boolean moveToInput(Minecraft mc, AnvilMenu handler, RenameTask task) {
        int handlerSlot = toHandlerSlot(task.invSlot);
        if (handlerSlot == -1) return false;

        if (task.isBundle()) {
            handler.setSelectedBundleItemIndex(handlerSlot, task.bundleIndex);
            click(mc, handler, handlerSlot, 1); // right-click bundle to extract selected item onto cursor
            click(mc, handler, ANVIL_INPUT_SLOT, 0);
        } else {
            click(mc, handler, handlerSlot, 0);
            click(mc, handler, ANVIL_INPUT_SLOT, 0);
        }
        delayTicks = 1;
        return true;
    }

    private static void moveInputBack(Minecraft mc, AnvilMenu handler) {
        if (currentTask == null) return;
        int handlerSlot = toHandlerSlot(currentTask.invSlot);
        if (handlerSlot == -1) return;

        if (handler.getSlot(ANVIL_INPUT_SLOT).hasItem()) {
            click(mc, handler, ANVIL_INPUT_SLOT, 0);
            click(mc, handler, handlerSlot, 0);
        }
        delayTicks = 1;
    }

    private static void click(Minecraft mc, AnvilMenu handler, int slotId, int button) {
        if (mc.gameMode == null || mc.player == null) return;
        MultiVersionCompat.clickSlot(mc, handler.containerId, slotId, button, ClickUtils.ActionType.CLICK, mc.player);
    }

    private static int toHandlerSlot(int invSlot) {
        if (invSlot >= 0 && invSlot < HOTBAR_SIZE) {
            return HOTBAR_START + invSlot;
        }
        if (invSlot >= HOTBAR_SIZE && invSlot < 36) {
            return MAIN_INVENTORY_START + (invSlot - HOTBAR_SIZE);
        }
        return -1;
    }

    private static BlockPos findNearestAnvil(Minecraft mc) {
        BlockPos playerPos = mc.player.blockPosition();
        Vec3 eye = mc.player.getEyePosition();
        BlockPos best = null;
        double bestDistSq = ANVIL_REACH * ANVIL_REACH;
        int r = (int) Math.ceil(ANVIL_REACH);

        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    BlockPos pos = playerPos.offset(dx, dy, dz);
                    BlockState state = mc.level.getBlockState(pos);
                    if (state.is(Blocks.ANVIL) || state.is(Blocks.CHIPPED_ANVIL) || state.is(Blocks.DAMAGED_ANVIL)) {
                        double distSq = eye.distanceToSqr(Vec3.atCenterOf(pos));
                        if (distSq <= bestDistSq) {
                            bestDistSq = distSq;
                            best = pos.immutable();
                        }
                    }
                }
            }
        }
        return best;
    }

    private static void notifyPlayer(Minecraft mc, String msg) {
        if (mc.player != null) {
            MultiVersionCompat.displayClientMessage(mc.player, Component.literal("[AutoRename] " + msg), false);
        }
    }
}
