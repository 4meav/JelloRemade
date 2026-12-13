package com.mentalfrostbyte.jello.module.impl.render.worldrender;

import com.mentalfrostbyte.compat.gl.GL11;

/**
 * A conservative view-frustum test for camera-relative boxes in the {@code EventRender3D} pass, from the 1.16 world
 * matrices the pass exposes ({@code glGetFloatv} modelview and projection). A box is reported hidden only when all
 * eight corners lie beyond one side plane (widened a little, so thick lines at the screen edge are never cut) or
 * behind the eye: such a box draws no pixel, so skipping it changes nothing on screen.
 * <p>Client thread. {@link #update} once per pass, then {@link #visible} per box. Allocation-free after the first call.
 */
public final class ViewCull {
    /** Side planes are widened by this factor (5% of the half-width at every depth). */
    private static final float SLACK = 1.05F;
    private static final float[] MODELVIEW = new float[16];
    private static final float[] PROJECTION = new float[16];
    private static final float[] CLIP = new float[16];

    private ViewCull() {
    }

    /** Reads the current world matrices. Call at the start of an {@code EventRender3D} handler. */
    public static void update() {
        GL11.glGetFloatv(GL11.GL_MODELVIEW_MATRIX, MODELVIEW);
        GL11.glGetFloatv(GL11.GL_PROJECTION_MATRIX, PROJECTION);
        // CLIP = PROJECTION * MODELVIEW (column-major, as GL stores them)
        for (int c = 0; c < 4; c++) {
            for (int r = 0; r < 4; r++) {
                float s = 0.0F;
                for (int k = 0; k < 4; k++) {
                    s += PROJECTION[k * 4 + r] * MODELVIEW[c * 4 + k];
                }
                CLIP[c * 4 + r] = s;
            }
        }
    }

    /** False only when the camera-relative box is certainly outside the view. */
    public static boolean visible(double x0, double y0, double z0, double x1, double y1, double z1) {
        int left = 0, right = 0, bottom = 0, top = 0, behind = 0;
        float[] m = CLIP;
        for (int i = 0; i < 8; i++) {
            float x = (float) ((i & 1) == 0 ? x0 : x1);
            float y = (float) ((i & 2) == 0 ? y0 : y1);
            float z = (float) ((i & 4) == 0 ? z0 : z1);
            float cx = m[0] * x + m[4] * y + m[8] * z + m[12];
            float cy = m[1] * x + m[5] * y + m[9] * z + m[13];
            float cw = m[3] * x + m[7] * y + m[11] * z + m[15];
            float w = cw * SLACK;
            if (cx < -w) {
                left++;
            }
            if (cx > w) {
                right++;
            }
            if (cy < -w) {
                bottom++;
            }
            if (cy > w) {
                top++;
            }
            if (cw <= 0.0F) {
                behind++;
            }
        }
        return left < 8 && right < 8 && bottom < 8 && top < 8 && behind < 8;
    }
}
