package com.Plumbiller.publicaddon.util.future;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.Optional;

/**
 * Extracts protocol translation metadata markers from {@link DataComponents#CUSTOM_DATA}
 * on rewritten server-to-client item stacks.
 */
public final class ViaVersionItemHelper {
    private ViaVersionItemHelper() {
    }

    public static CompoundTag getCustomDataTag(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
        return cd != null && !cd.isEmpty() ? cd.copyTag() : null;
    }

    public static String extractFutureIdFromCustomData(ItemStack stack) {
        CompoundTag root = getCustomDataTag(stack);
        if (root == null) {
            return null;
        }
        return extractFromTagRecursive(root, 0);
    }

    private static String extractFromTagRecursive(CompoundTag tag, int depth) {
        if (tag == null || depth > 4) {
            return null;
        }

        // 1. Prefer explicit string identifiers first
        for (String key : tag.keySet()) {
            if (isIdKey(key)) {
                Optional<String> s = tag.getString(key);
                if (s.isPresent()) {
                    String candidate = cleanIfDiffItem(s.get());
                    if (candidate != null) {
                        return candidate;
                    }
                }
            }
        }

        // 2. Check nested compounds (e.g. ViaVersion / ViaBackwards custom payloads)
        for (String key : tag.keySet()) {
            if (key.startsWith("VV|") || key.startsWith("VB|")
                    || key.equalsIgnoreCase("viaversion") || key.equalsIgnoreCase("viafabricplus")) {
                Optional<CompoundTag> sub = tag.getCompound(key);
                if (sub.isPresent()) {
                    String found = extractFromTagRecursive(sub.get(), depth + 1);
                    if (found != null) {
                        return found;
                    }
                }
            }
        }

        // 3. Numeric protocol ID fallback (e.g. "VB|Protocol26_3To26_2|id": 1235)
        for (String key : tag.keySet()) {
            if (isIdKey(key)) {
                Optional<Integer> rawInt = tag.getInt(key);
                if (rawInt.isPresent()) {
                    String byId = FutureItemRegistry.getIdByRawProtocolId(rawInt.get());
                    if (byId != null) {
                        return byId;
                    }
                }
            }
        }
        return null;
    }

    private static boolean isIdKey(String key) {
        return key.equals("real_item_id")
                || key.equals("RealId")
                || key.equals("id")
                || key.equals("vv_id")
                || key.equals("original_id")
                || (key.startsWith("VV|") && key.endsWith("|id"))
                || (key.startsWith("VB|") && key.endsWith("|id"))
                || key.startsWith("VV|")
                || key.startsWith("VB|");
    }

    private static String cleanIfDiffItem(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.contains("minecraft:")) {
            int idx = trimmed.indexOf("minecraft:");
            String sub = trimmed.substring(idx + "minecraft:".length());
            int end = 0;
            while (end < sub.length()) {
                char c = sub.charAt(end);
                if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-') {
                    end++;
                } else {
                    break;
                }
            }
            if (end > 0) {
                String clean = sub.substring(0, end);
                if (FutureItemRegistry.isDiffFutureItem(clean)) {
                    return clean;
                }
            }
        }
        String clean = FutureItemRegistry.cleanItemId(trimmed);
        return FutureItemRegistry.isDiffFutureItem(clean) ? clean : null;
    }
}
