package com.Plumbiller.publicaddon.util;

import java.util.regex.Pattern;
import net.minecraft.ChatFormatting;

public final class ChatMessageUtil {
    private static final Pattern LEADING_TIMESTAMP_PATTERN = Pattern.compile(
            "^(?:\\s*(?:[\\[(<]\\s*\\d{1,2}:\\d{2}(?::\\d{2})?(?:\\s*[AaPp][Mm])?\\s*[\\])>]\\s*|\\d{1,2}:\\d{2}(?::\\d{2})?(?:\\s*[AaPp][Mm])?\\s+))+");
    private static final Pattern PLAYER_HEAD_PATTERN = Pattern.compile("\\[unknown player head\\]\\s*");

    private ChatMessageUtil() {
    }

    /**
     * Strips Minecraft formatting codes, leading chat timestamps, and inline player head tokens.
     */
    public static String normalizeChatMessage(String rawMessage) {
        String stripped = ChatFormatting.stripFormatting(rawMessage);
        if (stripped == null) {
            return null;
        }
        String withoutTimestamp = LEADING_TIMESTAMP_PATTERN.matcher(stripped).replaceFirst("");
        return PLAYER_HEAD_PATTERN.matcher(withoutTimestamp).replaceAll("");
    }

    /**
     * Strips non-username characters (such as head glyphs or extra whitespace) from a captured player name.
     */
    public static String cleanPlayerName(String rawPlayer) {
        if (rawPlayer == null) {
            return "";
        }
        return rawPlayer.replaceAll("[^a-zA-Z0-9_.]", "");
    }
}
