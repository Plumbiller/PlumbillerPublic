package com.Plumbiller.publicaddon.core.util;

import net.minecraft.client.Minecraft;

public final class CoreUtils {
    private CoreUtils() {
    }

    public static boolean canUpdate() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.level != null && mc.player != null;
    }

    public static String nameToTitle(String name) {
        if (name == null || name.isBlank())
            return "";
        String[] parts = name.split("[-_\\s]+");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty())
                continue;
            if (!sb.isEmpty())
                sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0)));
            if (p.length() > 1)
                sb.append(p.substring(1));
        }
        return sb.toString();
    }
}
