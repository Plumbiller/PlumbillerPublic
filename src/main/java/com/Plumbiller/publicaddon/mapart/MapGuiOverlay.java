package com.Plumbiller.publicaddon.mapart;

import com.Plumbiller.publicaddon.modules.MapartHelper;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.CartographyTableScreen;
import net.minecraft.client.gui.screen.ingame.CraftingScreen;
import net.minecraft.client.gui.screen.ingame.GenericContainerScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.gui.screen.ingame.ShulkerBoxScreen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.BundleContentsComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.screen.slot.Slot;
import net.minecraft.text.Text;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Interactive, repositionable, scalable action button panel inside supported HandledScreens.
 */
public final class MapGuiOverlay {
    private static final int BASE_WIDTH = 72;
    private static final int BASE_HEIGHT = 18;
    private static final int BASE_GAP = 2;
    private static final int DRAG_HEADER_HEIGHT = 14;
    private static final Duration TOOLTIP_DELAY = Duration.ofMillis(120);

    private record ManagedButton(ButtonWidget widget, BooleanSupplier visibleWhen, Runnable dynamicLabelUpdate) {
    }

    private static HandledScreen<?> activeScreen;
    private static int activeGuiX;
    private static int activeGuiY;
    private static int activeBgWidth;
    private static final List<ManagedButton> managedButtons = new ArrayList<>();
    private static ButtonWidget minusBtn;
    private static ButtonWidget plusBtn;
    private static ButtonWidget resetBtn;

    private static boolean editMode;
    private static boolean dragging;
    private static boolean wasLeftMouseDown;
    private static int dragStartMouseX;
    private static int dragStartMouseY;
    private static int dragStartOffX;
    private static int dragStartOffY;

    private static int panelX;
    private static int panelY;
    private static int panelW;
    private static int panelH;

    private MapGuiOverlay() {
    }

    public static boolean isSupportedScreen(Screen screen) {
        return screen instanceof GenericContainerScreen
                || screen instanceof ShulkerBoxScreen
                || screen instanceof InventoryScreen
                || screen instanceof CraftingScreen
                || screen instanceof CartographyTableScreen;
    }

    public static void onScreenClosed() {
        activeScreen = null;
        managedButtons.clear();
        minusBtn = plusBtn = resetBtn = null;
        editMode = false;
        dragging = false;
        wasLeftMouseDown = false;
    }

    public static void onScreenInit(HandledScreen<?> screen, int guiX, int guiY, int bgWidth,
            Consumer<ButtonWidget> addWidget) {
        managedButtons.clear();
        minusBtn = plusBtn = resetBtn = null;
        dragging = false;
        wasLeftMouseDown = false;

        if (!isSupportedScreen(screen)) {
            activeScreen = null;
            return;
        }
        activeScreen = screen;
        activeGuiX = guiX;
        activeGuiY = guiY;
        activeBgWidth = bgWidth;

        boolean isContainer = screen instanceof GenericContainerScreen || screen instanceof ShulkerBoxScreen;
        boolean isInventory = screen instanceof InventoryScreen;
        boolean isCrafter = screen instanceof CraftingScreen || screen instanceof CartographyTableScreen;

        if (isContainer) {
            addButton(addWidget, "Load",
                    "Load unloaded map images in this container (uses a non-map hotbar slot).",
                    () -> {
                        MapartHelper cfg = MapartHelper.get();
                        if (cfg != null)
                            MapGuiActions.loadMapArtFromContainer(cfg);
                    },
                    () -> true, null);

            addButton(addWidget, "Move",
                    "Move 1 map per stack between this container and your inventory.\nHold Shift to move whole stacks.",
                    () -> {
                        MapartHelper cfg = MapartHelper.get();
                        if (cfg != null)
                            MapGuiActions.moveMapArtToFromContainer(cfg, MultiVersionCompat.isShiftDown());
                    },
                    () -> true, null);
        }

        if (isInventory || isCrafter) {
            addButton(addWidget, "Copy",
                    "Duplicate filled maps using empty maps.\nHold Shift to copy multiple stacks.",
                    () -> {
                        MapartHelper cfg = MapartHelper.get();
                        if (cfg != null)
                            MapGuiActions.copyMapArtInInventory(cfg, false);
                    },
                    () -> true, null);
        }

        if (isContainer || isInventory) {
            addButton(addWidget, "B-Load",
                    "Temporarily unpack and load unloaded map images stored inside your bundles.",
                    () -> {
                        MapartHelper cfg = MapartHelper.get();
                        if (cfg != null)
                            MapGuiActions.loadMapArtFromBundles(cfg);
                    },
                    () -> hasBundleInScreen(screen, true), null);

            addButton(addWidget, "B-Move",
                    "Stow loose maps into bundles, or withdraw bundle maps into empty inventory slots.\nHold Shift to move whole stacks.",
                    () -> {
                        MapartHelper cfg = MapartHelper.get();
                        if (cfg != null)
                            MapGuiActions.moveMapArtToFromBundle(cfg, false);
                    },
                    () -> hasBundleInScreen(screen, false), null);
        }

        if (isInventory || isCrafter) {
            addButton(addWidget, "B-Copy",
                    "Copy maps from filled bundle(s) into empty bundle(s) using empty maps.",
                    () -> {
                        MapartHelper cfg = MapartHelper.get();
                        if (cfg != null)
                            MapGuiActions.copyMapArtInInventory(cfg, true);
                    },
                    () -> hasBundleInScreen(screen, true), null);
        }

        ButtonWidget[] editRef = new ButtonWidget[1];
        editRef[0] = addButton(addWidget, "Edit UI",
                "Reposition and resize these buttons.\nDrag the top handle to move, scroll wheel or use -/+ to resize, Reset to restore defaults.",
                () -> {
                    editMode = !editMode;
                    dragging = false;
                    refreshActiveLayout();
                },
                () -> true,
                () -> editRef[0].setMessage(Text.literal(editMode ? "Done" : "Edit UI")));

        minusBtn = createStandaloneButton("-", "Shrink buttons", () -> {
            adjustScale(-0.1);
            refreshActiveLayout();
        });
        plusBtn = createStandaloneButton("+", "Enlarge buttons", () -> {
            adjustScale(0.1);
            refreshActiveLayout();
        });
        resetBtn = createStandaloneButton("Reset", "Reset button position and scale to default", () -> {
            MapartHelper cfg = MapartHelper.get();
            if (cfg != null) {
                cfg.buttonOffsetX.set(4);
                cfg.buttonOffsetY.set(0);
                cfg.buttonScale.set(1.0);
            }
            refreshActiveLayout();
        });
        addWidget.accept(minusBtn);
        addWidget.accept(plusBtn);
        addWidget.accept(resetBtn);

        updateLayout(screen, guiX, guiY, bgWidth);
    }

    private static ButtonWidget addButton(Consumer<ButtonWidget> addWidget, String label, String tooltip,
            Runnable onPress, BooleanSupplier visibleWhen, Runnable dynamicLabelUpdate) {
        ButtonWidget btn = createStandaloneButton(label, tooltip, onPress);
        addWidget.accept(btn);
        managedButtons.add(new ManagedButton(btn, visibleWhen, dynamicLabelUpdate));
        return btn;
    }

    private static ButtonWidget createStandaloneButton(String label, String tooltip, Runnable onPress) {
        ButtonWidget btn = ButtonWidget.builder(Text.literal(label), b -> onPress.run())
                .dimensions(0, 0, BASE_WIDTH, BASE_HEIGHT)
                .build();
        if (tooltip != null && !tooltip.isEmpty()) {
            btn.setTooltip(Tooltip.of(Text.literal(tooltip)));
            btn.setTooltipDelay(TOOLTIP_DELAY);
        }
        return btn;
    }

    private static void refreshActiveLayout() {
        if (activeScreen != null) {
            updateLayout(activeScreen, activeGuiX, activeGuiY, activeBgWidth);
        }
    }

    public static void beforeScreenRender(HandledScreen<?> screen, int guiX, int guiY, int bgWidth,
            int mouseX, int mouseY) {
        if (screen != activeScreen)
            return;

        activeGuiX = guiX;
        activeGuiY = guiY;
        activeBgWidth = bgWidth;

        MapartHelper cfg = MapartHelper.get();
        if (cfg == null || !cfg.isActive() || !cfg.showGuiButtons.get()) {
            hideAll();
            editMode = false;
            dragging = false;
            return;
        }

        handleDragging(screen, cfg, mouseX, mouseY);
        updateLayout(screen, guiX, guiY, bgWidth);
    }

    public static void afterScreenRender(HandledScreen<?> screen, DrawContext context, int mouseX, int mouseY) {
        if (screen != activeScreen || !editMode)
            return;

        MapartHelper cfg = MapartHelper.get();
        if (cfg == null || !cfg.isActive() || !cfg.showGuiButtons.get())
            return;

        int headerY = panelY - DRAG_HEADER_HEIGHT - 2;
        boolean headerHovered = mouseX >= panelX && mouseX <= panelX + panelW
                && mouseY >= headerY && mouseY <= headerY + DRAG_HEADER_HEIGHT;
        int headerBg = (dragging || headerHovered) ? 0xE0244666 : 0xCC182230;
        context.fill(panelX - 2, headerY - 1, panelX + panelW + 2, panelY + panelH + 2, 0x44000000);
        context.fill(panelX, headerY, panelX + panelW, headerY + DRAG_HEADER_HEIGHT, headerBg);
        drawBorder(context, panelX - 2, headerY - 1, panelX + panelW + 2, panelY + panelH + 2, 0xFF00E5FF);

        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc != null && mc.textRenderer != null) {
            String hdr = String.format("Drag (%.1fx)", cfg.buttonScale.get());
            int tw = mc.textRenderer.getWidth(hdr);
            context.drawText(mc.textRenderer, Text.literal(hdr),
                    panelX + Math.max(2, (panelW - tw) / 2),
                    headerY + (DRAG_HEADER_HEIGHT - 8) / 2,
                    0xFFFFFFFF, true);
        }
    }

    private static void drawBorder(DrawContext ctx, int x1, int y1, int x2, int y2, int color) {
        ctx.fill(x1, y1, x2, y1 + 1, color);
        ctx.fill(x1, y2 - 1, x2, y2, color);
        ctx.fill(x1, y1, x1 + 1, y2, color);
        ctx.fill(x2 - 1, y1, x2, y2, color);
    }

    private static void handleDragging(HandledScreen<?> screen, MapartHelper cfg, int mouseX, int mouseY) {
        boolean lmb = MultiVersionCompat.isLeftMouseDown();
        if (editMode) {
            int headerY = panelY - DRAG_HEADER_HEIGHT - 2;
            boolean inDragArea = mouseX >= panelX - 2 && mouseX <= panelX + panelW + 2
                    && mouseY >= headerY - 2 && mouseY <= headerY + DRAG_HEADER_HEIGHT;
            if (lmb && !wasLeftMouseDown && inDragArea) {
                dragging = true;
                dragStartMouseX = mouseX;
                dragStartMouseY = mouseY;
                dragStartOffX = cfg.buttonOffsetX.get();
                dragStartOffY = cfg.buttonOffsetY.get();
            }
            if (dragging && lmb) {
                cfg.buttonOffsetX.set(dragStartOffX + (mouseX - dragStartMouseX));
                cfg.buttonOffsetY.set(dragStartOffY + (mouseY - dragStartMouseY));
            }
        }
        if (!lmb) {
            dragging = false;
        }
        wasLeftMouseDown = lmb;
    }

    private static void updateLayout(HandledScreen<?> screen, int guiX, int guiY, int bgWidth) {
        MapartHelper cfg = MapartHelper.get();
        if (cfg == null || !cfg.isActive() || !cfg.showGuiButtons.get()) {
            hideAll();
            return;
        }

        double s = cfg.buttonScale.get();
        int btnW = Math.max(44, (int) Math.round(BASE_WIDTH * s));
        int btnH = Math.max(12, (int) Math.round(BASE_HEIGHT * s));
        int gap = Math.max(2, (int) Math.round(BASE_GAP * s));

        List<ButtonWidget> visible = new ArrayList<>();
        for (ManagedButton mb : managedButtons) {
            boolean vis = editMode || mb.visibleWhen().getAsBoolean();
            mb.widget().visible = vis;
            if (vis) {
                if (mb.dynamicLabelUpdate() != null) {
                    mb.dynamicLabelUpdate().run();
                }
                visible.add(mb.widget());
            }
        }

        int extraRows = editMode ? 2 : 0;
        int totalRows = visible.size() + extraRows;
        int totalH = totalRows == 0 ? 0 : totalRows * btnH + (totalRows - 1) * gap;

        int rawX = guiX + bgWidth + cfg.buttonOffsetX.get();
        int rawY = guiY + cfg.buttonOffsetY.get();
        int minY = editMode ? DRAG_HEADER_HEIGHT + 4 : 2;
        int x = Math.max(2, Math.min(screen.width - btnW - 2, rawX));
        int y = Math.max(minY, Math.min(screen.height - totalH - 2, rawY));

        panelX = x;
        panelY = y;
        panelW = btnW;
        panelH = totalH;

        int curY = y;
        for (ButtonWidget w : visible) {
            w.setDimensionsAndPosition(btnW, btnH, x, curY);
            curY += btnH + gap;
        }

        if (editMode && minusBtn != null && plusBtn != null && resetBtn != null) {
            int halfW = Math.max(18, (btnW - 2) / 2);
            minusBtn.visible = true;
            plusBtn.visible = true;
            resetBtn.visible = true;
            minusBtn.setDimensionsAndPosition(halfW, btnH, x, curY);
            plusBtn.setDimensionsAndPosition(btnW - halfW - 2, btnH, x + halfW + 2, curY);
            curY += btnH + gap;
            resetBtn.setDimensionsAndPosition(btnW, btnH, x, curY);
        } else if (minusBtn != null && plusBtn != null && resetBtn != null) {
            minusBtn.visible = false;
            plusBtn.visible = false;
            resetBtn.visible = false;
        }
    }

    private static void hideAll() {
        for (ManagedButton mb : managedButtons) {
            mb.widget().visible = false;
        }
        if (minusBtn != null)
            minusBtn.visible = false;
        if (plusBtn != null)
            plusBtn.visible = false;
        if (resetBtn != null)
            resetBtn.visible = false;
    }

    private static void adjustScale(double delta) {
        MapartHelper cfg = MapartHelper.get();
        if (cfg == null)
            return;
        double next = Math.round((cfg.buttonScale.get() + delta) * 10.0) / 10.0;
        next = Math.max(0.6, Math.min(1.8, next));
        cfg.buttonScale.set(next);
    }

    public static boolean onMouseScroll(double vertical) {
        if (!editMode || activeScreen == null)
            return false;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.currentScreen != activeScreen || mc.getWindow() == null)
            return false;
        double mouseX = mc.mouse.getX() * mc.getWindow().getScaledWidth() / Math.max(1, mc.getWindow().getWidth());
        double mouseY = mc.mouse.getY() * mc.getWindow().getScaledHeight() / Math.max(1, mc.getWindow().getHeight());
        int top = panelY - DRAG_HEADER_HEIGHT - 4;
        if (mouseX >= panelX - 4 && mouseX <= panelX + panelW + 4
                && mouseY >= top && mouseY <= panelY + panelH + 4) {
            adjustScale(vertical > 0 ? 0.1 : -0.1);
            return true;
        }
        return false;
    }

    private static boolean hasBundleInScreen(HandledScreen<?> screen, boolean requireMap) {
        if (screen == null || screen.getScreenHandler() == null)
            return false;
        for (Slot slot : screen.getScreenHandler().slots) {
            ItemStack st = slot.getStack();
            if (st.isEmpty())
                continue;
            BundleContentsComponent contents = st.get(DataComponentTypes.BUNDLE_CONTENTS);
            if (contents == null)
                continue;
            if (!requireMap)
                return true;
            for (ItemStack inner : contents.iterate()) {
                if (inner.isOf(Items.FILLED_MAP))
                    return true;
            }
        }
        return false;
    }
}
