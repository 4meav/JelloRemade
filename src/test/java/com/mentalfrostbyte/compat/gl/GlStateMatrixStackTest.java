package com.mentalfrostbyte.compat.gl;

import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;

/** {@link GlState}'s matrix stack: matrices reused after a pop still behave as fresh copies. */
class GlStateMatrixStackTest {
    @Test
    void aReusedMatrixStartsAsACopyOfTheCurrentOne() {
        GlState.matrixMode = GL11.GL_MODELVIEW;
        Matrix4f base = new Matrix4f(GlState.current());
        int depth = GlState.modelviewStack.size();

        GlState.pushMatrix();
        GlState.translate(5.0F, 7.0F, 0.0F);
        GlState.pushMatrix();
        GlState.scale(3.0F, 3.0F, 1.0F);
        GlState.popMatrix();
        GlState.popMatrix();
        assertEquals(base, GlState.current());
        assertEquals(depth, GlState.modelviewStack.size());

        // The next push takes a matrix popped above: it must hold the current matrix, not the old translate or scale.
        GlState.pushMatrix();
        Matrix4f pushed = GlState.current();
        assertEquals(base, pushed);
        GlState.translate(1.0F, 0.0F, 0.0F);
        Matrix4f under = GlState.modelviewStack.toArray(new Matrix4f[0])[1];
        assertNotSame(pushed, under);
        assertEquals(base, under);
        GlState.popMatrix();
        assertEquals(base, GlState.current());
    }
}
