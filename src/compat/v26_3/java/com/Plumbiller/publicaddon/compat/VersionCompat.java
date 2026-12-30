package com.Plumbiller.publicaddon.compat;

import com.Plumbiller.publicaddon.mapart.MapPreviewTooltip;
import com.Plumbiller.publicaddon.util.inv.ClickUtils;
import com.mojang.blaze3d.Blaze3D;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.apache.commons.lang3.math.Fraction;
import org.jspecify.annotations.NonNull;
import org.lwjgl.sdl.SDLMouse;

import java.net.URI;
import java.nio.FloatBuffer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;


public final class VersionCompat {
    private VersionCompat() {
    }

    public static void setScreen(Minecraft mc, Screen screen) {
        if (mc != null && mc.gui != null) {
            mc.gui.setScreen(screen);
        }
    }

    public static void addRecentChat(String message) {
        Minecraft.getInstance().gui.hud.getChat().addRecentChat(message);
    }

    public static Screen getScreen(Minecraft mc) {
        return mc != null && mc.gui != null ? mc.gui.screen() : null;
    }

    public static boolean hasOverlay(Minecraft mc) {
        return mc != null && mc.gui != null && mc.gui.overlay() != null;
    }

    public static void showTitle(Minecraft mc, Component title, Component subtitle, int fadeIn, int stay,
            int fadeOut) {
        if (mc == null || mc.gui == null || mc.gui.hud == null) {
            return;
        }
        if (fadeIn >= 0 && stay >= 0 && fadeOut >= 0) {
            mc.gui.hud.setTimes(fadeIn, stay, fadeOut);
        }
        if (title != null) {
            mc.gui.hud.setTitle(title);
        }
        if (subtitle != null) {
            mc.gui.hud.setSubtitle(subtitle);
        }
    }

    public static void displayClientMessage(Player player, Component msg, boolean actionBar) {
        if (player != null && msg != null) {
            if (actionBar) {
                player.sendOverlayMessage(msg);
            } else {
                player.sendSystemMessage(msg);
            }
        }
    }

    public static Stream<ItemStack> bundleItems(BundleContents contents) {
        return contents == null ? Stream.empty() : contents.itemCopies();
    }

    public static List<ItemStack> bundleItemsList(BundleContents contents) {
        if (contents == null || contents.isEmpty()) {
            return Collections.emptyList();
        }
        List<ItemStackTemplate> templates = contents.items();
        List<ItemStack> list = new ArrayList<>(templates.size());
        for (ItemStackTemplate template : templates) {
            list.add(template.create());
        }
        return list;
    }

    public static ItemStack getBundleItem(BundleContents contents, int index) {
        if (contents == null) {
            return ItemStack.EMPTY;
        }
        return contents.items().get(index).create();
    }

    public static Fraction getBundleWeight(BundleContents contents) {
        if (contents == null) {
            return Fraction.ZERO;
        }
        return contents.weight().result().orElse(Fraction.ZERO);
    }

    public static Stream<ItemStack> containerNonEmptyItems(ItemContainerContents contents) {
        return contents == null ? Stream.empty() : contents.nonEmptyItemCopyStream();
    }

    public static void interactEntityAt(MultiPlayerGameMode im, LocalPlayer player, Entity target,
            Vec3 pos, InteractionHand hand) {
        if (im == null || player == null || target == null)
            return;
        im.interact(player, target, new EntityHitResult(target, pos), hand);
    }

    public static boolean isHudHidden(Minecraft mc) {
        return mc != null && mc.gui != null && mc.gui.hud != null && mc.gui.hud.isHidden();
    }

    public static void setDigitsOnlyFilter(EditBox box) {
        if (box != null) {
            box.setResponder(s -> {
                String digits = s.replaceAll("\\D+", "");
                if (!digits.equals(s)) {
                    box.setValue(digits);
                }
            });
        }
    }

    public static Stream<BlockPos> withinManhattanStream(BlockPos center, int rx, int ry, int rz) {
        return StreamSupport.stream(BlockPos.withinClippedManhattan(center, rx, ry, rz).spliterator(), false);
    }

    public static void clickSlot(Minecraft mc, int syncId, int slotId, int button, ClickUtils.ActionType actionType,
            Player player) {
        if (mc == null || mc.gameMode == null || player == null || actionType == null)
            return;
        ContainerInput containerInput = switch (actionType) {
            case CLICK -> ContainerInput.PICKUP;
            case SHIFT_CLICK -> ContainerInput.QUICK_MOVE;
            case HOTBAR_SWAP -> ContainerInput.SWAP;
            case THROW -> ContainerInput.THROW;
            case QUICK_CRAFT -> ContainerInput.QUICK_CRAFT;
            case BUNDLE_SELECT, WAIT -> null;
        };
        if (containerInput != null) {
            mc.gameMode.handleContainerInput(syncId, slotId, button, containerInput, player);
        }
    }

    public static boolean isKeyDown(int keyCode) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null)
            return false;
        return InputConstants.isKeyDown(keyCode);
    }

    public static boolean isControlDown() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.hasControlDown()) {
            return true;
        }
        return isKeyDown(InputConstants.KEY_LCONTROL) || isKeyDown(InputConstants.KEY_RCONTROL);
    }

    public static boolean isMouseButtonDown(int button) {
        int mask = SDLMouse.SDL_GetMouseState((FloatBuffer) null, (FloatBuffer) null);
        return switch (button) {
            case InputConstants.MOUSE_BUTTON_LEFT -> (mask & SDLMouse.SDL_BUTTON_LMASK) != 0;
            case InputConstants.MOUSE_BUTTON_RIGHT -> (mask & SDLMouse.SDL_BUTTON_RMASK) != 0;
            case InputConstants.MOUSE_BUTTON_MIDDLE -> (mask & SDLMouse.SDL_BUTTON_MMASK) != 0;
            case InputConstants.MOUSE_BUTTON_4 -> (mask & SDLMouse.SDL_BUTTON_X1MASK) != 0;
            case InputConstants.MOUSE_BUTTON_5 -> (mask & SDLMouse.SDL_BUTTON_X2MASK) != 0;
            default -> false;
        };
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
            Blaze3D.openUri(uri);
        }
    }

    public static ClientTooltipComponent createMapPreviewTooltipComponent(MapId mapId, double scale,
            boolean showBackground) {
        return new ClientTooltipComponent() {
            @Override
            public int getHeight(@NonNull Font textRenderer) {
                return MapPreviewTooltip.computeHeight(scale, showBackground);
            }

            @Override
            public int getWidth(@NonNull Font textRenderer) {
                return MapPreviewTooltip.computeWidth(scale, showBackground);
            }

            @Override
            public void extractImage(@NonNull Font textRenderer, int x, int y, int width, int height,
                    GuiGraphicsExtractor graphics) {
                MapPreviewTooltip.drawMapPreview(new CompatGraphics(graphics), mapId, scale, showBackground, x, y);
            }
        };
    }

    public static void swingHand(net.minecraft.client.player.LocalPlayer player,
            net.minecraft.world.InteractionHand hand) {
        if (player != null && hand != null) {
            player.swing(hand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
        }
    }
}
