package com.mentalfrostbyte.compat.gl;

import com.mentalfrostbyte.jello.i18n.FallbackFonts;
import com.mentalfrostbyte.jello.i18n.MinecraftGlyphs;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;
import org.newdawn.slick.opengl.TextureImpl;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.geom.PathIterator;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Distance-field glyphs for Sigma's Slick fonts ({@code org.newdawn.slick.TrueTypeFont}), which draw them for the chars
 * outside their 1.16 bitmap atlas (anything past U+00FF: "…", arrows, non-Latin text) and for all chars when text is
 * drawn magnified ({@link #magnifiedText()}), so it stays sharp at any size.
 * <p>
 * One field per face and code point, built at {@link #EM} px from the AWT outline (exact distance to the flattened
 * outline, {@link #SPREAD} texels each side) into shared atlas pages flagged {@link CompatTexture#distanceField}; the
 * GUI and world texture shaders turn the field into coverage over one framebuffer pixel (gui_common.glsl
 * {@code sigma_texel}). Code points the face lacks come from {@link FallbackFonts} (the system font closest to the face
 * for that script and weight), or Minecraft's own unifont when the system has none; all share the face's baseline.
 * <p>
 * Fields are computed on first use or ahead of it by {@link #warm} on a background thread; a glyph takes its atlas cell
 * when it is first drawn, so the atlas layout does not depend on how far the warm-up got.
 */
public final class DistanceFieldFont {
    /** Pixel size the fields are built at; draws scale them. */
    private static final float EM = 48.0F;
    /** Distance each side of the outline the field covers, in field texels (SIGMA_FIELD_SPREAD in gui_common.glsl). */
    private static final int SPREAD = 6;
    private static final int PAGE_SIZE = 1024;
    private static final FontRenderContext FRC = new FontRenderContext(null, true, true);
    private static final Map<String, DistanceFieldFont> FACES = new ConcurrentHashMap<>();
    private static final List<Page> PAGES = new ArrayList<>();
    /** Printable ASCII and the ellipsis: what magnified Sigma text draws first. */
    private static final String WARM_CHARS = "!\"#$%&'()*+,-./0123456789:;<=>?@ABCDEFGHIJKLMNOPQRSTUVWXYZ[\\]^_`abcdefghijklmnopqrstuvwxyz{|}~\u2026";
    private static final ExecutorService WARMER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "Sigma glyph fields");
        thread.setDaemon(true);
        thread.setPriority(Thread.MIN_PRIORITY);
        return thread;
    });

    private final Font face;
    private final FallbackFonts.Weight weight;
    private final Int2ObjectOpenHashMap<Glyph> glyphs = new Int2ObjectOpenHashMap<>();
    /** {@link FallbackFonts#generation()} the fallback glyphs in {@link #glyphs} were made in. */
    private int generation = FallbackFonts.generation();
    private final AtomicBoolean warming = new AtomicBoolean();

    private DistanceFieldFont(Font font) {
        this.face = font.deriveFont(EM);
        this.weight = FallbackFonts.weightOf(font);
    }

    /** The distance-field glyphs of {@code font}'s face (any size of it). */
    public static DistanceFieldFont of(Font font) {
        return FACES.computeIfAbsent(font.getFontName() + "/" + font.getStyle(), key -> new DistanceFieldFont(font));
    }

    /**
     * Computes the fields of {@code font}'s face for {@link #WARM_CHARS} on a background thread (once per face), so the
     * first magnified text does not compute them in a frame.
     */
    public static void warm(Font font) {
        DistanceFieldFont face = of(font);
        if (!face.warming.compareAndSet(false, true)) {
            return;
        }

        WARMER.execute(() -> WARM_CHARS.codePoints().forEach(codePoint -> {
            Glyph glyph = face.glyph(codePoint);
            if (glyph.outline != null && glyph.page == null) {
                field(glyph);
            }
        }));
    }

    /**
     * True in a 2D Sigma frame whose current modelview maps one unit to more than one framebuffer pixel: text drawn
     * there is magnified, which blurs the bitmap atlas. Shrunk text keeps the atlas, sampled LINEAR as in 1.16 (the
     * ClickGUI's 0.9 panels behind a settings group).
     */
    public static boolean magnifiedText() {
        if (GlWorld.active || !GlState.inFrame()) {
            return false;
        }

        float det = Math.abs(GlState.modelview.m00() * GlState.modelview.m11() - GlState.modelview.m01() * GlState.modelview.m10());
        float scale = (float) Math.sqrt(det) * GlState.guiScale;
        return scale > 1.02F;
    }

    /** The advance of {@code codePoint} at {@code size} px, rounded to whole px like the Slick fonts' advances. */
    public int advance(int codePoint, float size) {
        return Math.round(this.glyph(codePoint).advance * size / EM);
    }

    /**
     * Draws {@code count} glyphs at {@code size} px: glyph {@code i} is {@code codePoints[i]} with its pen at
     * {@code penX[i]}, on the baseline {@code baselineY}, in the current color and transform (immediate mode, so the
     * GL state applies as to any textured quad). Binds the atlas pages: Slick's texture cache is cleared.
     */
    public void draw(int[] codePoints, float[] penX, int count, float baselineY, float size) {
        float k = size / EM;
        List<Page> pages = new ArrayList<>();
        Glyph[] drawn = new Glyph[count];
        for (int i = 0; i < count; i++) {
            Glyph glyph = this.built(codePoints[i]);
            if (glyph.page != null) {
                drawn[i] = glyph;
                if (!pages.contains(glyph.page)) {
                    pages.add(glyph.page);
                }
            }
        }

        for (Page page : pages) {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, page.id);
            GL11.glBegin(GL11.GL_QUADS);
            for (int i = 0; i < count; i++) {
                Glyph glyph = drawn[i];
                if (glyph == null || glyph.page != page) {
                    continue;
                }

                float x0 = penX[i] + glyph.left * k;
                float y0 = baselineY + glyph.top * k;
                float x1 = x0 + glyph.width * k;
                float y1 = y0 + glyph.height * k;
                float u0 = (float) glyph.u / PAGE_SIZE;
                float v0 = (float) glyph.v / PAGE_SIZE;
                float u1 = (float) (glyph.u + glyph.width) / PAGE_SIZE;
                float v1 = (float) (glyph.v + glyph.height) / PAGE_SIZE;
                // Counter-clockwise on screen, as Slick's quads (2D culling).
                GL11.glTexCoord2f(u0, v0);
                GL11.glVertex2f(x0, y0);
                GL11.glTexCoord2f(u0, v1);
                GL11.glVertex2f(x0, y1);
                GL11.glTexCoord2f(u1, v1);
                GL11.glVertex2f(x1, y1);
                GL11.glTexCoord2f(u1, v0);
                GL11.glVertex2f(x1, y0);
            }

            GL11.glEnd();
        }

        TextureImpl.unbind();
    }

    private synchronized Glyph glyph(int codePoint) {
        int generation = FallbackFonts.generation();
        if (generation != this.generation) {
            // Another language: fallback glyphs may come from another font now. Their old cells stay unused.
            this.generation = generation;
            this.glyphs.keySet().removeIf((int cp) -> !this.face.canDisplay(cp));
        }

        Glyph glyph = this.glyphs.get(codePoint);
        if (glyph == null) {
            Font font = this.face.canDisplay(codePoint) ? this.face : FallbackFonts.forCodePoint(codePoint, this.weight);
            if (font != null) {
                GlyphVector vector = font.deriveFont(EM).createGlyphVector(FRC, new String(Character.toChars(codePoint)));
                Shape outline = vector.getGlyphOutline(0);
                Rectangle2D bounds = outline.getBounds2D();
                glyph = new Glyph(vector.getGlyphMetrics(0).getAdvance(), bounds.isEmpty() ? null : outline);
            } else {
                glyph = new Glyph(MinecraftGlyphs.advance(codePoint, EM), MinecraftGlyphs.outline(codePoint, EM));
            }
            this.glyphs.put(codePoint, glyph);
        }

        return glyph;
    }

    /** The glyph with its field in an atlas page (none for blank glyphs). Render thread. */
    private synchronized Glyph built(int codePoint) {
        Glyph glyph = this.glyph(codePoint);
        if (glyph.outline != null && glyph.page == null) {
            build(glyph);
        }

        return glyph;
    }

    /** Puts the glyph's field in an atlas cell. Render thread. */
    private static void build(Glyph glyph) {
        byte[] alpha = field(glyph);
        int width = glyph.width, height = glyph.height;
        // White, with the field in alpha.
        ByteBuffer rgba = MemoryUtil.memAlloc(width * height * 4);
        try {
            for (int i = 0; i < width * height; i++) {
                rgba.put((byte) 0xFF).put((byte) 0xFF).put((byte) 0xFF).put(alpha[i]);
            }

            rgba.flip();
            Page page = place(glyph, width, height);
            page.texture.defineSub(glyph.u, glyph.v, width, height, rgba);
        } finally {
            MemoryUtil.memFree(rgba);
        }

        glyph.field = null;
    }

    /**
     * The glyph's field, one alpha byte per texel, computed now unless another thread already has; sets the glyph's
     * cell size and its offset from the pen. Any thread: the result is the same wherever it is computed.
     */
    private static byte[] field(Glyph glyph) {
        byte[] field = glyph.field;
        if (field == null) {
            field = computeField(glyph, glyph.outline);
            glyph.field = field;
        }

        return field;
    }

    private static byte[] computeField(Glyph glyph, Shape outline) {
        Rectangle2D bounds = outline.getBounds2D();
        int x0 = (int) Math.floor(bounds.getMinX()) - SPREAD;
        int y0 = (int) Math.floor(bounds.getMinY()) - SPREAD;
        int width = (int) Math.ceil(bounds.getMaxX()) + SPREAD - x0;
        int height = (int) Math.ceil(bounds.getMaxY()) + SPREAD - y0;

        // Inside or outside: the outline filled without anti-aliasing samples texel centres, with the glyph's winding.
        BufferedImage mask = new BufferedImage(width, height, BufferedImage.TYPE_BYTE_GRAY);
        Graphics2D g = mask.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_OFF);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.translate(-x0, -y0);
        g.setColor(Color.WHITE);
        g.fill(outline);
        g.dispose();
        byte[] inside = ((DataBufferByte) mask.getRaster().getDataBuffer()).getData();

        // Distance from each texel centre to the outline, out to SPREAD.
        float[] distance = new float[width * height];
        Arrays.fill(distance, SPREAD);
        float[] coords = new float[6];
        float startX = 0.0F, startY = 0.0F, lastX = 0.0F, lastY = 0.0F;
        for (PathIterator it = outline.getPathIterator(null, 0.05); !it.isDone(); it.next()) {
            switch (it.currentSegment(coords)) {
                case PathIterator.SEG_MOVETO -> {
                    startX = lastX = coords[0];
                    startY = lastY = coords[1];
                }
                case PathIterator.SEG_LINETO -> {
                    segment(distance, width, height, x0, y0, lastX, lastY, coords[0], coords[1]);
                    lastX = coords[0];
                    lastY = coords[1];
                }
                case PathIterator.SEG_CLOSE -> {
                    segment(distance, width, height, x0, y0, lastX, lastY, startX, startY);
                    lastX = startX;
                    lastY = startY;
                }
                default -> {
                }
            }
        }

        // The signed distance as alpha: 0.5 on the outline, 1 at SPREAD inside, 0 at SPREAD outside.
        byte[] field = new byte[width * height];
        for (int i = 0; i < width * height; i++) {
            float signed = inside[i] != 0 ? distance[i] : -distance[i];
            float value = Math.clamp(0.5F + signed / (2.0F * SPREAD), 0.0F, 1.0F);
            field[i] = (byte) Math.round(value * 255.0F);
        }

        glyph.left = x0;
        glyph.top = y0;
        glyph.width = width;
        glyph.height = height;
        return field;
    }

    /** Lowers {@code distance} to the distance from each texel centre within SPREAD of segment a-b. */
    private static void segment(float[] distance, int width, int height, int x0, int y0, float ax, float ay, float bx, float by) {
        int minX = Math.max(0, (int) Math.floor(Math.min(ax, bx) - x0 - SPREAD));
        int maxX = Math.min(width - 1, (int) Math.ceil(Math.max(ax, bx) - x0 + SPREAD));
        int minY = Math.max(0, (int) Math.floor(Math.min(ay, by) - y0 - SPREAD));
        int maxY = Math.min(height - 1, (int) Math.ceil(Math.max(ay, by) - y0 + SPREAD));
        float dx = bx - ax;
        float dy = by - ay;
        float lengthSq = dx * dx + dy * dy;
        for (int ty = minY; ty <= maxY; ty++) {
            float py = y0 + ty + 0.5F;
            for (int tx = minX; tx <= maxX; tx++) {
                float px = x0 + tx + 0.5F;
                float t = lengthSq > 0.0F ? Math.clamp(((px - ax) * dx + (py - ay) * dy) / lengthSq, 0.0F, 1.0F) : 0.0F;
                float ex = ax + t * dx - px;
                float ey = ay + t * dy - py;
                float d = (float) Math.sqrt(ex * ex + ey * ey);
                int index = ty * width + tx;
                if (d < distance[index]) {
                    distance[index] = d;
                }
            }
        }
    }

    /** Reserves a {@code width x height} cell for {@code glyph} in the last page, or a new one. */
    private static synchronized Page place(Glyph glyph, int width, int height) {
        Page page = PAGES.isEmpty() ? null : PAGES.getLast();
        if (page == null || !page.reserve(glyph, width, height)) {
            page = new Page();
            PAGES.add(page);
            page.reserve(glyph, width, height);
        }

        glyph.page = page;
        return page;
    }

    private static final class Glyph {
        /** Advance in EM px. */
        final float advance;
        /** The outline in EM px, origin on the pen and baseline; null for blank glyphs. */
        final @Nullable Shape outline;
        @Nullable Page page;
        /** The field until the glyph is in a page ({@link #field}); written last, so its readers see the cell size. */
        volatile byte @Nullable [] field;
        /** The cell in the page (texels) and its top-left relative to the pen on the baseline (EM px). */
        int u, v, width, height;
        float left, top;

        Glyph(float advance, @Nullable Shape outline) {
            this.advance = advance;
            this.outline = outline;
        }
    }

    /** A {@link #PAGE_SIZE}-square atlas texture filled row by row. */
    private static final class Page {
        final int id = GlState.genTexture();
        final CompatTexture texture = GlState.textures.get(this.id);
        int x;
        int y;
        int rowHeight;

        Page() {
            this.texture.minFilter = GL11.GL_LINEAR;
            this.texture.magFilter = GL11.GL_LINEAR;
            this.texture.wrapS = GL11.GL_CLAMP_TO_EDGE;
            this.texture.wrapT = GL11.GL_CLAMP_TO_EDGE;
            this.texture.distanceField = true;
            // White with zero alpha (outside every glyph), so filtering at cell edges keeps the color.
            ByteBuffer clear = MemoryUtil.memAlloc(PAGE_SIZE * PAGE_SIZE * 4);
            try {
                // Bytes FF FF FF 00 per texel.
                int texel = clear.order() == ByteOrder.LITTLE_ENDIAN ? 0x00FFFFFF : 0xFFFFFF00;
                for (int i = 0; i < PAGE_SIZE * PAGE_SIZE * 4; i += 4) {
                    clear.putInt(i, texel);
                }

                this.texture.define(PAGE_SIZE, PAGE_SIZE, clear);
            } finally {
                MemoryUtil.memFree(clear);
            }
        }

        boolean reserve(Glyph glyph, int width, int height) {
            if (this.x + width > PAGE_SIZE) {
                this.x = 0;
                this.y += this.rowHeight + 1;
                this.rowHeight = 0;
            }

            if (width > PAGE_SIZE || this.y + height > PAGE_SIZE) {
                return false;
            }

            glyph.u = this.x;
            glyph.v = this.y;
            this.x += width + 1;
            this.rowHeight = Math.max(this.rowHeight, height);
            return true;
        }
    }
}
