package com.mentalfrostbyte.jello.ui6.gfx;

import com.mentalfrostbyte.compat.gl.SigmaFrame;
import com.mentalfrostbyte.compat.pipeline.SigmaPipelines;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.renderer.RenderPassLayouts;

/**
 * The Jello UI 6 world-space canvas: lines, shapes and textured quads in the level, drawn from {@code EventRender3D}.
 *
 * <p>Coordinates are camera-relative blocks (world position minus the camera position). Line widths are screen pixels
 * of the framebuffer. State ({@link #depth}, {@link #additive}, {@link #clip}, {@link #lineWidth}) holds until changed.
 * A fresh canvas draws through walls, blends normally, clips nothing and draws 1 px lines.
 *
 * <pre>{@code
 * try (Ui6World world = Ui6World.begin()) {
 *     world.mask(() -> world.box(box, -1));
 *     world.clip(Ui6World.Clip.OUTSIDE_MASK);
 *     world.lineWidth(3).wireBox(box, color);
 * }
 * }</pre>
 *
 * <p>Vertices are transformed on the CPU. The canvas draws when it is closed, in order with the other canvases and the
 * compat world mode's draws of the same frame. Outside a world frame it draws nothing.
 */
public final class Ui6World implements AutoCloseable {
    /** Where later draws may show. */
    public enum Clip {
        NONE,
        /** Outside the shapes of this canvas's last {@link #mask}; nothing is clipped before one is made. */
        OUTSIDE_MASK,
        /** Outside the silhouettes of the glowing entities (vanilla's entity outline target). */
        OUTSIDE_ENTITIES
    }

    /** How {@link #vertex} calls between {@link #start} and {@link #end} connect, as in GL. */
    public enum Mode {
        LINES, LINE_STRIP, LINE_LOOP, TRIANGLES, TRIANGLE_STRIP, TRIANGLE_FAN, QUADS
    }

    /** Floats per vertex: clip x, y, z, w, u, v, flags. */
    private static final int STRIDE = 7;
    /** Lines are clipped to this clip-space w (the camera plane) before their screen-space expansion. */
    private static final float MIN_W = 1.0E-3F;
    /** Fragment modes of ui6_world.fsh, plus {@link #CLIPPED} when the draw reads the mask. */
    private static final int SOLID = 0, TEXTURED = 1, LINE = 2, CLIPPED = 4;
    private static final int CIRCLE_SEGMENTS = 72;

    private static @Nullable StagedVertexBuffer buffer;
    private static @Nullable GpuTexture maskTexture;
    private static @Nullable GpuTextureView maskView;
    private static @Nullable GpuTextureView blankView;

    private final boolean enabled;
    private final Matrix4f matrix = new Matrix4f();
    private final Matrix4f view = new Matrix4f();
    private final Vector4f scratch = new Vector4f();
    private int width = 1;
    private int height = 1;

    private boolean depth;
    private boolean additive;
    private Clip clip = Clip.NONE;
    private float lineWidth = 1.0F;
    private boolean masking;

    /** This canvas's arrays, from {@link #POOL}; handed back once the canvas has drawn (or has nothing to draw). */
    private @Nullable Storage storage;
    float[] data;
    int[] colors;
    int count;
    private final List<Batch> batches;

    /** Clip coordinates and colors of the shape being built. */
    private @Nullable Mode mode;
    private float[] points;
    private int[] pointColors;
    private int pointCount;

    /**
     * Arrays a canvas fills, reused by the next canvas once it has drawn: most frames begin many canvases (one per
     * module, some per entity), and fresh arrays each time were most of the world drawing's garbage. Render thread only.
     */
    private static final class Storage {
        float[] data = new float[STRIDE * 256];
        int[] colors = new int[256];
        float[] points = new float[4 * 32];
        int[] pointColors = new int[32];
        /** The two ends of the segment being expanded ({@link #segment}). */
        final float[] p = new float[4];
        final float[] q = new float[4];
        final List<Batch> batches = new ArrayList<>();
        final List<StagedVertexBuffer.@Nullable Draw> handles = new ArrayList<>();
    }

    private static final ArrayDeque<Storage> POOL = new ArrayDeque<>();
    /** Dev bench only (TODO(release-remove)): true gives every canvas fresh arrays, as before the pool. */
    public static boolean devFresh;
    /** More canvases than this waiting to draw at once is rare; past it their arrays go to the GC as before. */
    private static final int POOL_MAX = 64;

    /** A run of vertices with one pipeline and texture; {@code pipeline == null} clears the mask. */
    static final class Batch {
        @Nullable RenderPipeline pipeline;
        @Nullable GpuTextureView texture;
        @Nullable GpuSampler sampler;
        Clip clip = Clip.NONE;
        boolean intoMask;
        int first;
        int count;
    }

    private Ui6World() {
        this(SigmaFrame.isWorldActive() && Ui6Pipelines.ready());
        if (this.enabled) {
            SigmaFrame.worldMatrix(this.matrix);
            SigmaFrame.worldViewRotation(this.view);
            RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
            this.width = Math.max(1, main.width);
            this.height = Math.max(1, main.height);
        }
    }

    private Ui6World(boolean enabled) {
        this.enabled = enabled;
        Storage from = null;
        if (!devFresh) {
            synchronized (POOL) {
                from = POOL.poll();
            }
        }

        if (from == null) {
            from = new Storage();
        }

        this.storage = from;
        this.data = from.data;
        this.colors = from.colors;
        this.points = from.points;
        this.pointColors = from.pointColors;
        this.batches = from.batches;
    }

    /** Tests: a canvas that assembles (but never draws) with this projection and framebuffer size. */
    static Ui6World forTest(Matrix4f projection, Matrix4f viewRotation, int width, int height) {
        Ui6World world = new Ui6World(true);
        world.matrix.set(projection);
        world.view.set(viewRotation);
        world.width = width;
        world.height = height;
        return world;
    }

    /** Tests: each batch's pipeline, clip, target and vertex range. */
    String batchShape() {
        StringBuilder out = new StringBuilder();
        for (Batch batch : this.batches) {
            out.append(batch.pipeline == null ? "clear" : batch.pipeline.getLocation()).append(' ').append(batch.clip)
                    .append(batch.intoMask ? " mask " : " ").append(batch.first).append('+').append(batch.count).append(';');
        }

        return out.toString();
    }

    /** Back to the pool, keeping arrays that grew. The canvas must not be used after this. */
    void release() {
        Storage to = this.storage;
        if (to == null) {
            return;
        }

        this.storage = null;
        to.data = this.data;
        to.colors = this.colors;
        to.points = this.points;
        to.pointColors = this.pointColors;
        to.batches.clear();
        to.handles.clear();
        synchronized (POOL) {
            if (POOL.size() < POOL_MAX) {
                POOL.push(to);
            }
        }
    }

    public static Ui6World begin() {
        return new Ui6World();
    }

    // ---------------------------------------------------------------- state

    /** True: hidden behind the world. False (the default): drawn through walls. */
    public Ui6World depth(boolean tested) {
        this.depth = tested;
        return this;
    }

    /** Adds the color to what is behind it instead of covering it (beams, glows). */
    public Ui6World additive(boolean add) {
        this.additive = add;
        return this;
    }

    public Ui6World clip(Clip to) {
        this.clip = to;
        return this;
    }

    /** Width of lines in screen pixels, at least 1. */
    public Ui6World lineWidth(float pixels) {
        this.lineWidth = Math.max(1.0F, pixels);
        return this;
    }

    /**
     * A new mask: the filled shapes and lines {@code shapes} draws cover it, and show nothing on screen. Draws after
     * {@code clip(Clip.OUTSIDE_MASK)} stay outside it.
     */
    public Ui6World mask(Runnable shapes) {
        if (!this.enabled) {
            return this;
        }

        this.batches.add(new Batch());
        this.masking = true;
        try {
            shapes.run();
        } finally {
            this.masking = false;
        }

        return this;
    }

    // ---------------------------------------------------------------- shapes

    public void start(Mode shape) {
        this.mode = shape;
        this.pointCount = 0;
    }

    public void vertex(double x, double y, double z, int color) {
        if (this.pointCount == this.pointColors.length) {
            this.pointColors = Arrays.copyOf(this.pointColors, this.pointCount * 2);
            this.points = Arrays.copyOf(this.points, this.pointCount * 8);
        }

        this.project((float) x, (float) y, (float) z, this.points, this.pointCount * 4);
        this.pointColors[this.pointCount++] = color;
    }

    public void end() {
        Mode shape = this.mode;
        this.mode = null;
        if (shape == null || !this.enabled) {
            return;
        }

        int n = this.pointCount;
        switch (shape) {
            case LINES -> {
                for (int i = 0; i + 1 < n; i += 2) {
                    this.segment(i, i + 1);
                }
            }
            case LINE_STRIP, LINE_LOOP -> {
                for (int i = 0; i + 1 < n; i++) {
                    this.segment(i, i + 1);
                }

                if (shape == Mode.LINE_LOOP && n > 2) {
                    this.segment(n - 1, 0);
                }
            }
            case TRIANGLES -> {
                for (int i = 0; i + 2 < n; i += 3) {
                    this.triangle(i, i + 1, i + 2);
                }
            }
            case TRIANGLE_STRIP -> {
                for (int i = 0; i + 2 < n; i++) {
                    this.triangle(i, i + 1, i + 2);
                }
            }
            case TRIANGLE_FAN -> {
                for (int i = 1; i + 1 < n; i++) {
                    this.triangle(0, i, i + 1);
                }
            }
            case QUADS -> {
                for (int i = 0; i + 3 < n; i += 4) {
                    this.triangle(i, i + 1, i + 2);
                    this.triangle(i, i + 2, i + 3);
                }
            }
        }
    }

    public void line(double x0, double y0, double z0, double x1, double y1, double z1, int color) {
        this.start(Mode.LINES);
        this.vertex(x0, y0, z0, color);
        this.vertex(x1, y1, z1, color);
        this.end();
    }

    /** The six faces of a camera-relative box. */
    public void box(AABB box, int color) {
        double x0 = box.minX, y0 = box.minY, z0 = box.minZ, x1 = box.maxX, y1 = box.maxY, z1 = box.maxZ;
        this.start(Mode.QUADS);
        this.face(color, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
        this.face(color, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0);
        this.face(color, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
        this.face(color, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0);
        this.face(color, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1);
        this.face(color, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        this.end();
    }

    /** The twelve edges of a camera-relative box. */
    public void wireBox(AABB box, int color) {
        double x0 = box.minX, y0 = box.minY, z0 = box.minZ, x1 = box.maxX, y1 = box.maxY, z1 = box.maxZ;
        this.loop(x0, y0, z0, x1, z1, color);
        this.loop(x0, y1, z0, x1, z1, color);
        this.start(Mode.LINES);
        this.pillar(x0, z0, y0, y1, color);
        this.pillar(x0, z1, y0, y1, color);
        this.pillar(x1, z0, y0, y1, color);
        this.pillar(x1, z1, y0, y1, color);
        this.end();
    }

    private void loop(double x0, double y, double z0, double x1, double z1, int color) {
        this.start(Mode.LINE_LOOP);
        this.vertex(x0, y, z0, color);
        this.vertex(x1, y, z0, color);
        this.vertex(x1, y, z1, color);
        this.vertex(x0, y, z1, color);
        this.end();
    }

    private void pillar(double x, double z, double y0, double y1, int color) {
        this.vertex(x, y0, z, color);
        this.vertex(x, y1, z, color);
    }

    /** A flat (horizontal) ring of {@link #lineWidth} around {@code (x, y, z)}. */
    public void circle(double x, double y, double z, double radius, int color) {
        this.start(Mode.LINE_LOOP);
        this.ring(x, y, z, radius, color, CIRCLE_SEGMENTS);
        this.end();
    }

    /** A flat (horizontal) filled circle around {@code (x, y, z)}. */
    public void disc(double x, double y, double z, double radius, int color) {
        this.start(Mode.TRIANGLE_FAN);
        this.vertex(x, y, z, color);
        this.ring(x, y, z, radius, color, CIRCLE_SEGMENTS + 1);
        this.end();
    }

    /**
     * A textured quad. {@code corners} are x, y, z of the top left, bottom left, bottom right and top right of the image.
     *
     * @param tint multiplies the texture (white for as-is)
     */
    public void image(Ui6Texture texture, double[] corners, int tint) {
        if (!this.enabled) {
            return;
        }

        GpuTextureView image = texture.view();
        if (image == null) {
            return;
        }

        this.pointCount = 0;
        for (int i = 0; i < 4; i++) {
            this.vertex(corners[i * 3], corners[i * 3 + 1], corners[i * 3 + 2], tint);
        }

        Batch batch = this.batch(image, Ui6Texture.sampler());
        float flags = this.flags(TEXTURED);
        this.corner(batch, 0, 0.0F, 0.0F, flags);
        this.corner(batch, 1, 0.0F, 1.0F, flags);
        this.corner(batch, 2, 1.0F, 1.0F, flags);
        this.corner(batch, 0, 0.0F, 0.0F, flags);
        this.corner(batch, 2, 1.0F, 1.0F, flags);
        this.corner(batch, 3, 1.0F, 0.0F, flags);
    }

    /**
     * A textured quad that faces the camera, centred on {@code (x, y, z)}, {@code w} by {@code h} blocks.
     *
     * @param upright true to stay vertical and turn with the camera's yaw only, false to face it fully
     */
    public void billboard(Ui6Texture texture, double x, double y, double z, double w, double h, boolean upright, int tint) {
        Vector3f right = this.view.getRow(0, new Vector3f());
        Vector3f up = this.view.getRow(1, new Vector3f());
        if (upright) {
            right.y = 0.0F;
            right.normalize();
            up.set(0.0F, 1.0F, 0.0F);
        }

        right.mul((float) w / 2.0F);
        up.mul((float) h / 2.0F);
        this.image(texture, new double[]{
                x - right.x + up.x, y - right.y + up.y, z - right.z + up.z,
                x - right.x - up.x, y - right.y - up.y, z - right.z - up.z,
                x + right.x - up.x, y + right.y - up.y, z + right.z - up.z,
                x + right.x + up.x, y + right.y + up.y, z + right.z + up.z}, tint);
    }

    private void face(int color, double ax, double ay, double az, double bx, double by, double bz,
                      double cx, double cy, double cz, double dx, double dy, double dz) {
        this.vertex(ax, ay, az, color);
        this.vertex(bx, by, bz, color);
        this.vertex(cx, cy, cz, color);
        this.vertex(dx, dy, dz, color);
    }

    private void ring(double x, double y, double z, double radius, int color, int points) {
        for (int i = 0; i < points; i++) {
            double angle = Math.PI * 2.0 * i / CIRCLE_SEGMENTS;
            this.vertex(x + Math.cos(angle) * radius, y, z + Math.sin(angle) * radius, color);
        }
    }

    // ---------------------------------------------------------------- assembly

    private void project(float x, float y, float z, float[] out, int at) {
        this.matrix.transform(this.scratch.set(x, y, z, 1.0F));
        out[at] = this.scratch.x;
        out[at + 1] = this.scratch.y;
        out[at + 2] = this.scratch.z;
        out[at + 3] = this.scratch.w;
    }

    private float flags(int kind) {
        return this.clip != Clip.NONE && !this.masking ? kind + CLIPPED : kind;
    }

    private Batch batch(@Nullable GpuTextureView texture, @Nullable GpuSampler sampler) {
        RenderPipeline pipeline = this.masking ? Ui6Pipelines.WORLD_MASK
                : this.additive ? this.depth ? Ui6Pipelines.WORLD_ADD_DEPTH : Ui6Pipelines.WORLD_ADD
                : this.depth ? Ui6Pipelines.WORLD_DEPTH : Ui6Pipelines.WORLD;
        Clip to = this.masking ? Clip.NONE : this.clip;
        if (!this.batches.isEmpty()) {
            Batch last = this.batches.get(this.batches.size() - 1);
            if (last.pipeline == pipeline && last.clip == to && (texture == null || last.texture == texture)) {
                return last;
            }
        }

        Batch batch = new Batch();
        batch.pipeline = pipeline;
        batch.texture = texture;
        batch.sampler = sampler;
        batch.clip = to;
        batch.intoMask = this.masking;
        batch.first = this.count;
        this.batches.add(batch);
        return batch;
    }

    private void triangle(int a, int b, int c) {
        Batch batch = this.batch(null, null);
        float flags = this.flags(SOLID);
        this.corner(batch, a, 0.0F, 0.0F, flags);
        this.corner(batch, b, 0.0F, 0.0F, flags);
        this.corner(batch, c, 0.0F, 0.0F, flags);
    }

    private void corner(Batch batch, int point, float u, float v, float flags) {
        int o = point * 4;
        this.push(batch, this.points[o], this.points[o + 1], this.points[o + 2], this.points[o + 3], u, v,
                this.pointColors[point], flags);
    }

    /**
     * One line segment: a screen-space quad around it with a 1 px coverage ramp on each side (the fragment shader takes
     * the distance from the centre line and the half width from u, v). No joins or caps, as GL's smooth lines.
     */
    private void segment(int a, int b) {
        float[] p = this.storage.p;
        float[] q = this.storage.q;
        System.arraycopy(this.points, a * 4, p, 0, 4);
        System.arraycopy(this.points, b * 4, q, 0, 4);
        int colorP = this.pointColors[a];
        int colorQ = this.pointColors[b];
        if (p[3] < MIN_W && q[3] < MIN_W) {
            return;
        }

        if (p[3] < MIN_W) {
            float t = (MIN_W - p[3]) / (q[3] - p[3]);
            lerp(p, q, t);
            colorP = lerpColor(colorP, colorQ, t);
        } else if (q[3] < MIN_W) {
            float t = (MIN_W - q[3]) / (p[3] - q[3]);
            lerp(q, p, t);
            colorQ = lerpColor(colorQ, colorP, t);
        }

        float halfW = this.width / 2.0F, halfH = this.height / 2.0F;
        float dx = (q[0] / q[3] - p[0] / p[3]) * halfW;
        float dy = (q[1] / q[3] - p[1] / p[3]) * halfH;
        float length = (float) Math.sqrt(dx * dx + dy * dy);
        if (!(length > 1.0E-6F)) {
            return;
        }

        float half = this.lineWidth / 2.0F;
        float outer = half + 0.5F;
        // The perpendicular, outer px long, as NDC per unit of w.
        float ox = -dy / length * outer / halfW;
        float oy = dx / length * outer / halfH;
        Batch batch = this.batch(null, null);
        float flags = this.flags(LINE);
        this.side(batch, p, ox, oy, outer, half, colorP, flags);
        this.side(batch, p, -ox, -oy, -outer, half, colorP, flags);
        this.side(batch, q, -ox, -oy, -outer, half, colorQ, flags);
        this.side(batch, p, ox, oy, outer, half, colorP, flags);
        this.side(batch, q, -ox, -oy, -outer, half, colorQ, flags);
        this.side(batch, q, ox, oy, outer, half, colorQ, flags);
    }

    private void side(Batch batch, float[] end, float ox, float oy, float distance, float half, int color, float flags) {
        this.push(batch, end[0] + ox * end[3], end[1] + oy * end[3], end[2], end[3], distance, half, color, flags);
    }

    private void push(Batch batch, float x, float y, float z, float w, float u, float v, int color, float flags) {
        if (this.count == this.colors.length) {
            this.colors = Arrays.copyOf(this.colors, this.count * 2);
            this.data = Arrays.copyOf(this.data, this.count * 2 * STRIDE);
        }

        int o = this.count * STRIDE;
        this.data[o] = x;
        this.data[o + 1] = y;
        this.data[o + 2] = z;
        this.data[o + 3] = w;
        this.data[o + 4] = u;
        this.data[o + 5] = v;
        this.data[o + 6] = flags;
        this.colors[this.count] = color;
        this.count++;
        batch.count++;
    }

    private static void lerp(float[] from, float[] to, float t) {
        for (int k = 0; k < 4; k++) {
            from[k] += (to[k] - from[k]) * t;
        }
    }

    private static int lerpColor(int from, int to, float t) {
        int result = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int f = from >>> shift & 0xFF, g = to >>> shift & 0xFF;
            result |= Math.round(f + (g - f) * t) << shift;
        }

        return result;
    }

    // ---------------------------------------------------------------- drawing

    @Override
    public void close() {
        if (this.storage == null) {
            return;
        }

        if (this.enabled && this.count > 0 && SigmaFrame.isWorldActive()) {
            SigmaFrame.drawInWorldPass(this::flush);
        } else {
            this.release();
        }
    }

    private void flush() {
        try {
            this.draw();
        } finally {
            this.release();
        }
    }

    private void draw() {
        StagedVertexBuffer staged = buffer;
        if (staged == null) {
            staged = buffer = new StagedVertexBuffer(() -> "Sigma UI 6 world", 65536);
        }

        boolean entities = false;
        List<StagedVertexBuffer.@Nullable Draw> handles = this.storage.handles;
        for (Batch batch : this.batches) {
            entities |= batch.clip == Clip.OUTSIDE_ENTITIES;
            if (batch.count == 0) {
                handles.add(null);
                continue;
            }

            StagedVertexBuffer.Draw handle = staged.appendDraw(SigmaPipelines.SIGMA_WORLD_FORMAT, PrimitiveTopology.TRIANGLES);
            VertexConsumer consumer = staged.getVertexBuilder(handle);
            for (int i = batch.first, end = batch.first + batch.count; i < end; i++) {
                int o = i * STRIDE;
                consumer.addVertex(this.data[o], this.data[o + 1], this.data[o + 2])
                        .setColor(this.colors[i])
                        .setUv(this.data[o + 4], this.data[o + 5])
                        .setUv3(this.data[o + 3], this.data[o + 6]);
            }

            handles.add(handle);
        }

        staged.upload();
        // Textures are created and cleared before any pass is open.
        GpuTextureView mask = mask(this.width, this.height);
        GpuTextureView blank = blank();
        GpuTextureView silhouettes = entities ? SigmaFrame.entitySilhouettes() : null;
        GpuSampler nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        RenderPass pass = null;
        boolean passOnMask = false;
        boolean masked = false;
        try {
            for (int i = 0; i < this.batches.size(); i++) {
                Batch batch = this.batches.get(i);
                if (batch.pipeline == null) {
                    if (pass != null) {
                        pass.close();
                        pass = null;
                    }

                    RenderSystem.getDevice().createCommandEncoder().clearColorTexture(maskTexture, new Vector4f(0.0F));
                    masked = true;
                    continue;
                }

                StagedVertexBuffer.Draw handle = handles.get(i);
                StagedVertexBuffer.ExecuteInfo info = handle == null ? null : staged.getExecuteInfo(handle);
                if (info == null) {
                    continue;
                }

                if (pass == null || batch.intoMask != passOnMask) {
                    if (pass != null) {
                        pass.close();
                    }

                    pass = batch.intoMask
                            ? RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Sigma UI 6 world mask", RenderPassLayouts.COLOR_ONLY, mask, Optional.empty())
                            : RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> "Sigma UI 6 world",
                                    main.hasDepth() ? RenderPassLayouts.COLOR_DEPTH : RenderPassLayouts.COLOR_ONLY,
                                    main.getColorTextureView(), Optional.empty(), main.hasDepth() ? main.getDepthTextureView() : null, OptionalDouble.empty());
                    passOnMask = batch.intoMask;
                    RenderSystem.bindDefaultUniforms(pass);
                }

                pass.setPipeline(RenderSystem.getCompiledPipeline(batch.pipeline, pass.activeSubpass()));
                pass.setVertexBuffer(0, info.vertexBuffer().slice());
                if (!batch.intoMask) {
                    boolean textured = batch.texture != null;
                    pass.setUniform("Sampler0", textured ? batch.texture : blank, textured ? batch.sampler : nearest);
                    pass.setUniform("Ui6Mask", switch (batch.clip) {
                        case NONE -> blank;
                        case OUTSIDE_MASK -> masked ? mask : blank;
                        case OUTSIDE_ENTITIES -> silhouettes;
                    }, nearest);
                }

                pass.setIndexBuffer(info.indexBuffer(), info.indexType());
                pass.drawIndexed(info.indexCount(), 1, info.firstIndex(), info.baseVertex(), 0);
            }
        } finally {
            if (pass != null) {
                pass.close();
            }

            staged.endFrame();
        }
    }

    private static GpuTextureView mask(int width, int height) {
        if (maskTexture == null || maskTexture.getWidth(0) != width || maskTexture.getHeight(0) != height) {
            if (maskView != null) {
                maskView.close();
                maskTexture.close();
            }

            maskTexture = RenderSystem.getDevice().createTexture("Sigma UI 6 world mask",
                    GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST,
                    GpuFormat.RGBA8_UNORM, width, height, 1, 1);
            maskView = RenderSystem.getDevice().createTextureView(maskTexture);
            RenderSystem.getDevice().createCommandEncoder().clearColorTexture(maskTexture, new Vector4f(0.0F));
        }

        return maskView;
    }

    /** Bound where a draw has no texture or no clip: the shader does not read it. */
    private static GpuTextureView blank() {
        if (blankView == null) {
            GpuTexture texture = RenderSystem.getDevice().createTexture("Sigma UI 6 world blank",
                    GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_RENDER_ATTACHMENT,
                    GpuFormat.RGBA8_UNORM, 1, 1, 1, 1);
            RenderSystem.getDevice().createCommandEncoder().clearColorTexture(texture, new Vector4f(0.0F));
            blankView = RenderSystem.getDevice().createTextureView(texture);
        }

        return blankView;
    }
}
