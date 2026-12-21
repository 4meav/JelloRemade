package com.mentalfrostbyte.jello.cosmetics;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Writing a vertex through the reused vector gives exactly what vanilla's pose-based calls give, bit for bit. */
class CosmeticJobTest {
    /** Records every value a vertex consumer is handed. */
    private static final class Recorder implements VertexConsumer {
        final List<Integer> bits = new ArrayList<>();

        private VertexConsumer put(float... values) {
            for (float value : values) {
                this.bits.add(Float.floatToRawIntBits(value));
            }
            return this;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            return this.put(x, y, z);
        }

        @Override
        public VertexConsumer setColor(int r, int g, int b, int a) {
            return this.put(r, g, b, a);
        }

        @Override
        public VertexConsumer setColor(int color) {
            return this.put(color);
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this.put(u, v);
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this.put(u, v);
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this.put(u, v);
        }

        @Override
        public VertexConsumer setUv3(float u, float v) {
            return this.put(u, v);
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this.put(x, y, z);
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            return this.put(width);
        }
    }

    @Test
    void reusedVectorWritesWhatVanillaWrites() {
        assertTrue(CosmeticJob.OWN_TRANSFORM, "the reused-vector path is on without Sodium");
        Random random = new Random(42);
        for (int round = 0; round < 200; round++) {
            PoseStack stack = new PoseStack();
            stack.translate(random.nextFloat() * 20 - 10, random.nextFloat() * 20 - 10, random.nextFloat() * 20 - 10);
            stack.rotate(Axis.YP, random.nextFloat() * 6.3F);
            stack.rotate(Axis.XP, random.nextFloat() * 6.3F);
            // uniform, non-uniform and mirrored scales: the normal matrix and its trusted flag both change
            switch (round % 3) {
                case 0 -> stack.scale(1.0F / 16.0F, 1.0F / 16.0F, 1.0F / 16.0F);
                case 1 -> stack.scale(0.9F, 1.3F, 0.7F);
                default -> stack.scale(-1.0F, -1.0F, 1.0F);
            }
            PoseStack.Pose pose = stack.last();
            Recorder vanilla = new Recorder();
            Recorder reused = new Recorder();
            Vector3f scratch = new Vector3f();
            for (int v = 0; v < 50; v++) {
                float x = random.nextFloat() * 30 - 15, y = random.nextFloat() * 30 - 15, z = random.nextFloat() * 30 - 15;
                float nx = random.nextFloat() * 2 - 1, ny = random.nextFloat() * 2 - 1, nz = random.nextFloat() * 2 - 1;
                int argb = random.nextInt();
                float u = random.nextFloat(), w = random.nextFloat();
                CosmeticJob.write(vanilla, pose, null, 0xF000F0, x, y, z, argb, u, w, nx, ny, nz);
                CosmeticJob.write(reused, pose, scratch, 0xF000F0, x, y, z, argb, u, w, nx, ny, nz);
            }
            assertEquals(vanilla.bits, reused.bits, "round " + round);
        }
    }
}
