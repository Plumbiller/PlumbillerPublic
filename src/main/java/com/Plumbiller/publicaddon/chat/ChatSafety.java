package com.Plumbiller.publicaddon.chat;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;

/** Checks on everything that reaches the chat from outside: names, texts, addresses. */
public final class ChatSafety {
    private static final char SECTION_SIGN = '§';
    private static final char JOINER = '‍';
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_.]{1,32}");
    private static final Pattern SKIN_NAME = Pattern.compile("\\.?[A-Za-z0-9_-]{1,36}");
    private static final Pattern PRIVATE_IPV4 = Pattern.compile(
            "(?:0|10|127)(?:\\.\\d{1,3}){3}|192\\.168(?:\\.\\d{1,3}){2}|169\\.254(?:\\.\\d{1,3}){2}"
                    + "|172\\.(?:1[6-9]|2\\d|3[01])(?:\\.\\d{1,3}){2}"
                    + "|100\\.(?:6[4-9]|[7-9]\\d|1[01]\\d|12[0-7])(?:\\.\\d{1,3}){2}");

    private ChatSafety() {
    }

    public static boolean isName(String name) {
        return name != null && NAME.matcher(name).matches();
    }

    public static boolean isSkinName(String name) {
        return name != null && SKIN_NAME.matcher(name).matches();
    }

    /** Text without colour codes and control characters. Line breaks stay. */
    public static String text(String raw) {
        if (raw == null)
            return null;
        StringBuilder out = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); ++i) {
            char c = raw.charAt(i);
            if (c == SECTION_SIGN) {
                ++i;
            } else if (c == '\n' || c == JOINER
                    || !Character.isISOControl(c) && Character.getType(c) != Character.FORMAT) {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** One line of {@link #text}. */
    public static String line(String raw) {
        return raw == null ? null : text(raw).replace('\n', ' ').trim();
    }

    /** https, or plain http to a relay on this computer. */
    public static boolean isRelayUrl(String url) {
        try {
            URI uri = URI.create(url);
            if (uri.getHost() == null || uri.getUserInfo() != null)
                return false;
            if ("https".equalsIgnoreCase(uri.getScheme()))
                return true;
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            return "http".equalsIgnoreCase(uri.getScheme())
                    && (host.equals("localhost") || host.equals("127.0.0.1") || host.equals("[::1]"));
        } catch (Exception e) {
            return false;
        }
    }

    /** True for addresses that only mean something inside a home or office network. */
    public static boolean isPrivateServer(String address) {
        if (address == null)
            return false;
        String host = address.trim().toLowerCase(Locale.ROOT);
        if (host.startsWith("[")) {
            int end = host.indexOf(']');
            host = host.substring(1, end < 0 ? host.length() : end);
        } else if (host.indexOf(':') >= 0 && host.indexOf(':') == host.lastIndexOf(':')) {
            host = host.substring(0, host.indexOf(':'));
        }
        while (host.endsWith("."))
            host = host.substring(0, host.length() - 1);
        if (host.startsWith("::ffff:"))
            return isPrivateServer(host.substring(7));
        if (host.contains(":"))
            return host.equals("::1") || host.startsWith("fe80:") || host.startsWith("fc") || host.startsWith("fd");
        return PRIVATE_IPV4.matcher(host).matches() || !host.contains(".") || host.endsWith(".local")
                || host.endsWith(".lan") || host.endsWith(".internal") || host.endsWith(".home.arpa");
    }
}
