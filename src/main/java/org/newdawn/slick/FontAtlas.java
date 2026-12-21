package org.newdawn.slick;

import com.mentalfrostbyte.jello.util.system.network.ImageUtil;
import org.newdawn.slick.util.BufferedImageUtil;

import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

/**
 * The CPU half of a {@link TrueTypeFont}: the glyph boxes and the atlas pixels exactly as GL is given them. Building
 * one draws with AWT only and makes no GL call, so it may run on any thread; {@link TrueTypeFont#TrueTypeFont(FontAtlas)}
 * then uploads it on the render thread. The code is {@code TrueTypeFont.createSet} as it was, split from the upload.
 */
public final class FontAtlas {
    final java.awt.Font font;
    final boolean antiAlias;
    final int size;
    final int fontSize;
    int textureWidth = 512;
    int textureHeight = 512;
    int fontHeight;
    int ascent;
    FontMetrics fontMetrics;
    /** Per glyph (the 256 standard ones, then {@link #customChars}): width, actualWidth, height, storedX, storedY. */
    final int[][] glyphs;
    final char[] customChars;
    /** The atlas converted for upload; null when building it failed (then the font has no texture, as before). */
    BufferedImageUtil.Prepared pixels;

    private FontAtlas(java.awt.Font font, boolean antiAlias, char[] additionalChars, int size) {
        this.font = font;
        this.fontSize = font.getSize();
        this.antiAlias = antiAlias;
        this.size = size;
        if (size > 0) {
            this.textureWidth = 1024;
            this.textureHeight = 1024;
        }
        this.customChars = additionalChars != null ? additionalChars : new char[0];
        this.glyphs = new int[256 + this.customChars.length][];
    }

    /** Builds the atlas of {@code font} as {@code new TrueTypeFont(font, antiAlias, additionalChars, size)} would. */
    public static FontAtlas build(java.awt.Font font, boolean antiAlias, char[] additionalChars, int size) {
        FontAtlas atlas = new FontAtlas(font, antiAlias, additionalChars, size);
        atlas.createSet(additionalChars);
        return atlas;
    }

    private void createSet(char[] customCharsArray) {
        // If there are custom chars then I expand the font texture twice
        if (customCharsArray != null && customCharsArray.length > 0) {
            this.textureWidth *= 2;
        }

        BufferedImage bufferedImage = this.getFontImage('\u0000');
        if (bufferedImage.getHeight() > 60) {
            this.textureWidth *= 2;
            this.textureHeight *= 2;
        }

        BufferedImage imgTemp = new BufferedImage(this.textureWidth, this.textureHeight, 2);
        Graphics2D g2d = (Graphics2D) imgTemp.getGraphics();
        g2d.setColor(new java.awt.Color(255, 255, 255, 1));
        g2d.fillRect(0, 0, this.textureWidth, this.textureHeight);
        int rowHeight = 0;
        int positionX = 0;
        int positionY = 0;
        int customCharsLength = customCharsArray != null ? customCharsArray.length : 0;

        for (int i = 0; i < 256 + customCharsLength; i++) {
            // get 0-255 characters and then custom characters
            char ch = i < 256 ? (char) i : customCharsArray[i - 256];
            BufferedImage var13 = this.getFontImage(ch);
            int width = var13.getWidth();
            int height = var13.getHeight();
            int actualWidth = this.size > 0 ? this.charWidth(ch) : width;

            if (positionX + width >= this.textureWidth) {
                positionX = 0;
                positionY += rowHeight;
                rowHeight = 0;
            }

            if (height > this.fontHeight) {
                this.fontHeight = height;
            }

            if (height > rowHeight) {
                rowHeight = height + 1;
            }

            // Draw it here
            g2d.drawImage(var13, positionX, positionY, null);
            this.glyphs[i] = new int[]{width, actualWidth, height, positionX, positionY};
            positionX += width + 1;
        }

        this.ascent = this.fontMetrics != null ? this.fontMetrics.getAscent() : this.fontSize;
        this.pixels = BufferedImageUtil.prepare(imgTemp);
    }

    /** A standard Java2D image of one character (was {@code TrueTypeFont.getFontImage}). */
    private BufferedImage getFontImage(char of) {
        BufferedImage bufferedImage = new BufferedImage(1, 1, 2);
        Graphics2D g2d = (Graphics2D) bufferedImage.getGraphics();
        if (this.antiAlias) {
            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        }

        g2d.setFont(this.font);
        this.fontMetrics = g2d.getFontMetrics();
        int charWidth = this.fontMetrics.charWidth(of);
        if (charWidth <= 0) {
            charWidth = 1;
        }

        int charHeight = this.fontMetrics.getHeight();
        if (charHeight <= 0) {
            charHeight = this.fontSize;
        }

        BufferedImage bufferedImage2 = new BufferedImage(charWidth + this.size * 2, charHeight + this.size * 2, 2);
        Graphics2D g2d2 = (Graphics2D) bufferedImage2.getGraphics();
        if (this.antiAlias) {
            g2d2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        }

        g2d2.setFont(this.font);
        g2d2.setColor(java.awt.Color.WHITE);
        g2d2.drawString(String.valueOf(of), this.size, this.size + this.fontMetrics.getAscent());
        return this.size <= 0 ? bufferedImage2 : ImageUtil.applyGaussianBlur(bufferedImage2, this.size);
    }

    /** The advance of one character (was {@code TrueTypeFont.method23949}). */
    private int charWidth(char var1) {
        BufferedImage bufferedImage = new BufferedImage(1, 1, 2);
        Graphics2D g2d = (Graphics2D) bufferedImage.getGraphics();
        if (this.antiAlias) {
            g2d.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        }

        g2d.setFont(this.font);
        this.fontMetrics = g2d.getFontMetrics();
        int charWidth = this.fontMetrics.charWidth(var1);
        if (charWidth <= 0) {
            charWidth = 1;
        }

        return charWidth;
    }
}
