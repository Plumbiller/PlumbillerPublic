package com.Plumbiller.publicaddon.core.util;

import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ChatUtils {
    private static final Pattern FORMAT_TOKEN = Pattern.compile("\\((default|highlight|underline)\\)");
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
                .append(parseFormattedText(text, bodyColor));
        sendMsg(msg);
    }

    private static MutableComponent parseFormattedText(String text, ChatFormatting defaultColor) {
        MutableComponent root = Component.empty();
        if (text == null || text.isEmpty()) {
            return root;
        }
        Style currentStyle = Style.EMPTY.withColor(defaultColor);
        Matcher matcher = FORMAT_TOKEN.matcher(text);
        int lastEnd = 0;
        while (matcher.find()) {
            if (matcher.start() > lastEnd) {
                root.append(Component.literal(text.substring(lastEnd, matcher.start())).setStyle(currentStyle));
            }
            String token = matcher.group(1);
            switch (token) {
                case "default" -> currentStyle = Style.EMPTY.withColor(defaultColor);
                case "highlight" -> currentStyle = currentStyle.withColor(ChatFormatting.WHITE);
                case "underline" -> currentStyle = currentStyle.withUnderlined(true);
            }
            lastEnd = matcher.end();
        }
        if (lastEnd < text.length()) {
            root.append(Component.literal(text.substring(lastEnd)).setStyle(currentStyle));
        }
        return root;
    }

    /** Text from somebody else, safe to put into a message: no colour codes, line breaks or format tokens. */
    public static String plain(String text) {
        if (text == null)
            return "";
        String out = text.replaceAll("\u00A7.?", "").replaceAll("\\p{Cntrl}", " ");
        while (FORMAT_TOKEN.matcher(out).find())
            out = FORMAT_TOKEN.matcher(out).replaceAll("");
        return out;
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
