package com.Plumbiller.publicaddon.ui;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class CapeMotion {
    // Two model pixels per cell, with +Y down and +Z away from the player's back.
    private static final int W = 6, H = 9, N = W * H;
    private final Vector3f[] points = vectors(), previous = vectors();
    private final Vector3f scratch = new Vector3f(), velocity = new Vector3f();
    private final Leg left = new Leg(), right = new Leg();
    private final boolean preview;
    private double lastTime = Double.NaN;
    private float fraction, yaw, spin, windTime, motionInterval;

    public CapeMotion(boolean preview) {
        this.preview = preview;
    }

    private double x, y, z;

    private static Vector3f[] vectors() {
        Vector3f[] result = new Vector3f[N];
        for (int i = 0; i < N; i++) result[i] = new Vector3f();
        return result;
    }

    // The leg capsule is expressed relative to the cape attachment, including the torso's crouch.
    private static final class Leg {
        final Vector3f hip = new Vector3f(), axis = new Vector3f();

        void pose(Matrix4f inverse, ModelPart leg) {
            inverse.transformPosition(hip.set(leg.x, leg.y, leg.z));
            axis.set(0, 1, 0).rotateX(leg.xRot).rotateY(leg.yRot).rotateZ(leg.zRot);
            inverse.transformDirection(axis);
        }

        void repel(Vector3f p) {
            float dx = p.x - hip.x, dy = p.y - hip.y, dz = p.z - hip.z;
            float t = Math.clamp(dx * axis.x + dy * axis.y + dz * axis.z, 0f, 11f);
            dx -= axis.x * t;
            dy -= axis.y * t;
            float radiusSq = 7.3f - dx * dx - dy * dy;
            if (radiusSq > 0) p.z = Math.max(p.z, hip.z + t * axis.z + (float)Math.sqrt(radiusSq));
        }
    }

    public Mesh sample(AvatarRenderState s, HumanoidModel<AvatarRenderState> model, float weight, boolean wind) {
        // Render passes can override avatar animation age. Only the editor owns that clock.
        double now = preview ? s.ageInTicks : System.nanoTime() / 50_000_000.0;
        float dt = (float)(now - lastTime);
        lastTime = now;
        if (!preview && Minecraft.getInstance().isPaused() && Float.isFinite(dt)) dt = 0;
        double dx = s.x - x, dy = s.y - y, dz = s.z - z;
        if (!Float.isFinite(dt) || dt < 0 || dt > 20 || dx * dx + dy * dy + dz * dz > 16) {
            for (int i = 0; i < N; i++) {
                float row = i / W;
                points[i].set(i % W * 2 - 5, row * 1.96f, .5f + row * .4f);
                previous[i].set(points[i]);
            }
            velocity.zero();
            fraction = spin = motionInterval = 0;
        } else if (dt > 0) {
            // Keep displacement accumulated until a full step, including frames between game ticks.
            motionInterval += dt;
            fraction += Math.min(dt, 4) * 3;
            if (fraction < 1) return new Mesh(previous, points, fraction);
            dt = motionInterval;
            motionInterval = 0;
            ModelPart body = model.body;
            Matrix4f inverse = new Matrix4f().translate(body.x, body.y, body.z)
                    .rotateZYX(body.zRot, body.yRot, body.xRot).translate(0, 0, 2).invert();
            left.pose(inverse, model.leftLeg);
            right.pose(inverse, model.rightLeg);
            double heading = Math.toRadians(s.bodyRot);
            float lateral = (float)(dx * Math.cos(heading) + dz * Math.sin(heading)) / dt;
            float forward = (float)(dz * Math.cos(heading) - dx * Math.sin(heading)) / dt;
            float rotation = (float)Math.IEEEremainder(s.bodyRot - yaw, 360) / dt;

            while (fraction >= 1) {
                fraction--;
                windTime += 1f / 3;
                step(s, windTime, lateral, (float)dy / dt, forward, rotation, weight, wind);
            }
        }
        if (dt != 0) {
            yaw = s.bodyRot;
            x = s.x;
            y = s.y;
            z = s.z;
        }
        return new Mesh(previous, points, fraction);
    }

    private void step(AvatarRenderState s, float tick, float lateral, float vertical, float forward,
                      float rotation, float weight, boolean wind) {
        float ax = Math.clamp(lateral - velocity.x, -.18f, .18f);
        float ay = Math.clamp(vertical - velocity.y, -.24f, .24f);
        float az = Math.clamp(forward - velocity.z, -.2f, .2f);
        velocity.add(ax * .32f, ay * .32f, az * .32f);
        spin += (Math.clamp(rotation, -25f, 25f) - spin) * .25f;
        boolean horizontal = s.isFallFlying || s.isVisuallySwimming;
        float air = Math.clamp(velocity.z * 3.3f + s.walkAnimationSpeed * .45f + s.capeLean * .006f, 0f, 1.5f);
        float gravity = (s.isInWater && !horizontal ? .012f : .105f) * (float)Math.sqrt(weight);
        float drag = s.isInWater ? .81f : .957f - weight * .017f;
        float gust = wind ? (float)Math.sin(tick * .19f + (s.id & 255)) : 0;
        for (int i = W; i < N; i++) {
            Vector3f p = points[i], old = previous[i];
            float depth = (i / W) / 8f, across = (i % W - 2.5f) / 2.5f;
            float ripple = (float)Math.sin(tick * .51f - depth * 5.4f + across * 2.4f + (s.id & 255));
            float pressure = .014f + (horizontal ? .016f : s.isInWater ? .115f : air * .2f);
            pressure += depth * ((wind ? .037f : 0) + air * .072f) * (ripple + across * gust);
            float side = velocity.x * .32f + s.capeLean2 * .002f - spin * .006f + gust * .032f;
            scratch.set(p).sub(old).mul(drag);
            scratch.add(ax * 1.5f + side * depth / weight, gravity + ay * 1.4f,
                    az * 1.4f + pressure / weight + across * spin * .008f);
            old.set(p);
            p.add(scratch);
        }
        int passes = s.distanceToCameraSq > 1024 ? 3 : 6;
        for (int pass = 0; pass < passes; pass++) {
            for (int n = W; n < N; n++) {
                int i = pass % 2 == 0 ? n : N - 1 - (n - W);
                int col = i % W;
                link(i, i - W, 2, 1);
                if (col > 0) {
                    link(i, i - 1, 2, 1);
                    link(i, i - W - 1, 2.828427f, .52f);
                }
                if (col < W - 1) link(i, i - W + 1, 2.828427f, .52f);
                if (col > 1) link(i, i - 2, 4, .16f);
                if (i >= W * 2) link(i, i - W * 2, 4, .18f);
            }
            for (int i = W; i < N; i++) {
                Vector3f p = points[i];
                p.z = Math.max(.43f, p.z);
                p.y = Math.max(0, p.y);
                left.repel(p);
                right.repel(p);
            }
        }
    }

    private void link(int i, int j, float length, float stiffness) {
        Vector3f a = points[i], b = points[j];
        scratch.set(a).sub(b);
        float distance = scratch.length();
        if (distance < .0001f) return;
        float correction = (1 - length / distance) * stiffness * (j < W ? 1 : .5f);
        a.fma(-correction, scratch);
        if (j >= W) b.fma(correction, scratch);
    }

    // The renderer queues this snapshot and may draw it after the next player has been submitted.
    public static final class Mesh {
        private final Vector3f[] positions = vectors(), normals = vectors();

        private Mesh(Vector3f[] previous, Vector3f[] points, float fraction) {
            for (int i = 0; i < N; i++) positions[i].set(previous[i]).lerp(points[i], fraction);
            Vector3f horizontal = new Vector3f();
            for (int i = 0; i < N; i++) {
                int col = i % W;
                horizontal.set(positions[col == W - 1 ? i : i + 1]).sub(positions[col == 0 ? i : i - 1]);
                Vector3f normal = normals[i];
                normal.set(positions[i >= N - W ? i : i + W]).sub(positions[i < W ? i : i - W]);
                horizontal.cross(normal, normal);
                if (normal.lengthSquared() < .00001f) normal.set(0, 0, 1);
                else normal.normalize();
            }
        }

        public void draw(PoseStack.Pose pose, VertexConsumer out, int light) {
            Vector3f edge = new Vector3f();
            for (int i = 0; i < N; i++) {
                int x = i % W, y = i / W;
                if (x < W - 1 && y < H - 1) {
                    for (int face = 1; face >= -1; face -= 2) {
                        surface(pose, out, light, i, face);
                        surface(pose, out, light, i + (face == 1 ? 1 : W), face);
                        surface(pose, out, light, i + W + 1, face);
                        surface(pose, out, light, i + (face == 1 ? W : 1), face);
                    }
                }
                if (x == 0 && y < H - 1) rim(pose, out, light, edge, i, i+W, 11, 1+2*y, 0, 2, 1, 0);
                if (x == W - 1 && y < H - 1) rim(pose, out, light, edge, i+W, i, 1, 3+2*y, 0, -2, -1, 0);
                if (y == 0 && x < W - 1) rim(pose, out, light, edge, i+1, i, 9-2*x, 1, 2, 0, 0, -1);
                if (y == H - 1 && x < W - 1) rim(pose, out, light, edge, i, i+1, 21-2*x, 0, -2, 0, 0, 1);
            }
        }

        private void surface(PoseStack.Pose pose, VertexConsumer out, int light, int i, int face) {
            int u = face == 1 ? 11 - 2 * (i % W) : 12 + 2 * (i % W);
            vertex(pose, out, light, i, face, u, 1 + 2 * (i / W), normals[i], face);
        }

        private void rim(PoseStack.Pose pose, VertexConsumer out, int light, Vector3f edge,
                         int a, int b, int u, int v, int du, int dv, int tu, int tv) {
            edge.set(positions[b]).sub(positions[a]).cross(normals[a]).negate();
            if (edge.lengthSquared() < .00001f) return;
            edge.normalize();
            vertex(pose, out, light, a, 1, u, v, edge, 1);
            vertex(pose, out, light, b, 1, u+du, v+dv, edge, 1);
            vertex(pose, out, light, b, -1, u+du+tu, v+dv+tv, edge, 1);
            vertex(pose, out, light, a, -1, u+tu, v+tv, edge, 1);
        }

        private void vertex(PoseStack.Pose pose, VertexConsumer out, int light, int i, int face,
                            int u, int v, Vector3f normal, int sign) {
            Vector3f p = positions[i], n = normals[i];
            float offset = face * .24f;
            out.addVertex(pose, (p.x + offset * n.x) / 16, (p.y + offset * n.y) / 16, (p.z + offset * n.z) / 16)
                    .setColor(-1).setUv(u / 64f, v / 32f).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                    .setNormal(pose, sign * normal.x, sign * normal.y, sign * normal.z);
        }
    }
}
