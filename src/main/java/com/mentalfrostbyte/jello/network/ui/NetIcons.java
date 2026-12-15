package com.mentalfrostbyte.jello.network.ui;

import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.EnumMap;
import java.util.Map;

/**
 * The boards' line icons: their own SVG paths (24 x 24 view box, round caps and joins), rasterised white once at four times
 * the size and tinted as they are drawn. Render thread only.
 */
public enum NetIcons {
    USER_PLUS(1.8F, "M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM19 8v6M22 11h-6"),
    USERS(2.0F, "M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM22 21v-2a4 4 0 0 0-3-3.87"
            + "M16 3.13a4 4 0 0 1 0 7.75"),
    GEAR(1.8F, "M12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0"
            + "-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1"
            + "-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0"
            + "-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0"
            + " 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1"
            + " 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z"),
    SEARCH(2.0F, "M21 21l-4.5-4.5M11 18a7 7 0 1 0 0-14 7 7 0 0 0 0 14z"),
    CHAT(1.8F, "M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z"),
    CROWN(1.8F, "M3 8l4 4 5-7 5 7 4-4-2 11H5z"),
    ARROW(1.8F, "M12 3l7 18-7-4-7 4z"),
    LOGIN(1.9F, "M15 3h4a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-4M10 17l5-5-5-5M15 12H3"),
    PIN(2.0F, "M12 21s-7-6.2-7-11a7 7 0 0 1 14 0c0 4.8-7 11-7 11zM12 12a2 2 0 1 0 0-4 2 2 0 0 0 0 4z"),
    PLAY(0.0F, "M7 4.5v15l13-7.5z"),
    BACK(2.0F, "M15 6l-6 6 6 6"),
    CLOSE(2.0F, "M6 6l12 12M18 6L6 18"),
    FOLDER(1.9F, "M3 6a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"),
    BLOCK(2.0F, "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM5.6 5.6l12.8 12.8"),
    FLAG(2.0F, "M4 22V4M4 4h13l-2 4 2 4H4"),
    SEND(1.8F, "M22 2L11 13M22 2l-7 20-4-9-9-4z"),
    CHECK(2.0F, "M20 6L9 17l-5-5"),
    /** The "J" of the Jello badge, drawn in a 16 x 16 box. */
    J(1.8F, 16, "M9.6 3.8v5.2a2.6 2.6 0 0 1-5.2 0");

    private static final int SIZE = 96;
    private static final Map<NetIcons, Ui6Texture> CACHE = new EnumMap<>(NetIcons.class);

    private final float stroke;
    private final int box;
    private final String path;

    NetIcons(float stroke, String path) {
        this(stroke, 24, path);
    }

    NetIcons(float stroke, int box, String path) {
        this.stroke = stroke;
        this.box = box;
        this.path = path;
    }

    /** Draws the icon into a {@code size} x {@code size} box at {@code x, y}. */
    public void draw(Ui6Canvas canvas, float x, float y, float size, int color) {
        canvas.image(CACHE.computeIfAbsent(this, NetIcons::raster), x, y, size, size, 0.0F, Ui6Canvas.Fit.CONTAIN, color);
    }

    /** Draws it turned clockwise by {@code degrees} about its centre (the party direction arrows). */
    public void drawRotated(Ui6Canvas canvas, float x, float y, float size, int color, float degrees) {
        int step = Math.floorMod(Math.round(degrees / ROTATION_STEP), ROTATIONS);
        Ui6Texture texture = ROTATED.computeIfAbsent(this.ordinal() * ROTATIONS + step,
                key -> raster(this, step * ROTATION_STEP));
        canvas.image(texture, x, y, size, size, 0.0F, Ui6Canvas.Fit.CONTAIN, color);
    }

    private static final int ROTATION_STEP = 6;
    private static final int ROTATIONS = 360 / ROTATION_STEP;
    private static final Map<Integer, Ui6Texture> ROTATED = new java.util.HashMap<>();

    private static Ui6Texture raster(NetIcons icon) {
        return raster(icon, 0);
    }

    private static Ui6Texture raster(NetIcons icon, int degrees) {
        BufferedImage image = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setColor(Color.WHITE);
        g.rotate(Math.toRadians(degrees), SIZE / 2.0, SIZE / 2.0);
        double scale = SIZE / (double) icon.box;
        g.scale(scale, scale);
        Path2D.Double path = SvgPath.parse(icon.path);
        if (icon.stroke <= 0.0F) {
            g.fill(path);
        } else {
            g.setStroke(new BasicStroke(icon.stroke, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(path);
        }

        g.dispose();
        return Ui6Texture.of("jello-network-icon-" + icon.name() + "-" + degrees, image);
    }
}
