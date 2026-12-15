package com.Plumbiller.publicaddon.util.inv;

import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import java.nio.file.Path;
import java.util.Locale;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.storage.LevelResource;

public final class InvUtils {
    private InvUtils() {
    }

    public static Stream<ItemStack> bundleItems(BundleContents contents) {
        return MultiVersionCompat.bundleItems(contents);
    }

    public static Stream<ItemStack> containerNonEmptyItems(ItemContainerContents contents) {
        return MultiVersionCompat.containerNonEmptyItems(contents);
    }

    public static Stream<ItemStack> getAllNestedItems(ItemStack item) {
        if (item == null || item.isEmpty())
            return Stream.empty();
        BundleContents bundle = item.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null) {
            return getAllNestedItems(bundleItems(bundle));
        }
        ItemContainerContents container = item.get(DataComponents.CONTAINER);
        if (container != null) {
            return getAllNestedItems(containerNonEmptyItems(container));
        }
        return Stream.of(item);
    }

    public static Stream<ItemStack> getAllNestedItems(Stream<ItemStack> items) {
        return items.flatMap(InvUtils::getAllNestedItems);
    }

    public static Stream<ItemStack> getAllNestedItemsExcludingBundles(ItemStack item) {
        if (item == null || item.isEmpty())
            return Stream.empty();
        ItemContainerContents container = item.get(DataComponents.CONTAINER);
        if (container != null) {
            return getAllNestedItemsExcludingBundles(containerNonEmptyItems(container));
        }
        return Stream.of(item);
    }

    public static Stream<ItemStack> getAllNestedItemsExcludingBundles(Stream<ItemStack> items) {
        return items.flatMap(InvUtils::getAllNestedItemsExcludingBundles);
    }

    public static String getServerKey() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null)
            return "unknown";
        ServerData info = mc.getCurrentServer();
        if (info != null && info.ip != null) {
            String addr = info.ip.toLowerCase(Locale.ROOT).trim();
            if (addr.equals("connect.2b2t.org") || addr.equals("connect.2b2t.org:25565")
                    || addr.equals("play.2b2t.org") || addr.equals("play.2b2t.org:25565")
                    || addr.equals("2b2t.org:25565")) {
                return "2b2t.org";
            }
            return sanitizeFileSegment(addr);
        }
        if (mc.getSingleplayerServer() != null) {
            String name = MultiVersionCompat.getSingleplayerWorldName(mc);
            return "sp_" + sanitizeFileSegment(name);
        }
        return "unknown";
    }

    public static String sanitizeFileSegment(String input) {
        if (input == null || input.isBlank())
            return "unknown";
        String clean = input.replaceAll("[\\\\/:*?\"<>|]", "_");
        return clean.matches("[. ]+") ? "unknown" : clean;
    }

    public static String formatDuration(long millis) {
        if (millis < 0)
            millis = 0;
        long totalSeconds = millis / 1000L;
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;
        if (hours > 0)
            return String.format("%dh %dm %ds", hours, minutes, seconds);
        if (minutes > 0)
            return String.format("%dm %ds", minutes, seconds);
        return String.format("%ds", seconds);
    }

    public static long setLsb(long input, boolean set) {
        return (input & ~1L) | (set ? 1L : 0L);
    }

    public static long toggleLsb(long input) {
        return input ^ 1L;
    }
}
