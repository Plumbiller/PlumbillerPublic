package com.Plumbiller.publicaddon.util.future;

import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import org.joml.Vector3fc;

/**
 * Version-independent baked quad &amp; display transform data for Future Items models.
 */
public final class FutureModelData {
    private FutureModelData() {
    }

    public record QuadData(
            Vector3fc p0, Vector3fc p1, Vector3fc p2, Vector3fc p3,
            float u0, float v0, float u1, float v1,
            float u2, float v2, float u3, float v3,
            Direction direction,
            boolean shade,
            int tintIndex,
            Identifier textureId) {
    }

    public record TransformData(
            float rotX, float rotY, float rotZ,
            float transX, float transY, float transZ,
            float scaleX, float scaleY, float scaleZ) {
        public static final TransformData IDENTITY = new TransformData(0f, 0f, 0f, 0f, 0f, 0f, 1f, 1f, 1f);
    }

    public record TransformSet(
            TransformData thirdPersonLeft,
            TransformData thirdPersonRight,
            TransformData firstPersonLeft,
            TransformData firstPersonRight,
            TransformData head,
            TransformData gui,
            TransformData ground,
            TransformData fixed,
            TransformData fixedFromBottom) {
        public static final TransformSet DEFAULT_ITEM = new TransformSet(
                new TransformData(0f, 0f, 0f, 0f, 3f / 16f, 1f / 16f, 0.55f, 0.55f, 0.55f),
                new TransformData(0f, 0f, 0f, 0f, 3f / 16f, 1f / 16f, 0.55f, 0.55f, 0.55f),
                new TransformData(0f, -90f, 25f, 1.13f / 16f, 3.2f / 16f, 1.13f / 16f, 0.68f, 0.68f, 0.68f),
                new TransformData(0f, -90f, 25f, 1.13f / 16f, 3.2f / 16f, 1.13f / 16f, 0.68f, 0.68f, 0.68f),
                new TransformData(0f, 180f, 0f, 0f, 13f / 16f, 7f / 16f, 1f, 1f, 1f),
                TransformData.IDENTITY,
                new TransformData(0f, 0f, 0f, 0f, 2f / 16f, 0f, 0.5f, 0.5f, 0.5f),
                new TransformData(0f, 180f, 0f, 0f, 0f, 0f, 1f, 1f, 1f),
                new TransformData(0f, 0f, 0f, 0f, 0f, 0f, 1f, 1f, 1f));

        public static final TransformSet DEFAULT_BLOCK = new TransformSet(
                new TransformData(75f, 45f, 0f, 0f, 2.5f / 16f, 0f, 0.375f, 0.375f, 0.375f),
                new TransformData(75f, 45f, 0f, 0f, 2.5f / 16f, 0f, 0.375f, 0.375f, 0.375f),
                new TransformData(0f, 225f, 0f, 0f, 0f, 0f, 0.4f, 0.4f, 0.4f),
                new TransformData(0f, 45f, 0f, 0f, 0f, 0f, 0.4f, 0.4f, 0.4f),
                TransformData.IDENTITY,
                new TransformData(30f, 225f, 0f, 0f, 0f, 0f, 0.625f, 0.625f, 0.625f),
                new TransformData(0f, 0f, 0f, 0f, 3f / 16f, 0f, 0.25f, 0.25f, 0.25f),
                new TransformData(0f, 0f, 0f, 0f, 0f, 0f, 0.5f, 0.5f, 0.5f),
                new TransformData(0f, 0f, 0f, 0f, 0f, 0f, 0.5f, 0.5f, 0.5f));

        public TransformData getForContext(ItemDisplayContext ctx) {
            if (ctx == null) {
                return TransformData.IDENTITY;
            }
            return switch (ctx) {
                case THIRD_PERSON_LEFT_HAND -> thirdPersonLeft;
                case THIRD_PERSON_RIGHT_HAND -> thirdPersonRight;
                case FIRST_PERSON_LEFT_HAND -> firstPersonLeft;
                case FIRST_PERSON_RIGHT_HAND -> firstPersonRight;
                case HEAD -> head;
                case GUI -> gui;
                case GROUND -> ground;
                case FIXED -> fixed;
                case ON_SHELF -> fixedFromBottom;
                default -> TransformData.IDENTITY;
            };
        }
    }
}
