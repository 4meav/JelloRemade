package com.mentalfrostbyte.compat.gl;

import com.mentalfrostbyte.compat.pipeline.SigmaPipelines;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.joml.Matrix4f;
import org.newdawn.slick.opengl.TextureImpl;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import com.mentalfrostbyte.compat.GuiPipelines;

/**
 * The GL 1.x state machine behind {@link GL11}, {@link RenderSystem116} and {@link Tessellator116}.
 * <p>
 * <b>Internal to the compat layer.</b> GUI code must call the GL-style facades, never this class.
 * <p>
 * Semantics follow doc 04 section 6.2: state leaks between calls exactly like GL (current color, texture, alpha
 * test, scissor box, per-texture sampler state). Vertices are transformed on the CPU by the modelview matrix into
 * 26.x GUI units, converted to independent triangles, and batched into {@link SigmaGuiElement}s in painter's order.
 */
public final class GlState {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Set<String> WARNED = new HashSet<>();

    // ---------------------------------------------------------------- matrices
    static int matrixMode = GL11.GL_MODELVIEW;
    static final ArrayDeque<Matrix4f> modelviewStack = new ArrayDeque<>();
    static final ArrayDeque<Matrix4f> projectionStack = new ArrayDeque<>();
    static final ArrayDeque<Matrix4f> textureStack = new ArrayDeque<>();
    static Matrix4f modelview = new Matrix4f();
    static Matrix4f projection = new Matrix4f();
    static Matrix4f textureMatrix = new Matrix4f();

    // ---------------------------------------------------------------- current vertex attributes
    static float colorR = 1.0F, colorG = 1.0F, colorB = 1.0F, colorA = 1.0F;
    static float texU, texV;

    // ---------------------------------------------------------------- capabilities and fixed-function state
    static boolean blend;
    static boolean texture2D;
    static boolean alphaTest;
    static boolean scissorTest;
    static boolean depthTest;
    static boolean cullFace;
    static boolean lighting;
    static boolean pointSmooth;
    static boolean lineSmooth;
    static boolean polygonSmooth;
    static boolean stencilTest;
    static boolean polygonOffsetFill;
    static boolean colorMaterial;
    static boolean fog;
    static final Set<Integer> otherCaps = new HashSet<>();

    static int alphaFunc = GL11.GL_ALWAYS;
    static float alphaRef;
    static int blendSrcRgb = GL11.GL_ONE, blendDstRgb = GL11.GL_ZERO, blendSrcAlpha = GL11.GL_ONE, blendDstAlpha = GL11.GL_ZERO;
    static int shadeModel = GL11.GL_SMOOTH;
    static float lineWidth = 1.0F;
    static float pointSize = 1.0F;
    static int depthFunc = GL11.GL_LESS;
    static boolean depthMask = true;
    static boolean colorMaskR = true, colorMaskG = true, colorMaskB = true, colorMaskA = true;
    static int stencilFunc = GL11.GL_ALWAYS, stencilRef, stencilValueMask = -1, stencilWriteMask = -1;
    static int stencilFail = GL11.GL_KEEP, stencilZFail = GL11.GL_KEEP, stencilZPass = GL11.GL_KEEP;
    static int scissorX, scissorY, scissorW, scissorH;
    static int viewportX, viewportY, viewportW, viewportH;
    static int unpackAlignment = 4;
    static int unpackRowLength;
    static int unpackSkipRows;
    static int unpackSkipPixels;
    static float clearR, clearG, clearB, clearA;

    // ---------------------------------------------------------------- textures
    static final Int2ObjectOpenHashMap<CompatTexture> textures = new Int2ObjectOpenHashMap<>();
    static int nextTextureId = 1;
    static int boundTexture;
    private static final List<CompatTexture> pendingDeletes = new ArrayList<>();
    private static final ConcurrentLinkedQueue<Runnable> renderThreadTasks = new ConcurrentLinkedQueue<>();

    // ---------------------------------------------------------------- immediate mode
    static int beginMode = -1;
    private static float[] imPos = new float[3 * 64];
    private static float[] imUv = new float[2 * 64];
    private static int[] imColor = new int[64];
    private static int imCount;

    // ---------------------------------------------------------------- frame and batching
    static @Nullable GuiRenderState target;
    static int guiScale = 1;
    static int framebufferWidth = 1;
    static int framebufferHeight = 1;
    private static int baseModelviewDepth;

    private static @Nullable RenderPipeline batchPipeline;
    private static @Nullable GpuTextureView batchView;
    private static @Nullable GpuSampler batchSampler;
    /** The GUI stencil mask the batch is tested against, or null. */
    private static @Nullable GpuTextureView batchMask;
    private static float[] batchData = new float[SigmaGuiElement.STRIDE * 96];
    private static int[] batchColors = new int[96];
    private static int batchCount;
    private static int boundsX0, boundsY0, boundsX1, boundsY1;
    static int droppedOutsideFrame;

    // Scratch for one submit (render thread; every consumer reads or copies the values before the next primitive).
    private static float[] guiScratch = new float[2 * 64];
    private static final Vector4f vecScratch = new Vector4f();
    private static final float[] triX = new float[3], triY = new float[3], triU = new float[3], triV = new float[3];
    private static final int[] triColor = new int[3];
    private static final int[] scissorScratch = new int[4];
    private static final float[] panelX = new float[4], panelY = new float[4], panelOffset = new float[4];
    private static final float[] panelGx = new float[16], panelGy = new float[16];
    /**
     * The texture state of the current submit, looked up at its first triangle (GL state cannot change within a
     * submit): {@link #submitTextured} false when untextured or the texture is unusable.
     */
    private static boolean submitTextureResolved;
    private static boolean submitTextured;
    private static @Nullable GpuTextureView submitView;
    private static @Nullable GpuSampler submitSampler;
    private static float submitTextureFlags;

    private GlState() {
    }

    static {
        modelviewStack.push(modelview);
        projectionStack.push(projection);
        textureStack.push(textureMatrix);
    }

    // ================================================================ diagnostics

    static void warnOnce(String key, String message) {
        if (WARNED.add(key)) {
            LOGGER.warn("[Sigma compat GL] {}", message);
        }
    }

    /** Called by facades for GL features the compat layer does not emulate yet. */
    static void unsupported(String what) {
        warnOnce("unsupported:" + what, what + " is not emulated yet (TODO lane B); call ignored");
    }

    // ================================================================ thread helpers

    /** Runs {@code task} on the render thread: now if already there, else at the start of the next Sigma frame. */
    static void runOnRenderThread(Runnable task) {
        if (RenderSystem.isOnRenderThread()) {
            task.run();
        } else {
            renderThreadTasks.add(task);
        }
    }

    // ================================================================ frame

    /**
     * Starts a Sigma pass: sets up the 1.16 Sigma matrices, an empty scissor state and the given alpha-test state.
     * See {@link SigmaFrame#begin}.
     */
    static void beginFrame(GuiRenderState renderState, float scaleFactor, boolean hudContext) {
        Runnable task;
        while ((task = renderThreadTasks.poll()) != null) {
            task.run();
        }

        flushDeletes();
        Minecraft mc = Minecraft.getInstance();
        target = renderState;
        guiScale = Math.max(1, mc.getWindow().getGuiScale());
        framebufferWidth = Math.max(1, mc.getWindow().getWidth());
        framebufferHeight = Math.max(1, mc.getWindow().getHeight());
        droppedOutsideFrame = 0;

        // 1.16 GUI matrices: projection ortho(0, fbW / guiScale, fbH / guiScale, 0, 1000, 3000), modelview
        // translate(0, 0, -2000); the Sigma frame hook then applies glScaled(1 / guiScale), glScaled(scaleFactor) and
        // translatef(0, 0, 1000) (GameRenderer lines 630-655). One Sigma unit = scaleFactor framebuffer px.
        projectionStack.clear();
        projection = new Matrix4f().setOrtho(0.0F, (float) framebufferWidth / guiScale, (float) framebufferHeight / guiScale, 0.0F, 1000.0F, 3000.0F);
        projectionStack.push(projection);
        modelviewStack.clear();
        float s = scaleFactor / guiScale;
        modelview = new Matrix4f().translate(0.0F, 0.0F, -2000.0F).scale(s, s, 1.0F).translate(0.0F, 0.0F, 1000.0F);
        modelviewStack.push(modelview);
        baseModelviewDepth = modelviewStack.size();
        textureStack.clear();
        textureMatrix = new Matrix4f();
        textureStack.push(textureMatrix);
        matrixMode = GL11.GL_MODELVIEW;

        colorR = colorG = colorB = colorA = 1.0F;
        scissorTest = false;
        scissorX = 0;
        scissorY = 0;
        scissorW = framebufferWidth;
        scissorH = framebufferHeight;
        viewportX = 0;
        viewportY = 0;
        viewportW = framebufferWidth;
        viewportH = framebufferHeight;
        depthTest = false;
        texture2D = true;
        // Slick skips glBindTexture when its cache says the texture is still bound; the binding is unknown here.
        TextureImpl.unbind();
        // 1.16 drew the GUI with GL_CULL_FACE on (back faces, CCW front): wrongly wound shapes were invisible.
        cullFace = true;
        blend = false;
        lighting = false;
        stencilTest = false;
        pointSmooth = false;
        lineSmooth = false;
        polygonSmooth = false;
        shadeModel = GL11.GL_FLAT;
        // The vanilla 1.16 HUD left alpha test on with GREATER 0.1 (doc 04 section 6.5); screens set ALWAYS anyway.
        alphaTest = hudContext;
        alphaFunc = GL11.GL_GREATER;
        alphaRef = 0.1F;
        beginMode = -1;
        imCount = 0;
        RenderSystem116.syncCacheWithState();
    }

    static void endFrame() {
        if (beginMode != -1) {
            warnOnce("unbalanced-begin", "glBegin without glEnd at the end of a Sigma frame");
            beginMode = -1;
            imCount = 0;
        }

        flushBatch();
        GuiMasks.render();
        if (modelviewStack.size() != baseModelviewDepth) {
            warnOnce("unbalanced-matrix", "unbalanced glPushMatrix/glPopMatrix in a Sigma frame (depth "
                    + modelviewStack.size() + " != " + baseModelviewDepth + ")");
        }

        target = null;
    }

    static boolean inFrame() {
        return target != null || GlWorld.active;
    }

    /**
     * Starts a world frame (see {@link SigmaFrame#beginWorld}): the state 1.16 set up around {@code EventRender3D}.
     * Modelview = camera rotation only (modules subtract the camera position themselves), projection = the level
     * projection in GL conventions, depth test off and no depth write, lighting off.
     */
    static void beginWorldFrame(Matrix4f levelProjection, Matrix4f viewRotation, float depthFar) {
        Runnable task;
        while ((task = renderThreadTasks.poll()) != null) {
            task.run();
        }

        flushDeletes();
        Minecraft mc = Minecraft.getInstance();
        guiScale = Math.max(1, mc.getWindow().getGuiScale());
        framebufferWidth = Math.max(1, mc.getWindow().getWidth());
        framebufferHeight = Math.max(1, mc.getWindow().getHeight());
        droppedOutsideFrame = 0;

        projectionStack.clear();
        projection = GlWorld.begin(levelProjection, depthFar, framebufferWidth, framebufferHeight);
        projectionStack.push(projection);
        modelviewStack.clear();
        modelview = new Matrix4f(viewRotation);
        modelviewStack.push(modelview);
        baseModelviewDepth = modelviewStack.size();
        textureStack.clear();
        textureMatrix = new Matrix4f();
        textureStack.push(textureMatrix);
        matrixMode = GL11.GL_MODELVIEW;

        viewportX = 0;
        viewportY = 0;
        viewportW = framebufferWidth;
        viewportH = framebufferHeight;
        scissorTest = false;
        colorR = colorG = colorB = colorA = 1.0F;
        depthTest = false;
        depthMask = false;
        depthFunc = GL11.GL_LEQUAL;
        lighting = false;
        texture2D = true;
        boundTexture = 0;
        TextureImpl.unbind();
        alphaTest = false;
        // 1.16 WorldRenderer.updateCameraAndRender ends with shadeModel(GL_FLAT) and disableBlend().
        shadeModel = GL11.GL_FLAT;
        blend = false;
        // EventRender3D ran with vanilla's resting cull state: back faces culled, front CCW.
        cullFace = true;
        beginMode = -1;
        imCount = 0;
        RenderSystem116.syncCacheWithState();
    }

    static void endWorldFrame() {
        if (beginMode != -1) {
            warnOnce("unbalanced-begin-world", "glBegin without glEnd at the end of a Sigma world frame");
            beginMode = -1;
            imCount = 0;
        }

        if (modelviewStack.size() != baseModelviewDepth) {
            warnOnce("unbalanced-matrix-world", "unbalanced glPushMatrix/glPopMatrix in a Sigma world frame (depth "
                    + modelviewStack.size() + " != " + baseModelviewDepth + ")");
        }

        try {
            GlWorld.end();
        } finally {
            // As 1.16 after EventRender3D.
            depthTest = true;
            depthMask = true;
        }
    }

    // ================================================================ matrices

    static Matrix4f current() {
        return switch (matrixMode) {
            case GL11.GL_PROJECTION -> projection;
            case GL11.GL_TEXTURE -> textureMatrix;
            default -> modelview;
        };
    }

    private static ArrayDeque<Matrix4f> currentStack() {
        return switch (matrixMode) {
            case GL11.GL_PROJECTION -> projectionStack;
            case GL11.GL_TEXTURE -> textureStack;
            default -> modelviewStack;
        };
    }

    static void pushMatrix() {
        ArrayDeque<Matrix4f> stack = currentStack();
        if (stack.size() >= 64) {
            warnOnce("stack-overflow", "matrix stack overflow (GL_STACK_OVERFLOW), push ignored");
            return;
        }

        Matrix4f copy = new Matrix4f(current());
        stack.push(copy);
        setCurrentRef(copy);
    }

    static void popMatrix() {
        ArrayDeque<Matrix4f> stack = currentStack();
        if (stack.size() <= 1) {
            warnOnce("stack-underflow", "matrix stack underflow (GL_STACK_UNDERFLOW), pop ignored");
            return;
        }

        stack.pop();
        setCurrentRef(stack.peek());
    }

    private static void setCurrentRef(Matrix4f m) {
        switch (matrixMode) {
            case GL11.GL_PROJECTION -> projection = m;
            case GL11.GL_TEXTURE -> textureMatrix = m;
            default -> modelview = m;
        }
    }

    static void loadIdentity() {
        current().identity();
    }

    static void translate(float x, float y, float z) {
        current().translate(x, y, z);
    }

    static void scale(float x, float y, float z) {
        current().scale(x, y, z);
    }

    static void rotate(float angleDegrees, float x, float y, float z) {
        float len = (float) Math.sqrt(x * x + y * y + z * z);
        if (len == 0.0F) {
            return;
        }

        current().rotate((float) Math.toRadians(angleDegrees), x / len, y / len, z / len);
    }

    static void multMatrix(Matrix4f m) {
        current().mul(m);
    }

    static void loadMatrix(Matrix4f m) {
        current().set(m);
    }

    static void ortho(double l, double r, double b, double t, double n, double f) {
        current().ortho((float) l, (float) r, (float) b, (float) t, (float) n, (float) f);
    }

    // ================================================================ capabilities

    static void setCapability(int cap, boolean enabled) {
        switch (cap) {
            case GL11.GL_BLEND -> blend = enabled;
            case GL11.GL_TEXTURE_2D -> texture2D = enabled;
            case GL11.GL_ALPHA_TEST -> alphaTest = enabled;
            case GL11.GL_SCISSOR_TEST -> scissorTest = enabled;
            case GL11.GL_DEPTH_TEST -> depthTest = enabled;
            case GL11.GL_CULL_FACE -> cullFace = enabled;
            case GL11.GL_LIGHTING -> lighting = enabled;
            case GL11.GL_POINT_SMOOTH -> pointSmooth = enabled;
            case GL11.GL_LINE_SMOOTH -> lineSmooth = enabled;
            case GL11.GL_POLYGON_SMOOTH -> polygonSmooth = enabled;
            case GL11.GL_STENCIL_TEST -> {
                stencilTest = enabled;
                if (!enabled) {
                    GlWorld.entityMaskSource = false;
                }
            }
            case GL11.GL_POLYGON_OFFSET_FILL -> polygonOffsetFill = enabled;
            case GL11.GL_COLOR_MATERIAL -> colorMaterial = enabled;
            case GL11.GL_FOG -> fog = enabled;
            default -> {
                if (enabled) {
                    otherCaps.add(cap);
                } else {
                    otherCaps.remove(cap);
                }
            }
        }
    }

    static boolean isEnabled(int cap) {
        return switch (cap) {
            case GL11.GL_BLEND -> blend;
            case GL11.GL_TEXTURE_2D -> texture2D;
            case GL11.GL_ALPHA_TEST -> alphaTest;
            case GL11.GL_SCISSOR_TEST -> scissorTest;
            case GL11.GL_DEPTH_TEST -> depthTest;
            case GL11.GL_CULL_FACE -> cullFace;
            case GL11.GL_LIGHTING -> lighting;
            case GL11.GL_POINT_SMOOTH -> pointSmooth;
            case GL11.GL_LINE_SMOOTH -> lineSmooth;
            case GL11.GL_POLYGON_SMOOTH -> polygonSmooth;
            case GL11.GL_STENCIL_TEST -> stencilTest;
            case GL11.GL_POLYGON_OFFSET_FILL -> polygonOffsetFill;
            case GL11.GL_COLOR_MATERIAL -> colorMaterial;
            case GL11.GL_FOG -> fog;
            default -> otherCaps.contains(cap);
        };
    }

    // ================================================================ color

    static void color(float r, float g, float b, float a) {
        colorR = r;
        colorG = g;
        colorB = b;
        colorA = a;
    }

    /** GL float to unorm8 conversion: clamp, scale by 255, round to nearest. */
    static int packColor(float r, float g, float b, float a) {
        return unorm8(a) << 24 | unorm8(r) << 16 | unorm8(g) << 8 | unorm8(b);
    }

    private static int unorm8(float c) {
        if (!(c > 0.0F)) {
            return 0;
        }

        return c >= 1.0F ? 255 : Math.round(c * 255.0F);
    }

    // ================================================================ textures

    static void genTextures(int[] out) {
        for (int i = 0; i < out.length; i++) {
            out[i] = genTexture();
        }
    }

    static synchronized int genTexture() {
        int id = nextTextureId++;
        textures.put(id, new CompatTexture(id));
        return id;
    }

    static synchronized void bindTexture(int id) {
        if (id != 0 && !textures.containsKey(id)) {
            // GL creates the object on first bind of an unused name.
            textures.put(id, new CompatTexture(id));
            nextTextureId = Math.max(nextTextureId, id + 1);
        }

        boundTexture = id;
    }

    static synchronized @Nullable CompatTexture bound() {
        return boundTexture == 0 ? null : textures.get(boundTexture);
    }

    static synchronized void deleteTexture(int id) {
        CompatTexture tex = textures.remove(id);
        if (boundTexture == id) {
            boundTexture = 0;
            TextureImpl.unbind();
        }

        if (tex != null) {
            synchronized (pendingDeletes) {
                pendingDeletes.add(tex);
            }
        }
    }

    /** Deletes are deferred to the next frame start, after any frame that referenced the texture was drawn. */
    private static void flushDeletes() {
        synchronized (pendingDeletes) {
            for (CompatTexture tex : pendingDeletes) {
                tex.destroy();
            }

            pendingDeletes.clear();
        }
    }

    /** {@link TextureImpl#mipmapped()}: texture {@code id} minifies through mipmaps built when it is uploaded. */
    public static void mipmap(int id) {
        CompatTexture tex;
        synchronized (GlState.class) {
            tex = textures.get(id);
        }

        if (tex != null) {
            tex.setMipmapped();
        }
    }

    static void texParameter(int pname, int value) {
        CompatTexture tex = bound();
        if (tex == null) {
            return;
        }

        switch (pname) {
            case GL11.GL_TEXTURE_MIN_FILTER -> tex.minFilter = value;
            case GL11.GL_TEXTURE_MAG_FILTER -> tex.magFilter = value;
            case GL11.GL_TEXTURE_WRAP_S -> tex.wrapS = value;
            case GL11.GL_TEXTURE_WRAP_T -> tex.wrapT = value;
            default -> {
            }
        }
    }

    static int getTexParameter(int pname) {
        CompatTexture tex = bound();
        if (tex == null) {
            return 0;
        }

        return switch (pname) {
            case GL11.GL_TEXTURE_MIN_FILTER -> tex.minFilter;
            case GL11.GL_TEXTURE_MAG_FILTER -> tex.magFilter;
            case GL11.GL_TEXTURE_WRAP_S -> tex.wrapS;
            case GL11.GL_TEXTURE_WRAP_T -> tex.wrapT;
            case GL11.GL_TEXTURE_WIDTH -> tex.width;
            case GL11.GL_TEXTURE_HEIGHT -> tex.height;
            default -> 0;
        };
    }

    /**
     * glTexImage2D: converts the client pixels to RGBA8 the way GL unpacks them (format, type, unpack alignment and
     * row length) and stores them on the bound texture.
     */
    static void texImage2D(int width, int height, int format, int type, @Nullable ByteBuffer pixels) {
        CompatTexture tex = bound();
        if (tex == null) {
            warnOnce("teximage-unbound", "glTexImage2D with no texture bound");
            return;
        }

        tex.define(width, height, pixels == null ? null : toRgba8(width, height, format, type, pixels));
    }

    static void texSubImage2D(int x, int y, int width, int height, int format, int type, ByteBuffer pixels) {
        CompatTexture tex = bound();
        if (tex == null) {
            return;
        }

        ByteBuffer rgba = toRgba8(width, height, format, type, pixels);
        tex.defineSub(x, y, width, height, rgba);
    }

    private static ByteBuffer toRgba8(int width, int height, int format, int type, ByteBuffer pixels) {
        if (type != GL11.GL_UNSIGNED_BYTE && type != GL11.GL_BYTE) {
            warnOnce("teximage-type-" + type, "glTexImage2D pixel type " + type + " treated as GL_UNSIGNED_BYTE");
        }

        int components = switch (format) {
            case GL11.GL_RGBA, GL12_BGRA -> 4;
            case GL11.GL_RGB, GL12_BGR -> 3;
            case GL11.GL_LUMINANCE_ALPHA -> 2;
            default -> 1;
        };
        int rowPixels = unpackRowLength > 0 ? unpackRowLength : width;
        int rowBytes = rowPixels * components;
        int align = Math.max(1, unpackAlignment);
        int stride = (rowBytes + align - 1) / align * align;
        ByteBuffer out = ByteBuffer.allocateDirect(width * height * 4).order(ByteOrder.nativeOrder());
        int base = pixels.position() + unpackSkipRows * stride + unpackSkipPixels * components;

        for (int row = 0; row < height; row++) {
            int rowStart = base + row * stride;
            for (int col = 0; col < width; col++) {
                int p = rowStart + col * components;
                int r, g, b, a;
                if (p + components > pixels.limit()) {
                    r = g = b = 0;
                    a = 0;
                } else {
                    switch (format) {
                        case GL11.GL_RGBA -> {
                            r = pixels.get(p) & 0xFF;
                            g = pixels.get(p + 1) & 0xFF;
                            b = pixels.get(p + 2) & 0xFF;
                            a = pixels.get(p + 3) & 0xFF;
                        }
                        case GL12_BGRA -> {
                            b = pixels.get(p) & 0xFF;
                            g = pixels.get(p + 1) & 0xFF;
                            r = pixels.get(p + 2) & 0xFF;
                            a = pixels.get(p + 3) & 0xFF;
                        }
                        case GL11.GL_RGB -> {
                            r = pixels.get(p) & 0xFF;
                            g = pixels.get(p + 1) & 0xFF;
                            b = pixels.get(p + 2) & 0xFF;
                            a = 255;
                        }
                        case GL12_BGR -> {
                            b = pixels.get(p) & 0xFF;
                            g = pixels.get(p + 1) & 0xFF;
                            r = pixels.get(p + 2) & 0xFF;
                            a = 255;
                        }
                        case GL11.GL_LUMINANCE_ALPHA -> {
                            r = g = b = pixels.get(p) & 0xFF;
                            a = pixels.get(p + 1) & 0xFF;
                        }
                        case GL11.GL_ALPHA -> {
                            r = g = b = 255;
                            a = pixels.get(p) & 0xFF;
                        }
                        default -> {
                            r = g = b = pixels.get(p) & 0xFF;
                            a = 255;
                        }
                    }
                }

                out.put((byte) r).put((byte) g).put((byte) b).put((byte) a);
            }
        }

        out.flip();
        return out;
    }

    static final int GL12_BGR = 0x80E0;
    static final int GL12_BGRA = 0x80E1;

    // ================================================================ immediate mode

    static void begin(int mode) {
        if (beginMode != -1) {
            warnOnce("nested-begin", "glBegin inside glBegin (GL_INVALID_OPERATION), ignored");
            return;
        }

        beginMode = mode;
        imCount = 0;
    }

    static void vertex(float x, float y, float z) {
        if (beginMode == -1) {
            return;
        }

        if (imCount == imColor.length) {
            int n = imCount * 2;
            imPos = java.util.Arrays.copyOf(imPos, n * 3);
            imUv = java.util.Arrays.copyOf(imUv, n * 2);
            imColor = java.util.Arrays.copyOf(imColor, n);
        }

        imPos[imCount * 3] = x;
        imPos[imCount * 3 + 1] = y;
        imPos[imCount * 3 + 2] = z;
        imUv[imCount * 2] = texU;
        imUv[imCount * 2 + 1] = texV;
        imColor[imCount] = packColor(colorR, colorG, colorB, colorA);
        imCount++;
    }

    static void end() {
        if (beginMode == -1) {
            warnOnce("end-without-begin", "glEnd without glBegin (GL_INVALID_OPERATION), ignored");
            return;
        }

        int mode = beginMode;
        beginMode = -1;
        submit(mode, imPos, imUv, imColor, imCount);
        imCount = 0;
    }

    /**
     * Submits one primitive batch with the current GL state. Positions are object-space (x, y, z) and are transformed
     * by the current modelview matrix here.
     */
    static void submit(int mode, float[] pos, float[] uv, int[] colors, int count) {
        if (count == 0) {
            return;
        }

        if (GlWorld.active) {
            GlWorld.submit(mode, pos, uv, colors, count);
            return;
        }

        if (target == null) {
            droppedOutsideFrame++;
            warnOnce("outside-frame", "draw call outside a Sigma frame (2D or world) dropped");
            return;
        }

        // Transform to GUI units once.
        if (guiScratch.length < count * 2) {
            guiScratch = new float[Math.max(count * 2, guiScratch.length * 2)];
        }

        float[] gui = guiScratch;
        Vector4f v = vecScratch;
        submitTextureResolved = false;
        for (int i = 0; i < count; i++) {
            v.set(pos[i * 3], pos[i * 3 + 1], pos[i * 3 + 2], 1.0F);
            modelview.transform(v);
            float w = v.w == 0.0F ? 1.0F : v.w;
            gui[i * 2] = v.x / w;
            gui[i * 2 + 1] = v.y / w;
        }

        boolean flat = shadeModel == GL11.GL_FLAT;
        switch (mode) {
            case GL11.GL_POINTS -> emitPoints(gui, colors, count);
            case GL11.GL_LINES -> {
                for (int i = 0; i + 1 < count; i += 2) {
                    emitLine(gui, colors, i, i + 1, flat);
                }
            }
            case GL11.GL_LINE_STRIP -> {
                for (int i = 0; i + 1 < count; i++) {
                    emitLine(gui, colors, i, i + 1, flat);
                }
            }
            case GL11.GL_LINE_LOOP -> {
                for (int i = 0; i + 1 < count; i++) {
                    emitLine(gui, colors, i, i + 1, flat);
                }

                if (count > 2) {
                    emitLine(gui, colors, count - 1, 0, flat);
                }
            }
            case GL11.GL_TRIANGLES -> {
                for (int i = 0; i + 2 < count; i += 3) {
                    emitTriangle(gui, uv, colors, i, i + 1, i + 2, flat ? i + 2 : -1);
                }
            }
            case GL11.GL_TRIANGLE_STRIP -> {
                for (int i = 0; i + 2 < count; i++) {
                    if ((i & 1) == 0) {
                        emitTriangle(gui, uv, colors, i, i + 1, i + 2, flat ? i + 2 : -1);
                    } else {
                        emitTriangle(gui, uv, colors, i + 1, i, i + 2, flat ? i + 2 : -1);
                    }
                }
            }
            case GL11.GL_TRIANGLE_FAN -> {
                for (int i = 1; i + 1 < count; i++) {
                    emitTriangle(gui, uv, colors, 0, i, i + 1, flat ? i + 1 : -1);
                }
            }
            case GL11.GL_QUADS -> {
                // Same diagonal as GL and Blaze3D QUADS: (0,1,2)(0,2,3); flat shading takes the 4th vertex.
                for (int i = 0; i + 3 < count; i += 4) {
                    emitTriangle(gui, uv, colors, i, i + 1, i + 2, flat ? i + 3 : -1);
                    emitTriangle(gui, uv, colors, i, i + 2, i + 3, flat ? i + 3 : -1);
                }
            }
            case GL11.GL_QUAD_STRIP -> {
                for (int i = 0; i + 3 < count; i += 2) {
                    emitTriangle(gui, uv, colors, i, i + 1, i + 3, flat ? i + 3 : -1);
                    emitTriangle(gui, uv, colors, i, i + 3, i + 2, flat ? i + 3 : -1);
                }
            }
            case GL11.GL_POLYGON -> {
                for (int i = 1; i + 1 < count; i++) {
                    emitTriangle(gui, uv, colors, 0, i, i + 1, flat ? 0 : -1);
                }
            }
            default -> warnOnce("mode-" + mode, "unknown primitive mode " + mode);
        }
    }

    // ---------------------------------------------------------------- primitive emitters

    static float packedAlphaTest() {
        if (!alphaTest) {
            return ALPHA_TEST_OFF;
        }

        int func = switch (alphaFunc) {
            case GL11.GL_NEVER -> 0;
            case GL11.GL_LESS -> 1;
            case GL11.GL_EQUAL -> 2;
            case GL11.GL_LEQUAL -> 3;
            case GL11.GL_GREATER -> 4;
            case GL11.GL_NOTEQUAL -> 5;
            case GL11.GL_GEQUAL -> 6;
            default -> 7;
        };
        return func * 4.0F + Math.max(0.0F, Math.min(1.0F, alphaRef));
    }

    /**
     * Scissor rect in framebuffer px, top-left origin: x0, y0, x1, y1. A shared array, overwritten by the next call: read
     * it before then.
     */
    static int[] scissorRect() {
        int[] r = scissorScratch;
        if (!scissorTest) {
            r[0] = -32768;
            r[1] = -32768;
            r[2] = 32767;
            r[3] = 32767;
            return r;
        }

        int x0 = scissorX;
        int x1 = scissorX + Math.max(0, scissorW);
        int y0 = framebufferHeight - (scissorY + Math.max(0, scissorH));
        int y1 = framebufferHeight - scissorY;
        r[0] = clampShort(x0);
        r[1] = clampShort(y0);
        r[2] = clampShort(x1);
        r[3] = clampShort(y1);
        return r;
    }

    private static int clampShort(int v) {
        return Math.max(-32768, Math.min(32767, v));
    }

    private static void emitTriangle(float[] gui, float[] uv, int[] colors, int a, int b, int c, int provoking) {
        float[] xs = triX, ys = triY;
        xs[0] = gui[a * 2];
        xs[1] = gui[b * 2];
        xs[2] = gui[c * 2];
        ys[0] = gui[a * 2 + 1];
        ys[1] = gui[b * 2 + 1];
        ys[2] = gui[c * 2 + 1];
        if (cullFace && backFacing(xs, ys)) {
            return;
        }

        if (!submitTextureResolved) {
            resolveSubmitTexture();
        }

        boolean textured = submitTextured;
        float textureFlags = submitTextureFlags;
        GpuTextureView view = submitView;
        GpuSampler sampler = submitSampler;
        float[] us = ZERO3, vs = ZERO3;
        if (textured) {
            us = triU;
            vs = triV;
            us[0] = uv[a * 2];
            us[1] = uv[b * 2];
            us[2] = uv[c * 2];
            vs[0] = uv[a * 2 + 1];
            vs[1] = uv[b * 2 + 1];
            vs[2] = uv[c * 2 + 1];
        }

        int[] cs = triColor;
        cs[0] = colors[provoking >= 0 ? provoking : a];
        cs[1] = colors[provoking >= 0 ? provoking : b];
        cs[2] = colors[provoking >= 0 ? provoking : c];
        routeTriangle(textured, view, sampler, xs, ys, us, vs, cs, scissorRect(), packedAlphaTest(), textureFlags);
    }

    private static void resolveSubmitTexture() {
        boolean textured = texture2D && boundTexture != 0;
        float textureFlags = 0.0F;
        GpuTextureView view = null;
        GpuSampler sampler = null;
        if (textured) {
            CompatTexture tex = bound();
            view = tex == null ? null : tex.ensureUploaded();
            if (view == null) {
                textured = false;
            } else {
                sampler = tex.sampler();
                textureFlags = tex.stateFlags();
            }
        }

        submitTextured = textured;
        submitView = view;
        submitSampler = sampler;
        submitTextureFlags = textureFlags;
        submitTextureResolved = true;
    }

    /** Added to the packed alpha-test value of a distance-field texture's vertices (CompatTexture#stateFlags). */
    static final float DISTANCE_FIELD_FLAG = 128.0F;

    private static final float[] ZERO3 = new float[3];

    /**
     * GL back-face test with the 1.16 defaults (cull BACK, front CCW) in GUI units, whose y axis points down: a triangle
     * that is clockwise on screen is a back face.
     */
    private static boolean backFacing(float[] xs, float[] ys) {
        return (xs[1] - xs[0]) * (ys[2] - ys[0]) - (xs[2] - xs[0]) * (ys[1] - ys[0]) > 0.0F;
    }

    /**
     * The end of every GUI triangle (GUI units): the stencil emulation drops it, writes it into the mask or tests it
     * against the mask ({@link GuiMasks}), then it joins the batch.
     */
    private static void routeTriangle(boolean textured, @Nullable GpuTextureView view, @Nullable GpuSampler sampler,
                                      float[] xs, float[] ys, float[] us, float[] vs, int[] cs, int[] sc, float alpha,
                                      float textureFlags) {
        int mask = GlWorld.maskState();
        if (mask == GlWorld.SKIP) {
            return;
        }

        if (mask == GlWorld.WRITE) {
            GuiMasks.write(xs, ys, cs, sc, alpha);
            return;
        }

        if (!acceptBounds(xs, ys, sc)) {
            return;
        }

        boolean masked = mask == GlWorld.TEST_SET || mask == GlWorld.TEST_CLEAR;
        prepareBatch(SigmaPipelines.gui(textured, blend, masked), view, sampler, masked ? GuiMasks.testView() : null);
        float packed = (masked ? alpha + 32.0F * mask : alpha) + textureFlags;
        for (int k = 0; k < 3; k++) {
            pushVertex(xs[k], ys[k], us[k], vs[k], cs[k], sc, packed);
        }
    }

    /**
     * A textured quad given directly in GUI units with an external texture (render targets), clipped by the current
     * scissor. Returns false when it was clipped away.
     */
    static void emitExternalQuad(RenderPipeline pipeline, GpuTextureView view, GpuSampler sampler,
                                 float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1, float alpha) {
        int[] sc = scissorRect();
        float[] xs = triX, ys = triY;
        xs[0] = x0;
        xs[1] = x1;
        xs[2] = x1;
        ys[0] = y0;
        ys[1] = y0;
        ys[2] = y1;
        if (!acceptBounds(xs, ys, sc)) {
            xs[2] = x0;
            ys[1] = y1;
            if (!acceptBounds(xs, ys, sc)) {
                return;
            }
        }

        prepareBatch(pipeline, view, sampler, null);
        int white = 0xFFFFFFFF;
        pushVertex(x0, y0, u0, v0, white, sc, alpha);
        pushVertex(x1, y0, u1, v0, white, sc, alpha);
        pushVertex(x1, y1, u1, v1, white, sc, alpha);
        pushVertex(x0, y0, u0, v0, white, sc, alpha);
        pushVertex(x1, y1, u1, v1, white, sc, alpha);
        pushVertex(x0, y1, u0, v1, white, sc, alpha);
    }

    /** Packed "alpha test off" for {@link #emitExternalQuad}. */
    static final float ALPHA_TEST_OFF = 7 * 4.0F;

    /** Untextured triangle given directly in GUI units (lines and points), one color per vertex. */
    private static void emitSolidTriangle(float x0, float y0, int c0, float x1, float y1, int c1, float x2, float y2, int c2,
                                          int[] sc, float alpha) {
        float[] xs = triX, ys = triY;
        int[] cs = triColor;
        xs[0] = x0;
        xs[1] = x1;
        xs[2] = x2;
        ys[0] = y0;
        ys[1] = y1;
        ys[2] = y2;
        cs[0] = c0;
        cs[1] = c1;
        cs[2] = c2;
        routeTriangle(false, null, null, xs, ys, ZERO3, ZERO3, cs, sc, alpha, 0.0F);
    }

    private static void emitSolidTriangle(float x0, float y0, float x1, float y1, float x2, float y2, int color, int[] sc, float alpha) {
        emitSolidTriangle(x0, y0, color, x1, y1, color, x2, y2, color, sc, alpha);
    }

    /** The color with alpha 0 (the outer edge of a smooth point or line). */
    private static int clear(int color) {
        return color & 0x00FFFFFF;
    }

    /**
     * Wide line as a quad of {@code lineWidth} framebuffer px (GL wide lines ignore the matrix scale), colors
     * interpolated along it unless flat. GL_LINE_SMOOTH with blending adds the coverage ramp: alpha falls from full at
     * {@code width / 2 - 0.5} px to 0 at {@code width / 2 + 0.5} px from the centre line. Without blending, smooth lines
     * write every touched pixel: a solid line 1 px wider.
     */
    private static void emitLine(float[] gui, int[] colors, int a, int b, boolean flat) {
        float gs = guiScale;
        float ax = gui[a * 2] * gs, ay = gui[a * 2 + 1] * gs;
        float bx = gui[b * 2] * gs, by = gui[b * 2 + 1] * gs;
        float dx = bx - ax, dy = by - ay;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len == 0.0F) {
            return;
        }

        float width = Math.max(1.0F, lineWidth);
        float nx = -dy / len, ny = dx / len;
        int colorA = flat ? colors[b] : colors[a];
        int colorB = colors[b];
        int[] sc = scissorRect();
        float alpha = packedAlphaTest();
        if (!lineSmooth) {
            emitBand(ax, ay, bx, by, nx, ny, -width / 2.0F, width / 2.0F, colorA, colorB, colorA, colorB, sc, alpha);
        } else if (!blend) {
            emitBand(ax, ay, bx, by, nx, ny, -width / 2.0F - 0.5F, width / 2.0F + 0.5F, colorA, colorB, colorA, colorB, sc, alpha);
        } else {
            float inner = width / 2.0F - 0.5F;
            float outer = width / 2.0F + 0.5F;
            if (inner > 0.0F) {
                emitBand(ax, ay, bx, by, nx, ny, -inner, inner, colorA, colorB, colorA, colorB, sc, alpha);
            }

            emitBand(ax, ay, bx, by, nx, ny, inner, outer, colorA, colorB, clear(colorA), clear(colorB), sc, alpha);
            emitBand(ax, ay, bx, by, nx, ny, -outer, -inner, clear(colorA), clear(colorB), colorA, colorB, sc, alpha);
        }
    }

    /**
     * The part of the line (framebuffer px) between offsets {@code d0} and {@code d1} along the normal, colors at
     * (A, d0), (B, d0), (A, d1), (B, d1).
     */
    private static void emitBand(float ax, float ay, float bx, float by, float nx, float ny, float d0, float d1,
                                 int a0, int b0, int a1, int b1, int[] sc, float alpha) {
        float gs = guiScale;
        float a0x = (ax + nx * d0) / gs, a0y = (ay + ny * d0) / gs;
        float b0x = (bx + nx * d0) / gs, b0y = (by + ny * d0) / gs;
        float a1x = (ax + nx * d1) / gs, a1y = (ay + ny * d1) / gs;
        float b1x = (bx + nx * d1) / gs, b1y = (by + ny * d1) / gs;
        emitSolidTriangle(a0x, a0y, a0, b0x, b0y, b0, b1x, b1y, b1, sc, alpha);
        emitSolidTriangle(a0x, a0y, a0, b1x, b1y, b1, a1x, a1y, a1, sc, alpha);
    }

    /**
     * GL_POINT_SMOOTH as the 1.16 reference renders it (tests/visual circles page, NVIDIA): alpha falls linearly from 1
     * at {@code r + POINT_FULL} to 0 at {@code r + POINT_ZERO} px from the centre, by point radius {@code POINT_R}
     * (interpolated; the large-point values beyond). Small points have a wider, outward ramp.
     */
    private static final float[] POINT_R = {1.0F, 1.5F, 2.0F, 2.5F, 3.0F, 4.0F, 5.0F, 6.5F, 8.0F, 10.0F, 12.5F, 15.0F, 20.0F, 25.0F, 30.0F};
    private static final float[] POINT_ZERO = {0.94F, 0.82F, 0.65F, 0.59F, 0.52F, 0.30F, 0.26F, 0.19F, 0.12F, 0.13F, 0.08F, 0.02F, 0.05F, -0.01F, 0.03F};
    private static final float[] POINT_FULL = {-0.92F, -0.62F, -0.72F, -0.85F, -0.93F, -0.88F, -0.90F, -0.97F, -0.96F, -0.96F, -0.99F, -1.0F, -1.0F, -0.99F, -1.0F};

    /**
     * The reference's smooth points are centred this far (framebuffer px) left of and below the vertex: the coverage
     * centroid of every circle on the tests/visual circles page, D 2..60 at offsets 0, .25 and .5.
     */
    private static final float POINT_CENTRE_BIAS = 1.0F / 32.0F;

    /** {@code table} at point radius {@code r}, linear between the measured radii. */
    private static float pointRamp(float[] table, float r) {
        if (r <= POINT_R[0]) {
            return table[0];
        }

        for (int i = 1; i < POINT_R.length; i++) {
            if (r <= POINT_R[i]) {
                float t = (r - POINT_R[i - 1]) / (POINT_R[i] - POINT_R[i - 1]);
                return table[i - 1] + (table[i] - table[i - 1]) * t;
            }
        }

        return table[table.length - 1];
    }

    /**
     * Points: {@code pointSize} framebuffer px around the transformed centre (the size ignores the modelview scale and
     * rotation, as in GL). Squares without GL_POINT_SMOOTH; with it a disc with the reference's coverage ramp
     * ({@link #POINT_R}), or without blending a solid disc out to where the ramp ends.
     */
    private static void emitPoints(float[] gui, int[] colors, int count) {
        float gs = guiScale;
        float radius = Math.max(1.0F, pointSize) / 2.0F;
        int[] sc = scissorRect();
        float alpha = packedAlphaTest();
        // Mask writes ignore the scissor here (the shader applies it); other triangles outside it are dropped by
        // acceptBounds, so a disc segment wholly outside it can be skipped at once.
        boolean scissorCull = GlWorld.maskState() != GlWorld.WRITE;
        for (int i = 0; i < count; i++) {
            float cx = gui[i * 2] * gs, cy = gui[i * 2 + 1] * gs;
            int color = colors[i];
            if (!pointSmooth) {
                float x0 = (cx - radius) / gs, y0 = (cy - radius) / gs, x1 = (cx + radius) / gs, y1 = (cy + radius) / gs;
                emitSolidTriangle(x0, y0, x0, y1, x1, y1, color, sc, alpha);
                emitSolidTriangle(x0, y0, x1, y1, x1, y0, color, sc, alpha);
                continue;
            }

            cx -= POINT_CENTRE_BIAS;
            cy += POINT_CENTRE_BIAS;
            float outer = radius + pointRamp(POINT_ZERO, radius);
            float inner = blend ? radius + pointRamp(POINT_FULL, radius) : outer;
            // Chords at most 1/256 px inside the circle (sagitta r * (1 - cos(pi / n)) ~ r * pi^2 / (2 n^2)): coarser
            // polygons shave up to 0.03 px off the edge pixels between their vertices, in 1/32-px-centred corners too.
            int segments = Math.max(12, Math.min(256, (int) Math.ceil(Math.PI * Math.sqrt(outer * 128.0F))));
            float[] cos = pointCos(segments), sin = POINT_SIN[segments];
            float pcos = 1.0F, psin = 0.0F;
            for (int s = 1; s <= segments; s++) {
                float qcos = cos[s], qsin = sin[s];
                float pix = (cx + pcos * inner) / gs, piy = (cy + psin * inner) / gs;
                float qix = (cx + qcos * inner) / gs, qiy = (cy + qsin * inner) / gs;
                float pox = (cx + pcos * outer) / gs, poy = (cy + psin * outer) / gs;
                float qox = (cx + qcos * outer) / gs, qoy = (cy + qsin * outer) / gs;
                if (!scissorCull || !outsideScissor(cx / gs, cy / gs, inner > 0.0F, pix, piy, qix, qiy, outer > inner, pox, poy, qox, qoy, sc)) {
                    if (inner > 0.0F) {
                        emitSolidTriangle(cx / gs, cy / gs, pix, piy, qix, qiy, color, sc, alpha);
                    }

                    if (outer > inner) {
                        emitSolidTriangle(pix, piy, color, pox, poy, clear(color), qox, qoy, clear(color), sc, alpha);
                        emitSolidTriangle(pix, piy, color, qox, qoy, clear(color), qix, qiy, color, sc, alpha);
                    }
                }

                pcos = qcos;
                psin = qsin;
            }
        }
    }

    /** {@code (float) cos} and {@code sin} of {@code 2 pi s / n}, {@code s = 0..n}, by segment count {@code n} (12 to 256). */
    private static final float[][] POINT_COS = new float[257][], POINT_SIN = new float[257][];

    /** The sin table for {@code n} segments, after {@link #pointCos} built it. */
    static float[] pointSin(int n) {
        return POINT_SIN[n];
    }

    /** The cos table for {@code n} segments (and {@link #POINT_SIN}'s), built on first use. */
    static float[] pointCos(int n) {
        float[] cos = POINT_COS[n];
        if (cos == null) {
            cos = new float[n + 1];
            float[] sin = new float[n + 1];
            for (int s = 1; s <= n; s++) {
                double ang = Math.PI * 2.0 * s / n;
                cos[s] = (float) Math.cos(ang);
                sin[s] = (float) Math.sin(ang);
            }

            POINT_SIN[n] = sin;
            POINT_COS[n] = cos;
        }

        return cos;
    }

    /**
     * True when {@link #acceptBounds} would drop every triangle of a disc segment: the box around its vertices (the
     * centre when {@code fan}, the inner pair, the outer pair when {@code ring}; GUI units) clipped to the scissor is
     * empty. Each triangle's box lies inside it, so its clipped box is empty too.
     */
    private static boolean outsideScissor(float cx, float cy, boolean fan, float pix, float piy, float qix, float qiy,
                                          boolean ring, float pox, float poy, float qox, float qoy, int[] sc) {
        float minX = Math.min(pix, qix), maxX = Math.max(pix, qix);
        float minY = Math.min(piy, qiy), maxY = Math.max(piy, qiy);
        if (fan) {
            minX = Math.min(minX, cx);
            maxX = Math.max(maxX, cx);
            minY = Math.min(minY, cy);
            maxY = Math.max(maxY, cy);
        }

        if (ring) {
            minX = Math.min(minX, Math.min(pox, qox));
            maxX = Math.max(maxX, Math.max(pox, qox));
            minY = Math.min(minY, Math.min(poy, qoy));
            maxY = Math.max(maxY, Math.max(poy, qoy));
        }

        float gs = guiScale;
        return !(Math.min(maxX * gs, sc[2]) > Math.max(minX * gs, sc[0])) || !(Math.min(maxY * gs, sc[3]) > Math.max(minY * gs, sc[1]));
    }

    /** Width of the floating panel's drop shadow in corner radii (1.16 textures: radius 10, shadow 26 texels). */
    static final float PANEL_SHADOW_RADII = 2.6F;

    /**
     * Jello's floating panel: the rectangle (x0, y0)-(x1, y1) in current GL units with corners of {@code radius} in
     * {@code color} and its drop shadow, as a 4x4 grid of vertices (corner, edge and centre cells) whose UV0 is the
     * offset from the inner rectangle in radii, transformed by the modelview. {@code core/gui_rounded} computes the
     * edge coverage and shadow per framebuffer pixel. Current scissor and alpha test apply.
     */
    static void emitRoundedPanel(float x0, float y0, float x1, float y1, float radius, int color) {
        if (!(radius > 0.0F)) {
            return;
        }

        float extent = radius * (1.0F + PANEL_SHADOW_RADII);
        float ix0 = x0 + radius, iy0 = y0 + radius;
        float ix1 = Math.max(ix0, x1 - radius), iy1 = Math.max(iy0, y1 - radius);
        float[] xs = panelX, ys = panelY, offsets = panelOffset;
        xs[0] = ix0 - extent;
        xs[1] = ix0;
        xs[2] = ix1;
        xs[3] = ix1 + extent;
        ys[0] = iy0 - extent;
        ys[1] = iy0;
        ys[2] = iy1;
        ys[3] = iy1 + extent;
        offsets[0] = extent / radius;
        offsets[1] = 0.0F;
        offsets[2] = 0.0F;
        offsets[3] = extent / radius;
        float[] gx = panelGx, gy = panelGy;
        Vector4f v = vecScratch;
        for (int j = 0; j < 4; j++) {
            for (int i = 0; i < 4; i++) {
                v.set(xs[i], ys[j], 0.0F, 1.0F);
                modelview.transform(v);
                float w = v.w == 0.0F ? 1.0F : v.w;
                gx[j * 4 + i] = v.x / w;
                gy[j * 4 + i] = v.y / w;
            }
        }

        int[] sc = scissorRect();
        float alpha = packedAlphaTest();
        for (int j = 0; j < 3; j++) {
            for (int i = 0; i < 3; i++) {
                int a = j * 4 + i;
                // Triangles (a, a + 1, a + 5) and (a, a + 5, a + 4).
                for (int t = 0; t < 2; t++) {
                    int k1 = t == 0 ? a + 1 : a + 5, k2 = t == 0 ? a + 5 : a + 4;
                    float[] txs = triX, tys = triY;
                    txs[0] = gx[a];
                    txs[1] = gx[k1];
                    txs[2] = gx[k2];
                    tys[0] = gy[a];
                    tys[1] = gy[k1];
                    tys[2] = gy[k2];
                    if (!acceptBounds(txs, tys, sc)) {
                        continue;
                    }

                    prepareBatch(SigmaPipelines.GUI_ROUNDED, null, null, null);
                    pushVertex(gx[a], gy[a], offsets[a % 4], offsets[a / 4], color, sc, alpha);
                    pushVertex(gx[k1], gy[k1], offsets[k1 % 4], offsets[k1 / 4], color, sc, alpha);
                    pushVertex(gx[k2], gy[k2], offsets[k2 % 4], offsets[k2 / 4], color, sc, alpha);
                }
            }
        }
    }

    /** Clips the triangle AABB (GUI units) to its scissor and grows the batch bounds; false when fully clipped. */
    private static boolean acceptBounds(float[] xs, float[] ys, int[] sc) {
        float gs = guiScale;
        float minX = Math.min(xs[0], Math.min(xs[1], xs[2])) * gs;
        float maxX = Math.max(xs[0], Math.max(xs[1], xs[2])) * gs;
        float minY = Math.min(ys[0], Math.min(ys[1], ys[2])) * gs;
        float maxY = Math.max(ys[0], Math.max(ys[1], ys[2])) * gs;
        minX = Math.max(minX, sc[0]);
        minY = Math.max(minY, sc[1]);
        maxX = Math.min(maxX, sc[2]);
        maxY = Math.min(maxY, sc[3]);
        if (!(maxX > minX) || !(maxY > minY)) {
            return false;
        }

        int x0 = (int) Math.floor(minX / gs) - 1;
        int y0 = (int) Math.floor(minY / gs) - 1;
        int x1 = (int) Math.ceil(maxX / gs) + 1;
        int y1 = (int) Math.ceil(maxY / gs) + 1;
        pendingBounds[0] = x0;
        pendingBounds[1] = y0;
        pendingBounds[2] = x1;
        pendingBounds[3] = y1;
        return true;
    }

    private static final int[] pendingBounds = new int[4];

    private static void prepareBatch(RenderPipeline pipeline, @Nullable GpuTextureView view, @Nullable GpuSampler sampler,
                                     @Nullable GpuTextureView mask) {
        if (batchCount > 0 && (pipeline != batchPipeline || view != batchView || sampler != batchSampler || mask != batchMask)) {
            flushBatch();
        }

        if (batchCount == 0) {
            batchPipeline = pipeline;
            batchView = view;
            batchSampler = sampler;
            batchMask = mask;
            boundsX0 = pendingBounds[0];
            boundsY0 = pendingBounds[1];
            boundsX1 = pendingBounds[2];
            boundsY1 = pendingBounds[3];
        } else {
            boundsX0 = Math.min(boundsX0, pendingBounds[0]);
            boundsY0 = Math.min(boundsY0, pendingBounds[1]);
            boundsX1 = Math.max(boundsX1, pendingBounds[2]);
            boundsY1 = Math.max(boundsY1, pendingBounds[3]);
        }
    }

    private static void pushVertex(float gx, float gy, float u, float v, int color, int[] sc, float alpha) {
        if (batchCount == batchColors.length) {
            batchColors = java.util.Arrays.copyOf(batchColors, batchCount * 2);
            batchData = java.util.Arrays.copyOf(batchData, batchCount * 2 * SigmaGuiElement.STRIDE);
        }

        int o = batchCount * SigmaGuiElement.STRIDE;
        batchData[o] = gx;
        batchData[o + 1] = gy;
        batchData[o + 2] = u;
        batchData[o + 3] = v;
        batchData[o + 4] = sc[0];
        batchData[o + 5] = sc[1];
        batchData[o + 6] = sc[2];
        batchData[o + 7] = sc[3];
        batchData[o + 8] = gx * guiScale;
        batchData[o + 9] = gy * guiScale;
        batchData[o + 10] = alpha;
        batchColors[batchCount] = color;
        batchCount++;
    }

    /** Submits the pending batch as one {@link SigmaGuiElement}. */
    static void flushBatch() {
        if (batchCount == 0 || target == null || batchPipeline == null) {
            batchCount = 0;
            return;
        }

        TextureSetup setup;
        if (batchMask != null) {
            GpuSampler maskSampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
            setup = batchView != null && batchSampler != null
                    ? TextureSetup.doubleTexture(batchView, batchSampler, batchMask, maskSampler)
                    : new TextureSetup(null, batchMask, null, null, maskSampler, null);
        } else {
            setup = batchView != null && batchSampler != null
                    ? TextureSetup.singleTexture(batchView, batchSampler)
                    : TextureSetup.noTexture();
        }
        ScreenRectangle bounds = new ScreenRectangle(boundsX0, boundsY0, Math.max(1, boundsX1 - boundsX0), Math.max(1, boundsY1 - boundsY0));
        BatchArena a = arena;
        int n = batchCount;
        while (a.chunk < a.colors.size() && a.colors.get(a.chunk).length - a.used < n) {
            a.chunk++;
            a.used = 0;
        }

        if (a.chunk == a.colors.size()) {
            int capacity = Math.max(ARENA_CHUNK, n);
            a.data.add(new float[capacity * SigmaGuiElement.STRIDE]);
            a.colors.add(new int[capacity]);
            a.used = 0;
        }

        float[] data = a.data.get(a.chunk);
        int[] colors = a.colors.get(a.chunk);
        int first = a.used;
        System.arraycopy(batchData, 0, data, first * SigmaGuiElement.STRIDE, n * SigmaGuiElement.STRIDE);
        System.arraycopy(batchColors, 0, colors, first, n);
        a.used += n;
        target.addGuiElement(new SigmaGuiElement(GuiPipelines.of(batchPipeline), setup, data, colors, first, n, bounds));
        batchCount = 0;
        batchPipeline = null;
        batchView = null;
        batchSampler = null;
        batchMask = null;
    }

    /** Vertices per {@link BatchArena} chunk (360 KiB of vertex data, under G1's humongous size for small heaps). */
    private static final int ARENA_CHUNK = 8192;

    /**
     * Storage for the vertices of flushed batches, which vanilla's {@code GuiRenderer} reads when it draws the GUI later
     * in the frame: chunks filled in order, reused. Two arenas alternate by frame ({@link #recycleBatchStorage}), so
     * one is refilled only after the GUI it fed has been drawn.
     */
    private static final class BatchArena {
        final List<float[]> data = new ArrayList<>();
        final List<int[]> colors = new ArrayList<>();
        int chunk;
        int used;
    }

    private static BatchArena arena = new BatchArena();
    private static BatchArena drawnArena = new BatchArena();

    /** After vanilla drew the GUI: the arena of the frame before this one is free again. */
    static void recycleBatchStorage() {
        BatchArena free = drawnArena;
        drawnArena = arena;
        arena = free;
        arena.chunk = 0;
        arena.used = 0;
    }

    // ================================================================ queries

    static void getMatrix(int pname, float[] out16) {
        Matrix4f m = switch (pname) {
            case GL11.GL_PROJECTION_MATRIX -> projection;
            case GL11.GL_TEXTURE_MATRIX -> textureMatrix;
            default -> modelview;
        };
        m.get(out16);
    }
}
