package com.mentalfrostbyte.compat.gl;

import java.util.function.Supplier;

/**
 * Drop-in replacement for the 1.16 {@code com.mojang.blaze3d.systems.RenderSystem} / {@code GlStateManager} calls
 * Sigma's GUI, HUD and render code makes.
 * <p>
 * Port rule: {@code RenderSystem.x(...)} becomes {@code RenderSystem116.x(...)};
 * {@code GlStateManager.SourceFactor.X} / {@code DestFactor.X} become {@code RenderSystem116.SourceFactor.X} /
 * {@code RenderSystem116.DestFactor.X}; {@code GlStateManager.translatef/enableAlphaTest} become the same names here.
 * <p>
 * <b>Cache semantics are kept on purpose.</b> In 1.16, {@code RenderSystem} forwarded to {@code GlStateManager}, which
 * skipped a GL call when its cached value already matched (for example {@code color4f} and every enable/disable).
 * Sigma mixes these with direct {@code GL11} calls that bypass the cache (the
 * {@code RenderSystem.color4f(0,0,0,1); GL11.glColor4f(0,0,0,0);} idiom), so the visible result depends on the
 * cache. This class keeps its own cache with the same rules; {@link SigmaFrame#begin} syncs it with the real state.
 */
@SuppressWarnings("unused")
public final class RenderSystem116 {
    // GlStateManager caches (values GlStateManager believes are current).
    private static boolean cBlend;
    private static boolean cTexture;
    private static boolean cAlphaTest;
    private static boolean cDepthTest;
    private static boolean cLighting;
    private static boolean cColorMaterial;
    private static boolean cCull;
    private static boolean cRescaleNormal;
    private static boolean cFog;
    private static float cRed = 1.0F, cGreen = 1.0F, cBlue = 1.0F, cAlpha = 1.0F;
    private static int cShadeModel = GL11.GL_SMOOTH;
    private static int cAlphaFunc = GL11.GL_ALWAYS;
    private static float cAlphaRef = -1.0F;
    private static int cSrcRgb = GL11.GL_ONE, cDstRgb = GL11.GL_ZERO, cSrcAlpha = GL11.GL_ONE, cDstAlpha = GL11.GL_ZERO;
    private static boolean cDepthMask = true;
    private static int cDepthFunc = GL11.GL_LESS;
    private static boolean cMaskR = true, cMaskG = true, cMaskB = true, cMaskA = true;

    private RenderSystem116() {
    }

    /** Resets the cache to the real compat state (start of every Sigma frame). */
    static void syncCacheWithState() {
        cBlend = GlState.blend;
        cTexture = GlState.texture2D;
        cAlphaTest = GlState.alphaTest;
        cDepthTest = GlState.depthTest;
        cLighting = GlState.lighting;
        cColorMaterial = GlState.colorMaterial;
        cCull = GlState.cullFace;
        cFog = GlState.fog;
        cRed = GlState.colorR;
        cGreen = GlState.colorG;
        cBlue = GlState.colorB;
        cAlpha = GlState.colorA;
        cShadeModel = GlState.shadeModel;
        cAlphaFunc = GlState.alphaFunc;
        cAlphaRef = GlState.alphaRef;
        cSrcRgb = GlState.blendSrcRgb;
        cDstRgb = GlState.blendDstRgb;
        cSrcAlpha = GlState.blendSrcAlpha;
        cDstAlpha = GlState.blendDstAlpha;
        cDepthMask = GlState.depthMask;
        cDepthFunc = GlState.depthFunc;
        cMaskR = GlState.colorMaskR;
        cMaskG = GlState.colorMaskG;
        cMaskB = GlState.colorMaskB;
        cMaskA = GlState.colorMaskA;
    }

    // ================================================================ blend factors (GlStateManager.SourceFactor/DestFactor)

    public enum SourceFactor {
        CONSTANT_ALPHA(32771),
        CONSTANT_COLOR(32769),
        DST_ALPHA(772),
        DST_COLOR(774),
        ONE(1),
        ONE_MINUS_CONSTANT_ALPHA(32772),
        ONE_MINUS_CONSTANT_COLOR(32770),
        ONE_MINUS_DST_ALPHA(773),
        ONE_MINUS_DST_COLOR(775),
        ONE_MINUS_SRC_ALPHA(771),
        ONE_MINUS_SRC_COLOR(769),
        SRC_ALPHA(770),
        SRC_ALPHA_SATURATE(776),
        SRC_COLOR(768),
        ZERO(0);

        public final int param;

        SourceFactor(int param) {
            this.param = param;
        }
    }

    public enum DestFactor {
        CONSTANT_ALPHA(32771),
        CONSTANT_COLOR(32769),
        DST_ALPHA(772),
        DST_COLOR(774),
        ONE(1),
        ONE_MINUS_CONSTANT_ALPHA(32772),
        ONE_MINUS_CONSTANT_COLOR(32770),
        ONE_MINUS_DST_ALPHA(773),
        ONE_MINUS_DST_COLOR(775),
        ONE_MINUS_SRC_ALPHA(771),
        ONE_MINUS_SRC_COLOR(769),
        SRC_ALPHA(770),
        SRC_COLOR(768),
        ZERO(0);

        public final int param;

        DestFactor(int param) {
            this.param = param;
        }
    }

    // ================================================================ cached capabilities

    public static void enableBlend() {
        if (!cBlend) {
            cBlend = true;
            GL11.glEnable(GL11.GL_BLEND);
        }
    }

    public static void disableBlend() {
        if (cBlend) {
            cBlend = false;
            GL11.glDisable(GL11.GL_BLEND);
        }
    }

    public static void enableTexture() {
        if (!cTexture) {
            cTexture = true;
            GL11.glEnable(GL11.GL_TEXTURE_2D);
        }
    }

    public static void disableTexture() {
        if (cTexture) {
            cTexture = false;
            GL11.glDisable(GL11.GL_TEXTURE_2D);
        }
    }

    public static void enableAlphaTest() {
        if (!cAlphaTest) {
            cAlphaTest = true;
            GL11.glEnable(GL11.GL_ALPHA_TEST);
        }
    }

    public static void disableAlphaTest() {
        if (cAlphaTest) {
            cAlphaTest = false;
            GL11.glDisable(GL11.GL_ALPHA_TEST);
        }
    }

    public static void enableDepthTest() {
        if (!cDepthTest) {
            cDepthTest = true;
            GL11.glEnable(GL11.GL_DEPTH_TEST);
        }
    }

    public static void disableDepthTest() {
        if (cDepthTest) {
            cDepthTest = false;
            GL11.glDisable(GL11.GL_DEPTH_TEST);
        }
    }

    public static void enableLighting() {
        if (!cLighting) {
            cLighting = true;
            GL11.glEnable(GL11.GL_LIGHTING);
        }
    }

    public static void disableLighting() {
        if (cLighting) {
            cLighting = false;
            GL11.glDisable(GL11.GL_LIGHTING);
        }
    }

    public static void enableColorMaterial() {
        if (!cColorMaterial) {
            cColorMaterial = true;
            GL11.glEnable(GL11.GL_COLOR_MATERIAL);
        }
    }

    public static void disableColorMaterial() {
        if (cColorMaterial) {
            cColorMaterial = false;
            GL11.glDisable(GL11.GL_COLOR_MATERIAL);
        }
    }

    public static void enableCull() {
        if (!cCull) {
            cCull = true;
            GL11.glEnable(GL11.GL_CULL_FACE);
        }
    }

    public static void disableCull() {
        if (cCull) {
            cCull = false;
            GL11.glDisable(GL11.GL_CULL_FACE);
        }
    }

    public static void enableRescaleNormal() {
        cRescaleNormal = true;
    }

    public static void disableRescaleNormal() {
        cRescaleNormal = false;
    }

    public static void enableFog() {
        if (!cFog) {
            cFog = true;
            GL11.glEnable(GL11.GL_FOG);
        }
    }

    public static void disableFog() {
        if (cFog) {
            cFog = false;
            GL11.glDisable(GL11.GL_FOG);
        }
    }

    // ================================================================ cached state

    public static void color4f(float red, float green, float blue, float alpha) {
        if (red != cRed || green != cGreen || blue != cBlue || alpha != cAlpha) {
            cRed = red;
            cGreen = green;
            cBlue = blue;
            cAlpha = alpha;
            GL11.glColor4f(red, green, blue, alpha);
        }
    }

    public static void color3f(float red, float green, float blue) {
        color4f(red, green, blue, 1.0F);
    }

    /** 1.16 {@code clearCurrentColor}: invalidates the cached color so the next {@link #color4f} always applies. */
    public static void clearCurrentColor() {
        cRed = -1.0F;
        cGreen = -1.0F;
        cBlue = -1.0F;
        cAlpha = -1.0F;
    }

    public static void shadeModel(int mode) {
        if (mode != cShadeModel) {
            cShadeModel = mode;
            GL11.glShadeModel(mode);
        }
    }

    public static void alphaFunc(int func, float ref) {
        if (func != cAlphaFunc || ref != cAlphaRef) {
            cAlphaFunc = func;
            cAlphaRef = ref;
            GL11.glAlphaFunc(func, ref);
        }
    }

    public static void defaultAlphaFunc() {
        alphaFunc(GL11.GL_GREATER, 0.1F);
    }

    public static void blendFunc(SourceFactor src, DestFactor dst) {
        blendFunc(src.param, dst.param);
    }

    public static void blendFunc(int src, int dst) {
        if (src != cSrcRgb || dst != cDstRgb) {
            cSrcRgb = src;
            cDstRgb = dst;
            GL11.glBlendFunc(src, dst);
        }
    }

    public static void blendFuncSeparate(SourceFactor srcRgb, DestFactor dstRgb, SourceFactor srcAlpha, DestFactor dstAlpha) {
        blendFuncSeparate(srcRgb.param, dstRgb.param, srcAlpha.param, dstAlpha.param);
    }

    public static void blendFuncSeparate(int srcRgb, int dstRgb, int srcAlpha, int dstAlpha) {
        if (srcRgb != cSrcRgb || dstRgb != cDstRgb || srcAlpha != cSrcAlpha || dstAlpha != cDstAlpha) {
            cSrcRgb = srcRgb;
            cDstRgb = dstRgb;
            cSrcAlpha = srcAlpha;
            cDstAlpha = dstAlpha;
            GlState.blendSrcRgb = srcRgb;
            GlState.blendDstRgb = dstRgb;
            GlState.blendSrcAlpha = srcAlpha;
            GlState.blendDstAlpha = dstAlpha;
        }
    }

    public static void defaultBlendFunc() {
        blendFuncSeparate(SourceFactor.SRC_ALPHA, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ZERO);
    }

    public static void depthMask(boolean flag) {
        if (flag != cDepthMask) {
            cDepthMask = flag;
            GL11.glDepthMask(flag);
        }
    }

    public static void depthFunc(int func) {
        if (func != cDepthFunc) {
            cDepthFunc = func;
            GL11.glDepthFunc(func);
        }
    }

    public static void colorMask(boolean red, boolean green, boolean blue, boolean alpha) {
        if (red != cMaskR || green != cMaskG || blue != cMaskB || alpha != cMaskA) {
            cMaskR = red;
            cMaskG = green;
            cMaskB = blue;
            cMaskA = alpha;
            GL11.glColorMask(red, green, blue, alpha);
        }
    }

    // ================================================================ uncached (direct GL in 1.16)

    public static void pushMatrix() {
        GL11.glPushMatrix();
    }

    public static void popMatrix() {
        GL11.glPopMatrix();
    }

    public static void matrixMode(int mode) {
        GL11.glMatrixMode(mode);
    }

    public static void loadIdentity() {
        GL11.glLoadIdentity();
    }

    public static void ortho(double left, double right, double bottom, double top, double zNear, double zFar) {
        GL11.glOrtho(left, right, bottom, top, zNear, zFar);
    }

    public static void translatef(float x, float y, float z) {
        GL11.glTranslatef(x, y, z);
    }

    public static void translated(double x, double y, double z) {
        GL11.glTranslated(x, y, z);
    }

    public static void scalef(float x, float y, float z) {
        GL11.glScalef(x, y, z);
    }

    public static void scaled(double x, double y, double z) {
        GL11.glScaled(x, y, z);
    }

    public static void rotatef(float angle, float x, float y, float z) {
        GL11.glRotatef(angle, x, y, z);
    }

    public static void multMatrix(org.joml.Matrix4f matrix) {
        float[] m = new float[16];
        matrix.get(m);
        GL11.glMultMatrixf(m);
    }

    public static void clear(int mask, boolean checkError) {
        GL11.glClear(mask);
    }

    public static void clearColor(float red, float green, float blue, float alpha) {
        GL11.glClearColor(red, green, blue, alpha);
    }

    public static void viewport(int x, int y, int width, int height) {
        GL11.glViewport(x, y, width, height);
    }

    public static void lineWidth(float width) {
        GL11.glLineWidth(width);
    }

    public static void bindTexture(int texture) {
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
    }

    public static void deleteTexture(int texture) {
        GL11.glDeleteTextures(texture);
    }

    public static void texParameter(int target, int pname, int param) {
        GL11.glTexParameteri(target, pname, param);
    }

    /** Multitexturing: only unit 0 exists in the compat pipelines; other units are ignored. */
    public static void activeTexture(int texture) {
    }

    /** Lightmap coordinates for vanilla item rendering; meaningless in the compat pipelines. */
    public static void glMultiTexCoord2f(int target, float s, float t) {
    }

    /** 1.16 {@code runAsFancy}: no fabulous graphics mode in the GUI; runs the task. */
    public static void runAsFancy(Runnable task) {
        task.run();
    }

    public static boolean isOnRenderThread() {
        return com.mojang.blaze3d.systems.RenderSystem.isOnRenderThread();
    }

    public static void recordRenderCall(Runnable call) {
        GlState.runOnRenderThread(call);
    }

    public static Tessellator116 renderThreadTesselator() {
        return Tessellator116.getInstance();
    }

    public static void assertThread(Supplier<Boolean> check) {
    }

}
