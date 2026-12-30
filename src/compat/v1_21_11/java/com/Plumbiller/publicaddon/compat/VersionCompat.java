package com.Plumbiller.publicaddon.compat;

import com.Plumbiller.publicaddon.mapart.MapPreviewTooltip;
import com.Plumbiller.publicaddon.util.inv.ClickUtils;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.apache.commons.lang3.math.Fraction;
import org.lwjgl.glfw.GLFW;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;


public final class VersionCompat {
    private VersionCompat() {
    }

    public static void setScreen(Minecraft mc, Screen screen) {
        if (mc != null) {
            mc.setScreen(screen);
        }
    }

    public static void addRecentChat(String message) {
        Minecraft.getInstance().gui.getChat().addRecentChat(message);
    }

    public static Screen getScreen(Minecraft mc) {
        return mc != null ? mc.screen : null;
    }

    public static boolean hasOverlay(Minecraft mc) {
        return mc != null && mc.getOverlay() != null;
    }

    public static void showTitle(Minecraft mc, Component title, Component subtitle, int fadeIn, int stay,
            int fadeOut) {
        if (mc == null || mc.gui == null) {
            return;
        }
        if (fadeIn >= 0 && stay >= 0 && fadeOut >= 0) {
            mc.gui.setTimes(fadeIn, stay, fadeOut);
        }
        if (title != null) {
            mc.gui.setTitle(title);
        }
        if (subtitle != null) {
            mc.gui.setSubtitle(subtitle);
        }
    }

    public static void displayClientMessage(Player player, Component msg, boolean actionBar) {
        if (player != null && msg != null) {
            player.displayClientMessage(msg, actionBar);
        }
    }

    public static Stream<ItemStack> bundleItems(BundleContents contents) {
        return contents == null ? Stream.empty() : contents.itemCopyStream();
    }

    public static List<ItemStack> bundleItemsList(BundleContents contents) {
        if (contents == null || contents.isEmpty()) {
            return Collections.emptyList();
        }
        List<ItemStack> list = new ArrayList<>(contents.size());
        for (ItemStack item : contents.items()) {
            list.add(item);
        }
        return list;
    }

    public static ItemStack getBundleItem(BundleContents contents, int index) {
        return contents != null ? contents.getItemUnsafe(index) : ItemStack.EMPTY;
    }

    public static Fraction getBundleWeight(BundleContents contents) {
        return contents != null ? contents.weight() : Fraction.ZERO;
    }

    public static Stream<ItemStack> containerNonEmptyItems(ItemContainerContents contents) {
        return contents == null ? Stream.empty() : contents.nonEmptyStream();
    }

    public static void interactEntityAt(MultiPlayerGameMode im, LocalPlayer player, Entity target,
            Vec3 pos, InteractionHand hand) {
        if (im == null || player == null || target == null)
            return;
        EntityHitResult hitResult = new EntityHitResult(target, pos);
        InteractionResult res = im.interactAt(player, target, hitResult, hand);
        if (!res.consumesAction()) {
            im.interact(player, target, hand);
        }
    }

    public static boolean isHudHidden(Minecraft mc) {
        return mc != null && mc.options != null && mc.options.hideGui;
    }

    public static void setDigitsOnlyFilter(EditBox box) {
        if (box != null) {
            box.setFilter(s -> s.isEmpty() || s.chars().allMatch(Character::isDigit));
        }
    }

    public static Stream<BlockPos> withinManhattanStream(BlockPos center, int rx, int ry, int rz) {
        return BlockPos.withinManhattanStream(center, rx, ry, rz);
    }

    public static void clickSlot(Minecraft mc, int syncId, int slotId, int button, ClickUtils.ActionType actionType,
            Player player) {
        if (mc == null || mc.gameMode == null || player == null || actionType == null)
            return;
        ClickType clickType = switch (actionType) {
            case CLICK -> ClickType.PICKUP;
            case SHIFT_CLICK -> ClickType.QUICK_MOVE;
            case HOTBAR_SWAP -> ClickType.SWAP;
            case THROW -> ClickType.THROW;
            case QUICK_CRAFT -> ClickType.QUICK_CRAFT;
            case BUNDLE_SELECT, WAIT -> null;
        };
        if (clickType != null) {
            mc.gameMode.handleInventoryMouseClick(syncId, slotId, button, clickType, player);
        }
    }

    public static boolean isKeyDown(int keyCode) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null)
            return false;
        return InputConstants.isKeyDown(mc.getWindow(), keyCode);
    }

    public static boolean isControlDown() {
        return isKeyDown(InputConstants.KEY_LCONTROL)
                || isKeyDown(InputConstants.KEY_RCONTROL)
                || isKeyDown(GLFW.GLFW_KEY_LEFT_SUPER)
                || isKeyDown(GLFW.GLFW_KEY_RIGHT_SUPER);
    }

    public static boolean isMouseButtonDown(int button) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null)
            return false;
        return GLFW.glfwGetMouseButton(mc.getWindow().handle(), button) == GLFW.GLFW_PRESS;
    }

    public static void getCursorPos(double[] outXY) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.mouseHandler != null) {
            outXY[0] = mc.mouseHandler.xpos();
            outXY[1] = mc.mouseHandler.ypos();
        } else {
            outXY[0] = 0.0;
            outXY[1] = 0.0;
        }
    }

    public static void openUri(URI uri) {
        if (uri != null) {
            Util.getPlatform().openUri(uri);
        }
    }

    public static ClientTooltipComponent createMapPreviewTooltipComponent(MapId mapId, double scale,
            boolean showBackground) {
        return new ClientTooltipComponent() {
            @Override
            public int getHeight(Font textRenderer) {
                return MapPreviewTooltip.computeHeight(scale, showBackground);
            }

            @Override
            public int getWidth(Font textRenderer) {
                return MapPreviewTooltip.computeWidth(scale, showBackground);
            }

            @Override
            public void renderImage(Font textRenderer, int x, int y, int width, int height, GuiGraphics graphics) {
                MapPreviewTooltip.drawMapPreview(new CompatGraphics(graphics), mapId, scale, showBackground, x, y);
            }
        };
    }

    public static void swingHand(net.minecraft.client.player.LocalPlayer player,
            net.minecraft.world.InteractionHand hand) {
        if (player != null && hand != null) {
            player.swing(hand);
        }
    }
}
