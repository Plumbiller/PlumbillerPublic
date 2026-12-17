package com.Plumbiller.publicaddon.modules;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import com.Plumbiller.publicaddon.util.inv.ClickUtils;
import com.Plumbiller.publicaddon.core.event.OpenScreenEvent;
import com.Plumbiller.publicaddon.core.event.TickEvent;
import com.Plumbiller.publicaddon.core.settings.*;
import com.Plumbiller.publicaddon.core.systems.Module;
import com.Plumbiller.publicaddon.core.util.CoreUtils;
import com.Plumbiller.publicaddon.core.event.EventHandler;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.network.protocol.game.ServerboundRenameItemPacket;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

public class AutoRename extends Module {
    private static final int ANVIL_INPUT_SLOT = 0;
    private static final int ANVIL_OUTPUT_SLOT = 2;
    private static final int MAIN_INVENTORY_START = 3;
    private static final int HOTBAR_START = 30;
    private static final int HOTBAR_SIZE = 9;
    private static final int MAX_WAIT_TICKS = 40;

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<List<Item>> targets = sgGeneral.add(new ItemListSetting.Builder()
            .name("items")
            .description("Items that should be renamed when an anvil is open.")
            .defaultValue(List.of())
            .build());

    private final Setting<Boolean> usePrefix = sgGeneral.add(new BoolSetting.Builder()
            .name("use-prefix")
            .description("Adds a prefix before the base name.")
            .defaultValue(false)
            .build());

    private final Setting<String> prefixText = sgGeneral.add(new StringSetting.Builder()
            .name("prefix-text")
            .description("Text used as prefix when enabled.")
            .defaultValue("")
            .visible(usePrefix::get)
            .build());

    private final Setting<Boolean> useSuffix = sgGeneral.add(new BoolSetting.Builder()
            .name("use-suffix")
            .description("Adds a suffix after the base name.")
            .defaultValue(false)
            .build());

    private final Setting<String> suffixText = sgGeneral.add(new StringSetting.Builder()
            .name("suffix-text")
            .description("Text used as suffix when enabled.")
            .defaultValue("")
            .visible(useSuffix::get)
            .build());

    private final Setting<Boolean> keepOriginal = sgGeneral.add(new BoolSetting.Builder()
            .name("keep-original-name")
            .description("Keeps the default item name between the prefix and suffix.")
            .defaultValue(true)
            .build());

    private final Setting<String> replacementText = sgGeneral.add(new StringSetting.Builder()
            .name("replacement-text")
            .description("Base name to use when not keeping the original name.")
            .defaultValue("")
            .visible(() -> !keepOriginal.get())
            .build());

    private final Setting<Boolean> dropRenamed = sgGeneral.add(new BoolSetting.Builder()
            .name("drop-renamed")
            .description("Drops renamed items onto the ground instead of returning them to your inventory.")
            .defaultValue(true)
            .build());

    private final Setting<Integer> delay = sgGeneral.add(new IntSetting.Builder()
            .name("delay")
            .description("The delay in ticks between actions.")
            .defaultValue(2)
            .min(0)
            .sliderRange(0, 20)
            .build());

    private final Deque<RenameTask> renameQueue = new ArrayDeque<>();
    private boolean scanned = false;
    private Stage stage = Stage.IDLE;
    private RenameTask currentTask = null;
    private int waitTicks = 0;
    private int delayTicks = 0;

    public AutoRename() {
        super(Main.CATEGORY, "auto-rename", "Automatically renames items in an anvil.");
    }

    @Override
    public void onActivate() {
        resetState();
    }

    @Override
    public void onDeactivate() {
        resetState();
    }

    @EventHandler
    public void onScreenChange(OpenScreenEvent event) {
        if (event.screen instanceof AnvilScreen) {
            scanInventoryForRenames();
        } else {
            resetState();
        }
    }

    private void scanInventoryForRenames() {
        renameQueue.clear();
        scanned = true;

        if (mc.player == null || targets.get().isEmpty())
            return;

        for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++) {
            ItemStack stack = mc.player.getInventory().getItem(i);
            if (stack.isEmpty() || !targets.get().contains(stack.getItem()))
                continue;

            String targetName = buildTargetName(stack);
            String currentName = stack.getHoverName().getString();

            if (!currentName.equals(targetName) && !alreadyHasCorrectName(currentName, targetName)) {
                renameQueue.add(new RenameTask(i, targetName));
            }
        }
    }

    @EventHandler
    public void onTick(TickEvent.Post event) {
        if (!CoreUtils.canUpdate() || mc.player == null || mc.gameMode == null
                || !(mc.player.containerMenu instanceof AnvilMenu handler)) {
            resetState();
            return;
        }

        if (!scanned) {
            scanInventoryForRenames();
        }

        if (renameQueue.isEmpty() && stage == Stage.IDLE) {
            return;
        }

        if (delayTicks > 0) {
            delayTicks--;
            return;
        }

        switch (stage) {
            case IDLE -> tryStartNextRename(handler);
            case WAITING_FOR_ITEM_IN_SLOT_0 -> waitForItemInSlot0(handler);
            case WAITING_OUTPUT -> waitForOutput(handler);
            case RETURNING -> returnRenamedItem(handler);
        }
    }

    private void tryStartNextRename(AnvilMenu handler) {
        if (!handler.getCarried().isEmpty() || handler.getSlot(ANVIL_INPUT_SLOT).hasItem()
                || handler.getSlot(ANVIL_OUTPUT_SLOT).hasItem()) {
            return;
        }

        currentTask = renameQueue.poll();
        if (currentTask == null) {
            return;
        }

        if (moveToInput(handler, currentTask.slot)) {
            stage = Stage.WAITING_FOR_ITEM_IN_SLOT_0;
            waitTicks = 0;
        } else {
            currentTask = null;
        }
    }

    private void waitForItemInSlot0(AnvilMenu handler) {
        waitTicks++;
        if (handler.getSlot(ANVIL_INPUT_SLOT).hasItem()) {
            sendRenamePacket(currentTask.targetName);
            stage = Stage.WAITING_OUTPUT;
            waitTicks = 0;
        } else if (waitTicks > MAX_WAIT_TICKS) {
            currentTask = null;
            stage = Stage.IDLE;
        }
    }

    private void waitForOutput(AnvilMenu handler) {
        waitTicks++;
        if (handler.getSlot(ANVIL_OUTPUT_SLOT).hasItem()) {
            stage = Stage.RETURNING;
            delayTicks = delay.get();
        } else if (waitTicks > MAX_WAIT_TICKS || !handler.getSlot(ANVIL_INPUT_SLOT).hasItem()) {
            moveInputBack(handler);
            currentTask = null;
            stage = Stage.IDLE;
        }
    }

    private void returnRenamedItem(AnvilMenu handler) {
        click(handler, ANVIL_OUTPUT_SLOT);
        if (dropRenamed.get()) {
            click(handler, -999);
        } else if (currentTask != null) {
            int handlerSlot = toHandlerSlot(currentTask.slot);
            if (handlerSlot != -1) {
                click(handler, handlerSlot);
            }
        }
        delayTicks = delay.get();
        currentTask = null;
        stage = Stage.IDLE;
    }

    private boolean moveToInput(AnvilMenu handler, int invSlot) {
        if (mc.player == null)
            return false;
        int handlerSlot = toHandlerSlot(invSlot);
        if (handlerSlot == -1)
            return false;

        click(handler, handlerSlot);
        click(handler, ANVIL_INPUT_SLOT);
        delayTicks = delay.get();
        return true;
    }

    private void moveInputBack(AnvilMenu handler) {
        if (currentTask == null)
            return;
        int handlerSlot = toHandlerSlot(currentTask.slot);
        if (handlerSlot == -1)
            return;

        if (handler.getSlot(ANVIL_INPUT_SLOT).hasItem()) {
            click(handler, ANVIL_INPUT_SLOT);
            click(handler, handlerSlot);
        }
        delayTicks = delay.get();
    }

    private void click(AnvilMenu handler, int slotId) {
        if (mc.gameMode == null || mc.player == null)
            return;
        MultiVersionCompat.clickSlot(mc, handler.containerId, slotId, 0, ClickUtils.ActionType.CLICK, mc.player);
    }

    private void sendRenamePacket(String name) {
        if (mc.player == null || mc.player.connection == null)
            return;
        mc.player.connection.send(new ServerboundRenameItemPacket(name));
    }

    private boolean alreadyHasCorrectName(String currentName, String targetName) {
        if (!usePrefix.get() && !useSuffix.get()) {
            return currentName.equals(targetName);
        }

        boolean hasPrefix = !usePrefix.get() || currentName.startsWith(prefixText.get());
        boolean hasSuffix = !useSuffix.get() || currentName.endsWith(suffixText.get());
        return hasPrefix && hasSuffix;
    }

    private String buildTargetName(ItemStack stack) {
        String base = keepOriginal.get() ? stack.getHoverName().getString() : replacementText.get();

        StringBuilder builder = new StringBuilder();
        if (usePrefix.get())
            builder.append(prefixText.get());
        builder.append(base);
        if (useSuffix.get())
            builder.append(suffixText.get());

        String finalName = builder.toString();
        return finalName.length() > 50 ? finalName.substring(0, 50) : finalName;
    }

    private int toHandlerSlot(int invSlot) {
        if (invSlot < 0 || mc.player == null)
            return -1;
        if (invSlot >= HOTBAR_SIZE && invSlot < mc.player.getInventory().getContainerSize()) {
            return MAIN_INVENTORY_START + (invSlot - HOTBAR_SIZE);
        }
        if (invSlot < HOTBAR_SIZE)
            return HOTBAR_START + invSlot;
        return -1;
    }

    private void resetState() {
        renameQueue.clear();
        scanned = false;
        stage = Stage.IDLE;
        currentTask = null;
        waitTicks = 0;
        delayTicks = 0;
    }

    private record RenameTask(int slot, String targetName) {
    }

    private enum Stage {
        IDLE,
        WAITING_FOR_ITEM_IN_SLOT_0,
        WAITING_OUTPUT,
        RETURNING
    }
}