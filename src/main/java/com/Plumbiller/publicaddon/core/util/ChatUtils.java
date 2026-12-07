package com.Plumbiller.publicaddon.core.util;

import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

public final class ChatUtils {
    private ChatUtils() {
    }

    public static void info(String message, Object... args) {
        sendPrefixed(null, ChatFormatting.GRAY, format(message, args));
    }

    public static void info(String prefix, String message, Object... args) {
        sendPrefixed(prefix, ChatFormatting.GRAY, format(message, args));
    }

    public static void warning(String message, Object... args) {
        sendPrefixed(null, ChatFormatting.YELLOW, format(message, args));
    }

    public static void warning(String prefix, String message, Object... args) {
        sendPrefixed(prefix, ChatFormatting.YELLOW, format(message, args));
    }

    public static void error(String message, Object... args) {
        sendPrefixed(null, ChatFormatting.RED, format(message, args));
    }

    public static void error(String prefix, String message, Object... args) {
        sendPrefixed(prefix, ChatFormatting.RED, format(message, args));
    }

    public static void sendMsg(Component message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null && message != null) {
            MultiVersionCompat.displayClientMessage(mc.player, message, false);
        }
    }

    public static void sendMsg(String prefix, Component message) {
        if (message == null)
            return;
        MutableComponent full = Component.literal("[").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(prefix == null || prefix.isBlank() ? "Plumbiller" : prefix)
                        .withStyle(ChatFormatting.AQUA))
                .append(Component.literal("] ").withStyle(ChatFormatting.GRAY))
                .append(message);
        sendMsg(full);
    }

    public static void sendPlayerMsg(String message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.player.connection == null || message == null)
            return;
        if (message.startsWith("/")) {
            mc.player.connection.sendCommand(message.substring(1));
        } else {
            mc.player.connection.sendChat(message);
        }
    }

    private static void sendPrefixed(String prefix, ChatFormatting bodyColor, String text) {
        MutableComponent msg = Component.literal("[").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(prefix == null || prefix.isBlank() ? "Plumbiller" : prefix)
                        .withStyle(ChatFormatting.AQUA))
                .append(Component.literal("] ").withStyle(ChatFormatting.GRAY))
                .append(Component.literal(text).withStyle(bodyColor));
        sendMsg(msg);
    }

    private static String format(String fmt, Object... args) {
        if (fmt == null)
            return "";
        if (args == null || args.length == 0)
            return fmt;
        try {
            return String.format(fmt, args);
        } catch (Exception e) {
            return fmt;
        }
    }
}
