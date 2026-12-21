package com.mentalfrostbyte.jello.util.game.render;

import com.mentalfrostbyte.compat.gl.GL11;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.lwjgl.BufferUtils;

import java.lang.management.ManagementFactory;
import java.nio.FloatBuffer;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** {@link RenderUtil#toWindow} gives what the old FloatBuffer body of screenCoordinatesToOpenGLCoordinates gave. */
class ScissorMathTest {
    /** The old body, verbatim but for the scale factor (the window's in game). */
    static float[] oldBody(int x, int y, float scale) {
        FloatBuffer var4 = BufferUtils.createFloatBuffer(16);
        GL11.glGetFloatv(GL11.GL_MODELVIEW_MATRIX, var4);
        float var5 = var4.get(0) * (float) x + var4.get(4) * (float) y + var4.get(8) * 0.0F + var4.get(12);
        float var6 = var4.get(1) * (float) x + var4.get(5) * (float) y + var4.get(9) * 0.0F + var4.get(13);
        float var7 = var4.get(3) * (float) x + var4.get(7) * (float) y + var4.get(11) * 0.0F + var4.get(15);
        var5 /= var7;
        var6 /= var7;
        return new float[]{(float) Math.round(var5 * scale), (float) Math.round(var6 * scale)};
    }

    @Test
    void sameCoordinatesAsTheOldBody() {
        Random random = new Random(3);
        float[] m = new float[16];
        float[] read = new float[16];
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        try {
            for (int n = 0; n < 5000; n++) {
                for (int i = 0; i < 16; i++) {
                    m[i] = n % 5 == 0 ? Float.intBitsToFloat(random.nextInt()) : (random.nextFloat() - 0.5F) * 8;
                }
                if (n % 7 == 0) {
                    m[3] = m[7] = m[11] = 0;
                    m[15] = n % 14 == 0 ? 0 : 1; // w = 0 too
                }
                GL11.glLoadMatrixf(m);
                int x = random.nextInt(4000) - 1000;
                int y = random.nextInt(4000) - 1000;
                float scale = 1 + random.nextInt(4);
                float[] expected = oldBody(x, y, scale);
                GL11.glGetFloatv(GL11.GL_MODELVIEW_MATRIX, read);
                assertEquals(Float.floatToIntBits(expected[0]), Float.floatToIntBits(RenderUtil.toWindow(read, x, y, 0, scale)));
                assertEquals(Float.floatToIntBits(expected[1]), Float.floatToIntBits(RenderUtil.toWindow(read, x, y, 1, scale)));
            }
        } finally {
            GL11.glLoadIdentity();
        }
    }

    /** Dev-only: the old body vs the new path, for one point and for startScissor's two. TODO(release-remove) */
    @Test
    void bench() {
        Assumptions.assumeTrue(System.getenv("JELLO_BENCH") != null, "set JELLO_BENCH to run");
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glLoadIdentity();
        float[] scratch = new float[16];
        Object[] sink = new Object[1];
        int[] acc = new int[1];
        run("screen coords, old body (1 point)", i -> sink[0] = oldBody(i & 255, 40, 2F));
        run("screen coords, new public method (1 point)", i -> {
            GL11.glGetFloatv(GL11.GL_MODELVIEW_MATRIX, scratch);
            sink[0] = new float[]{RenderUtil.toWindow(scratch, i & 255, 40, 0, 2F), RenderUtil.toWindow(scratch, i & 255, 40, 1, 2F)};
        });
        run("startScissor corners, old (2 x old body)", i -> {
            float[] a = oldBody(i & 255, 40, 2F);
            float[] b = oldBody(300, 200, 2F);
            acc[0] += (int) a[0] + (int) b[1];
        });
        run("startScissor corners, new (1 read, 4 x toWindow)", i -> {
            GL11.glGetFloatv(GL11.GL_MODELVIEW_MATRIX, scratch);
            acc[0] += (int) RenderUtil.toWindow(scratch, i & 255, 40, 0, 2F) + (int) RenderUtil.toWindow(scratch, 300, 200, 1, 2F)
                    + (int) RenderUtil.toWindow(scratch, i & 255, 40, 1, 2F) + (int) RenderUtil.toWindow(scratch, 300, 200, 0, 2F);
        });
        run("drawRoundedButton's removed matrix read", i -> {
            FloatBuffer var8 = BufferUtils.createFloatBuffer(16);
            GL11.glGetFloatv(GL11.GL_MODELVIEW_MATRIX, var8);
            sink[0] = var8;
        });
        System.out.println("BENCH sink " + acc[0]);
    }

    interface Op {
        void run(int i);
    }

    private static void run(String name, Op op) {
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long tid = Thread.currentThread().threadId();
        int ops = 1_000_000;
        for (int i = 0; i < ops; i++) {
            op.run(i);
        }
        double best = Double.MAX_VALUE;
        double bytes = 0;
        for (int r = 0; r < 5; r++) {
            long a0 = mx.getThreadAllocatedBytes(tid);
            long t0 = System.nanoTime();
            for (int i = 0; i < ops; i++) {
                op.run(i);
            }
            long t1 = System.nanoTime();
            bytes = (mx.getThreadAllocatedBytes(tid) - a0) / (double) ops;
            best = Math.min(best, (t1 - t0) / (double) ops);
        }
        System.out.printf("BENCH %-48s %8.2f ns/op %8.1f B/op%n", name, best, bytes);
    }
}
