package com.Plumbiller.publicaddon.mapart;

import com.Plumbiller.publicaddon.compat.CompatGraphics;
import com.Plumbiller.publicaddon.compat.VersionCompat;
import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import meteordevelopment.meteorclient.utils.tooltip.MeteorTooltipData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

public final class MapPreviewTooltip implements MeteorTooltipData {
    private static final Identifier TEXTURE_MAP_BACKGROUND = Identifier.withDefaultNamespace("textures/map/map_background.png");

    private final MapId mapId;
    private final double scale;
    private final boolean showBackground;
    private final ClientTooltipComponent component;

    public MapPreviewTooltip(MapId mapId, double scale, boolean showBackground) {
        this.mapId = mapId;
        this.scale = scale;
        this.showBackground = showBackground;
        this.component = VersionCompat.createMapPreviewTooltipComponent(mapId, scale, showBackground);
    }

    @Override
    public ClientTooltipComponent getComponent() {
        return component;
    }

    public static int computeHeight(double scale, boolean showBackground) {
        int pad = showBackground ? 16 : 0;
        return (int) Math.ceil((128 + pad) * scale) + 2;
    }

    public static int computeWidth(double scale, boolean showBackground) {
        int pad = showBackground ? 16 : 0;
        return (int) Math.ceil((128 + pad) * scale);
    }

    public static void drawMapPreview(CompatGraphics context, MapId mapId, double scale, boolean showBackground,
            int x, int y) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mapId == null)
            return;

        int bgSize = (int) Math.round((128 + (showBackground ? 16 : 0)) * scale);
        int mapSize = (int) Math.round(128 * scale);
        int offset = showBackground ? (int) Math.round(8 * scale) : 0;

        if (showBackground) {
            MultiVersionCompat.drawTexture(context, TEXTURE_MAP_BACKGROUND, x, y, bgSize, bgSize, false);
        }

        MapItemSavedData state = MapItem.getSavedData(mapId, mc.level);
        if (state == null)
            return;

        Identifier textureId = mc.getMapTextureManager().prepareMapTexture(mapId, state);
        if (textureId != null) {
            MultiVersionCompat.drawTexture(context, textureId, x + offset, y + offset, mapSize, mapSize, false);
        }
    }
}
