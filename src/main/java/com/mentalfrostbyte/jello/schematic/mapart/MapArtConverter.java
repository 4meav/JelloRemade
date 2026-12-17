package com.mentalfrostbyte.jello.schematic.mapart;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

/** Turns a picture into one colour of a palette per map pixel. Plain Java: no game classes. */
public final class MapArtConverter {
    public enum Crop {
        /** The middle of the picture, in the shape of the maps. */
        MIDDLE,
        /** All of the picture, with nothing built around it. */
        WHOLE,
        /** All of the picture, stretched to the maps' shape. */
        STRETCHED
    }

    private MapArtConverter() {
    }

    /** The picture at {@code width} × {@code height} pixels, cut or placed as {@code crop} says; uncovered pixels are clear. */
    public static BufferedImage fit(BufferedImage source, int width, int height, Crop crop) {
        int sx = 0;
        int sy = 0;
        int sw = source.getWidth();
        int sh = source.getHeight();
        int dx = 0;
        int dy = 0;
        int dw = width;
        int dh = height;
        if (crop == Crop.MIDDLE) {
            if ((long) sw * height > (long) sh * width) {
                sw = Math.max(1, (int) Math.round((double) sh * width / height));
                sx = (source.getWidth() - sw) / 2;
            } else {
                sh = Math.max(1, (int) Math.round((double) sw * height / width));
                sy = (source.getHeight() - sh) / 2;
            }
        } else if (crop == Crop.WHOLE) {
            double scale = Math.min((double) width / sw, (double) height / sh);
            dw = Math.max(1, (int) Math.round(sw * scale));
            dh = Math.max(1, (int) Math.round(sh * scale));
            dx = (width - dw) / 2;
            dy = (height - dh) / 2;
        }
        // Halve while more than twice the size wanted, so that a large photo is averaged and not sampled.
        BufferedImage cut = draw(source, sx, sy, sw, sh, sw, sh);
        while (cut.getWidth() >= dw * 2 && cut.getHeight() >= dh * 2) {
            cut = draw(cut, 0, 0, cut.getWidth(), cut.getHeight(), cut.getWidth() / 2, cut.getHeight() / 2);
        }
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(cut, dx, dy, dw, dh, null);
        g.dispose();
        return out;
    }

    private static BufferedImage draw(BufferedImage source, int sx, int sy, int sw, int sh, int width, int height) {
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(source, 0, 0, width, height, sx, sy, sx + sw, sy + sh, null);
        g.dispose();
        return out;
    }

    /**
     * The palette index of every pixel, row by row; -1 where the picture is see-through. With {@code dither} the
     * difference left by a choice is shared among the pixels still to come (Floyd and Steinberg).
     *
     * @param colours the palette as RGB
     */
    public static int[] convert(BufferedImage picture, int[] colours, boolean dither) {
        int width = picture.getWidth();
        int height = picture.getHeight();
        int[] out = new int[width * height];
        float[][] error = new float[3][width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = y * width + x;
                int argb = picture.getRGB(x, y);
                if ((argb >>> 24) < 128) {
                    out[i] = -1;
                    continue;
                }
                float r = clamp((argb >> 16 & 0xFF) + error[0][i]);
                float g = clamp((argb >> 8 & 0xFF) + error[1][i]);
                float b = clamp((argb & 0xFF) + error[2][i]);
                int best = nearest(colours, r, g, b);
                out[i] = best;
                if (dither) {
                    float[] left = {r - (colours[best] >> 16 & 0xFF), g - (colours[best] >> 8 & 0xFF), b - (colours[best] & 0xFF)};
                    for (int c = 0; c < 3; c++) {
                        if (x + 1 < width) {
                            error[c][i + 1] += left[c] * 7.0F / 16.0F;
                        }
                        if (y + 1 < height) {
                            if (x > 0) {
                                error[c][i + width - 1] += left[c] * 3.0F / 16.0F;
                            }
                            error[c][i + width] += left[c] * 5.0F / 16.0F;
                            if (x + 1 < width) {
                                error[c][i + width + 1] += left[c] / 16.0F;
                            }
                        }
                    }
                }
            }
        }
        return out;
    }

    private static float clamp(float value) {
        return Math.max(0.0F, Math.min(255.0F, value));
    }

    /** The closest colour, weighted the way the eye tells colours apart (the "redmean" distance). */
    private static int nearest(int[] colours, float r, float g, float b) {
        int best = 0;
        float bestDistance = Float.MAX_VALUE;
        for (int i = 0; i < colours.length; i++) {
            float dr = r - (colours[i] >> 16 & 0xFF);
            float dg = g - (colours[i] >> 8 & 0xFF);
            float db = b - (colours[i] & 0xFF);
            float mean = (r + (colours[i] >> 16 & 0xFF)) / 2.0F;
            float distance = (2.0F + mean / 256.0F) * dr * dr + 4.0F * dg * dg + (2.0F + (255.0F - mean) / 256.0F) * db * db;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = i;
            }
        }
        return best;
    }
}
