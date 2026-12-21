package com.mentalfrostbyte.jello.ui6.text;

import com.mentalfrostbyte.jello.i18n.FallbackFonts;
import com.mentalfrostbyte.jello.i18n.MinecraftGlyphs;
import com.mentalfrostbyte.jello.ui6.Ui6Scale;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Gc;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.logging.LogUtils;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.frontend.FrontendCommandEncoder;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.RenderingHints;
import java.awt.font.FontRenderContext;
import java.awt.font.GlyphVector;
import java.awt.font.TextAttribute;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A font at physical pixel size: the way UI 6 gets text that stays sharp at any scale.
 *
 * <p>The TTFs in {@code assets/sigma/gui/font/} are rasterised by Java2D, one glyph at a time, at the <b>final</b> pixel
 * size (logical size x UI scale, rounded) and packed into 512 x 512 atlas pages, one set of pages per (font, pixel
 * size). A glyph is drawn 1:1, its position snapped to whole framebuffer pixels, so there is no resampling at all at rest;
 * going from 1080p to 4K just asks for the bigger size, it never stretches a small bitmap. Glyphs are rasterised the first
 * time they are drawn and kept; the least recently used sizes are dropped when too many are alive.
 *
 * <p>Layout is advance widths with kerning from the font. Measuring ({@link #width}) does not touch the GPU, so layout
 * can run anywhere.
 *
 * <p>Letters the TTF lacks (Chinese, Japanese, some Polish and Cyrillic in the medium face) come from
 * {@link FallbackFonts}, the system font closest to it for that script and weight, or Minecraft's own unifont when the
 * system has none. A language change that moves Japanese first or last drops the atlases ({@link Atlas#generation}).
 */
public final class Ui6Font {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final FontRenderContext FRC = new FontRenderContext(null, true, true);
    private static final int PAGE_SIZE = 512;
    private static final int MAX_PIXEL_SIZE = 200;
    private static final int MAX_ATLASES = 40;
    /** Laid-out strings kept per atlas: a Click GUI frame draws more than 256 different ones, which an LRU of 256 rebuilt every frame. */
    private static final int MAX_RUNS = 1024;
    /** Measured widths kept per atlas; the map is emptied when it fills. */
    private static final int MAX_WIDTHS = 4096;

    private static final Map<String, Ui6Font> FONTS = new HashMap<>();
    /** Access-ordered: the eldest entry is the least recently drawn size. */
    private static final LinkedHashMap<String, Atlas> ATLASES = new LinkedHashMap<>(64, 0.75F, true);

    private final String key;
    /** {@code key + "@" + px} per pixel size, made once: the atlas lookup runs for every measure and draw. */
    private final String[] atlasKeys = new String[MAX_PIXEL_SIZE + 1];
    private final Font base;
    private final FallbackFonts.Weight weight;

    private Ui6Font(Ui6Tokens.FontSpec spec) {
        this.key = spec.file();
        this.weight = FallbackFonts.weightOf(spec.weight());
        Font loaded;
        try (InputStream in = Ui6Font.class.getClassLoader().getResourceAsStream("assets/sigma/gui/font/" + spec.file())) {
            if (in == null) {
                throw new IllegalStateException("Missing font " + spec.file());
            }

            loaded = Font.createFont(Font.TRUETYPE_FONT, in);
        } catch (Exception e) {
            LOGGER.error("Couldn't load the UI 6 font {}, using the default sans-serif", spec.file(), e);
            loaded = new Font(Font.SANS_SERIF, Font.PLAIN, 1);
        }

        this.base = loaded;
    }

    /**
     * The active style's font for a token name ({@code body}, {@code bodyMedium}, {@code title}, {@code ui},
     * {@code uiRegular}). Ask while drawing: another style may use another file.
     */
    public static synchronized Ui6Font get(String key) {
        Ui6Tokens.FontSpec spec = Ui6Tokens.font(key);
        // get first: computeIfAbsent's lambda captures spec, a new object on every call (every text draw)
        Ui6Font font = FONTS.get(spec.file());
        if (font == null) {
            font = new Ui6Font(spec);
            FONTS.put(spec.file(), font);
        }
        return font;
    }

    /** The font of a type style. */
    public static Ui6Font of(Ui6Tokens.TypeStyle style) {
        return get(style.fontKey());
    }

    // ------------------------------------------------------------------------------------------------ metrics

    /** Whole framebuffer pixels for a size in logical units at a UI scale (1 to 200). */
    public static int pixelSize(float size, float unit) {
        return Math.max(1, Math.min(MAX_PIXEL_SIZE, Math.round(size * unit)));
    }

    /** Width of {@code text} in logical units at {@code size}, at the current UI scale. No GPU work. */
    public float width(String text, float size) {
        return this.width(text, size, Ui6Scale.get());
    }

    /** {@link #width(String, float)} at {@code unit} physical px per unit (a canvas with a density). */
    public float width(String text, float size, float unit) {
        return this.atlas(pixelSize(size, unit)).widthPx(text) / unit;
    }

    /** Height of one line in logical units (ascent plus descent, whole pixels). */
    public float lineHeight(float size) {
        return this.lineHeight(size, Ui6Scale.get());
    }

    public float lineHeight(float size, float unit) {
        return this.atlas(pixelSize(size, unit)).lineHeight / unit;
    }

    /** Distance from the top of the line box to the baseline, in logical units. */
    public float ascent(float size) {
        float unit = Ui6Scale.get();
        return this.atlas(pixelSize(size, unit)).ascent / unit;
    }

    /** {@code text}, cut short with an ellipsis when wider than {@code maxWidth} logical units. */
    public String fit(String text, float size, float maxWidth) {
        return this.fit(text, size, maxWidth, Ui6Scale.get());
    }

    public String fit(String text, float size, float maxWidth, float unit) {
        if (this.width(text, size, unit) <= maxWidth) {
            return text;
        }

        String ellipsis = "…";
        int end = text.length();
        while (end > 0 && this.width(text.substring(0, end) + ellipsis, size, unit) > maxWidth) {
            end--;
        }

        return end == 0 ? "" : text.substring(0, end).stripTrailing() + ellipsis;
    }

    /**
     * {@code text} broken into lines of at most {@code maxWidth} units, at spaces and at {@code \n}. A word wider than a
     * line is cut. With more than {@code maxLines} lines (0: no limit), the last one kept ends in an ellipsis.
     */
    public List<String> wrap(String text, float size, float maxWidth, int maxLines, float unit) {
        List<String> lines = new ArrayList<>();
        for (String paragraph : text.split("\n", -1)) {
            String line = "";
            for (String word : com.mentalfrostbyte.jello.i18n.LineBreaks.words(paragraph)) {
                String longer = com.mentalfrostbyte.jello.i18n.LineBreaks.join(line, word);
                if (this.width(longer, size, unit) <= maxWidth) {
                    line = longer;
                    continue;
                }

                if (!line.isEmpty()) {
                    lines.add(line);
                }

                line = this.width(word, size, unit) <= maxWidth ? word : this.fit(word, size, maxWidth, unit);
            }

            lines.add(line);
        }

        if (maxLines > 0 && lines.size() > maxLines) {
            String last = lines.get(maxLines - 1) + " " + lines.get(maxLines);
            lines = new ArrayList<>(lines.subList(0, maxLines));
            lines.set(maxLines - 1, this.fit(last, size, maxWidth, unit));
        }

        return lines;
    }

    // ------------------------------------------------------------------------------------------------ drawing support

    /** A laid-out string: glyphs with their x positions (px from the pen origin). Entries may be null while uploading. */
    public record Run(Glyph[] glyphs, float[] x, float widthPx, int ascent, int lineHeight) {
    }

    /** One rasterised glyph: bitmap offset from the pen (x right, y down from the baseline), size and atlas rectangle. */
    public record Glyph(Page page, int x, int y, int w, int h, float u0, float v0, float u1, float v1) {
        static final Glyph EMPTY = new Glyph(null, 0, 0, 0, 0, 0, 0, 0, 0);
    }

    /** The glyphs of {@code text} at {@code px} pixels, uploading what is missing. Render thread. */
    public Run layout(String text, int px) {
        com.mentalfrostbyte.jello.i18n.CutText.drawn(text);
        return this.atlas(px).run(text);
    }

    private Atlas atlas(int px) {
        String atlasKey;
        if (px >= 0 && px <= MAX_PIXEL_SIZE) {
            atlasKey = this.atlasKeys[px];
            if (atlasKey == null) {
                atlasKey = this.key + "@" + px;
                this.atlasKeys[px] = atlasKey;
            }
        } else {
            atlasKey = this.key + "@" + px;
        }
        synchronized (ATLASES) {
            Atlas atlas = ATLASES.get(atlasKey);
            if (atlas != null && atlas.generation != FallbackFonts.generation()) {
                ATLASES.remove(atlasKey);
                atlas.retire();
                atlas = null;
            }
            if (atlas == null) {
                atlas = new Atlas(this, px);
                ATLASES.put(atlasKey, atlas);
                if (ATLASES.size() > MAX_ATLASES) {
                    Iterator<Map.Entry<String, Atlas>> it = ATLASES.entrySet().iterator();
                    Atlas eldest = it.next().getValue();
                    it.remove();
                    eldest.retire();
                }
            }

            return atlas;
        }
    }

    private static boolean inRenderPass() {
        return RenderSystem.getDevice().createCommandEncoder() instanceof FrontendCommandEncoder encoder && encoder.isInRenderPass();
    }

    // ------------------------------------------------------------------------------------------------ atlas

    /** One 512 x 512 RGBA texture (white, coverage in alpha) with a shelf packer. */
    public static final class Page {
        private final GpuTexture texture;
        private final GpuTextureView view;
        private int cursorX;
        private int cursorY;
        private int rowHeight;

        Page(String label) {
            this.texture = RenderSystem.getDevice().createTexture(() -> "Jello UI 6 glyphs " + label,
                    GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_SRC,
                    GpuFormat.RGBA8_UNORM, PAGE_SIZE, PAGE_SIZE, 1, 1);
            this.view = RenderSystem.getDevice().createTextureView(this.texture);
            // A new texture's contents are undefined: start transparent so glyph padding never shows garbage.
            ByteBuffer zeros = MemoryUtil.memCalloc(PAGE_SIZE * PAGE_SIZE * 4);
            try {
                RenderSystem.getDevice().createCommandEncoder().writeToTexture(this.texture, zeros, 0, 0, 0, 0, PAGE_SIZE, PAGE_SIZE);
            } finally {
                MemoryUtil.memFree(zeros);
            }
        }

        public GpuTextureView view() {
            return this.view;
        }

        /** Reserves a w x h rectangle, or returns null when the page is full. */
        int @Nullable [] allocate(int w, int h) {
            if (this.cursorX + w > PAGE_SIZE) {
                this.cursorX = 0;
                this.cursorY += this.rowHeight;
                this.rowHeight = 0;
            }

            if (this.cursorY + h > PAGE_SIZE) {
                return null;
            }

            int[] at = {this.cursorX, this.cursorY};
            this.cursorX += w;
            this.rowHeight = Math.max(this.rowHeight, h);
            return at;
        }

        void retire() {
            Ui6Gc.retire(() -> {
                this.view.close();
                this.texture.close();
            });
        }
    }

    /** The glyphs of one font at one pixel size. */
    private static final class Atlas {
        private final Ui6Font owner;
        private final int px;
        private final Font font;
        /** {@link FallbackFonts#generation()} when made: its fallback glyphs are from that language's fonts. */
        final int generation = FallbackFonts.generation();
        private final Map<Font, Font> fallbacks = new HashMap<>();
        private final int ascent;
        private final int lineHeight;
        private final Map<Integer, Float> advances = new HashMap<>();
        private final Map<Long, Float> kerning = new HashMap<>();
        private final Map<Integer, Glyph> glyphs = new HashMap<>();
        private final List<Page> pages = new ArrayList<>();
        private final LinkedHashMap<String, Run> runs = new LinkedHashMap<>(64, 0.75F, true);
        private final Map<String, Float> widths = new HashMap<>();

        Atlas(Ui6Font owner, int px) {
            this.owner = owner;
            this.px = px;
            Map<TextAttribute, Object> attributes = new HashMap<>();
            attributes.put(TextAttribute.SIZE, (float) px);
            attributes.put(TextAttribute.KERNING, TextAttribute.KERNING_ON);
            this.font = owner.base.deriveFont(attributes);
            java.awt.font.LineMetrics lm = this.font.getLineMetrics("Hg", FRC);
            this.ascent = (int) Math.ceil(lm.getAscent());
            this.lineHeight = this.ascent + (int) Math.ceil(lm.getDescent());
        }

        /** The font that draws {@code cp} at this size: the TTF, a system font, or null for Minecraft's own glyph. */
        private @Nullable Font fontFor(int cp) {
            if (this.font.canDisplay(cp)) {
                return this.font;
            }

            Font fallback = FallbackFonts.forCodePoint(cp, this.owner.weight);
            return fallback == null ? null : this.fallbacks.computeIfAbsent(fallback, f -> f.deriveFont((float) this.px));
        }

        float advance(int cp) {
            Float cached = this.advances.get(cp);
            if (cached != null) {
                return cached;
            }

            float advance;
            try {
                Font font = this.fontFor(cp);
                if (font == null) {
                    advance = MinecraftGlyphs.advance(cp, this.px);
                    this.advances.put(cp, advance);
                    return advance;
                }
                GlyphVector gv = font.createGlyphVector(FRC, new String(Character.toChars(cp)));
                advance = gv.getNumGlyphs() > 0 ? gv.getGlyphMetrics(0).getAdvanceX() : this.px * 0.5F;
            } catch (RuntimeException e) {
                advance = this.px * 0.5F;
            }

            this.advances.put(cp, advance);
            return advance;
        }

        /** Kerning adjustment in px between two code points (0 when the font has none or the pair is not in the BMP). */
        float kern(int a, int b) {
            if (a > 0xFFFF || b > 0xFFFF || !this.font.canDisplay(a) || !this.font.canDisplay(b)) {
                return 0.0F;
            }

            long pair = ((long) a << 32) | b;
            Float cached = this.kerning.get(pair);
            if (cached != null) {
                return cached;
            }

            float kern = 0.0F;
            try {
                char[] chars = {(char) a, (char) b};
                GlyphVector gv = this.font.layoutGlyphVector(FRC, chars, 0, 2, Font.LAYOUT_LEFT_TO_RIGHT);
                if (gv.getNumGlyphs() == 2) {
                    kern = (float) gv.getGlyphPosition(1).getX() - this.advance(a);
                    if (Math.abs(kern) > this.px * 0.25F) {
                        kern = 0.0F;
                    }
                }
            } catch (RuntimeException e) {
                kern = 0.0F;
            }

            this.kerning.put(pair, kern);
            return kern;
        }

        float widthPx(String text) {
            Float cached = this.widths.get(text);
            if (cached != null) {
                return cached;
            }
            float pen = this.measure(text);
            if (this.widths.size() >= MAX_WIDTHS) {
                this.widths.clear();
            }
            this.widths.put(text, pen);
            return pen;
        }

        private float measure(String text) {
            float pen = 0.0F;
            int prev = -1;
            for (int i = 0; i < text.length(); ) {
                int cp = text.codePointAt(i);
                i += Character.charCount(cp);
                if (prev >= 0) {
                    pen += this.kern(prev, cp);
                }

                pen += this.advance(cp);
                prev = cp;
            }

            return pen;
        }

        Run run(String text) {
            Run cached = this.runs.get(text);
            if (cached != null) {
                return cached;
            }

            int count = text.codePointCount(0, text.length());
            Glyph[] list = new Glyph[count];
            float[] xs = new float[count];
            float pen = 0.0F;
            int prev = -1;
            boolean complete = true;
            int n = 0;
            for (int i = 0; i < text.length(); n++) {
                int cp = text.codePointAt(i);
                i += Character.charCount(cp);
                if (prev >= 0) {
                    pen += this.kern(prev, cp);
                }

                xs[n] = pen;
                list[n] = this.glyph(cp);
                complete &= list[n] != null;
                pen += this.advance(cp);
                prev = cp;
            }

            Run run = new Run(list, xs, pen, this.ascent, this.lineHeight);
            if (complete) {
                if (this.runs.size() >= MAX_RUNS) {
                    Iterator<String> it = this.runs.keySet().iterator();
                    it.next();
                    it.remove();
                }

                this.runs.put(text, run);
            }

            return run;
        }

        /** The glyph for a code point, rasterised on first use; null while it cannot be uploaded (inside a render pass). */
        @Nullable Glyph glyph(int cp) {
            Glyph cached = this.glyphs.get(cp);
            if (cached != null) {
                return cached;
            }

            if (Character.isWhitespace(cp) || Character.isISOControl(cp)) {
                this.glyphs.put(cp, Glyph.EMPTY);
                return Glyph.EMPTY;
            }

            if (inRenderPass()) {
                return null;
            }

            Glyph glyph;
            try {
                glyph = this.rasterise(cp);
            } catch (RuntimeException e) {
                LOGGER.error("Couldn't rasterise U+{} for {}", Integer.toHexString(cp), this.owner.key, e);
                glyph = Glyph.EMPTY;
            }

            this.glyphs.put(cp, glyph);
            return glyph;
        }

        private Glyph rasterise(int cp) {
            Font font = this.fontFor(cp);
            GlyphVector gv = null;
            Shape minecraft = null;
            Rectangle bounds;
            if (font != null) {
                gv = font.createGlyphVector(FRC, new String(Character.toChars(cp)));
                bounds = gv.getPixelBounds(FRC, 0.0F, 0.0F);
            } else {
                minecraft = MinecraftGlyphs.outline(cp, this.px);
                bounds = minecraft == null ? new Rectangle() : minecraft.getBounds();
            }
            if (bounds.width <= 0 || bounds.height <= 0) {
                return Glyph.EMPTY;
            }

            int pad = 1;
            int bw = bounds.width + 2 * pad;
            int bh = bounds.height + 2 * pad;
            BufferedImage image = new BufferedImage(bw, bh, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = image.createGraphics();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
                g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
                g.setColor(Color.WHITE);
                if (gv != null) {
                    g.drawGlyphVector(gv, pad - bounds.x, pad - bounds.y);
                } else {
                    g.translate(pad - bounds.x, pad - bounds.y);
                    g.fill(minecraft);
                }
            } finally {
                g.dispose();
            }

            int[] at = null;
            Page page = null;
            if (!this.pages.isEmpty()) {
                page = this.pages.get(this.pages.size() - 1);
                at = page.allocate(bw, bh);
            }

            if (at == null) {
                page = new Page(this.owner.key + "@" + this.px + " #" + this.pages.size());
                this.pages.add(page);
                at = page.allocate(bw, bh);
                if (at == null) {
                    return Glyph.EMPTY;
                }
            }

            ByteBuffer bytes = MemoryUtil.memAlloc(bw * bh * 4);
            try {
                for (int y = 0; y < bh; y++) {
                    for (int x = 0; x < bw; x++) {
                        int alpha = image.getRGB(x, y) >>> 24;
                        int o = (y * bw + x) * 4;
                        bytes.put(o, (byte) 255).put(o + 1, (byte) 255).put(o + 2, (byte) 255).put(o + 3, (byte) alpha);
                    }
                }

                RenderSystem.getDevice().createCommandEncoder().writeToTexture(page.texture, bytes, 0, 0, at[0], at[1], bw, bh);
            } finally {
                MemoryUtil.memFree(bytes);
            }

            float inv = 1.0F / PAGE_SIZE;
            return new Glyph(page, bounds.x, bounds.y, bounds.width, bounds.height,
                    (at[0] + pad) * inv, (at[1] + pad) * inv,
                    (at[0] + pad + bounds.width) * inv, (at[1] + pad + bounds.height) * inv);
        }

        void retire() {
            for (Page page : this.pages) {
                page.retire();
            }

            this.pages.clear();
            this.glyphs.clear();
            this.runs.clear();
        }
    }
}
