package org.newdawn.slick;

import com.mentalfrostbyte.compat.gl.DistanceFieldFont;
import org.newdawn.slick.opengl.Texture;
import org.newdawn.slick.opengl.TextureImpl;
import org.newdawn.slick.opengl.renderer.Renderer;
import org.newdawn.slick.opengl.renderer.SGL;
import org.newdawn.slick.opengl.GLUtils;
import org.newdawn.slick.util.BufferedImageUtil;

import java.awt.*;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * A TrueType font implementation for Slick
 * <p>
 * Sigma port: chars 0-255 come from the 1.16 bitmap atlas, drawn as in 1.16 when one unit is one framebuffer pixel.
 * Chars outside it (U+0100 and up: "…", arrows, non-Latin text) and all chars of text drawn magnified use
 * distance-field glyphs ({@link DistanceFieldFont}), sharp at any size; shrunk text keeps the atlas, as in 1.16. {@link #tabular()} gives the same font with fixed-advance
 * digits, for numbers that change (coordinates, ping, timers).
 *
 * @author James Chambers (Jimmy)
 * @author Jeremy Adams (elias4444)
 * @author Kevin Glass (kevglass)
 * @author Peter Korzuszek (genail)
 */
public class TrueTypeFont implements Font {
    /**
     * The renderer to use for all GL operations
     */
    private static final SGL GL = Renderer.get();
    private final int size;
    public Texture fontTexture;
    /**
     * Array that holds necessary information about the font characters
     */
    private final IntObject[] charArray = new IntObject[256];
    /**
     * Map of user defined font characters (Character <-> IntObject)
     */
    private final Map customChars = new HashMap();
    /**
     * Boolean flag on whether AntiAliasing is enabled or not
     */
    private final boolean antiAlias;
    /**
     * Font's size
     */
    private int fontSize = 0;
    /**
     * Font's height
     */
    private int fontHeight = 0;
    /**
     * Default font texture width
     */
    private int textureWidth = 512;

    /**
     * Default font texture height
     */
    private int textureHeight = 512;
    /**
     * A reference to Java's AWT Font that we create our font texture from
     */
    private final java.awt.Font font;

    /**
     * The font metrics for our Java AWT font
     */
    private FontMetrics fontMetrics;

    /** Baseline offset from the top of a glyph cell (the AWT ascent at this size). */
    private int ascent;
    /** Distance-field glyphs of this face, created on first use. */
    private DistanceFieldFont distanceField;
    /** {@link #tabular()}: digits advance by {@link #digitAdvance}, centred in it. */
    private boolean tabularDigits;
    private int digitAdvance;
    private TrueTypeFont tabularView;

    /**
     * Constructor for the TrueTypeFont class Pass in the preloaded standard
     * Java TrueType font, and whether you want it to be cached with
     * AntiAliasing applied.
     *
     * @param font            Standard Java AWT font
     * @param antiAlias       Whether to apply AntiAliasing to the cached font
     * @param additionalChars Characters of font that will be used in addition of first 256 (by Unicode).
     * @param size            The size of the font
     */
    public TrueTypeFont(java.awt.Font font, boolean antiAlias, char[] additionalChars, int size) {
        this(checked(font, antiAlias, additionalChars, size));
    }

    /** {@link GLUtils#checkGLContext()} first, as before, then the atlas (CPU only). */
    private static FontAtlas checked(java.awt.Font font, boolean antiAlias, char[] additionalChars, int size) {
        GLUtils.checkGLContext();
        return FontAtlas.build(font, antiAlias, additionalChars, size);
    }

    /**
     * A font from an atlas built ahead ({@link FontAtlas#build}, possibly on another thread): uploads it here, on the
     * render thread. Same font, glyphs and texture as {@code new TrueTypeFont(font, antiAlias, additionalChars, size)}.
     */
    public TrueTypeFont(FontAtlas atlas) {
        GLUtils.checkGLContext();
        this.font = atlas.font;
        this.fontSize = atlas.fontSize;
        this.antiAlias = atlas.antiAlias;
        this.size = atlas.size;
        this.textureWidth = atlas.textureWidth;
        this.textureHeight = atlas.textureHeight;
        this.fontHeight = atlas.fontHeight;
        this.fontMetrics = atlas.fontMetrics;
        this.ascent = atlas.ascent;
        for (int i = 0; i < atlas.glyphs.length; i++) {
            int[] g = atlas.glyphs[i];
            IntObject glyph = new IntObject();
            glyph.width = g[0];
            glyph.actualWidth = g[1];
            glyph.height = g[2];
            glyph.storedX = g[3];
            glyph.storedY = g[4];
            if (i < 256) { // standard characters
                this.charArray[i] = glyph;
            } else { // custom characters
                this.customChars.put(atlas.customChars[i - 256], glyph);
            }
        }

        try {
            this.fontTexture = BufferedImageUtil.getTexture(this.font.toString(), atlas.pixels);
        } catch (IOException var15) {
            System.err.println("Failed to create font.");
            var15.printStackTrace();
        }

        if (this.size == 0) {
            // Text of this font can be drawn magnified, from distance fields: compute the common ones ahead.
            DistanceFieldFont.warm(this.font);
        }
    }

    /**
     * Constructor for the TrueTypeFont class Pass in the preloaded standard
     * Java TrueType font, and whether you want it to be cached with
     * AntiAliasing applied.
     *
     * @param font      Standard Java AWT font
     * @param antiAlias Whether to apply AntiAliasing to the cached font
     */
    public TrueTypeFont(java.awt.Font font, boolean antiAlias, char[] additionalChars) {
        this(font, antiAlias, additionalChars, 0);
    }

    public TrueTypeFont(java.awt.Font font, boolean antiAlias) {
        this(font, antiAlias, null);
    }

    public TrueTypeFont(java.awt.Font font, int size) {
        this(font, true, null, size);
    }

    /** A view of {@code base} sharing its atlas (see {@link #tabular()}). */
    private TrueTypeFont(TrueTypeFont base) {
        this.size = base.size;
        this.fontTexture = base.fontTexture;
        System.arraycopy(base.charArray, 0, this.charArray, 0, base.charArray.length);
        this.customChars.putAll(base.customChars);
        this.antiAlias = base.antiAlias;
        this.fontSize = base.fontSize;
        this.fontHeight = base.fontHeight;
        this.textureWidth = base.textureWidth;
        this.textureHeight = base.textureHeight;
        this.font = base.font;
        this.fontMetrics = base.fontMetrics;
        this.ascent = base.ascent;
    }

    /**
     * This font with tabular digits: every digit 0-9 advances as far as the widest one, centred in that space, so
     * numbers that change (coordinates, ping, ETA, timers) keep the text around them still. Other chars are unchanged.
     * Use the returned font for drawing and {@code getWidth} alike; it shares this font's atlas.
     */
    public TrueTypeFont tabular() {
        if (this.tabularDigits || this.getClass() != TrueTypeFont.class) {
            return this;
        }

        if (this.tabularView == null) {
            TrueTypeFont view = new TrueTypeFont(this);
            view.tabularDigits = true;
            for (char c = '0'; c <= '9'; c++) {
                IntObject digit = this.charArray[c];
                if (digit != null) {
                    view.digitAdvance = Math.max(view.digitAdvance, digit.actualWidth);
                }
            }

            this.tabularView = view;
        }

        return this.tabularView;
    }

    private IntObject glyph(int codePoint) {
        if (codePoint < 256) {
            return this.charArray[codePoint];
        }

        return codePoint <= Character.MAX_VALUE ? (IntObject) this.customChars.get((char) codePoint) : null;
    }

    /** The pen advance of an atlas glyph (fixed for digits in a {@link #tabular()} font). */
    private int advance(IntObject glyph, int codePoint) {
        return this.tabularDigits && codePoint >= '0' && codePoint <= '9' ? this.digitAdvance : glyph.actualWidth;
    }

    /** The glyph's offset from the pen: centres digits of a {@link #tabular()} font in their fixed advance. */
    private int offset(IntObject glyph, int codePoint) {
        return this.tabularDigits && codePoint >= '0' && codePoint <= '9' ? (this.digitAdvance - glyph.actualWidth) / 2 : 0;
    }

    private DistanceFieldFont distanceField() {
        if (this.distanceField == null) {
            this.distanceField = DistanceFieldFont.of(this.font);
        }

        return this.distanceField;
    }

    /**
     * Draw a textured quad
     *
     * @param drawX  The left x position to draw to
     * @param drawY  The top y position to draw to
     * @param drawX2 The right x position to draw to
     * @param drawY2 The bottom y position to draw to
     * @param srcX   The left source x position to draw from
     * @param srcY   The top source y position to draw from
     * @param srcX2  The right source x position to draw from
     * @param srcY2  The bottom source y position to draw from
     */
    private void drawQuad(float drawX, float drawY, float drawX2, float drawY2,
                          float srcX, float srcY, float srcX2, float srcY2) {
        float DrawWidth = drawX2 - drawX;
        float DrawHeight = drawY2 - drawY;
        float TextureSrcX = srcX / textureWidth;
        float TextureSrcY = srcY / textureHeight;
        float SrcWidth = srcX2 - srcX;
        float SrcHeight = srcY2 - srcY;
        float RenderWidth = (SrcWidth / textureWidth);
        float RenderHeight = (SrcHeight / textureHeight);

        GL.glTexCoord2f(TextureSrcX, TextureSrcY);
        GL.glVertex2f(drawX, drawY);
        GL.glTexCoord2f(TextureSrcX, TextureSrcY + RenderHeight);
        GL.glVertex2f(drawX, drawY + DrawHeight);
        GL.glTexCoord2f(TextureSrcX + RenderWidth, TextureSrcY + RenderHeight);
        GL.glVertex2f(drawX + DrawWidth, drawY + DrawHeight);
        GL.glTexCoord2f(TextureSrcX + RenderWidth, TextureSrcY);
        GL.glVertex2f(drawX + DrawWidth, drawY);
    }

    /**
     * Get the width of a given String
     *
     * @param whatchars The characters to get the width of
     * @return The width of the characters
     */
    public int getWidth(String whatchars) {
        int totalwidth = 0;
        for (int i = 0; i < whatchars.length(); ) {
            int codePoint = whatchars.codePointAt(i);
            i += Character.charCount(codePoint);
            IntObject intObject = this.glyph(codePoint);
            if (intObject != null) {
                totalwidth += intObject.width + this.advance(intObject, codePoint) - intObject.actualWidth;
            } else {
                totalwidth += this.distanceField().advance(codePoint, this.font.getSize2D());
            }
        }
        return totalwidth;
    }

    /**
     * Get the font's height
     *
     * @return The height of the font
     */
    public int getHeight() {
        return fontHeight;
    }

    /**
     * Get the height of a String
     *
     * @return The height of a given string
     */
    public int getHeight(String HeightString) {
        return fontHeight;
    }

    /**
     * Get the font's line height
     *
     * @return The line height of the font
     */
    public int getLineHeight() {
        return fontHeight;
    }

    /**
     * Draw a string
     *
     * @param x         The x position to draw the string
     * @param y         The y position to draw the string
     * @param whatchars The string to draw
     * @param color     The color to draw the text
     */
    public void drawString(float x, float y, String whatchars,
                           org.newdawn.slick.Color color) {
        drawString(x, y, whatchars, color, 0, whatchars.length() - 1);
    }

    /**
     * @see Font#drawString(float, float, String, org.newdawn.slick.Color, int, int)
     */
    @Override
    public void drawString(float x, float y, String string, Color color, int startIndex, int endIndex) {
        com.mentalfrostbyte.jello.i18n.CutText.drawn(string);
        color.bind();
        this.fontTexture.bind();
        IntObject intObject = null;
        if (this.size > 0) {
            y -= (float) (this.size / 2 - 1);
            x -= (float) (this.size - 1);
        }

        // Distance-field glyphs for chars outside the atlas, and for all chars of magnified text. Shadow fonts
        // (size > 0, blurred) keep the atlas and only advance over chars outside it.
        boolean scaled = this.size == 0 && DistanceFieldFont.magnifiedText();
        int[] fieldChars = null;
        float[] fieldPens = null;
        int fieldCount = 0;

        GL.glBegin(7);
        int charIdx = 0;

        for (int var11 = 0; var11 < string.length(); ) {
            int codePoint = string.codePointAt(var11);
            intObject = this.glyph(codePoint);
            if (intObject != null && !scaled) {
                if (var11 >= startIndex || var11 <= endIndex) {
                    float left = x + (float) (charIdx + this.offset(intObject, codePoint));
                    this.drawQuad(
                            left,
                            y,
                            left + (float) intObject.width,
                            y + (float) intObject.height,
                            (float) intObject.storedX,
                            (float) intObject.storedY,
                            (float) (intObject.storedX + intObject.width),
                            (float) (intObject.storedY + intObject.height)
                    );
                }

                charIdx += this.advance(intObject, codePoint);
            } else {
                if (this.size == 0) {
                    if (fieldChars == null) {
                        fieldChars = new int[string.length()];
                        fieldPens = new float[string.length()];
                    }

                    fieldChars[fieldCount] = codePoint;
                    fieldPens[fieldCount++] = x + (float) (charIdx + (intObject != null ? this.offset(intObject, codePoint) : 0));
                }

                charIdx += intObject != null ? this.advance(intObject, codePoint) : this.distanceField().advance(codePoint, this.font.getSize2D());
            }

            var11 += Character.charCount(codePoint);
        }

        GL.glEnd();
        if (fieldCount > 0) {
            this.distanceField().draw(fieldChars, fieldPens, fieldCount, y + (float) this.ascent, this.font.getSize2D());
            // The atlas pages were bound behind Slick's texture cache.
            TextureImpl.unbind();
        }
    }

    /**
     * Draw a string
     *
     * @param x      The x position to draw the string
     * @param y      The y position to draw the string
     * @param string The string to draw
     */
    @Override
    public void drawString(float x, float y, String string) {
        this.drawString(x, y, string, Color.white);
    }

    /**
     * This is a special internal class that holds our necessary information for
     * the font characters. This includes width, height, and where the character
     * is stored on the font texture.
     */
    public static class IntObject {
        /**
         * Character's width
         */
        public int width;
        public int actualWidth;
        /**
         * Character's height
         */
        public int height;
        /**
         * Character's stored x position
         */
        public int storedX;
        /**
         * Character's stored y position
         */
        public int storedY;
    }
}
