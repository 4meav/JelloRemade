package com.mentalfrostbyte.jello.atlas.render;

import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.atlas.data.AtlasSettings;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageOutputStream;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.GlyphVector;
import java.awt.font.TextAttribute;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Draws the Atlas as a print or a wallpaper, in Java2D, at any size. Call off the render thread. */
public final class PosterRenderer {
    /** A marked place. */
    public record Pin(String name, int x, int z, int color) {
    }

    /**
     * @param x0      west edge of the area, in blocks
     * @param title   the big line of the title block
     * @param caption the small line under it
     */
    public record Spec(TerrainStore store, String dimension, double x0, double z0, double blocksWide, double blocksHigh,
                       AtlasSettings.Style style, boolean grid, boolean labels, boolean pins, boolean titleBlock,
                       String title, String caption, List<Pin> places) {
    }

    private static final int TILE = 512;
    /** The sheet the overlays are designed on: everything scales with width / this. */
    private static final double DESIGN_WIDTH = 704;

    private static Font light;
    private static Font medium;
    private static Font bold;

    private PosterRenderer() {
    }

    private static synchronized void fonts() {
        if (light == null) {
            light = font("helvetica-neue-light.ttf", Font.PLAIN);
            medium = font("helvetica-neue-medium.ttf", Font.PLAIN);
            bold = font("helvetica-neue-medium.ttf", Font.BOLD);
        }
    }

    private static Font font(String file, int style) {
        try (InputStream in = PosterRenderer.class.getClassLoader().getResourceAsStream("assets/sigma/gui/font/" + file)) {
            if (in != null) {
                return Font.createFont(Font.TRUETYPE_FONT, in);
            }
        } catch (Exception e) {
            Client.logger.warn("Atlas: could not load {}", file, e);
        }
        return new Font(Font.SANS_SERIF, style, 1);
    }

    // ------------------------------------------------------------------------------------------------ colours

    private static int paper(AtlasSettings.Style style) {
        return switch (style) {
            case CLASSIC -> 0xDCE3EC;
            case PAPER -> 0xF2E6C8;
            case BLUEPRINT -> 0x0B2F66;
            case NIGHT -> 0x070B14;
        };
    }

    private static Color ink(AtlasSettings.Style style, int alpha) {
        int rgb = switch (style) {
            case CLASSIC -> 0x26323F;
            case PAPER -> 0x4A3720;
            case BLUEPRINT -> 0xEAF3FF;
            case NIGHT -> 0xF2F6FF;
        };
        return new Color(rgb >> 16 & 0xFF, rgb >> 8 & 0xFF, rgb & 0xFF, alpha);
    }

    private static Color card(AtlasSettings.Style style) {
        return switch (style) {
            case CLASSIC -> new Color(255, 255, 255, 240);
            case PAPER -> new Color(246, 236, 214, 240);
            case BLUEPRINT -> new Color(7, 30, 72, 235);
            case NIGHT -> new Color(10, 14, 24, 230);
        };
    }

    /** Turns surface colours into the style's. Transparent pixels stay transparent. */
    private static void restyle(int[] pixels, int width, AtlasSettings.Style style) {
        if (style == AtlasSettings.Style.CLASSIC || style == AtlasSettings.Style.NIGHT) {
            return;
        }
        int[] source = style == AtlasSettings.Style.BLUEPRINT ? pixels.clone() : pixels;
        for (int i = 0; i < pixels.length; i++) {
            int argb = source[i];
            if (argb >>> 24 == 0) {
                continue;
            }
            float l = luminance(argb);
            boolean water = (argb & 0xFF) > (argb >> 16 & 0xFF) + 40;
            int rgb;
            if (style == AtlasSettings.Style.PAPER) {
                rgb = water ? AtlasRaster.mix(0xC9BD98, 0xE4D7B4, l) : AtlasRaster.mix(0x7A5A34, 0xF5E9C9, Math.min(1, l * 1.35F));
                rgb = AtlasRaster.mix(rgb, argb & 0xFFFFFF, 0.14F);
            } else {
                rgb = water ? 0x0E3A7C : AtlasRaster.mix(0x12448C, 0x2E6FC4, l);
                // drawn lines where the ground changes
                float right = i % width + 1 < width && source[i + 1] >>> 24 != 0 ? luminance(source[i + 1]) : l;
                float down = i + width < source.length && source[i + width] >>> 24 != 0 ? luminance(source[i + width]) : l;
                float edge = Math.abs(l - right) + Math.abs(l - down);
                if (edge > 0.07F) {
                    rgb = AtlasRaster.mix(rgb, 0xDCEBFF, Math.min(0.85F, edge * 4.5F));
                }
            }
            pixels[i] = argb & 0xFF000000 | rgb & 0xFFFFFF;
        }
    }

    private static float luminance(int argb) {
        return (0.299F * (argb >> 16 & 0xFF) + 0.587F * (argb >> 8 & 0xFF) + 0.114F * (argb & 0xFF)) / 255.0F;
    }

    // ------------------------------------------------------------------------------------------------ drawing

    public static BufferedImage render(Spec spec, int width, int height) {
        fonts();
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setColor(new Color(paper(spec.style())));
            g.fillRect(0, 0, width, height);
            map(g, spec, width, height);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            double d = width / DESIGN_WIDTH;
            if (spec.grid()) {
                grid(g, spec, width, height, d);
            }
            places(g, spec, width, d);
            if (spec.titleBlock()) {
                titleBlock(g, spec, height, d);
                scaleCard(g, spec, width, height, d);
            }
        } finally {
            g.dispose();
        }
        return image;
    }

    private static void map(Graphics2D g, Spec spec, int width, int height) {
        double scale = width / spec.blocksWide();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, scale >= 1
                ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR : RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        AtlasRaster.Request request = spec.style() == AtlasSettings.Style.NIGHT
                ? new AtlasRaster.Request(spec.dimension(), AtlasRaster.Mode.LIGHT, 0) : AtlasRaster.Request.surface(spec.dimension());
        int tx0 = (int) Math.floor(spec.x0() / TILE);
        int tx1 = (int) Math.floor((spec.x0() + spec.blocksWide()) / TILE);
        int tz0 = (int) Math.floor(spec.z0() / TILE);
        int tz1 = (int) Math.floor((spec.z0() + spec.blocksHigh()) / TILE);
        for (int tx = tx0; tx <= tx1; tx++) {
            for (int tz = tz0; tz <= tz1; tz++) {
                if (!explored(spec, tx, tz)) {
                    continue;
                }
                int[] pixels = AtlasRaster.blocks(spec.store(), request, tx * TILE, tz * TILE, TILE, TILE);
                restyle(pixels, TILE, spec.style());
                int left = (int) Math.round((tx * TILE - spec.x0()) * scale);
                int right = (int) Math.round(((tx + 1) * TILE - spec.x0()) * scale);
                int top = (int) Math.round((tz * TILE - spec.z0()) * scale);
                int bottom = (int) Math.round(((tz + 1) * TILE - spec.z0()) * scale);
                g.drawImage(AtlasRaster.image(pixels, TILE, TILE), left, top, right, bottom, 0, 0, TILE, TILE, null);
            }
        }
    }

    private static boolean explored(Spec spec, int tx, int tz) {
        for (int cx = tx * TILE >> 4; cx < (tx + 1) * TILE >> 4; cx++) {
            for (int cz = tz * TILE >> 4; cz < (tz + 1) * TILE >> 4; cz++) {
                if (spec.store().has(spec.dimension(), cx, cz)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void grid(Graphics2D g, Spec spec, int width, int height, double d) {
        double scale = width / spec.blocksWide();
        int every = 50;
        for (int step : new int[] {16, 32, 50, 100, 200, 250, 500, 1000, 2000, 5000}) {
            every = step;
            if (step * scale >= width / 16.0) {
                break;
            }
        }
        g.setColor(ink(spec.style(), 80));
        float dash = (float) (4 * d);
        g.setStroke(new BasicStroke((float) Math.max(1, 0.7 * d), BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10,
                new float[] {dash, dash}, 0));
        Font font = light.deriveFont((float) (8.5 * d));
        for (long gx = (long) Math.ceil(spec.x0() / every) * every; gx < spec.x0() + spec.blocksWide(); gx += every) {
            double px = (gx - spec.x0()) * scale;
            g.draw(new Line2D.Double(px, 0, px, height));
            text(g, font, number(gx), px + 3 * d, 11 * d, ink(spec.style(), 190), null);
        }
        for (long gz = (long) Math.ceil(spec.z0() / every) * every; gz < spec.z0() + spec.blocksHigh(); gz += every) {
            double py = (gz - spec.z0()) * scale;
            g.draw(new Line2D.Double(0, py, width, py));
            text(g, font, number(gz), 3 * d, py + 11 * d, ink(spec.style(), 190), null);
        }
    }

    private static String number(long value) {
        return value < 0 ? "−" + -value : Long.toString(value);
    }

    private static void places(Graphics2D g, Spec spec, int width, double d) {
        double scale = width / spec.blocksWide();
        Font font = medium.deriveFont((float) (10 * d)).deriveFont(Map.of(TextAttribute.TRACKING, 0.08F));
        Color halo = new Color(paper(spec.style()));
        for (Pin pin : spec.places()) {
            double x = (pin.x() + 0.5 - spec.x0()) * scale;
            double y = (pin.z() + 0.5 - spec.z0()) * scale;
            if (x < 0 || y < 0 || x > width || y > spec.blocksHigh() * scale) {
                continue;
            }
            if (spec.pins()) {
                g.setColor(new Color(0, 0, 0, 60));
                g.fill(new Ellipse2D.Double(x - 6 * d, y - 5 * d, 12 * d, 12 * d));
                g.setColor(Color.WHITE);
                g.fill(new Ellipse2D.Double(x - 6 * d, y - 6 * d, 12 * d, 12 * d));
                g.setColor(new Color(pin.color() & 0xFFFFFF));
                g.fill(new Ellipse2D.Double(x - 4.2 * d, y - 4.2 * d, 8.4 * d, 8.4 * d));
                g.setColor(Color.WHITE);
                g.fill(new Ellipse2D.Double(x - 1.6 * d, y - 1.6 * d, 3.2 * d, 3.2 * d));
            }
            if (spec.labels()) {
                text(g, font, pin.name().toUpperCase(Locale.ROOT), x + (spec.pins() ? 11 * d : 0), y + 3.6 * d,
                        ink(spec.style(), 255), halo);
            }
        }
    }

    private static void titleBlock(Graphics2D g, Spec spec, int height, double d) {
        Font big = bold.deriveFont((float) (20 * d)).deriveFont(Map.of(TextAttribute.TRACKING, 0.03F));
        Font small = light.deriveFont((float) (11.5 * d));
        String title = spec.title().toUpperCase(Locale.ROOT);
        double w = Math.max(230 * d, Math.max(big.getStringBounds(title, g.getFontRenderContext()).getWidth(),
                small.getStringBounds(spec.caption(), g.getFontRenderContext()).getWidth()) + 32 * d);
        double h = 78 * d;
        double x = 18 * d;
        double y = height - 18 * d - h;
        shadowCard(g, spec.style(), x, y, w, h, d);
        text(g, big, title, x + 16 * d, y + 32 * d, ink(spec.style(), 255), null);
        g.setColor(ink(spec.style(), 90));
        g.setStroke(new BasicStroke((float) Math.max(1, d)));
        g.draw(new Line2D.Double(x + 16 * d, y + 44 * d, x + w - 16 * d, y + 44 * d));
        text(g, small, spec.caption(), x + 16 * d, y + 62 * d, ink(spec.style(), 210), null);
    }

    private static void scaleCard(Graphics2D g, Spec spec, int width, int height, double d) {
        double scale = width / spec.blocksWide();
        int metres = 10;
        for (int step : new int[] {10, 20, 50, 100, 200, 500, 1000, 2000, 5000, 10000}) {
            if (step * scale <= 170 * d) {
                metres = step;
            }
        }
        double bar = metres * scale;
        double w = Math.max(bar, 60 * d) + 76 * d;
        double h = 58 * d;
        double x = width - 18 * d - w;
        double y = height - 18 * d - h;
        shadowCard(g, spec.style(), x, y, w, h, d);
        double left = x + 12 * d;
        double right = left + bar;
        double line = y + 46 * d;
        g.setColor(ink(spec.style(), 255));
        g.setStroke(new BasicStroke((float) Math.max(1, 1.6 * d)));
        g.draw(new Line2D.Double(left, line, right, line));
        g.draw(new Line2D.Double(left, line - 5 * d, left, line));
        g.draw(new Line2D.Double(right, line - 5 * d, right, line));
        Font font = light.deriveFont((float) (10.5 * d));
        String text = metres >= 1000 ? metres / 1000 + " km" : metres + " m";
        double tw = font.getStringBounds(text, g.getFontRenderContext()).getWidth();
        text(g, font, text, right - tw, line - 8 * d, ink(spec.style(), 255), null);
        // north
        double cx = x + w - 30 * d;
        double cy = y + 24 * d;
        g.setStroke(new BasicStroke((float) Math.max(1, d)));
        g.setColor(ink(spec.style(), 90));
        g.draw(new Ellipse2D.Double(cx - 11 * d, cy - 11 * d, 22 * d, 22 * d));
        Path2D arrow = new Path2D.Double();
        arrow.moveTo(cx, cy - 15 * d);
        arrow.lineTo(cx + 6 * d, cy + 6 * d);
        arrow.lineTo(cx, cy + 2 * d);
        arrow.lineTo(cx - 6 * d, cy + 6 * d);
        arrow.closePath();
        g.setColor(ink(spec.style(), 255));
        g.fill(arrow);
        Font n = medium.deriveFont((float) (10 * d));
        double nw = n.getStringBounds("N", g.getFontRenderContext()).getWidth();
        text(g, n, "N", cx - nw / 2, y + 50 * d, ink(spec.style(), 255), null);
    }

    private static void shadowCard(Graphics2D g, AtlasSettings.Style style, double x, double y, double w, double h, double d) {
        for (int i = 4; i >= 1; i--) {
            g.setColor(new Color(0, 0, 0, 12));
            double s = i * 2 * d;
            g.fill(new RoundRectangle2D.Double(x - s / 2, y - s / 2 + 3 * d, w + s, h + s, 20 * d + s, 20 * d + s));
        }
        g.setColor(card(style));
        g.fill(new RoundRectangle2D.Double(x, y, w, h, 20 * d, 20 * d));
    }

    private static void text(Graphics2D g, Font font, String text, double x, double baseline, Color color, Color halo) {
        if (text.isEmpty()) {
            return;
        }
        GlyphVector glyphs = font.createGlyphVector(g.getFontRenderContext(), text);
        if (halo != null) {
            g.setColor(halo);
            g.setStroke(new BasicStroke(font.getSize2D() * 0.28F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(glyphs.getOutline((float) x, (float) baseline));
        }
        g.setColor(color);
        g.drawGlyphVector(glyphs, (float) x, (float) baseline);
    }

    // ------------------------------------------------------------------------------------------------ saving

    /** Writes a PNG, marked 300 dpi when it is meant for print. */
    public static void write(BufferedImage image, Path file, boolean print) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        ImageWriter writer = ImageIO.getImageWritersByFormatName("png").next();
        try (ImageOutputStream out = ImageIO.createImageOutputStream(Files.newOutputStream(file))) {
            writer.setOutput(out);
            IIOMetadata metadata = writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(image), null);
            if (print) {
                String perMetre = "11811"; // 300 dpi
                IIOMetadataNode phys = new IIOMetadataNode("pHYs");
                phys.setAttribute("pixelsPerUnitXAxis", perMetre);
                phys.setAttribute("pixelsPerUnitYAxis", perMetre);
                phys.setAttribute("unitSpecifier", "meter");
                IIOMetadataNode root = new IIOMetadataNode("javax_imageio_png_1.0");
                root.appendChild(phys);
                metadata.mergeTree("javax_imageio_png_1.0", root);
            }
            writer.write(metadata, new IIOImage(image, null, metadata), null);
        } finally {
            writer.dispose();
        }
    }
}
