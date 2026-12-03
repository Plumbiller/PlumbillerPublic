package com.Plumbiller.publicaddon.modules;

import com.Plumbiller.publicaddon.Main;
import meteordevelopment.meteorclient.events.game.SendMessageEvent;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ChatPlumbillificator extends Module {
    private static final int MAX_CHAT_LENGTH = 256;
    private static final Pattern PLUMBILLIFY_PATTERN = Pattern.compile(
            "good|morning|co[mn]|plumbiller",
            Pattern.CASE_INSENSITIVE);

    public ChatPlumbillificator() {
        super(Main.CATEGORY, "chat-plumbillificator",
                "Plumbillificates the messages u send in chat.");
    }

    @EventHandler(priority = EventPriority.HIGH)
    private void onSendMessage(SendMessageEvent event) {
        if (event.message == null || event.message.isEmpty()) {
            return;
        }

        String original = event.message;
        String plumbillified = plumbillify(original);

        if (original.length() <= MAX_CHAT_LENGTH && plumbillified.length() > MAX_CHAT_LENGTH) {
            plumbillified = plumbillified.substring(0, MAX_CHAT_LENGTH);
        }

        event.message = plumbillified;
    }

    public static String plumbillify(String message) {
        if (message == null || message.isEmpty()) {
            return message;
        }

        Matcher matcher = PLUMBILLIFY_PATTERN.matcher(message);
        StringBuilder result = new StringBuilder(message.length());
        int lastEnd = 0;

        while (matcher.find()) {
            result.append(message, lastEnd, matcher.start());
            result.append(replacementFor(matcher.group()));
            lastEnd = matcher.end();
        }

        if (lastEnd == 0) {
            return message;
        }

        result.append(message, lastEnd, message.length());
        return result.toString();
    }

    private static String replacementFor(String matched) {
        String lower = matched.toLowerCase(Locale.ROOT);
        return switch (lower) {
            case "good" -> applyCase(matched, "goon");
            case "morning" -> applyCase(matched, "moaning");
            case "com", "con" -> applyCase(matched, "cum");
            case "plumbiller" -> "Plumbiller (i love u)";
            default -> matched;
        };
    }

    private static String applyCase(String matched, String baseReplacement) {
        boolean allUpper = true;
        for (int i = 0; i < matched.length(); i++) {
            char c = matched.charAt(i);
            if (Character.isLetter(c) && !Character.isUpperCase(c)) {
                allUpper = false;
                break;
            }
        }

        if (allUpper) {
            return baseReplacement.toUpperCase(Locale.ROOT);
        }

        if (Character.isUpperCase(matched.charAt(0))) {
            return Character.toUpperCase(baseReplacement.charAt(0)) + baseReplacement.substring(1);
        }

        return baseReplacement;
    }
}
