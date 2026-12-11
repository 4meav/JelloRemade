package com.mentalfrostbyte.jello.debug.capture.gallery;

/**
 * The only matrix/alpha-test calls the primitive gallery needs. Each client supplies a
 * tiny implementation (old client: org.lwjgl.opengl.GL11; new client: compat.gl.GL11),
 * so PrimitiveGallery.java itself is byte-identical in both clients.
 */
public interface GalleryGL {
    int ALWAYS = 519;   // GL_ALWAYS
    int GREATER = 516;  // GL_GREATER
    int GEQUAL = 518;   // GL_GEQUAL

    void pushMatrix();

    void popMatrix();

    void translate(float x, float y);

    void scale(float sx, float sy);

    /** Rotation in degrees about the z axis. */
    void rotate(float degrees);

    /** Enables the alpha test and sets glAlphaFunc(func, ref). */
    void alphaFunc(int func, float ref);

    /**
     * Called before every text draw. Blend on with glBlendFuncSeparate(SRC_ALPHA,
     * ONE_MINUS_SRC_ALPHA, ONE, ZERO) through the client's GL state cache, and forget Slick's
     * last-bound texture (TextureImpl.unbind()), and set the client's texture-binding cache to 0
     * (RenderSystem.bindTexture(0)). Slick text inherits the blend state, most RenderUtil fills
     * end with disableBlend(), Slick skips glBindTexture when the same Texture was bound last
     * even if vanilla bound another texture since, and Slick's direct glBindTexture leaves the
     * vanilla cache stale, so the vanilla font (DefaultClientFont) can sample a Slick atlas.
     * The gallery tests primitives, not that leaked state.
     */
    void textState();
}
