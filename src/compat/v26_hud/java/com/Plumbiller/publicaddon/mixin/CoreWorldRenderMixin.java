package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.core.event.CoreBus;
import com.Plumbiller.publicaddon.core.event.Render3DEvent;
import com.Plumbiller.publicaddon.core.event.Renderer3D;
import com.Plumbiller.publicaddon.core.util.Color;
import com.Plumbiller.publicaddon.core.util.MeteorPresence;
import com.Plumbiller.publicaddon.core.util.ShapeMode;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class CoreWorldRenderMixin {
    @Inject(method = "submitFeatures", at = @At("TAIL"))
    private void plumbiller$onSubmitFeaturesTail(LevelRenderState levelState, SubmitNodeCollector collector,
            boolean renderOutline, CallbackInfo ci) {
        if (MeteorPresence.isMeteorLoaded())
            return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || levelState == null || collector == null
                || levelState.cameraRenderState == null || levelState.cameraRenderState.pos == null) {
            return;
        }

        Vec3 camPos = levelState.cameraRenderState.pos;
        PoseStack poseStack = new PoseStack();
        poseStack.translate(-camPos.x, -camPos.y, -camPos.z);

        Renderer3D renderer = new Renderer3D() {
            @Override
            public void box(double x1, double y1, double z1, double x2, double y2, double z2,
                    Color sideColor, Color lineColor, ShapeMode shapeMode, int excludeDir) {
                if (shapeMode == null)
                    return;
                float fx1 = (float) x1, fy1 = (float) y1, fz1 = (float) z1;
                float fx2 = (float) x2, fy2 = (float) y2, fz2 = (float) z2;
                if (shapeMode.sides() && sideColor != null && sideColor.a > 0) {
                    int r = sideColor.r, g = sideColor.g, b = sideColor.b, a = sideColor.a;
                    collector.submitCustomGeometry(poseStack, RenderTypes.debugQuads(), (pose, vc) -> {
                        quad(vc, pose, fx1, fy1, fz1, fx2, fy1, fz1, fx2, fy1, fz2, fx1, fy1, fz2, r, g, b, a);
                        quad(vc, pose, fx1, fy2, fz2, fx2, fy2, fz2, fx2, fy2, fz1, fx1, fy2, fz1, r, g, b, a);
                        quad(vc, pose, fx1, fy1, fz1, fx1, fy2, fz1, fx2, fy2, fz1, fx2, fy1, fz1, r, g, b, a);
                        quad(vc, pose, fx2, fy1, fz2, fx2, fy2, fz2, fx1, fy2, fz2, fx1, fy1, fz2, r, g, b, a);
                        quad(vc, pose, fx1, fy1, fz2, fx1, fy2, fz2, fx1, fy2, fz1, fx1, fy1, fz1, r, g, b, a);
                        quad(vc, pose, fx2, fy1, fz1, fx2, fy2, fz1, fx2, fy2, fz2, fx2, fy1, fz2, r, g, b, a);
                    });
                }
                if (shapeMode.lines() && lineColor != null && lineColor.a > 0) {
                    int r = lineColor.r, g = lineColor.g, b = lineColor.b, a = lineColor.a;
                    collector.submitCustomGeometry(poseStack, RenderTypes.lines(), (pose, vc) -> {
                        drawLine(vc, pose, fx1, fy1, fz1, fx2, fy1, fz1, r, g, b, a);
                        drawLine(vc, pose, fx2, fy1, fz1, fx2, fy1, fz2, r, g, b, a);
                        drawLine(vc, pose, fx2, fy1, fz2, fx1, fy1, fz2, r, g, b, a);
                        drawLine(vc, pose, fx1, fy1, fz2, fx1, fy1, fz1, r, g, b, a);
                        drawLine(vc, pose, fx1, fy2, fz1, fx2, fy2, fz1, r, g, b, a);
                        drawLine(vc, pose, fx2, fy2, fz1, fx2, fy2, fz2, r, g, b, a);
                        drawLine(vc, pose, fx2, fy2, fz2, fx1, fy2, fz2, r, g, b, a);
                        drawLine(vc, pose, fx1, fy2, fz2, fx1, fy2, fz1, r, g, b, a);
                        drawLine(vc, pose, fx1, fy1, fz1, fx1, fy2, fz1, r, g, b, a);
                        drawLine(vc, pose, fx2, fy1, fz1, fx2, fy2, fz1, r, g, b, a);
                        drawLine(vc, pose, fx2, fy1, fz2, fx2, fy2, fz2, r, g, b, a);
                        drawLine(vc, pose, fx1, fy1, fz2, fx1, fy2, fz2, r, g, b, a);
                    });
                }
            }

            @Override
            public void line(double x1, double y1, double z1, double x2, double y2, double z2, Color color) {
                if (color == null || color.a <= 0)
                    return;
                int r = color.r, g = color.g, b = color.b, a = color.a;
                collector.submitCustomGeometry(poseStack, RenderTypes.lines(), (pose, vc) -> drawLine(vc, pose,
                        (float) x1, (float) y1, (float) z1, (float) x2, (float) y2, (float) z2, r, g, b, a));
            }

            @Override
            public void quadVertical(double x1, double y1, double z1, double x2, double y2, double z2, Color color) {
                if (color == null || color.a <= 0)
                    return;
                int r = color.r, g = color.g, b = color.b, a = color.a;
                collector.submitCustomGeometry(poseStack, RenderTypes.debugQuads(), (pose, vc) -> quad(vc, pose,
                        (float) x1, (float) y1, (float) z1, (float) x1, (float) y2, (float) z1,
                        (float) x2, (float) y2, (float) z2, (float) x2, (float) y1, (float) z2, r, g, b, a));
            }

            @Override
            public void quadHorizontal(double x1, double y, double z1, double x2, double z2, Color color) {
                if (color == null || color.a <= 0)
                    return;
                int r = color.r, g = color.g, b = color.b, a = color.a;
                collector.submitCustomGeometry(poseStack, RenderTypes.debugQuads(), (pose, vc) -> quad(vc, pose,
                        (float) x1, (float) y, (float) z1, (float) x2, (float) y, (float) z1,
                        (float) x2, (float) y, (float) z2, (float) x1, (float) y, (float) z2, r, g, b, a));
            }
        };

        CoreBus.EVENT_BUS.post(new Render3DEvent(poseStack, renderer, 1.0f, camPos.x, camPos.y, camPos.z));
    }

    private static void quad(VertexConsumer vc, PoseStack.Pose pose,
            float x1, float y1, float z1, float x2, float y2, float z2,
            float x3, float y3, float z3, float x4, float y4, float z4,
            int r, int g, int b, int a) {
        vc.addVertex(pose, x1, y1, z1).setColor(r, g, b, a);
        vc.addVertex(pose, x2, y2, z2).setColor(r, g, b, a);
        vc.addVertex(pose, x3, y3, z3).setColor(r, g, b, a);
        vc.addVertex(pose, x4, y4, z4).setColor(r, g, b, a);
    }

    private static void drawLine(VertexConsumer vc, PoseStack.Pose pose,
            float x1, float y1, float z1, float x2, float y2, float z2,
            int r, int g, int b, int a) {
        float dx = x2 - x1;
        float dy = y2 - y1;
        float dz = z2 - z1;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-6f)
            return;
        float nx = dx / len, ny = dy / len, nz = dz / len;
        vc.addVertex(pose, x1, y1, z1).setColor(r, g, b, a).setNormal(pose, nx, ny, nz).setLineWidth(2.0f);
        vc.addVertex(pose, x2, y2, z2).setColor(r, g, b, a).setNormal(pose, nx, ny, nz).setLineWidth(2.0f);
    }
}
