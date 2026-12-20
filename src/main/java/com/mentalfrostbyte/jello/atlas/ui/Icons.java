package com.mentalfrostbyte.jello.atlas.ui;

import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import org.jspecify.annotations.Nullable;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Atlas boards' line icons, map pins and player heads, drawn with Java2D at the exact pixel size asked for and
 * cached as textures. The drawings are the boards' own SVG elements.
 */
public final class Icons {
    private static final Map<String, String> ICONS = new java.util.HashMap<>();
    private static final Map<String, String> GLYPHS = new java.util.HashMap<>();
    private static final Pattern ELEMENT = Pattern.compile("<(path|circle|rect|ellipse)\\s([^>]*?)/?>");
    private static final Pattern ATTRIBUTE = Pattern.compile("([a-z][a-z-]*)=\"([^\"]*)\"");
    private static final Pattern TOKEN = Pattern.compile("[MmLlHhVvCcSsQqAaZz]|[+-]?(?:\\d*\\.\\d+|\\d+\\.?)(?:[eE][+-]?\\d+)?");
    private static final int MAX_CACHE = 400;
    private static final LinkedHashMap<String, Ui6Texture> CACHE = new LinkedHashMap<>(64, 0.75F, true);

    static {
        icon("search", "<circle cx=\"11\" cy=\"11\" r=\"6.5\"></circle><path d=\"M20 20l-4.2-4.2\"></path>");
        icon("plus", "<path d=\"M12 5v14M5 12h14\"></path>");
        icon("minus", "<path d=\"M5 12h14\"></path>");
        icon("locate", "<circle cx=\"12\" cy=\"12\" r=\"3.2\"></circle><circle cx=\"12\" cy=\"12\" r=\"7.5\"></circle><path d=\"M12 2v2.5M12 19.5V22M2 12h2.5M19.5 12H22\"></path>");
        icon("layers", "<path d=\"M12 3 3 8l9 5 9-5z\"></path><path d=\"M3 12.5l9 5 9-5\"></path><path d=\"M3 17l9 5 9-5\"></path>");
        icon("list", "<path d=\"M5 7h14M5 12h14M5 17h14\"></path>");
        icon("clock", "<circle cx=\"12\" cy=\"12\" r=\"8.5\"></circle><path d=\"M12 7.5V12l3 2\"></path>");
        icon("pinline", "<path d=\"M12 21s-6.5-6-6.5-11a6.5 6.5 0 0 1 13 0c0 5-6.5 11-6.5 11z\"></path><circle cx=\"12\" cy=\"10\" r=\"2.2\"></circle>");
        icon("play", "<path d=\"M8 5.5v13l10-6.5z\" fill=\"currentColor\"></path>");
        icon("pause", "<rect x=\"7\" y=\"6\" width=\"3.4\" height=\"12\" rx=\"1\" fill=\"currentColor\"></rect><rect x=\"13.6\" y=\"6\" width=\"3.4\" height=\"12\" rx=\"1\" fill=\"currentColor\"></rect>");
        icon("stop", "<rect x=\"6.5\" y=\"6.5\" width=\"11\" height=\"11\" rx=\"2\" fill=\"currentColor\"></rect>");
        icon("more", "<circle cx=\"6\" cy=\"12\" r=\"1.3\" fill=\"currentColor\"></circle><circle cx=\"12\" cy=\"12\" r=\"1.3\" fill=\"currentColor\"></circle><circle cx=\"18\" cy=\"12\" r=\"1.3\" fill=\"currentColor\"></circle>");
        icon("copy", "<rect x=\"8.5\" y=\"8.5\" width=\"11\" height=\"11\" rx=\"2\"></rect><path d=\"M15.5 8.5V6.5a2 2 0 0 0-2-2h-7a2 2 0 0 0-2 2v7a2 2 0 0 0 2 2h2\"></path>");
        icon("share", "<path d=\"M12 15V4M8 8l4-4 4 4\"></path><path d=\"M5 13v5a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-5\"></path>");
        icon("camera", "<path d=\"M4 8.5A1.5 1.5 0 0 1 5.5 7H8l1.4-2h5.2L16 7h2.5A1.5 1.5 0 0 1 20 8.5v9a1.5 1.5 0 0 1-1.5 1.5h-13A1.5 1.5 0 0 1 4 17.5z\"></path><circle cx=\"12\" cy=\"13\" r=\"3.3\"></circle>");
        icon("grid", "<path d=\"M4 9h16M4 15h16M9 4v16M15 4v16\"></path>");
        icon("sun", "<circle cx=\"12\" cy=\"12\" r=\"4\"></circle><path d=\"M12 3v2M12 19v2M3 12h2M19 12h2M5.6 5.6 7 7M17 17l1.4 1.4M5.6 18.4 7 17M17 7l1.4-1.4\"></path>");
        icon("cube", "<path d=\"M12 3 4 7.5v9L12 21l8-4.5v-9z\"></path><path d=\"M4 7.5 12 12l8-4.5M12 12v9\"></path>");
        icon("sprout", "<path d=\"M12 21v-9\"></path><path d=\"M12 12.5c0-4.3-2.7-6.8-7.5-6.8 0 4.7 2.7 6.8 7.5 6.8z\"></path><path d=\"M12 15.5c0-3.4 2.3-5.5 7-5.5 0 3.8-2.4 5.5-7 5.5z\"></path>");
        icon("square", "<rect x=\"4.5\" y=\"4.5\" width=\"15\" height=\"15\" rx=\"2.5\"></rect>");
        icon("chev", "<path d=\"M9 6l6 6-6 6\"></path>");
        icon("chevleft", "<path d=\"M15 6l-6 6 6 6\"></path>");
        icon("close", "<path d=\"M6 6l12 12M18 6 6 18\"></path>");
        icon("check", "<path d=\"M5 12.5l4.5 4.5L19 7.5\"></path>");
        icon("server", "<rect x=\"4\" y=\"4\" width=\"16\" height=\"7\" rx=\"1.5\"></rect><rect x=\"4\" y=\"13\" width=\"16\" height=\"7\" rx=\"1.5\"></rect><path d=\"M8 7.5h.01M8 16.5h.01\"></path>");
        icon("disk", "<ellipse cx=\"12\" cy=\"6.5\" rx=\"7\" ry=\"3\"></ellipse><path d=\"M5 6.5v11c0 1.7 3.1 3 7 3s7-1.3 7-3v-11\"></path><path d=\"M5 12c0 1.7 3.1 3 7 3s7-1.3 7-3\"></path>");
        icon("users", "<circle cx=\"9\" cy=\"9\" r=\"3.2\"></circle><path d=\"M3.5 19c.4-3 2.6-4.8 5.5-4.8s5.1 1.8 5.5 4.8\"></path><circle cx=\"17\" cy=\"9.5\" r=\"2.5\"></circle><path d=\"M16.5 14.4c2.4 0 4 1.4 4.5 4\"></path>");
        icon("folder", "<path d=\"M3.5 7.5A1.5 1.5 0 0 1 5 6h4l2 2.2h8A1.5 1.5 0 0 1 20.5 9.7v7.8A1.5 1.5 0 0 1 19 19H5a1.5 1.5 0 0 1-1.5-1.5z\"></path>");
        icon("route", "<circle cx=\"6\" cy=\"18\" r=\"2.2\"></circle><circle cx=\"18\" cy=\"6\" r=\"2.2\"></circle><path d=\"M8.2 18H15a3 3 0 0 0 0-6H9a3 3 0 0 1 0-6h6.8\"></path>");
        icon("skull", "<path d=\"M12 3.5a7.5 7.5 0 0 0-7.5 7.5c0 2.5 1.2 4.1 3 5.1V20h3v-2h3v2h3v-3.9c1.8-1 3-2.6 3-5.1A7.5 7.5 0 0 0 12 3.5z\"></path><circle cx=\"9.3\" cy=\"11.5\" r=\"1.4\" fill=\"currentColor\"></circle><circle cx=\"14.7\" cy=\"11.5\" r=\"1.4\" fill=\"currentColor\"></circle>");
        icon("portal", "<ellipse cx=\"12\" cy=\"12\" rx=\"5.2\" ry=\"8.5\"></ellipse><ellipse cx=\"12\" cy=\"12\" rx=\"2\" ry=\"4.6\"></ellipse>");
        icon("power", "<path d=\"M12 3.5v8\"></path><path d=\"M6.6 6.8a7.6 7.6 0 1 0 10.8 0\"></path>");
        icon("home", "<path d=\"M4 11 12 4l8 7\"></path><path d=\"M6 10v9h12v-9\"></path><path d=\"M10 19v-5h4v5\"></path>");
        icon("star", "<path d=\"m12 3.5 2.6 5.4 5.9.8-4.3 4.2 1 5.9L12 17l-5.2 2.8 1-5.9-4.3-4.2 5.9-.8z\"></path>");
        icon("flag", "<path d=\"M6 21V4\"></path><path d=\"M6 5h11l-2.5 4 2.5 4H6\"></path>");
        icon("pin", "<circle cx=\"12\" cy=\"12\" r=\"4.5\"></circle>");
        icon("target", "<circle cx=\"12\" cy=\"12\" r=\"8\"></circle><circle cx=\"12\" cy=\"12\" r=\"3\"></circle>");
        icon("mapfold", "<path d=\"M3.5 6.5 9 4l6 2.5L20.5 4v13.5L15 20l-6-2.5L3.5 20z\"></path><path d=\"M9 4v13.5M15 6.5V20\"></path>");
        icon("ping", "<circle cx=\"12\" cy=\"12\" r=\"2.2\" fill=\"currentColor\"></circle><circle cx=\"12\" cy=\"12\" r=\"6\"></circle><circle cx=\"12\" cy=\"12\" r=\"9.5\"></circle>");
        icon("arrow", "<path d=\"M5 12h14M13 6l6 6-6 6\"></path>");
        icon("download", "<path d=\"M12 4v11M7.5 10.5 12 15l4.5-4.5\"></path><path d=\"M5 19.5h14\"></path>");
        icon("walk", "<circle cx=\"13.5\" cy=\"4.5\" r=\"1.8\"></circle><path d=\"M10 21l2.2-6.5L9.5 12l1.5-4.5 3 2 3 1.5M11 7.5 8 9v3.5M12.2 14.5 15 16.5V21\"></path>");
        icon("drag", "<circle cx=\"9\" cy=\"7\" r=\"1.2\" fill=\"currentColor\"></circle><circle cx=\"15\" cy=\"7\" r=\"1.2\" fill=\"currentColor\"></circle><circle cx=\"9\" cy=\"12\" r=\"1.2\" fill=\"currentColor\"></circle><circle cx=\"15\" cy=\"12\" r=\"1.2\" fill=\"currentColor\"></circle><circle cx=\"9\" cy=\"17\" r=\"1.2\" fill=\"currentColor\"></circle><circle cx=\"15\" cy=\"17\" r=\"1.2\" fill=\"currentColor\"></circle>");
        icon("eye", "<path d=\"M2.5 12S6 5.5 12 5.5 21.5 12 21.5 12 18 18.5 12 18.5 2.5 12 2.5 12z\"></path><circle cx=\"12\" cy=\"12\" r=\"2.8\"></circle>");
        icon("ping.danger", "<path d=\"M12 7.5v6\"></path><circle cx=\"12\" cy=\"17\" r=\"1.3\" fill=\"currentColor\"></circle>");
        icon("ping.loot", "<path d=\"M7.5 5.5h9l3 4L12 19 4.5 9.5z\"></path><path d=\"M4.5 9.5h15\"></path>");
        icon("ping.omw", "<path d=\"M6 7l5 5-5 5M13 7l5 5-5 5\"></path>");
        icon("bolt", "<path d=\"M13 3 5 13.5h6L10 21l8-10.5h-6z\"></path>");
        icon("down", "<path d=\"M6 9l6 6 6-6\"></path>");
        icon("alert", "<path d=\"M12 4l9 16H3z\"></path><path d=\"M12 10v4M12 17h.01\"></path>");
        icon("tower", "<path d=\"M6 21V8l-2-2V3h3v2h3V3h4v2h3V3h3v3l-2 2v13z\"></path><path d=\"M10 21v-5h4v5\"></path>");

        // the white glyphs inside map pins, keyed by waypoint icon name
        GLYPHS.put("home", "<path d=\"M12 3 2.5 11.5h2.8V20h5v-5.5h3.4V20h5v-8.5h2.8z\" fill=\"#fff\"></path>");
        GLYPHS.put("star", "<path d=\"m12 2.8 2.7 5.6 6.1.9-4.4 4.3 1 6.1L12 16.8l-5.4 2.9 1-6.1-4.4-4.3 6.1-.9z\" fill=\"#fff\"></path>");
        GLYPHS.put("flag", "<path d=\"M6 3v18\" stroke=\"#fff\" stroke-width=\"2.6\"></path><path d=\"M6 4h12l-3 4.5 3 4.5H6z\" fill=\"#fff\"></path>");
        GLYPHS.put("pin", "<circle cx=\"12\" cy=\"12\" r=\"5.2\" fill=\"#fff\"></circle>");
        GLYPHS.put("death", "<path d=\"M12 3a8 8 0 0 0-8 8c0 2.6 1.2 4.4 3 5.5V20h3v-2h4v2h3v-3.5c1.8-1.1 3-2.9 3-5.5a8 8 0 0 0-8-8z\" fill=\"#fff\"></path><circle cx=\"9\" cy=\"11.5\" r=\"2\" fill=\"currentColor\"></circle><circle cx=\"15\" cy=\"11.5\" r=\"2\" fill=\"currentColor\"></circle>");
        GLYPHS.put("portal", "<ellipse cx=\"12\" cy=\"12\" rx=\"5\" ry=\"8.2\" fill=\"none\" stroke=\"#fff\" stroke-width=\"3.2\"></ellipse>");
        GLYPHS.put("stash", "<path d=\"M4 9l2-4h12l2 4v10H4z\" fill=\"#fff\"></path><path d=\"M4 10h16\" stroke=\"currentColor\" stroke-width=\"2\"></path>");
    }

    private Icons() {
    }

    private static void icon(String name, String svg) {
        ICONS.put(name, svg);
    }

    private static Ui6Texture cached(String key, java.util.function.Supplier<BufferedImage> draw) {
        Ui6Texture texture = CACHE.get(key);
        if (texture == null) {
            texture = Ui6Texture.of("atlas icon", draw.get());
            CACHE.put(key, texture);
            if (CACHE.size() > MAX_CACHE) {
                Map.Entry<String, Ui6Texture> eldest = CACHE.entrySet().iterator().next();
                CACHE.remove(eldest.getKey());
                eldest.getValue().release();
            }
        }
        return texture;
    }

    /** The line icon {@code name}, {@code px} pixels square, in {@code argb}. */
    public static Ui6Texture line(String name, int px, int argb, float stroke) {
        return cached("i:" + name + ":" + px + ":" + argb + ":" + stroke, () -> lineImage(name, px, argb, stroke));
    }

    public static BufferedImage lineImage(String name, int px, int argb, float stroke) {
        BufferedImage image = new BufferedImage(px, px, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = smooth(image);
        g.scale(px / 24.0, px / 24.0);
        draw(g, ICONS.getOrDefault(name, ICONS.get("pin")), new Color(argb, true), null, stroke);
        g.dispose();
        return image;
    }

    /** Pin picture size in pin units: the 30×38 teardrop plus room for its shadow. */
    public static final float PIN_W = 42;
    public static final float PIN_H = 50;
    /** Where the pin's tip sits in the picture, in pin units. */
    public static final float PIN_TIP_X = 21;
    public static final float PIN_TIP_Y = 43;

    /** A teardrop map pin with its glyph and shadow, {@code PIN_W × PIN_H} units at {@code scale} pixels a unit. */
    public static Ui6Texture pin(String glyph, int argb, float scale) {
        int key = Math.round(scale * 64);
        return cached("p:" + glyph + ":" + argb + ":" + key, () -> pinImage(glyph, argb, key / 64.0F));
    }

    public static BufferedImage pinImage(String glyph, int argb, float scale) {
        int w = Math.max(1, Math.round(PIN_W * scale));
        int h = Math.max(1, Math.round(PIN_H * scale));
        Path2D drop = path("M15 37C15 37 3 24.5 3 14.5a12 12 0 1 1 24 0C27 24.5 15 37 15 37z");
        BufferedImage shadow = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D s = smooth(shadow);
        s.scale(scale, scale);
        s.translate(PIN_TIP_X - 15, PIN_TIP_Y - 37 + 3);
        s.setColor(new Color(0, 0, 0, 90));
        s.fill(drop);
        s.dispose();
        BufferedImage image = blur(shadow, Math.max(1, Math.round(2.5F * scale)));
        Graphics2D g = smooth(image);
        g.scale(scale, scale);
        g.translate(PIN_TIP_X - 15, PIN_TIP_Y - 37);
        g.setColor(new Color(argb, true));
        g.fill(drop);
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(2.4F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(drop);
        g.translate(15, 14.5);
        g.scale(0.52, 0.52);
        g.translate(-12, -12);
        draw(g, GLYPHS.getOrDefault(glyph, GLYPHS.get("pin")), new Color(argb, true), null, 1.9F);
        g.dispose();
        return image;
    }

    /** The dark pin with a dashed edge of something predicted: 30.7 units across, with room for its shadow. */
    public static Ui6Texture dashedPin(String icon, float scale, boolean round) {
        int key = Math.round(scale * 64);
        return cached("d:" + icon + ":" + key + ":" + round, () -> dashedPinImage(icon, key / 64.0F, round));
    }

    private static BufferedImage dashedPinImage(String icon, float scale, boolean round) {
        float side = 30.7F;
        float room = 5;
        float inner = side - 1.4F;
        int px = Math.max(1, Math.round((side + room * 2) * scale));
        Shape body = round ? new Ellipse2D.Float(0, 0, side, side) : new RoundRectangle2D.Float(0, 0, side, side, 10.6F, 10.6F);
        Shape edge = round ? new Ellipse2D.Float(0.7F, 0.7F, inner, inner) : new RoundRectangle2D.Float(0.7F, 0.7F, inner, inner, 9.2F, 9.2F);
        BufferedImage shadow = new BufferedImage(px, px, BufferedImage.TYPE_INT_ARGB);
        Graphics2D s = smooth(shadow);
        s.scale(scale, scale);
        s.translate(room, room + 1.5);
        s.setColor(new Color(0, 0, 0, 80));
        s.fill(body);
        s.dispose();
        BufferedImage image = blur(shadow, Math.max(1, Math.round(2.2F * scale)));
        Graphics2D g = smooth(image);
        g.scale(scale, scale);
        g.translate(room, room);
        g.setColor(new Color(30, 38, 54, 200));
        g.fill(body);
        float length = round ? (float) Math.PI * inner : 4 * inner - (8 - 2 * (float) Math.PI) * 4.6F;
        float period = length / 18;
        g.setColor(new Color(255, 255, 255, 242));
        g.setStroke(new BasicStroke(1.4F, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1, new float[] {period * 0.6F, period * 0.4F}, 0));
        g.draw(edge);
        g.translate(side / 2 - 7.35F, side / 2 - 7.35F);
        g.scale(14.7 / 24, 14.7 / 24);
        draw(g, ICONS.get(icon), Color.WHITE, null, 2);
        g.dispose();
        return image;
    }

    /** The width of a {@link #swatch}, in board pixels. */
    public static final float SWATCH_W = 17.3F;

    /** A 12 units high colour sample for the map's key; a predicted one has stripes and a dashed edge. */
    public static Ui6Texture swatch(int rgb, boolean predicted, float scale, boolean round) {
        int key = Math.round(scale * 64);
        return cached("s:" + rgb + ":" + predicted + ":" + key + ":" + round, () -> swatchImage(rgb, predicted, key / 64.0F, round));
    }

    private static BufferedImage swatchImage(int rgb, boolean predicted, float scale, boolean round) {
        float w = SWATCH_W;
        float h = 12;
        float arc = round ? 6.6F : 2.6F;
        BufferedImage image = new BufferedImage(Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale)), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = smooth(image);
        g.scale(scale, scale);
        g.setColor(new Color(rgb));
        g.fill(new RoundRectangle2D.Float(0, 0, w, h, arc, arc));
        if (predicted) {
            g.setComposite(AlphaComposite.SrcAtop);
            g.setColor(new Color(255, 255, 255, 107));
            g.setStroke(new BasicStroke(1.35F, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER));
            for (float at = -h; at < w; at += 6.6F) {
                g.draw(new java.awt.geom.Line2D.Float(at, h, at + h, 0));
            }
            g.setComposite(AlphaComposite.SrcOver);
            g.setColor(new Color(255, 255, 255, 242));
            g.setStroke(new BasicStroke(1, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1, new float[] {2.4F, 1.7F}, 0));
            g.draw(new RoundRectangle2D.Float(0.5F, 0.5F, w - 1, h - 1, arc - 0.7F, arc - 0.7F));
        }
        g.dispose();
        return image;
    }

    /** A player's head: a rounded square with a coloured border, {@code px} pixels. */
    public static Ui6Texture head(@Nullable BufferedImage face, int border, int px, String id) {
        // the face is in the key: a placeholder gives way to the real skin when it arrives
        return cached("h:" + id + ":" + System.identityHashCode(face) + ":" + border + ":" + px, () -> headImage(face, border, px));
    }

    public static BufferedImage headImage(@Nullable BufferedImage face, int border, int px) {
        BufferedImage image = new BufferedImage(px, px, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = smooth(image);
        float b = px * 2.0F / 32.0F;
        float r = px * 7.0F / 32.0F;
        g.setColor(new Color(border, true));
        g.fill(new RoundRectangle2D.Float(0, 0, px, px, r * 2, r * 2));
        g.setClip(new RoundRectangle2D.Float(b, b, px - 2 * b, px - 2 * b, (r - b) * 2, (r - b) * 2));
        g.setClip(null);
        BufferedImage inner = new BufferedImage(px, px, BufferedImage.TYPE_INT_ARGB);
        Graphics2D gi = smooth(inner);
        gi.fill(new RoundRectangle2D.Float(b, b, px - 2 * b, px - 2 * b, (r - b) * 2, (r - b) * 2));
        gi.setComposite(AlphaComposite.SrcIn);
        gi.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        if (face == null) {
            gi.setColor(new Color(0xFFD7A06E, true));
            gi.fillRect(0, 0, px, px);
        } else {
            gi.drawImage(face, Math.round(b), Math.round(b), Math.round(px - 2 * b), Math.round(px - 2 * b), null);
        }
        gi.dispose();
        g.drawImage(inner, 0, 0, null);
        g.dispose();
        return image;
    }

    private static Graphics2D smooth(BufferedImage image) {
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        return g;
    }

    /** A box blur of {@code radius} pixels, twice over, for soft shadows. */
    public static BufferedImage blur(BufferedImage source, int radius) {
        int size = radius * 2 + 1;
        float[] line = new float[size];
        java.util.Arrays.fill(line, 1.0F / size);
        ConvolveOp across = new ConvolveOp(new Kernel(size, 1, line), ConvolveOp.EDGE_ZERO_FILL, null);
        ConvolveOp down = new ConvolveOp(new Kernel(1, size, line), ConvolveOp.EDGE_ZERO_FILL, null);
        BufferedImage pad = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = pad.createGraphics();
        g.drawImage(source, 0, 0, null);
        g.dispose();
        BufferedImage once = down.filter(across.filter(pad, null), null);
        BufferedImage out = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D o = out.createGraphics();
        o.drawImage(once, 0, 0, null);
        o.dispose();
        return out;
    }

    // ------------------------------------------------------------------------------------------------ SVG

    /**
     * Draws the elements of an SVG fragment: stroked in {@code color} unless an element says otherwise;
     * {@code currentColor} is {@code color}.
     */
    public static void draw(Graphics2D g, String svg, Color color, @Nullable Color fill, float stroke) {
        Matcher element = ELEMENT.matcher(svg);
        while (element.find()) {
            Map<String, String> attributes = new java.util.HashMap<>();
            Matcher attribute = ATTRIBUTE.matcher(element.group(2));
            while (attribute.find()) {
                attributes.put(attribute.group(1), attribute.group(2));
            }
            Shape shape = switch (element.group(1)) {
                case "path" -> path(attributes.get("d"));
                case "circle" -> {
                    float r = number(attributes, "r");
                    yield new Ellipse2D.Float(number(attributes, "cx") - r, number(attributes, "cy") - r, r * 2, r * 2);
                }
                case "ellipse" -> {
                    float rx = number(attributes, "rx");
                    float ry = number(attributes, "ry");
                    yield new Ellipse2D.Float(number(attributes, "cx") - rx, number(attributes, "cy") - ry, rx * 2, ry * 2);
                }
                default -> {
                    float r = attributes.containsKey("rx") ? number(attributes, "rx") : 0;
                    yield new RoundRectangle2D.Float(number(attributes, "x"), number(attributes, "y"),
                            number(attributes, "width"), number(attributes, "height"), r * 2, r * 2);
                }
            };
            Color fillColor = paint(attributes.get("fill"), color, fill);
            if (fillColor != null) {
                g.setColor(fillColor);
                g.fill(shape);
            }
            boolean filled = attributes.containsKey("fill") && !"none".equals(attributes.get("fill"));
            Color strokeColor = paint(attributes.get("stroke"), color, filled ? null : color);
            if (strokeColor != null) {
                float width = attributes.containsKey("stroke-width") ? number(attributes, "stroke-width") : stroke;
                g.setColor(strokeColor);
                g.setStroke(new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                g.draw(shape);
            }
        }
    }

    private static @Nullable Color paint(@Nullable String value, Color current, @Nullable Color fallback) {
        if (value == null) {
            return fallback;
        }
        return switch (value) {
            case "none" -> null;
            case "currentColor" -> current;
            case "#fff" -> Color.WHITE;
            default -> Color.decode(value);
        };
    }

    private static float number(Map<String, String> attributes, String name) {
        String value = attributes.get(name);
        return value == null ? 0 : Float.parseFloat(value);
    }

    /** An SVG path's {@code d}. */
    public static Path2D path(String d) {
        List<String> tokens = new ArrayList<>();
        Matcher matcher = TOKEN.matcher(d);
        while (matcher.find()) {
            tokens.add(matcher.group());
        }
        Path2D.Double out = new Path2D.Double();
        int i = 0;
        char command = 'M';
        double x = 0;
        double y = 0;
        double startX = 0;
        double startY = 0;
        double controlX = 0;
        double controlY = 0;
        while (i < tokens.size()) {
            String token = tokens.get(i);
            if (Character.isLetter(token.charAt(0))) {
                command = token.charAt(0);
                i++;
                if (command == 'Z' || command == 'z') {
                    out.closePath();
                    x = startX;
                    y = startY;
                    continue;
                }
            }
            boolean relative = Character.isLowerCase(command);
            double ox = relative ? x : 0;
            double oy = relative ? y : 0;
            switch (Character.toUpperCase(command)) {
                case 'M' -> {
                    x = ox + value(tokens, i++);
                    y = oy + value(tokens, i++);
                    startX = x;
                    startY = y;
                    out.moveTo(x, y);
                    command = relative ? 'l' : 'L';
                    controlX = x;
                    controlY = y;
                    continue;
                }
                case 'L' -> {
                    x = ox + value(tokens, i++);
                    y = oy + value(tokens, i++);
                    out.lineTo(x, y);
                }
                case 'H' -> {
                    x = ox + value(tokens, i++);
                    out.lineTo(x, y);
                }
                case 'V' -> {
                    y = oy + value(tokens, i++);
                    out.lineTo(x, y);
                }
                case 'C' -> {
                    double x1 = ox + value(tokens, i++);
                    double y1 = oy + value(tokens, i++);
                    double x2 = ox + value(tokens, i++);
                    double y2 = oy + value(tokens, i++);
                    x = ox + value(tokens, i++);
                    y = oy + value(tokens, i++);
                    out.curveTo(x1, y1, x2, y2, x, y);
                    controlX = x2;
                    controlY = y2;
                    continue;
                }
                case 'S' -> {
                    double x1 = 2 * x - controlX;
                    double y1 = 2 * y - controlY;
                    double x2 = ox + value(tokens, i++);
                    double y2 = oy + value(tokens, i++);
                    x = ox + value(tokens, i++);
                    y = oy + value(tokens, i++);
                    out.curveTo(x1, y1, x2, y2, x, y);
                    controlX = x2;
                    controlY = y2;
                    continue;
                }
                case 'Q' -> {
                    double x1 = ox + value(tokens, i++);
                    double y1 = oy + value(tokens, i++);
                    x = ox + value(tokens, i++);
                    y = oy + value(tokens, i++);
                    out.quadTo(x1, y1, x, y);
                }
                case 'A' -> {
                    double rx = value(tokens, i++);
                    double ry = value(tokens, i++);
                    double rotation = value(tokens, i++);
                    boolean large = value(tokens, i++) != 0;
                    boolean sweep = value(tokens, i++) != 0;
                    double endX = ox + value(tokens, i++);
                    double endY = oy + value(tokens, i++);
                    arc(out, x, y, endX, endY, rx, ry, Math.toRadians(rotation), large, sweep);
                    x = endX;
                    y = endY;
                }
                default -> i++;
            }
            controlX = x;
            controlY = y;
        }
        return out;
    }

    private static double value(List<String> tokens, int i) {
        return i < tokens.size() ? Double.parseDouble(tokens.get(i)) : 0;
    }

    /** The SVG elliptical arc as cubic Béziers (SVG implementation notes, F.6). */
    private static void arc(Path2D out, double x1, double y1, double x2, double y2, double rx, double ry, double phi,
                            boolean large, boolean sweep) {
        if (rx == 0 || ry == 0) {
            out.lineTo(x2, y2);
            return;
        }
        rx = Math.abs(rx);
        ry = Math.abs(ry);
        double cos = Math.cos(phi);
        double sin = Math.sin(phi);
        double dx = (x1 - x2) / 2;
        double dy = (y1 - y2) / 2;
        double px = cos * dx + sin * dy;
        double py = -sin * dx + cos * dy;
        double lambda = px * px / (rx * rx) + py * py / (ry * ry);
        if (lambda > 1) {
            rx *= Math.sqrt(lambda);
            ry *= Math.sqrt(lambda);
        }
        double num = rx * rx * ry * ry - rx * rx * py * py - ry * ry * px * px;
        double den = rx * rx * py * py + ry * ry * px * px;
        double k = (large == sweep ? -1 : 1) * Math.sqrt(Math.max(0, num / den));
        double cxp = k * rx * py / ry;
        double cyp = -k * ry * px / rx;
        double cx = cos * cxp - sin * cyp + (x1 + x2) / 2;
        double cy = sin * cxp + cos * cyp + (y1 + y2) / 2;
        double start = Math.atan2((py - cyp) / ry, (px - cxp) / rx);
        double end = Math.atan2((-py - cyp) / ry, (-px - cxp) / rx);
        double span = end - start;
        if (!sweep && span > 0) {
            span -= 2 * Math.PI;
        } else if (sweep && span < 0) {
            span += 2 * Math.PI;
        }
        int parts = Math.max(1, (int) Math.ceil(Math.abs(span) / (Math.PI / 2)));
        double step = span / parts;
        double alpha = 4.0 / 3.0 * Math.tan(step / 4);
        for (int i = 0; i < parts; i++) {
            double a = start + i * step;
            double b = a + step;
            double ax = cx + rx * Math.cos(a) * cos - ry * Math.sin(a) * sin;
            double ay = cy + rx * Math.cos(a) * sin + ry * Math.sin(a) * cos;
            double bx = cx + rx * Math.cos(b) * cos - ry * Math.sin(b) * sin;
            double by = cy + rx * Math.cos(b) * sin + ry * Math.sin(b) * cos;
            double adx = -rx * Math.sin(a) * cos - ry * Math.cos(a) * sin;
            double ady = -rx * Math.sin(a) * sin + ry * Math.cos(a) * cos;
            double bdx = -rx * Math.sin(b) * cos - ry * Math.cos(b) * sin;
            double bdy = -rx * Math.sin(b) * sin + ry * Math.cos(b) * cos;
            out.curveTo(ax + alpha * adx, ay + alpha * ady, bx - alpha * bdx, by - alpha * bdy, bx, by);
        }
    }
}
