package org.newdawn.slick;

import com.mentalfrostbyte.jello.util.system.network.ImageUtil;
import org.junit.jupiter.api.Test;
import org.newdawn.slick.opengl.ImageIOImageData;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.color.ColorSpace;
import java.awt.image.BufferedImage;
import java.awt.image.ColorModel;
import java.awt.image.ComponentColorModel;
import java.awt.image.DataBuffer;
import java.awt.image.DataBufferByte;
import java.awt.image.Raster;
import java.awt.image.WritableRaster;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Hashtable;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * b5-perf-startup: font atlases are now built by {@link FontAtlas} (possibly on another thread) and
 * {@link ImageIOImageData} no longer blanks a fresh raster. This rebuilds each startup font with the code as it was
 * (copied below from {@code TrueTypeFont.createSet} and {@code ImageIOImageData.imageToByteBuffer}) and checks the
 * glyph boxes and every byte uploaded are the same.
 */
class FontAtlasTest {
    private static final String FONTS = "assets/sigma/gui/font/";

    @Test
    void everyStartupFontBuildsTheSameAtlas() throws Exception {
        String[] files = {"regular.ttf", "helvetica-neue-light.ttf", "helvetica-neue-medium.ttf"};
        float[] sizes = {12, 14, 15, 16, 17, 18, 20, 22, 24, 25, 28, 36, 40, 50};
        for (String file : files) {
            for (float size : sizes) {
                java.awt.Font font = load(file).deriveFont(0, size);
                check(font, true, null, 0);
            }
            // getFont2: blurred glyphs (the two such startup fonts, and one more size)
            for (float size : new float[]{18, 20, 25}) {
                check(load(file).deriveFont(0, size), true, null, (int) size);
            }
        }
        // the fallback font, without antialiasing, and extra characters
        check(new java.awt.Font(java.awt.Font.SANS_SERIF, java.awt.Font.PLAIN, 16), false, null, 0);
        check(load("regular.ttf").deriveFont(0, 20f), true, "\u20ac\u2026\u00e9\u4e2d".toCharArray(), 0);
    }

    @Test
    void imagesConvertToTheSameBytes() throws Exception {
        List<BufferedImage> images = new ArrayList<>();
        for (String png : new String[]{"jello/logo_large.png", "jello/shadow_corner.png", "alt/img.png",
                "music/play.png"}) {
            try (InputStream in = getClass().getClassLoader().getResourceAsStream("assets/sigma/gui/" + png)) {
                assertNotNull(in, png);
                images.add(ImageIO.read(in));
            }
        }
        BufferedImage rgb = new BufferedImage(37, 21, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < rgb.getWidth(); x++) {
            for (int y = 0; y < rgb.getHeight(); y++) {
                rgb.setRGB(x, y, (x * 7) << 16 | (y * 11) << 8 | (x * y) & 0xFF);
            }
        }
        images.add(rgb);
        BufferedImage argb = new BufferedImage(33, 65, BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < argb.getWidth(); x++) {
            for (int y = 0; y < argb.getHeight(); y++) {
                argb.setRGB(x, y, (x * 8 & 0xFF) << 24 | (y * 4) << 16 | 0x80 << 8 | x * 3);
            }
        }
        images.add(argb);

        for (BufferedImage image : images) {
            for (boolean flipped : new boolean[]{false, true}) {
                for (boolean forceAlpha : new boolean[]{false, true}) {
                    for (int[] transparent : new int[][]{null, {0, 0, 0}}) {
                        if (transparent != null && !forceAlpha && !image.getColorModel().hasAlpha()) {
                            continue; // the colour key works on 4-byte pixels only, as it always has
                        }
                        ByteBuffer now = new ImageIOImageData().imageToByteBuffer(image, flipped, forceAlpha, transparent);
                        byte[] before = OldImageData.imageToBytes(image, flipped, forceAlpha, transparent);
                        assertArrayEquals(before, bytes(now), "image " + image + " flipped " + flipped);
                    }
                }
            }
        }
    }

    private static void check(java.awt.Font font, boolean antiAlias, char[] extra, int size) {
        String what = font + " antiAlias " + antiAlias + " size " + size;
        FontAtlas atlas = FontAtlas.build(font, antiAlias, extra, size);
        OldAtlas old = new OldAtlas(font, antiAlias, size);
        old.createSet(extra);
        assertEquals(old.textureWidth, atlas.textureWidth, what);
        assertEquals(old.textureHeight, atlas.textureHeight, what);
        assertEquals(old.fontHeight, atlas.fontHeight, what);
        assertEquals(old.ascent, atlas.ascent, what);
        assertEquals(old.glyphs.size(), atlas.glyphs.length, what);
        for (int i = 0; i < atlas.glyphs.length; i++) {
            assertArrayEquals(old.glyphs.get(i), atlas.glyphs[i], what + " glyph " + i);
        }
        assertArrayEquals(old.bytes, bytes(atlas.pixels.pixels()), what + " atlas bytes");
    }

    private static byte[] bytes(ByteBuffer buffer) {
        ByteBuffer copy = buffer.duplicate();
        byte[] out = new byte[copy.remaining()];
        copy.get(out);
        return out;
    }

    private static java.awt.Font load(String file) throws Exception {
        try (InputStream in = FontAtlasTest.class.getClassLoader().getResourceAsStream(FONTS + file)) {
            assertNotNull(in, file);
            return java.awt.Font.createFont(0, in);
        }
    }

    /** {@code TrueTypeFont.createSet} and its helpers before b5-perf-startup, minus the GL upload. */
    private static final class OldAtlas {
        final java.awt.Font font;
        final boolean antiAlias;
        final int size;
        final int fontSize;
        int textureWidth = 512;
        int textureHeight = 512;
        int fontHeight;
        int ascent;
        FontMetrics fontMetrics;
        final List<int[]> glyphs = new ArrayList<>();
        byte[] bytes;

        OldAtlas(java.awt.Font font, boolean antiAlias, int size) {
            this.font = font;
            this.fontSize = font.getSize();
            this.antiAlias = antiAlias;
            this.size = size;
            if (size > 0) {
                this.textureWidth = 1024;
                this.textureHeight = 1024;
            }
        }

        void createSet(char[] customCharsArray) {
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
                char ch = i < 256 ? (char) i : customCharsArray[i - 256];
                BufferedImage var13 = this.getFontImage(ch);
                int[] o = new int[5];
                o[0] = var13.getWidth();
                o[2] = var13.getHeight();
                o[1] = this.size > 0 ? this.method23949(ch) : o[0];
                if (positionX + o[0] >= this.textureWidth) {
                    positionX = 0;
                    positionY += rowHeight;
                    rowHeight = 0;
                }
                o[3] = positionX;
                o[4] = positionY;
                if (o[2] > this.fontHeight) {
                    this.fontHeight = o[2];
                }
                if (o[2] > rowHeight) {
                    rowHeight = o[2] + 1;
                }
                g2d.drawImage(var13, positionX, positionY, null);
                positionX += o[0] + 1;
                this.glyphs.add(o);
            }
            this.ascent = this.fontMetrics != null ? this.fontMetrics.getAscent() : this.fontSize;
            this.bytes = OldImageData.imageToBytes(imgTemp, false, false, null);
        }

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

        private int method23949(char var1) {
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

    /** {@code ImageIOImageData.imageToByteBuffer} before b5-perf-startup (with the transparent-black fill). */
    private static final class OldImageData {
        private static final ColorModel ALPHA = new ComponentColorModel(ColorSpace.getInstance(ColorSpace.CS_sRGB),
                new int[]{8, 8, 8, 8}, true, false, ComponentColorModel.TRANSLUCENT, DataBuffer.TYPE_BYTE);
        private static final ColorModel OPAQUE = new ComponentColorModel(ColorSpace.getInstance(ColorSpace.CS_sRGB),
                new int[]{8, 8, 8, 0}, false, false, ComponentColorModel.OPAQUE, DataBuffer.TYPE_BYTE);

        static byte[] imageToBytes(BufferedImage image, boolean flipped, boolean forceAlpha, int[] transparent) {
            WritableRaster raster;
            BufferedImage texImage;
            int texWidth = 2;
            int texHeight = 2;
            while (texWidth < image.getWidth()) {
                texWidth *= 2;
            }
            while (texHeight < image.getHeight()) {
                texHeight *= 2;
            }
            int width = image.getWidth();
            int height = image.getHeight();
            boolean useAlpha = image.getColorModel().hasAlpha() || forceAlpha;
            if (useAlpha) {
                raster = Raster.createInterleavedRaster(DataBuffer.TYPE_BYTE, texWidth, texHeight, 4, null);
                texImage = new BufferedImage(ALPHA, raster, false, new Hashtable<>());
            } else {
                raster = Raster.createInterleavedRaster(DataBuffer.TYPE_BYTE, texWidth, texHeight, 3, null);
                texImage = new BufferedImage(OPAQUE, raster, false, new Hashtable<>());
            }
            Graphics2D g = (Graphics2D) texImage.getGraphics();
            if (useAlpha) {
                g.setColor(new Color(0f, 0f, 0f, 0f));
                g.fillRect(0, 0, texWidth, texHeight);
            }
            if (flipped) {
                g.scale(1, -1);
                g.drawImage(image, 0, -height, null);
            } else {
                g.drawImage(image, 0, 0, null);
            }
            if (height < texHeight - 1) {
                copyArea(texImage, 0, 0, width, 1, 0, texHeight - 1);
                copyArea(texImage, 0, height - 1, width, 1, 0, 1);
            }
            if (width < texWidth - 1) {
                copyArea(texImage, 0, 0, 1, height, texWidth - 1, 0);
                copyArea(texImage, width - 1, 0, 1, height, 1, 0);
            }
            byte[] data = ((DataBufferByte) texImage.getRaster().getDataBuffer()).getData();
            if (transparent != null) {
                for (int i = 0; i < data.length; i += 4) {
                    boolean match = true;
                    for (int c = 0; c < 3; c++) {
                        int value = data[i + c] < 0 ? 256 + data[i + c] : data[i + c];
                        if (value != transparent[c]) {
                            match = false;
                        }
                    }
                    if (match) {
                        data[i + 3] = 0;
                    }
                }
            }
            g.dispose();
            return data.clone();
        }

        private static void copyArea(BufferedImage image, int x, int y, int width, int height, int dx, int dy) {
            Graphics2D g = (Graphics2D) image.getGraphics();
            g.drawImage(image.getSubimage(x, y, width, height), x + dx, y + dy, null);
        }
    }
}
