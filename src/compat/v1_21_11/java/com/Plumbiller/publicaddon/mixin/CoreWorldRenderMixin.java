package com.Plumbiller.publicaddon.mixin;

import com.Plumbiller.publicaddon.compat.StandaloneRenderer3D;
import com.Plumbiller.publicaddon.core.event.CoreBus;
import com.Plumbiller.publicaddon.core.event.Render3DEvent;
import com.Plumbiller.publicaddon.core.event.Renderer3D;
import com.mojang.blaze3d.buffers.GpuBufferSlice;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class CoreWorldRenderMixin {
    @Inject(method = "renderLevel", at = @At("TAIL"))
    private void plumbiller$onRenderLevelTail(GraphicsResourceAllocator allocator, DeltaTracker deltaTracker,
            boolean renderBlockOutline, Camera camera, Matrix4f modelViewMatrix, Matrix4f projectionMatrix,
            Matrix4f frustumMatrix, GpuBufferSlice fogBuffer, Vector4f fogColor, boolean renderSky, CallbackInfo ci) {
        if (com.Plumbiller.publicaddon.core.util.MeteorPresence.isMeteorLoaded())
            return;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || camera == null)
            return;

        Vec3 camPos = camera.position();
        PoseStack poseStack = new PoseStack();
        poseStack.mulPose(modelViewMatrix);
        poseStack.translate(-camPos.x, -camPos.y, -camPos.z);

        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        Renderer3D renderer = new StandaloneRenderer3D(poseStack, buffers);
        float tickDelta = deltaTracker.getGameTimeDeltaPartialTick(true);
        CoreBus.EVENT_BUS.post(new Render3DEvent(poseStack, renderer, tickDelta, camPos.x, camPos.y, camPos.z));
        buffers.endBatch();
    }
}
