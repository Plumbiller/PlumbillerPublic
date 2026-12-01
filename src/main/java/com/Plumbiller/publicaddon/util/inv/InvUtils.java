package com.Plumbiller.publicaddon.util.inv;

import com.google.common.collect.Streams;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.BundleContentsComponent;
import net.minecraft.component.type.ContainerComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.util.WorldSavePath;

import java.nio.file.Path;
import java.util.Locale;
import java.util.stream.Stream;

public final class InvUtils {
    private InvUtils() {
    }

    public static Stream<ItemStack> bundleItems(BundleContentsComponent contents) {
        return contents == null ? Stream.empty() : Streams.stream(contents.iterate());
    }

    public static Stream<ItemStack> containerNonEmptyItems(ContainerComponent contents) {
        return contents == null ? Stream.empty() : contents.streamNonEmpty();
    }

    public static Stream<ItemStack> getAllNestedItems(ItemStack item) {
        if (item == null || item.isEmpty())
            return Stream.empty();
        BundleContentsComponent bundle = item.get(DataComponentTypes.BUNDLE_CONTENTS);
        if (bundle != null) {
            return getAllNestedItems(Streams.stream(bundle.iterateCopy()));
        }
        ContainerComponent container = item.get(DataComponentTypes.CONTAINER);
        if (container != null) {
            return getAllNestedItems(container.streamNonEmpty());
        }
        return Stream.of(item);
    }

    public static Stream<ItemStack> getAllNestedItems(Stream<ItemStack> items) {
        return items.flatMap(InvUtils::getAllNestedItems);
    }

    public static Stream<ItemStack> getAllNestedItemsExcludingBundles(ItemStack item) {
        if (item == null || item.isEmpty())
            return Stream.empty();
        ContainerComponent container = item.get(DataComponentTypes.CONTAINER);
        if (container != null) {
            return getAllNestedItemsExcludingBundles(container.streamNonEmpty());
        }
        return Stream.of(item);
    }

    public static Stream<ItemStack> getAllNestedItemsExcludingBundles(Stream<ItemStack> items) {
        return items.flatMap(InvUtils::getAllNestedItemsExcludingBundles);
    }

    public static String getServerKey() {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null)
            return "unknown";
        ServerInfo info = mc.getCurrentServerEntry();
        if (info != null && info.address != null) {
            String addr = info.address.toLowerCase(Locale.ROOT).trim();
            if (addr.equals("connect.2b2t.org") || addr.equals("connect.2b2t.org:25565")
                    || addr.equals("play.2b2t.org") || addr.equals("play.2b2t.org:25565")
                    || addr.equals("2b2t.org:25565")) {
                return "2b2t.org";
            }
            return sanitizeFileSegment(addr);
        }
        if (mc.getServer() != null) {
            Path root = mc.getServer().getSavePath(WorldSavePath.ROOT);
            String name = root != null && root.getParent() != null ? root.getParent().getFileName().toString()
                    : mc.getServer().getSaveProperties().getLevelName();
            return "sp_" + sanitizeFileSegment(name);
        }
        return "unknown";
    }

    public static String sanitizeFileSegment(String input) {
        if (input == null || input.isBlank())
            return "unknown";
        return input.replaceAll("[\\\\/:*?\"<>|]", "_");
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
