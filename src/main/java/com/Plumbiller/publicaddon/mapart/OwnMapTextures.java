package com.Plumbiller.publicaddon.mapart;

import com.Plumbiller.publicaddon.modules.MapartHelper;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One 128x128 texture per map, owned by the addon.
 *
 * MapTextureManager.prepareMapTexture is not safe to draw as a whole texture: with ImmediatelyFast's
 * "map_atlas_generation" on (its default), every map's texture id is the id of a shared atlas that holds
 * many maps (all maps the client has loaded, item frames included). Drawing that id with full UVs shows
 * the whole atlas as a jumbled mosaic. The addon's GUI draws (slot icons, tooltip preview) use this instead.
 */
public final class OwnMapTextures {
    private static final int MAX = 256;

    private static final class Entry {
        final Identifier id;
        final DynamicTexture tex;
        int hash;

        Entry(Identifier id, DynamicTexture tex, int hash) {
            this.id = id;
            this.tex = tex;
            this.hash = hash;
        }
    }

    private static final Map<MapItemSavedData, Entry> CACHE = new LinkedHashMap<>(64, 0.75f, true);
    private static int nextId = 0;

    private OwnMapTextures() {
    }

    public static Identifier get(Minecraft mc, MapItemSavedData state) {
        if (mc == null || state == null || mc.getTextureManager() == null)
            return null;
        MapItemSavedData src = state;
        try {
            if (MapartHelper.isBlurNsfwActive() && !MapTagManager.isSyntheticBlur(state) && MapTagManager.isNsfw(state)) {
                MapItemSavedData blurred = MapTagManager.getBlurredMapState(state);
                if (blurred != null)
                    src = blurred;
            }
        } catch (Exception ignored) {
        }
        byte[] colors = src.colors;
        if (colors == null || colors.length != 128 * 128)
            return null;
        int hash = Arrays.hashCode(colors);
        Entry e = CACHE.get(src);
        if (e != null) {
            if (e.hash != hash) {
                fill(e.tex.getPixels(), colors);
                e.tex.upload();
                e.hash = hash;
            }
            return e.id;
        }
        NativeImage img = new NativeImage(128, 128, false);
        fill(img, colors);
        Identifier id = Identifier.fromNamespaceAndPath("publicaddon", "own_map/" + (nextId++));
        DynamicTexture tex = new DynamicTexture(id::toString, img);
        mc.getTextureManager().register(id, tex);
        CACHE.put(src, new Entry(id, tex, hash));
        if (CACHE.size() > MAX) {
            Iterator<Map.Entry<MapItemSavedData, Entry>> it = CACHE.entrySet().iterator();
            Entry old = it.next().getValue();
            it.remove();
            try {
                mc.getTextureManager().release(old.id);
            } catch (Exception ignored) {
            }
        }
        return id;
    }

    private static void fill(NativeImage img, byte[] colors) {
        if (img == null)
            return;
        for (int y = 0; y < 128; ++y) {
            int rowOff = y * 128;
            for (int x = 0; x < 128; ++x)
                img.setPixel(x, y, MapColor.getColorFromPackedId(colors[rowOff + x] & 0xFF));
        }
    }
}
