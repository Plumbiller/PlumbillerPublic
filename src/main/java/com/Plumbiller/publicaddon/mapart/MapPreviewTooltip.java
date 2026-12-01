package com.Plumbiller.publicaddon.mapart;

import com.Plumbiller.publicaddon.util.MultiVersionCompat;
import meteordevelopment.meteorclient.utils.tooltip.MeteorTooltipData;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.tooltip.TooltipComponent;
import net.minecraft.component.type.MapIdComponent;
import net.minecraft.item.FilledMapItem;
import net.minecraft.item.map.MapState;
import net.minecraft.util.Identifier;

public final class MapPreviewTooltip implements TooltipComponent, MeteorTooltipData {
    private static final Identifier TEXTURE_MAP_BACKGROUND = Identifier.ofVanilla("textures/map/map_background.png");

    private final MapIdComponent mapId;
    private final double scale;
    private final boolean showBackground;

    public MapPreviewTooltip(MapIdComponent mapId, double scale, boolean showBackground) {
        this.mapId = mapId;
        this.scale = scale;
        this.showBackground = showBackground;
    }

    @Override
    public TooltipComponent getComponent() {
        return this;
    }

    @Override
    public int getHeight(TextRenderer textRenderer) {
        int pad = showBackground ? 16 : 0;
        return (int) Math.ceil((128 + pad) * scale) + 2;
    }

    @Override
    public int getWidth(TextRenderer textRenderer) {
        int pad = showBackground ? 16 : 0;
        return (int) Math.ceil((128 + pad) * scale);
    }

    @Override
    public void drawItems(TextRenderer textRenderer, int x, int y, int width, int height, DrawContext context) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.world == null || mapId == null)
            return;

        int bgSize = (int) Math.round((128 + (showBackground ? 16 : 0)) * scale);
        int mapSize = (int) Math.round(128 * scale);
        int offset = showBackground ? (int) Math.round(8 * scale) : 0;

        if (showBackground) {
            MultiVersionCompat.drawTexture(context, TEXTURE_MAP_BACKGROUND, x, y, bgSize, bgSize, false);
        }

        MapState state = FilledMapItem.getMapState(mapId, mc.world);
        if (state == null)
            return;

        Identifier textureId = mc.getMapTextureManager().getTextureId(mapId, state);
        if (textureId != null) {
            MultiVersionCompat.drawTexture(context, textureId, x + offset, y + offset, mapSize, mapSize, false);
        }
    }
}
