package com.Plumbiller.publicaddon.compat;

import com.Plumbiller.publicaddon.util.future.FutureModelData.QuadData;
import com.Plumbiller.publicaddon.util.future.FutureModelData.TransformData;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.ItemQuads;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.resources.Identifier;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.List;

/**
 * Future Items rendering adapter for Minecraft 26.x.
 */
public final class FutureItemsCompat {
    private FutureItemsCompat() {
    }

    public static TextureAtlasSprite createSprite(Identifier texId, int width, int height) {
        int w = Math.max(1, width);
        int h = Math.max(1, height);
        NativeImage placeholder = new NativeImage(w, h, false);
        SpriteContents contents = new SpriteContents(texId, new FrameSize(w, h), placeholder);
        return new DynamicFutureSprite(texId, contents, w, h);
    }

    public static void applyLayer(
            ItemStackRenderState state,
            List<QuadData> quads,
            Identifier texId,
            Object spriteObj,
            boolean usesBlockLight,
            TransformData transformData,
            boolean hasFoil) {
        if (state == null || quads == null || quads.isEmpty() || texId == null) {
            return;
        }
        ItemStackRenderState.LayerRenderState layer = state.newLayer();
        layer.setUsesBlockLight(usesBlockLight);

        if (transformData != null) {
            layer.setItemTransform(new ItemTransform(
                    new Vector3f(transformData.rotX(), transformData.rotY(), transformData.rotZ()),
                    new Vector3f(transformData.transX(), transformData.transY(), transformData.transZ()),
                    new Vector3f(transformData.scaleX(), transformData.scaleY(), transformData.scaleZ())));
        }

        TextureAtlasSprite sprite = spriteObj instanceof TextureAtlasSprite tas ? tas : null;
        if (sprite != null) {
            layer.setParticleMaterial(new Material.Baked(sprite, false));
        }

        List<BakedQuad> out = new ArrayList<>(quads.size());
        List<Vector3fc> extentList = new ArrayList<>(quads.size() * 4);
        for (QuadData q : quads) {
            BakedQuad.MaterialInfo matInfo = new BakedQuad.MaterialInfo(
                    sprite,
                    ChunkSectionLayer.TRANSLUCENT,
                    RenderTypes.itemTranslucent(texId),
                    RenderTypes.itemTranslucentGlint(texId),
                    RenderTypes.itemTranslucentGlintSpecial(texId),
                    q.tintIndex(),
                    null,
                    0);
            out.add(new BakedQuad(
                    q.p0(), q.p1(), q.p2(), q.p3(),
                    UVPair.pack(q.u0(), q.v0()),
                    UVPair.pack(q.u1(), q.v1()),
                    UVPair.pack(q.u2(), q.v2()),
                    UVPair.pack(q.u3(), q.v3()),
                    q.direction(),
                    matInfo));
            extentList.add(q.p0());
            extentList.add(q.p1());
            extentList.add(q.p2());
            extentList.add(q.p3());
        }
        layer.setQuads(ItemQuads.split(out));
        Vector3fc[] extents = extentList.toArray(new Vector3fc[0]);
        layer.setExtents(() -> extents);
        if (hasFoil) {
            layer.setFoilType(ItemStackRenderState.FoilType.STANDARD);
        }
    }

    private static final class DynamicFutureSprite extends TextureAtlasSprite {
        DynamicFutureSprite(Identifier texId, SpriteContents contents, int w, int h) {
            super(texId, contents, w, h, 0, 0, 0);
        }
    }
}
