package com.mentalfrostbyte.jello.util.game.render;

import com.mentalfrostbyte.compat.gl.GL11;
import org.junit.jupiter.api.Test;
import org.lwjgl.BufferUtils;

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
}
