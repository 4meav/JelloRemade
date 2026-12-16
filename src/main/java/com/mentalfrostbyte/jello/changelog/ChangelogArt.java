package com.mentalfrostbyte.jello.changelog;

import com.mentalfrostbyte.jello.ui6.JelloUi;
import com.mentalfrostbyte.jello.ui6.Ui6Tokens;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.ui6.text.Ui6Font;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import com.mojang.logging.LogUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The changelog's pictures, colours, radii and fonts (the {@code changelog} group of the style's tokens), and its very
 * large headings. The pictures are the project's own captures, shipped as JPEGs in {@code assets/sigma/changelog/};
 * {@code blur-*.jpg} are the same pictures, small and blurred, for the backgrounds.
 */
final class ChangelogArt {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String DIR = "assets/sigma/changelog/";
    static final int WHITE = 0xFFFFFFFF;
    /** UI 6 text stops at this many framebuffer pixels a glyph; bigger headings are drawn from a picture of the words. */
    private static final int ATLAS_LIMIT = 200;
    private static final int MAX_WORDS = 24;

    private static final Map<String, Font> FONTS = new HashMap<>();
    /** Access-ordered: the eldest is the least recently drawn heading. */
    private static final LinkedHashMap<String, Words> WORDS = new LinkedHashMap<>(32, 0.75F, true);

    private record Words(Ui6Texture texture, int pad) {
    }

    private ChangelogArt() {
    }

    static boolean six() {
        return JelloUi.style() == JelloUi.Style.JELLO6;
    }

    static int color(String name) {
        return Ui6Tokens.color("changelog." + name, 0xFFFF00FF);
    }

    static float radius(String name) {
        return Ui6Tokens.number("changelog." + name + "Radius", 0.0F);
    }

    static Ui6Font light() {
        return Ui6Font.get(Ui6Tokens.string("changelog.bodyFont", "body"));
    }

    static Ui6Font medium() {
        return Ui6Font.get(Ui6Tokens.string("changelog.titleFont", "bodyMedium"));
    }

    // ------------------------------------------------------------------------------------------------ pictures

    /** A picture by name ({@code atlas}, {@code look6}); {@code styled} ones have a Jello 5 and a Jello 6 capture. */
    static @Nullable Ui6Texture picture(String name, boolean styled) {
        return Ui6Texture.resource(DIR + name + (styled ? six() ? "6" : "5" : "") + ".jpg");
    }

    static @Nullable Ui6Texture blurred(String name) {
        return Ui6Texture.resource(DIR + "blur-" + name + ".jpg");
    }

    /** A picture covering the box, or a quiet fill while it is not there. */
    static void image(Ui6Canvas c, @Nullable Ui6Texture texture, float x, float y, float w, float h, float radius,
                      int tint) {
        if (texture != null) {
            c.image(texture, x, y, w, h, radius, Ui6Canvas.Fit.COVER, tint);
        } else {
            c.roundRect(x, y, w, h, radius, color("base"));
        }
    }

    /** {@link #image} with the crop's centre moved to {@code focusX} (0 to 1) of the picture's width. */
    static void image(Ui6Canvas c, @Nullable Ui6Texture texture, float x, float y, float w, float h, float radius,
                      float focusX) {
        if (texture == null || Math.abs(focusX - 0.5F) < 1.0E-3F) {
            image(c, texture, x, y, w, h, radius, WHITE);
            return;
        }

        float part = Math.min(1.0F, (w / h) / (texture.width() / (float) texture.height()));
        float u0 = Math.max(0.0F, Math.min(1.0F - part, focusX - part * 0.5F));
        if (texture.view() == null) {
            image(c, null, x, y, w, h, radius, WHITE);
            return;
        }

        c.texture(texture.view(), Ui6Texture.sampler(), u0, 0.0F, u0 + part, 1.0F, x, y, w, h, radius, WHITE);
    }

    // ------------------------------------------------------------------------------------------------ text

    /**
     * Text with the top of its line box at {@code y}, as {@link Ui6Canvas#text}, at any size: a size past what the glyph
     * atlas holds is drawn from a picture of the words, rasterised at the size it shows at. Returns its width.
     */
    static float text(Ui6Context ui, String fontKey, String text, float x, float y, float size, int color,
                      Ui6Canvas.Align align) {
        Ui6Canvas c = ui.canvas();
        Ui6Font font = Ui6Font.get(fontKey);
        if (Math.round(size * c.unit()) <= ATLAS_LIMIT) {
            return c.text(font, text, x, y, size, color, align);
        }

        int px = Math.round(size * c.unit());
        Words words = words(Ui6Tokens.font(fontKey).file(), text, px);
        if (words == null) {
            return c.text(font, text, x, y, size, color, align);
        }

        float w = words.texture().width() / c.unit();
        float h = words.texture().height() / c.unit();
        float left = switch (align) {
            case LEFT -> x;
            case CENTER -> x - w * 0.5F;
            case RIGHT -> x - w;
        };
        // Rasterised by Java2D from the same file as the atlas, so the line box matches; only the padding is extra.
        float top = y - words.pad() / c.unit();
        c.image(words.texture(), left, top, w, h, 0.0F, Ui6Canvas.Fit.STRETCH, color);
        return w;
    }

    /** Width of {@link #text} without drawing. */
    static float width(Ui6Context ui, String fontKey, String text, float size) {
        return Ui6Font.get(fontKey).width(text, 100.0F, 1.0F) * size / 100.0F;
    }

    private static @Nullable Words words(String file, String text, int px) {
        String key = file + "|" + px + "|" + text;
        Words cached = WORDS.get(key);
        if (cached != null) {
            return cached;
        }

        Font base = font(file);
        if (base == null) {
            return null;
        }

        Font font = base.deriveFont((float) px);
        BufferedImage probe = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = probe.createGraphics();
        FontMetrics metrics = g.getFontMetrics(font);
        int pad = Math.max(2, px / 16);
        int w = metrics.stringWidth(text) + pad * 2;
        int ascent = metrics.getAscent();
        int h = ascent + metrics.getDescent() + pad * 2;
        g.dispose();

        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setFont(font);
        g.setColor(java.awt.Color.WHITE);
        g.drawString(text, pad, pad + ascent);
        g.dispose();

        Words words = new Words(Ui6Texture.of("changelog " + text, image), pad);
        WORDS.put(key, words);
        if (WORDS.size() > MAX_WORDS) {
            var eldest = WORDS.entrySet().iterator().next();
            eldest.getValue().texture().release();
            WORDS.remove(eldest.getKey());
        }

        return words;
    }

    private static @Nullable Font font(String file) {
        if (FONTS.containsKey(file)) {
            return FONTS.get(file);
        }

        Font font = null;
        try (InputStream in = ChangelogArt.class.getClassLoader().getResourceAsStream("assets/sigma/gui/font/" + file)) {
            if (in != null) {
                font = Font.createFont(Font.TRUETYPE_FONT, in);
            }
        } catch (Exception e) {
            LOGGER.warn("Changelog: could not load the font {}", file, e);
        }

        FONTS.put(file, font);
        return font;
    }

    /** Letter-spaced capitals (the eyebrows). Returns the width. */
    static float spaced(Ui6Context ui, Ui6Font font, String text, float x, float y, float size, float spacing, int color,
                        Ui6Canvas.Align align) {
        float total = spacedWidth(ui, font, text, size, spacing);
        float at = switch (align) {
            case LEFT -> x;
            case CENTER -> x - total * 0.5F;
            case RIGHT -> x - total;
        };
        for (int i = 0; i < text.length(); i++) {
            String letter = text.substring(i, i + 1);
            ui.text(font, letter, at, y, size, color);
            at += ui.textWidth(font, letter, size) + spacing;
        }

        return total;
    }

    static float spacedWidth(Ui6Context ui, Ui6Font font, String text, float size, float spacing) {
        float total = 0.0F;
        for (int i = 0; i < text.length(); i++) {
            total += ui.textWidth(font, text.substring(i, i + 1), size) + spacing;
        }

        return Math.max(0.0F, total - spacing);
    }
}
