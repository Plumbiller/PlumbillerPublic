package com.Plumbiller.publicaddon.util.future;

import com.Plumbiller.publicaddon.modules.DisplayFutureItems;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemLore;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Resolves rewritten placeholder stacks to future-version item IDs belonging strictly
 * to the DIFF set between the running client version and the latest Minecraft release.
 */
public final class ViaFutureResolver {
    private static final Pattern VB_ITEM_PATTERN = Pattern.compile("vb\\.(?:item|block)\\.([a-z0-9_\\-]+)");
    private static final Pattern MC_KEY_PATTERN = Pattern.compile("(?:item|block)\\.minecraft\\.([a-z0-9_\\-]+)");
    private static final Pattern MINECRAFT_ID_PATTERN = Pattern.compile("minecraft:([a-z0-9_\\-]+)");
    private static final Pattern VERSION_NAME_PATTERN = Pattern.compile("^\\d+\\.\\d+(?:\\.\\d+)?\\s+(.+)$");

    private static final Map<Integer, String> STACK_ID_CACHE = new ConcurrentHashMap<>();

    private ViaFutureResolver() {
    }

    public static void clearCache() {
        STACK_ID_CACHE.clear();
    }

    public static String resolveFutureItemId(ItemStack stack, int containerId, int slot) {
        if (stack == null || stack.isEmpty() || !FutureItemRegistry.isReady()) {
            return null;
        }

        // Fast slot override check if caller provided container coordinates
        if (containerId >= 0 && slot >= 0) {
            String tracked = DisplayFutureItems.getFutureItemInSlot(containerId, slot);
            if (tracked != null && FutureItemRegistry.isDiffFutureItem(tracked)) {
                return tracked;
            }
        }

        int identityKey = System.identityHashCode(stack);
        String cached = STACK_ID_CACHE.get(identityKey);
        if (cached != null) {
            return cached.isEmpty() ? null : cached;
        }

        String resolved = doResolve(stack);
        if (resolved != null && !FutureItemRegistry.isDiffFutureItem(resolved)) {
            resolved = null;
        }
        if (STACK_ID_CACHE.size() > 8192) {
            STACK_ID_CACHE.clear();
        }
        STACK_ID_CACHE.put(identityKey, resolved != null ? resolved : "");
        return resolved;
    }

    private static String doResolve(ItemStack stack) {
        // 1. CustomModelData strings injected by modern protocol translators (e.g. strings=[minecraft:straw_bed])
        CustomModelData cmd = stack.get(DataComponents.CUSTOM_MODEL_DATA);
        if (cmd != null) {
            List<String> strings = cmd.strings();
            if (strings != null) {
                for (String s : strings) {
                    String candidate = matchCandidateId(s);
                    if (candidate != null) {
                        return candidate;
                    }
                }
            }
        }

        // 2. ItemModel component pointing directly to a future identifier
        Identifier itemModel = stack.get(DataComponents.ITEM_MODEL);
        if (itemModel != null) {
            String candidate = FutureItemRegistry.cleanItemId(itemModel.getPath());
            if (FutureItemRegistry.isDiffFutureItem(candidate)) {
                return candidate;
            }
        }

        // 3. Translatable keys, version-prefixed names ("26.2 Sulfur Cube Bucket"), or localized names
        String fromCustomName = extractFromComponent(stack.get(DataComponents.CUSTOM_NAME), 0);
        if (fromCustomName != null) {
            return fromCustomName;
        }
        String fromItemName = extractFromComponent(stack.get(DataComponents.ITEM_NAME), 0);
        if (fromItemName != null) {
            return fromItemName;
        }

        // 4. CustomData component markers ("VV|...", "VB|Protocol...|id", etc.)
        String fromCustomData = ViaVersionItemHelper.extractFutureIdFromCustomData(stack);
        if (fromCustomData != null) {
            return fromCustomData;
        }

        // 5. Fallback hover name text (handles merged/default component names with version prefix)
        try {
            String hover = stack.getHoverName().getString();
            String fromHover = matchTextToDiffId(hover);
            if (fromHover != null) {
                return fromHover;
            }
        } catch (Exception ignored) {
        }

        // 6. Lore lines containing minecraft:<id>
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore != null) {
            for (Component line : lore.lines()) {
                String matched = extractFromComponent(line, 0);
                if (matched != null) {
                    return matched;
                }
            }
        }

        return null;
    }

    private static String extractFromComponent(Component component, int depth) {
        if (component == null || depth > 5) {
            return null;
        }

        if (component.getContents() instanceof TranslatableContents tc) {
            String key = tc.getKey();
            if (key != null && !key.isEmpty()) {
                Matcher vb = VB_ITEM_PATTERN.matcher(key.toLowerCase(Locale.ROOT));
                if (vb.find()) {
                    String candidate = vb.group(1);
                    if (FutureItemRegistry.isDiffFutureItem(candidate)) {
                        return candidate;
                    }
                }
                Matcher mc = MC_KEY_PATTERN.matcher(key.toLowerCase(Locale.ROOT));
                if (mc.find()) {
                    String candidate = mc.group(1);
                    if (FutureItemRegistry.isDiffFutureItem(candidate)) {
                        return candidate;
                    }
                }
            }
            String fallback = tc.getFallback();
            if (fallback != null && !fallback.isEmpty()) {
                String fromFallback = matchTextToDiffId(fallback);
                if (fromFallback != null) {
                    return fromFallback;
                }
            }
        }

        String text = component.getString();
        String fromText = matchTextToDiffId(text);
        if (fromText != null) {
            return fromText;
        }

        for (Component sibling : component.getSiblings()) {
            String sub = extractFromComponent(sibling, depth + 1);
            if (sub != null) {
                return sub;
            }
        }
        return null;
    }

    private static String matchTextToDiffId(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String trimmed = text.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);

        Matcher vb = VB_ITEM_PATTERN.matcher(lower);
        if (vb.find()) {
            String candidate = vb.group(1);
            if (FutureItemRegistry.isDiffFutureItem(candidate)) {
                return candidate;
            }
        }

        Matcher m = MINECRAFT_ID_PATTERN.matcher(lower);
        while (m.find()) {
            String candidate = m.group(1);
            if (FutureItemRegistry.isDiffFutureItem(candidate)) {
                return candidate;
            }
        }

        Matcher keyMatcher = MC_KEY_PATTERN.matcher(lower);
        if (keyMatcher.find()) {
            String candidate = keyMatcher.group(1);
            if (FutureItemRegistry.isDiffFutureItem(candidate)) {
                return candidate;
            }
        }

        // Match version-prefixed display names such as "26.2 Sulfur Cube Bucket" or "26.3 Straw Bed"
        Matcher vm = VERSION_NAME_PATTERN.matcher(trimmed);
        if (vm.matches()) {
            String unprefixed = vm.group(1).trim();
            String byLocalized = FutureItemRegistry.resolveByLocalizedName(unprefixed);
            if (byLocalized != null && FutureItemRegistry.isDiffFutureItem(byLocalized)) {
                return byLocalized;
            }
            String slug = unprefixed.toLowerCase(Locale.ROOT).replace(' ', '_').replaceAll("[^a-z0-9_\\-]", "");
            if (FutureItemRegistry.isDiffFutureItem(slug)) {
                return slug;
            }
        }

        String byName = FutureItemRegistry.resolveByLocalizedName(trimmed);
        if (byName != null && FutureItemRegistry.isDiffFutureItem(byName)) {
            return byName;
        }
        return null;
    }

    private static String matchCandidateId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String clean = FutureItemRegistry.cleanItemId(raw);
        if (FutureItemRegistry.isDiffFutureItem(clean)) {
            return clean;
        }
        int slash = clean.lastIndexOf('/');
        if (slash >= 0 && slash + 1 < clean.length()) {
            String tail = clean.substring(slash + 1);
            if (FutureItemRegistry.isDiffFutureItem(tail)) {
                return tail;
            }
        }
        return null;
    }
}
