package com.mentalfrostbyte.jello.module.impl.render.jello.esp.util;

import com.mentalfrostbyte.compat.gl.GL11;

/**
 * Stencil test mode for {@code RenderUtil.method11477}: field15940 = EQUAL (inside the mask), field15941 = NOTEQUAL
 * (outside it). Kept verbatim; {@link #glFunc()} gives lane B the GL test function for its world-mode stencil (R3).
 */
public enum Class2329 {
    field15940,
    field15941;

    public int glFunc() {
        return this == field15940 ? GL11.GL_EQUAL : GL11.GL_NOTEQUAL;
    }
}
