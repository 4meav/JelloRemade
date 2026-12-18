package com.mentalfrostbyte.jello.atlas.hud.gfx;

import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Texture;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointIcons;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The mockups' line icons (the SVG paths of the boards, 24 x 24 view box, round caps, 2.2 stroke), rasterised with
 * Java2D at the exact physical size they are drawn at, so they stay crisp at any GUI scale.
 */
public final class AtlasIcons {
    private static final float STROKE = 2.2F;
    private static final int MAX_CACHED = 64;
    private static final Map<String, Ui6Texture> CACHE = new LinkedHashMap<>(32, 0.75F, true);
    private static final Map<String, Glyph> GLYPHS = new HashMap<>();

    /** Stroked paths, filled dots and ellipses of one icon. */
    private record Glyph(List<String> paths, List<float[]> dots, List<float[]> rings) {
    }

    static {
        glyph("home", List.of("M4 11 12 4l8 7", "M6 10v9h12v-9", "M10 19v-5h4v5"), List.of(), List.of());
        glyph("flag", List.of("M6 21V4", "M6 5h11l-2.5 4 2.5 4H6"), List.of(), List.of());
        glyph("pin", List.of(), List.of(), List.of(new float[]{12, 12, 4.5F, 4.5F}));
        glyph("star", List.of("m12 2.8 2.7 5.6 6.1.9-4.4 4.3 1 6.1L12 16.8l-5.4 2.9 1-6.1-4.4-4.3 6.1-.9z"), List.of(), List.of());
        glyph("death", List.of("M12 3a8 8 0 0 0-8 8c0 2.6 1.2 4.4 3 5.5V20h3v-2h4v2h3v-3.5c1.8-1.1 3-2.9 3-5.5a8 8 0 0 0-8-8z"),
                List.of(new float[]{9.3F, 11.5F, 1.4F}, new float[]{14.7F, 11.5F, 1.4F}), List.of());
        glyph("portal", List.of(), List.of(), List.of(new float[]{12, 12, 5.2F, 8.5F}, new float[]{12, 12, 2.0F, 4.6F}));
        glyph("stash", List.of("M12 3 4 7.5v9L12 21l8-4.5v-9z", "M4 7.5 12 12l8-4.5M12 12v9"), List.of(), List.of());
        glyph("return", List.of("M9 10 4 15l5 5", "M20 4v7a4 4 0 0 1-4 4H4"), List.of(), List.of());
        // Orbit pings (board 11): Go here, Danger, Loot, On my way, Help, Look
        glyph("ping.go", List.of("M12 20.5C12 20.5 6.2 15.3 6.2 10.3A5.8 5.8 0 0 1 17.8 10.3C17.8 15.3 12 20.5 12 20.5z"),
                List.of(), List.of(new float[]{12, 10.3F, 2.1F, 2.1F}));
        glyph("ping.danger", List.of("M12 6.5v7.5"), List.of(new float[]{12, 17.8F, 1.45F}), List.of());
        glyph("ping.loot", List.of("M7.5 5.5h9l3 3.8-7.5 9.2-7.5-9.2z", "M4.5 9.3h15", "M9.6 9.3 12 18.5l2.4-9.2"), List.of(),
                List.of());
        glyph("ping.omw", List.of("M6.5 7l5 5-5 5", "M12.5 7l5 5-5 5"), List.of(), List.of());
        glyph("ping.help", List.of("M12 6v12", "M6 12h12"), List.of(), List.of());
        glyph("ping.check", List.of("M5.5 12.5 10 17l8.5-9.5"), List.of(), List.of());
        glyph("ping.look", List.of("M2.8 12C5.2 7.9 8.4 6 12 6C15.6 6 18.8 7.9 21.2 12C18.8 16.1 15.6 18 12 18C8.4 18 5.2 16.1 2.8 12z"),
                List.of(), List.of(new float[]{12, 12, 2.9F, 2.9F}));
    }

    private AtlasIcons() {
    }

    private static void glyph(String name, List<String> paths, List<float[]> dots, List<float[]> rings) {
        GLYPHS.put(name, new Glyph(paths, dots, rings));
    }

    /** The icon name of a waypoint: death and portal waypoints keep their own glyph whatever their icon. */
    public static String of(Waypoint waypoint) {
        if (waypoint.type() == Waypoint.Type.DEATH) {
            return "death";
        }
        if (waypoint.type() == Waypoint.Type.PORTAL) {
            return "portal";
        }
        return of(waypoint.icon());
    }

    public static String of(String waypointIcon) {
        return switch (waypointIcon) {
            case WaypointIcons.HOME -> "home";
            case WaypointIcons.FLAG -> "flag";
            case WaypointIcons.STAR -> "star";
            case WaypointIcons.DEATH -> "death";
            case WaypointIcons.PORTAL -> "portal";
            case WaypointIcons.STASH -> "stash";
            default -> "pin";
        };
    }

    /** Draws the icon centred on (cx, cy), {@code size} units square, in {@code tint}. {@code pixels}: physical px per unit. */
    public static void draw(Ui6Canvas canvas, float pixels, String name, float cx, float cy, float size, int tint) {
        int px = Math.max(8, Math.round(size * pixels));
        Ui6Texture texture = texture(name, px);
        if (texture == null) {
            return;
        }
        // one spare pixel each side, so the edge samples of the image shader stay transparent
        float drawn = (px + 2) / pixels;
        canvas.image(texture, cx - drawn / 2.0F, cy - drawn / 2.0F, drawn, drawn, 0.0F, Ui6Canvas.Fit.STRETCH, tint);
    }

    private static Ui6Texture texture(String name, int px) {
        String key = name + "@" + px;
        Ui6Texture cached = CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        Glyph glyph = GLYPHS.get(name);
        if (glyph == null) {
            return null;
        }
        BufferedImage image = new BufferedImage(px + 2, px + 2, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.translate(1.0, 1.0);
            g.scale(px / 24.0, px / 24.0);
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(STROKE, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            for (String path : glyph.paths()) {
                g.draw(parse(path));
            }
            for (float[] ring : glyph.rings()) {
                g.draw(new Ellipse2D.Float(ring[0] - ring[2], ring[1] - ring[3], ring[2] * 2, ring[3] * 2));
            }
            for (float[] dot : glyph.dots()) {
                g.fill(new Ellipse2D.Float(dot[0] - dot[2], dot[1] - dot[2], dot[2] * 2, dot[2] * 2));
            }
        } finally {
            g.dispose();
        }
        Ui6Texture texture = Ui6Texture.of("atlas icon " + key, image);
        CACHE.put(key, texture);
        if (CACHE.size() > MAX_CACHED) {
            var eldest = CACHE.entrySet().iterator();
            eldest.next().getValue().release();
            eldest.remove();
        }
        return texture;
    }

    // ---- the SVG path subset the boards use: M L H V C A Z, upper and lower case ----

    static Path2D.Float parse(String d) {
        Path2D.Float path = new Path2D.Float();
        List<String> tokens = tokenize(d);
        float x = 0, y = 0, startX = 0, startY = 0;
        char command = 'M';
        int i = 0;
        while (i < tokens.size()) {
            String token = tokens.get(i);
            if (Character.isLetter(token.charAt(0))) {
                command = token.charAt(0);
                i++;
                if (command == 'z' || command == 'Z') {
                    path.closePath();
                    x = startX;
                    y = startY;
                }
                continue;
            }
            boolean rel = Character.isLowerCase(command);
            float ox = rel ? x : 0, oy = rel ? y : 0;
            switch (Character.toUpperCase(command)) {
                case 'M' -> {
                    x = ox + num(tokens, i++);
                    y = oy + num(tokens, i++);
                    path.moveTo(x, y);
                    startX = x;
                    startY = y;
                    command = rel ? 'l' : 'L';
                }
                case 'L' -> {
                    x = ox + num(tokens, i++);
                    y = oy + num(tokens, i++);
                    path.lineTo(x, y);
                }
                case 'H' -> {
                    x = ox + num(tokens, i++);
                    path.lineTo(x, y);
                }
                case 'V' -> {
                    y = oy + num(tokens, i++);
                    path.lineTo(x, y);
                }
                case 'C' -> {
                    float x1 = ox + num(tokens, i++), y1 = oy + num(tokens, i++);
                    float x2 = ox + num(tokens, i++), y2 = oy + num(tokens, i++);
                    x = ox + num(tokens, i++);
                    y = oy + num(tokens, i++);
                    path.curveTo(x1, y1, x2, y2, x, y);
                }
                case 'A' -> {
                    float rx = num(tokens, i++), ry = num(tokens, i++), rotation = num(tokens, i++);
                    boolean large = num(tokens, i++) != 0, sweep = num(tokens, i++) != 0;
                    float ex = ox + num(tokens, i++), ey = oy + num(tokens, i++);
                    arc(path, x, y, rx, ry, rotation, large, sweep, ex, ey);
                    x = ex;
                    y = ey;
                }
                default -> throw new IllegalArgumentException("SVG command " + command);
            }
        }
        return path;
    }

    private static float num(List<String> tokens, int i) {
        return Float.parseFloat(tokens.get(i));
    }

    /** Splits into command letters and numbers; "6.1.9" is 6.1 then .9, and "-4.4-4.3" two numbers. */
    private static List<String> tokenize(String d) {
        List<String> out = new ArrayList<>();
        int i = 0, n = d.length();
        while (i < n) {
            char c = d.charAt(i);
            if (Character.isLetter(c)) {
                out.add(String.valueOf(c));
                i++;
            } else if (c == ' ' || c == ',') {
                i++;
            } else {
                int start = i;
                boolean dot = false;
                if (c == '-' || c == '+') {
                    i++;
                }
                while (i < n) {
                    char e = d.charAt(i);
                    if (Character.isDigit(e)) {
                        i++;
                    } else if (e == '.' && !dot) {
                        dot = true;
                        i++;
                    } else {
                        break;
                    }
                }
                out.add(d.substring(start, i));
            }
        }
        return out;
    }

    /** SVG's endpoint arc, flattened into short lines (endpoint to centre parameterisation, SVG 1.1 F.6.5). */
    private static void arc(Path2D.Float path, float x1, float y1, float rx, float ry, float rotation, boolean large,
                            boolean sweep, float x2, float y2) {
        if (rx == 0 || ry == 0) {
            path.lineTo(x2, y2);
            return;
        }
        double phi = Math.toRadians(rotation), cos = Math.cos(phi), sin = Math.sin(phi);
        double dx = (x1 - x2) / 2.0, dy = (y1 - y2) / 2.0;
        double px = cos * dx + sin * dy, py = -sin * dx + cos * dy;
        double arx = Math.abs(rx), ary = Math.abs(ry);
        double lambda = px * px / (arx * arx) + py * py / (ary * ary);
        if (lambda > 1) {
            arx *= Math.sqrt(lambda);
            ary *= Math.sqrt(lambda);
        }
        double num = arx * arx * ary * ary - arx * arx * py * py - ary * ary * px * px;
        double den = arx * arx * py * py + ary * ary * px * px;
        double k = den == 0 ? 0 : Math.sqrt(Math.max(0, num / den)) * (large == sweep ? -1 : 1);
        double cxp = k * arx * py / ary, cyp = -k * ary * px / arx;
        double cx = cos * cxp - sin * cyp + (x1 + x2) / 2.0, cy = sin * cxp + cos * cyp + (y1 + y2) / 2.0;
        double start = Math.atan2((py - cyp) / ary, (px - cxp) / arx);
        double end = Math.atan2((-py - cyp) / ary, (-px - cxp) / arx);
        double delta = end - start;
        if (sweep && delta < 0) {
            delta += Math.PI * 2;
        } else if (!sweep && delta > 0) {
            delta -= Math.PI * 2;
        }
        int steps = Math.max(2, (int) Math.ceil(Math.abs(delta) / (Math.PI / 16)));
        for (int i = 1; i <= steps; i++) {
            double a = start + delta * i / steps;
            path.lineTo((float) (cx + cos * arx * Math.cos(a) - sin * ary * Math.sin(a)),
                    (float) (cy + sin * arx * Math.cos(a) + cos * ary * Math.sin(a)));
        }
    }
}
