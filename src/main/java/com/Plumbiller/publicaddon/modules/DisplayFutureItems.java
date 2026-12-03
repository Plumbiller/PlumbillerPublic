package com.Plumbiller.publicaddon.modules;

import com.Plumbiller.publicaddon.Main;
import com.Plumbiller.publicaddon.util.future.FutureItemRegistry;
import com.Plumbiller.publicaddon.util.future.FutureItems;
import com.Plumbiller.publicaddon.util.future.ViaFutureResolver;
import meteordevelopment.meteorclient.events.game.GameJoinedEvent;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.game.ItemStackTooltipEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Displays diff-only models, textures, and localized names for items/blocks
 * from newer
 * Minecraft releases when running an older client on a newer server.
 */
public class DisplayFutureItems extends Module {
    private static final Map<String, String> FUTURE_SLOT_MAP = new ConcurrentHashMap<>();

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    public final Setting<Boolean> overrideItems = sgGeneral.add(new BoolSetting.Builder()
            .name("override-items")
            .description(
                    "Downloads and renders missing assets (textures and models from items and blocks) from newer Minecraft versions. Requires ViaVersion server-side.")
            .defaultValue(true)
            .build());

    public final Setting<Boolean> overrideTooltips = sgGeneral.add(new BoolSetting.Builder()
            .name("override-tooltips")
            .description(
                    "Replaces rewritten placeholder item names and server translation notices with the real future item name.")
            .defaultValue(true)
            .build());

    public final Setting<Boolean> debugInfo = sgGeneral.add(new BoolSetting.Builder()
            .name("debug-info")
            .description("Shows status on join and appends resolved future item IDs to tooltips.")
            .defaultValue(false)
            .build());

    public DisplayFutureItems() {
        super(Main.CATEGORY, "display-future-items",
                "Downloads and renders missing assets (textures and models from items and blocks) from newer Minecraft versions. Requires ViaVersion server-side.");
    }

    public static DisplayFutureItems get() {
        return Modules.get().get(DisplayFutureItems.class);
    }

    @Override
    public void onActivate() {
        FutureItemRegistry.ensureInitialized();
        ViaFutureResolver.clearCache();
    }

    @Override
    public void onDeactivate() {
        FUTURE_SLOT_MAP.clear();
        ViaFutureResolver.clearCache();
        FutureItems.clearRuntimeCache();
    }

    public static void registerFutureItemSlot(int containerId, int slot, String futureItemId) {
        if (containerId < 0 || slot < 0) {
            return;
        }
        String key = containerId + ":" + slot;
        if (futureItemId == null || futureItemId.isEmpty()) {
            FUTURE_SLOT_MAP.remove(key);
        } else {
            FUTURE_SLOT_MAP.put(key, futureItemId);
        }
    }

    public static String getFutureItemInSlot(int containerId, int slot) {
        return FUTURE_SLOT_MAP.get(containerId + ":" + slot);
    }

    public static void clearContainerSlots(int containerId) {
        String prefix = containerId + ":";
        FUTURE_SLOT_MAP.keySet().removeIf(k -> k.startsWith(prefix));
    }

    @EventHandler
    private void onGameJoined(GameJoinedEvent event) {
        FUTURE_SLOT_MAP.clear();
        ViaFutureResolver.clearCache();
        if (debugInfo.get()) {
            if (FutureItemRegistry.isUpToDate()) {
                info("Client is on latest Minecraft (%s); diff override idle.", FutureItemRegistry.getClientVersion());
            } else if (FutureItemRegistry.isReady()) {
                info("Active (%s -> %s): %d diff items indexed.",
                        FutureItemRegistry.getClientVersion(),
                        FutureItemRegistry.getTargetVersion(),
                        FutureItemRegistry.getDiffItemIds().size());
            } else {
                info("Initializing diff registry...");
            }
        }
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        FUTURE_SLOT_MAP.clear();
        ViaFutureResolver.clearCache();
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (FUTURE_SLOT_MAP.size() > 10000) {
            FUTURE_SLOT_MAP.clear();
        }
    }

    @EventHandler
    private void onItemTooltip(ItemStackTooltipEvent event) {
        if (!isActive() || FutureItemRegistry.isUpToDate() || !FutureItemRegistry.isReady()) {
            return;
        }
        ItemStack stack = event.itemStack();
        if (stack == null || stack.isEmpty()) {
            return;
        }
        String futureId = ViaFutureResolver.resolveFutureItemId(stack, -1, -1);
        if (futureId == null) {
            return;
        }

        List<Component> list = event.list();
        if (overrideTooltips.get()) {
            String localizedName = FutureItemRegistry.getLocalizedName(futureId);
            if (localizedName == null || localizedName.isBlank()) {
                localizedName = formatFallbackTitle(futureId);
            }
            if (!list.isEmpty()) {
                list.set(0, Component.literal(localizedName)
                        .setStyle(Style.EMPTY.withColor(ChatFormatting.WHITE).withItalic(false)));
            }
            list.removeIf(line -> {
                String txt = line.getString();
                return txt != null && (txt.contains("ViaVersion") || txt.contains("ViaBackwards")
                        || txt.contains("minecraft:" + futureId));
            });
        }
        if (debugInfo.get()) {
            event.appendEnd(Component
                    .literal("Future Item (" + FutureItemRegistry.getTargetVersion() + "): minecraft:" + futureId)
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    private static String formatFallbackTitle(String id) {
        String[] parts = id.split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(p.charAt(0)));
            if (p.length() > 1) {
                sb.append(p.substring(1).toLowerCase(Locale.ROOT));
            }
        }
        return sb.toString();
    }
}
