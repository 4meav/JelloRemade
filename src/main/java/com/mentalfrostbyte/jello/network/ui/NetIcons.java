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
    J(1.8F, 16, "M9.6 3.8v5.2a2.6 2.6 0 0 1-5.2 0"),
    /** Orbit: a planet with a ring, the main menu button's icon as a line. */
    ORBIT(1.7F, "M7 12a5 5 0 1 0 10 0a5 5 0 1 0-10 0zM21.87 8.41L21.93 8.95L21.74 9.57L21.32 10.25L20.67 10.97L19.8 11.72"
            + "L18.74 12.47L17.52 13.22L16.15 13.93L14.69 14.59L13.16 15.19L11.61 15.72L10.06 16.15L8.56 16.48L7.14 16.7"
            + "L5.85 16.8L4.7 16.78L3.74 16.65L2.98 16.4L2.44 16.05L2.13 15.59L2.07 15.05L2.26 14.43L2.68 13.75L3.33 13.03"
            + "L4.2 12.28L5.26 11.53M16.86 7.3L18.15 7.2L19.3 7.22L20.26 7.35L21.02 7.6L21.56 7.95L21.87 8.41"
            + "M4.6 4.6h.01"),
    SHIRT(1.8F, "M20.4 3.5L16 2a4 4 0 0 1-8 0L3.6 3.5a2 2 0 0 0-1.3 2.2l.6 3.5a1 1 0 0 0 1 .8H6v10a2 2 0 0 0 2 2h8a2 2 0 0 0"
            + " 2-2V10h2.2a1 1 0 0 0 1-.8l.6-3.5a2 2 0 0 0-1.3-2.2z"),
    SPARKLE(1.8F, "M10 3l1.8 5.2L17 10l-5.2 1.8L10 17l-1.8-5.2L3 10l5.2-1.8zM18.5 14.5l.9 2.1 2.1.9-2.1.9-.9 2.1-.9-2.1"
            + "-2.1-.9 2.1-.9z"),
    SHIELD(1.8F, "M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"),
    KEY(1.8F, "M21 2l-2 2M11.4 11.6a5.5 5.5 0 1 1-7.8 7.8 5.5 5.5 0 0 1 7.8-7.8zM11.4 11.6L15.5 7.5M15.5 7.5l3 3L22 7l-3-3"
            + "M15.5 7.5L19 4"),
    MAP(1.8F, "M1 6v16l7-4 8 4 7-4V2l-7 4-8-4zM8 2v16M16 6v16"),
    SERVER(1.8F, "M4 3h16a2 2 0 0 1 2 2v4a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2zM4 13h16a2 2 0 0 1 2 2v4a2 2 0 0 1"
            + "-2 2H4a2 2 0 0 1-2-2v-4a2 2 0 0 1 2-2zM6 7h.01M6 17h.01"),
    EYE_OFF(1.8F, "M9.9 4.2A9.1 9.1 0 0 1 12 4c7 0 10 8 10 8a18.5 18.5 0 0 1-2.2 3.2M6.6 6.6A18 18 0 0 0 2 12s3 8 10 8a9.7"
            + " 9.7 0 0 0 5.4-1.6M14.1 14.1a3 3 0 1 1-4.2-4.2M2 2l20 20"),
    LOGOUT(1.9F, "M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4M16 17l5-5-5-5M21 12H9"),
    CLOUD(1.8F, "M17.5 19H9a7 7 0 1 1 6.7-9h1.8a4.5 4.5 0 1 1 0 9z"),
    NAV(0.0F, "M12 3l7 17-7-4-7 4z"),
    FILM(1.8F, "M5.5 5h13A2.5 2.5 0 0 1 21 7.5v9a2.5 2.5 0 0 1-2.5 2.5h-13A2.5 2.5 0 0 1 3 16.5v-9A2.5 2.5 0 0 1 5.5 5zM10.4 9.6v4.8l4-2.4z"),
    PLUG(1.8F, "M4 9h4a2.4 2.4 0 1 1 4 0h5v5a2.4 2.4 0 1 1 0 4v3H4z"),
    NEXT(0.0F, "M5 5l10 7-10 7zM17 5h2.6v14H17z"),
    MUSIC(1.8F, "M9 18V6l11-2v12M9 18a2.4 2.4 0 1 1-4.8 0 2.4 2.4 0 0 1 4.8 0zM20 16a2.4 2.4 0 1 1-4.8 0 2.4 2.4 0 0 1 4.8 0z"),
    HOME(1.8F, "M3 10l9-7 9 7v10a2 2 0 0 1-2 2h-4v-7H9v7H5a2 2 0 0 1-2-2z"),
    CHAT(1.8F, "M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z"),
    USER(1.8F, "M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2M12 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8z"),
    DOWNLOAD(1.9F, "M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4M7 10l5 5 5-5M12 15V3"),
    ARROW_RIGHT(1.9F, "M5 12h14M12 5l7 7-7 7"),
    PLUS(2.0F, "M12 5v14M5 12h14"),
    EYE(1.8F, "M2 12s3-7 10-7 10 7 10 7-3 7-10 7S2 12 2 12zM12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6z"),
    LOCK(1.9F, "M5 11h14a2 2 0 0 1 2 2v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-7a2 2 0 0 1 2-2zM7 11V7a5 5 0 0 1 10 0v4"),
    ALERT(1.9F, "M10.3 3.9L1.8 18a2 2 0 0 0 1.7 3h17a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0zM12 9v4M12 17h.01"),
    EXTERNAL(1.9F, "M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6M15 3h6v6M10 14L21 3"),
    // Orbit › Pings (b5-orbit)
    KEYBOARD(1.8F, "M4 6h16a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2zM6.5 10h.01M10 10h.01M14 10h.01"
            + "M17.5 10h.01M8 14h8"),
    TARGET(1.8F, "M12 19a7 7 0 1 0 0-14 7 7 0 0 0 0 14zM12 15a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM12 2v3M12 19v3M2 12h3M19 12h3"),
    PING(1.8F, "M12 13.6a1.6 1.6 0 1 0 0-3.2 1.6 1.6 0 0 0 0 3.2zM12 17a5 5 0 1 0 0-10 5 5 0 0 0 0 10zM12 21a9 9 0 1 0 0-18"
            + " 9 9 0 0 0 0 18z"),
    MOVE(2.0F, "M5 9l-3 3 3 3M9 5l3-3 3 3M15 19l-3 3-3-3M19 9l3 3-3 3"),
    VOLUME(1.8F, "M11 5L6 9H2v6h4l5 4zM15.5 8.5a5 5 0 0 1 0 7M19 5a10 10 0 0 1 0 14"),
    PALETTE(1.8F, "M12 22a10 10 0 1 1 10-10c0 2.8-2.2 4-4 4h-2.5a2 2 0 0 0-1.5 3.3A1.7 1.7 0 0 1 12 22zM7.5 11h.01M10 7h.01"
            + "M15 7h.01M17.5 11h.01"),
    RESIZE(1.9F, "M15 3h6v6M9 21H3v-6M21 3l-7 7M3 21l7-7"),
    CLOUD_OFF(1.8F, "M22.6 17.3A4.5 4.5 0 0 0 17.5 10h-1.8A7 7 0 0 0 9.2 4.6M5 5.3A7 7 0 0 0 9 19h8.5c.6 0 1.2-.1 1.7-.3"
            + "M2 2l20 20");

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
