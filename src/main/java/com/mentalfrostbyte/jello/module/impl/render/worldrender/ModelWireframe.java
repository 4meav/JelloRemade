package com.mentalfrostbyte.jello.module.impl.render.worldrender;

import com.mentalfrostbyte.mixin.worldrender.LivingEntityRendererInvoker;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;

/**
 * The edges of a living entity's model faces, posed as vanilla draws it this frame. 1.16 Shadow ESP got them by
 * re-rendering the entity with {@code glPolygonMode(GL_LINE)}; 26.x has no polygon mode, so the faces are collected
 * from {@code ModelPart.render} and handed out as line segments (four edges per face, as polygon-mode quads).
 * <p>
 * The base model only: render layers (armour, held items, cape) are not included.
 */
public final class ModelWireframe {
    private ModelWireframe() {
    }

    /** One edge, camera-relative. */
    @FunctionalInterface
    public interface Edges {
        void edge(float x0, float y0, float z0, float x1, float y1, float z1);
    }

    /**
     * Passes every edge of the wireframe to {@code edges}.
     *
     * @return false when the entity has no living-entity model
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static boolean edges(LivingEntity entity, float partialTicks, Vec3 cam, Edges edges) {
        EntityRenderer renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(entity);
        if (!(renderer instanceof LivingEntityRenderer living)) {
            return false;
        }
        LivingEntityRenderState state = (LivingEntityRenderState) renderer.createRenderState(entity, partialTicks);
        Vec3 offset = renderer.getRenderOffset(state);

        // EntityRenderDispatcher.submit + LivingEntityRenderer.submit, up to the model.
        PoseStack poseStack = new PoseStack();
        poseStack.translate(state.x - cam.x + offset.x, state.y - cam.y + offset.y, state.z - cam.z + offset.z);
        if (state.hasPose(Pose.SLEEPING)) {
            Direction bed = state.bedOrientation;
            if (bed != null) {
                float headOffset = state.eyeHeight - 0.1F;
                poseStack.translate(-bed.getStepX() * headOffset, 0.0F, -bed.getStepZ() * headOffset);
            }
        }
        float scale = state.scale;
        poseStack.scale(scale, scale, scale);
        LivingEntityRendererInvoker invoker = (LivingEntityRendererInvoker) living;
        invoker.sigmaWorldRender$setupRotations(state, poseStack, state.bodyRot, scale);
        poseStack.scale(-1.0F, -1.0F, 1.0F);
        invoker.sigmaWorldRender$scale(state, poseStack);
        poseStack.translate(0.0F, -1.501F, 0.0F);

        EntityModel model = living.getModel();
        model.setupAnim(state);
        FaceCollector faces = new FaceCollector();
        model.root().render(poseStack, faces, 0, 0);
        faces.edges(edges);
        return true;
    }

    /** Takes the transformed positions {@code ModelPart.Cube.compile} emits, four per face. */
    private static final class FaceCollector implements VertexConsumer {
        private float[] positions = new float[3 * 4 * 64];
        private int count;

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if (this.count * 3 + 3 > this.positions.length) {
                this.positions = java.util.Arrays.copyOf(this.positions, this.positions.length * 2);
            }
            this.positions[this.count * 3] = x;
            this.positions[this.count * 3 + 1] = y;
            this.positions[this.count * 3 + 2] = z;
            this.count++;
            return this;
        }

        void edges(Edges edges) {
            float[] p = this.positions;
            for (int face = 0; face + 4 <= this.count; face += 4) {
                for (int i = 0; i < 4; i++) {
                    int a = (face + i) * 3;
                    int b = (face + (i + 1) % 4) * 3;
                    edges.edge(p[a], p[a + 1], p[a + 2], p[b], p[b + 1], p[b + 2]);
                }
            }
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return this;
        }

        @Override
        public VertexConsumer setColor(int color) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv3(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            return this;
        }
    }
}
