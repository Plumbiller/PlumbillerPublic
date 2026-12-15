package com.Plumbiller.publicaddon.util;

import com.Plumbiller.publicaddon.compat.CompatGraphics;
import com.Plumbiller.publicaddon.compat.VersionCompat;
import com.Plumbiller.publicaddon.util.inv.ClickUtils;
import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import org.apache.commons.lang3.math.Fraction;

import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;


public final class MultiVersionCompat {
    private MultiVersionCompat() {
    }

    public static void setScreen(Screen screen) {
        VersionCompat.setScreen(Minecraft.getInstance(), screen);
    }

    public static void setScreen(Minecraft mc, Screen screen) {
        VersionCompat.setScreen(mc, screen);
    }

    public static Screen getScreen() {
        return VersionCompat.getScreen(Minecraft.getInstance());
    }

    public static Screen getScreen(Minecraft mc) {
        return VersionCompat.getScreen(mc);
    }

    public static boolean hasOverlay(Minecraft mc) {
        return VersionCompat.hasOverlay(mc);
    }

    public static void showTitle(Minecraft mc, Component title, Component subtitle, int fadeIn, int stay,
            int fadeOut) {
        VersionCompat.showTitle(mc, title, subtitle, fadeIn, stay, fadeOut);
    }

    public static void displayClientMessage(Player player, Component msg, boolean actionBar) {
        VersionCompat.displayClientMessage(player, msg, actionBar);
    }

    public static void displayClientMessage(Minecraft mc, Component msg, boolean actionBar) {
        if (mc != null && mc.player != null) {
            VersionCompat.displayClientMessage(mc.player, msg, actionBar);
        }
    }

    public static Stream<ItemStack> bundleItems(BundleContents contents) {
        return VersionCompat.bundleItems(contents);
    }

    public static List<ItemStack> bundleItemsList(BundleContents contents) {
        return VersionCompat.bundleItemsList(contents);
    }

    public static ItemStack getBundleItem(BundleContents contents, int index) {
        return VersionCompat.getBundleItem(contents, index);
    }

    public static Fraction getBundleWeight(BundleContents contents) {
        return VersionCompat.getBundleWeight(contents);
    }

    public static Stream<ItemStack> containerNonEmptyItems(ItemContainerContents contents) {
        return VersionCompat.containerNonEmptyItems(contents);
    }

    public static String getSingleplayerWorldName(Minecraft mc) {
        if (mc == null || mc.getSingleplayerServer() == null) {
            return "Singleplayer";
        }
        try {
            Path root = mc.getSingleplayerServer().getWorldPath(LevelResource.ROOT);
            if (root != null && root.getParent() != null && root.getParent().getFileName() != null) {
                return root.getParent().getFileName().toString();
            }
        } catch (Exception ignored) {
        }
        return "Singleplayer";
    }

    public static String getProfileName(GameProfile profile) {
        return profile != null ? profile.name() : null;
    }

    public static UUID getProfileId(GameProfile profile) {
        return profile != null ? profile.id() : null;
    }

    public static Level getEntityWorld(Entity entity) {
        return entity != null ? entity.level() : null;
    }

    public static String getWorldDimensionId(Level world) {
        if (world == null)
            return "minecraft:overworld";
        return world.dimension().identifier().toString();
    }

    public static int getSelectedSlot(Inventory inv) {
        return inv != null ? inv.getSelectedSlot() : 0;
    }

    public static void setSelectedSlot(Inventory inv, int slot) {
        if (inv != null) {
            inv.setSelectedSlot(slot);
        }
    }

    public static NonNullList<ItemStack> getMainStacks(Inventory inv) {
        return inv != null ? inv.getNonEquipmentItems() : null;
    }

    public static void drawText(CompatGraphics context, Font textRenderer, Component text, int x, int y, int color,
            boolean shadow) {
        context.drawString(textRenderer, text, x, y, color, shadow);
    }

    public static void drawTexture(CompatGraphics context, Identifier texture, int x, int y, int width, int height,
            boolean ignoredLegacyElevateZ) {
        context.drawTexture(texture, x, y, width, height);
    }

    public static ClickEvent copyToClipboard(String text) {
        return new ClickEvent.CopyToClipboard(text);
    }

    public static ClickEvent openFile(String path) {
        return new ClickEvent.OpenFile(path);
    }

    public static HoverEvent showText(Component text) {
        return new HoverEvent.ShowText(text);
    }

    public static void interactEntityAt(MultiPlayerGameMode im, LocalPlayer player, Entity target,
            Vec3 pos, InteractionHand hand) {
        VersionCompat.interactEntityAt(im, player, target, pos, hand);
    }

    public static boolean isHudHidden(Minecraft mc) {
        return VersionCompat.isHudHidden(mc);
    }

    public static void setDigitsOnlyFilter(EditBox box) {
        VersionCompat.setDigitsOnlyFilter(box);
    }

    public static Stream<BlockPos> withinManhattanStream(BlockPos center, int rx, int ry, int rz) {
        return VersionCompat.withinManhattanStream(center, rx, ry, rz);
    }

    public static boolean isFormatFormatting(ChatFormatting formatting) {
        return formatting == ChatFormatting.OBFUSCATED
                || formatting == ChatFormatting.BOLD
                || formatting == ChatFormatting.STRIKETHROUGH
                || formatting == ChatFormatting.UNDERLINE
                || formatting == ChatFormatting.ITALIC;
    }

    public static boolean isColorFormatting(ChatFormatting formatting) {
        return formatting != null && formatting != ChatFormatting.RESET && !isFormatFormatting(formatting);
    }

    public static void clickSlot(Minecraft mc, int syncId, int slotId, int button, ClickUtils.ActionType actionType,
            Player player) {
        VersionCompat.clickSlot(mc, syncId, slotId, button, actionType, player);
    }

    public static void swingHand(LocalPlayer player, InteractionHand hand) {
        VersionCompat.swingHand(player, hand);
    }

    public static boolean isKeyDown(int keyCode) {
        return VersionCompat.isKeyDown(keyCode);
    }

    public static boolean isMouseButtonDown(int button) {
        return VersionCompat.isMouseButtonDown(button);
    }

    public static void getCursorPos(double[] outXY) {
        VersionCompat.getCursorPos(outXY);
    }

    public static boolean isControlDown() {
        return VersionCompat.isControlDown();
    }

    public static boolean isShiftDown() {
        return VersionCompat.isKeyDown(InputConstants.KEY_LSHIFT)
                || VersionCompat.isKeyDown(InputConstants.KEY_RSHIFT);
    }

    public static boolean isAltDown() {
        return VersionCompat.isKeyDown(InputConstants.KEY_LALT)
                || VersionCompat.isKeyDown(InputConstants.KEY_RALT);
    }

    public static boolean isLeftMouseDown() {
        return VersionCompat.isMouseButtonDown(InputConstants.MOUSE_BUTTON_LEFT);
    }

    public static boolean isRightMouseDown() {
        return VersionCompat.isMouseButtonDown(InputConstants.MOUSE_BUTTON_RIGHT);
    }

    public static void openUri(URI uri) {
        VersionCompat.openUri(uri);
    }
}
