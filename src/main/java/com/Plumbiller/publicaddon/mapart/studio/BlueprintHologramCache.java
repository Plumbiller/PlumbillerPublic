package com.Plumbiller.publicaddon.mapart.studio;

import com.Plumbiller.publicaddon.mapart.MapTagManager;
import com.Plumbiller.publicaddon.mapart.studio.MapStudioModels.StudioMapEntry;
import com.Plumbiller.publicaddon.modules.MapartHelper;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

public final class BlueprintHologramCache {
    public record HologramEntry(MapId mapId, MapItemSavedData state, boolean nsfwBlurred, int blurStrength) {
    }

    private static final int HOLOGRAM_ID_BASE = -2_100_000;
    private static final Object LOCK = new Object();
    private static final Map<UUID, HologramEntry> CACHE = new HashMap<>();
    private static int nextId = HOLOGRAM_ID_BASE;

    private BlueprintHologramCache() {
    }

    public static void clear() {
        synchronized (LOCK) {
            CACHE.clear();
        }
    }

    public static HologramEntry getOrCreate(UUID expectedUuid) {
        if (expectedUuid == null)
            return null;

        boolean blurActive = MapartHelper.isBlurNsfwActive();
        int blurStrength = MapartHelper.getBlurNsfwStrength();

        synchronized (LOCK) {
            HologramEntry existing = CACHE.get(expectedUuid);
            if (existing != null && existing.nsfwBlurred() == blurActive
                    && (!blurActive || existing.blurStrength() == blurStrength)) {
                return existing;
            }
        }

        MapStudioCatalog catalog = MapStudioSession.get().cachedCatalog;
        if (catalog == null)
            return null;

        StudioMapEntry entry = findEntry(catalog, expectedUuid);
        if (entry == null || entry.state == null || entry.state.colors == null
                || entry.state.colors.length != 128 * 128) {
            return null;
        }

        byte[] sourceColors = entry.state.colors;
        boolean applyBlur = blurActive && MapTagManager.isNsfw(entry.state);
        if (applyBlur) {
            sourceColors = MapTagManager.createBlurredColors(sourceColors, blurStrength);
        }

        byte[] ghostColors = createGhostStippleColors(sourceColors);
        MapItemSavedData ghostState = MapItemSavedData.createForClient(
                entry.state.scale,
                true,
                entry.state.dimension != null
                        ? entry.state.dimension
                        : ResourceKey.create(Registries.DIMENSION, Identifier.withDefaultNamespace("overworld")));
        ghostState.colors = ghostColors;

        synchronized (LOCK) {
            MapId id = new MapId(nextId--);
            HologramEntry created = new HologramEntry(id, ghostState, blurActive, blurStrength);
            CACHE.put(expectedUuid, created);
            return created;
        }
    }

    private static StudioMapEntry findEntry(MapStudioCatalog catalog, UUID expected) {
        StudioMapEntry direct = catalog.byUuid.get(expected);
        if (direct != null)
            return direct;
        for (StudioMapEntry e : catalog.byUuid.values()) {
            if (StudioBlueprint.matchesCell(expected, e.colorsId)) {
                return e;
            }
        }
        return null;
    }

    private static byte[] createGhostStippleColors(byte[] src) {
        byte[] out = new byte[128 * 128];
        for (int y = 0; y < 128; ++y) {
            int row = y << 7;
            for (int x = 0; x < 128; ++x) {
                int idx = row + x;
                byte c = src[idx];
                if (c == 0) {
                    out[idx] = 0;
                    continue;
                }
                // Checkerboard transparency: leaves 50% of pixels transparent so the item frame
                // remains clearly visible behind the ghosted mapart blueprint.
                if (((x + y) & 1) == 1) {
                    out[idx] = 0;
                } else {
                    out[idx] = c;
                }
            }
        }
        return out;
    }
}
