package com.mentalfrostbyte.jello.gui.impl.jello.ai;

import com.mentalfrostbyte.jello.ai.api.FlightView;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.render.AiRoute;
import com.mentalfrostbyte.jello.ui6.gfx.Ui6Canvas;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Context;
import net.minecraft.core.BlockPos;
import org.jspecify.annotations.Nullable;

import java.util.Arrays;
import java.util.List;

/**
 * A planned route on an {@link AiTerrainMap} (Go to and Spotlight Go to, round 2 boards {@code r2-g1…g7}), in the Path
 * look as the Atlas draws it: Waymarks is a white casing with blue dots, a chevron toward the goal every so often and
 * the moves numbered as the signs in the world; Ribbon is a glowing line with the time every 30 s and diamonds where its
 * jobs are. The rough part past the loaded chunks is beads. Fly there is Ribbon's flight form: a straight course, the
 * landing ring and soft amber marks where rockets roughly go.
 */
public final class AiRouteMap {
    private static final int ACCENT = 0xFF3B99FD;
    private static final int GLOW = 0xFF8CC6FF;
    private static final int AMBER = 0xFFFFAA55;
    private static final int MINT = 0xFF72C95C;

    private AiRouteMap() {
    }

    /** The route {@code r} (a preview: nothing walked yet) with {@code scale} times the Atlas's sizes. */
    public static void route(Ui6Context ui, AiTerrainMap map, RouteView r, float x, float y, float w, float h, float scale) {
        Ui6Canvas c = ui.canvas();
        List<BlockPos> path = r.path();
        boolean ribbon = AiLookPrefs.pathLook() == AiLookPrefs.PathLook.RIBBON;
        c.push();
        c.clip(x, y, w, h);
        float[][] pts = points(map, path);
        int n = pts[0].length;
        if (n >= 2) {
            if (ribbon) {
                c.polyline(interleave(pts, n), 14.0F * scale, 0.0F, 0.0F, withAlpha(ACCENT, 0.24F));
                c.polyline(interleave(pts, n), 4.5F * scale, 0.0F, 0.0F, ACCENT);
            } else {
                c.polyline(interleave(pts, n), 11.0F * scale, 0.0F, 0.0F, 0xF2FFFFFF);
                along(c, pts[0], pts[1], n, scale);
            }
        }

        List<BlockPos> rough = r.rough();
        if (!rough.isEmpty()) {
            List<BlockPos> dotted = new java.util.ArrayList<>();
            if (!path.isEmpty()) {
                dotted.add(path.getLast());
            }

            dotted.addAll(rough);
            float[][] d = points(map, dotted);
            dots(c, d[0], d[1], d[0].length, scale);
        }

        if (path.size() > 1) {
            AiRoute route = AiRoute.of(r);
            if (ribbon) {
                times(ui, map, route, r, scale);
                for (AiRoute.Move m : route.moves) {
                    if (m.kind().work()) {
                        float px = map.sx(route.x(m.node()));
                        float py = map.sy(route.z(m.node()));
                        float s = 10.0F * scale;
                        c.triangle(px - s, py, px + s, py, px, py - s, 0.0F, 0xF2FFFFFF);
                        c.triangle(px - s, py, px + s, py, px, py + s, 0.0F, 0xF2FFFFFF);
                        float k = 7.5F * scale;
                        c.triangle(px - k, py, px + k, py, px, py - k, 0.0F, m.color());
                        c.triangle(px - k, py, px + k, py, px, py + k, 0.0F, m.color());
                    }
                }
            } else {
                int number = 0;
                for (AiRoute.Move m : route.moves) {
                    badge(ui, map.sx(route.x(m.node())), map.sy(route.z(m.node())), m.color(), ++number, scale);
                }
            }
        }

        c.pop();
    }

    /** The goal's pin and its tag ("Village 412 m"), drawn after the panels' shadows so it reads. */
    public static void goal(Ui6Context ui, AiTerrainMap map, BlockPos goal, int color, String label, @Nullable String sub) {
        float gx = map.sx(goal.getX() + 0.5);
        float gy = map.sy(goal.getZ() + 0.5);
        AiTerrainMap.pinAt(ui.canvas(), gx, gy, color, 1.15F);
        AiTerrainMap.tag(ui, label, sub, gx, gy - 44.0F);
    }

    /** A move's badge: its colour in a white edge, its number. */
    public static void badge(Ui6Context ui, float cx, float cy, int color, int number, float scale) {
        Ui6Canvas c = ui.canvas();
        c.circle(cx, cy, 13.0F * scale, 0xFFFFFFFF);
        c.circle(cx, cy, 11.0F * scale, color);
        ui.textMiddle(AiLook.medium(), Integer.toString(number), cx, cy, 13.0F * scale, 0xFFFFFFFF, Ui6Canvas.Align.CENTER);
    }

    // ------------------------------------------------------------------------------------------------ flight

    /**
     * Fly there on the map: Ribbon's flight form from {@code (fromX, fromZ)} to the landing at {@code (toX, toZ)}, and a
     * soft amber mark under the course where each rocket roughly goes.
     */
    public static void flight(Ui6Context ui, AiTerrainMap map, double fromX, double fromZ, double toX, double toZ,
                              List<FlightView.RoughRocketPoint> rockets, float x, float y, float w, float h) {
        Ui6Canvas c = ui.canvas();
        float ax = map.sx(fromX);
        float ay = map.sy(fromZ);
        float bx = map.sx(toX);
        float by = map.sy(toZ);
        c.push();
        c.clip(x, y, w, h);
        for (FlightView.RoughRocketPoint rocket : rockets) {
            float px = map.sx(rocket.x());
            float py = map.sy(rocket.z());
            c.glow(px - 12.0F, py - 12.0F, 24.0F, 24.0F, 12.0F, 18.0F, withAlpha(AMBER, 0.75F));
            c.circle(px, py, 9.0F, withAlpha(AMBER, 0.35F));
        }

        // a gentle arc, as the boards draw the course from above
        float mx = (ax + bx) / 2.0F;
        float my = (ay + by) / 2.0F;
        float len = (float) Math.hypot(bx - ax, by - ay);
        float bend = Math.min(60.0F, len * 0.08F);
        float nx = len < 1.0E-3F ? 0.0F : (ay - by) / len * bend;
        float ny = len < 1.0E-3F ? 0.0F : (bx - ax) / len * bend;
        float[] arc = new float[2 * 33];
        for (int i = 0; i <= 32; i++) {
            float t = i / 32.0F;
            float u = 1.0F - t;
            arc[i * 2] = u * u * ax + 2.0F * u * t * (mx + nx) + t * t * bx;
            arc[i * 2 + 1] = u * u * ay + 2.0F * u * t * (my + ny) + t * t * by;
        }

        c.polyline(arc, 16.0F, 0.0F, 0.0F, withAlpha(ACCENT, 0.22F));
        c.polyline(arc, 9.0F, 0.0F, 0.0F, ACCENT);
        c.polyline(arc, 5.0F, 0.0F, 0.0F, 0xFFFFFFFF);
        c.polyline(arc, 1.6F, 0.0F, 0.0F, GLOW);
        c.ring(bx, by, 13.0F, 3.0F, MINT);
        c.circle(bx, by, 10.0F, withAlpha(MINT, 0.18F));
        c.pop();
    }

    // ------------------------------------------------------------------------------------------------ parts

    /** Waymarks on the map: blue dots along the casing and a chevron every few dots, pointing to the goal. */
    private static void along(Ui6Canvas c, float[] xs, float[] ys, int n, float scale) {
        float step = 10.0F * scale;
        float chevronEvery = 48.0F * scale;
        float carry = 0.0F;
        float sinceChevron = chevronEvery / 2.0F;
        for (int i = 1; i < n; i++) {
            float dx = xs[i] - xs[i - 1];
            float dy = ys[i] - ys[i - 1];
            float len = (float) Math.hypot(dx, dy);
            if (len < 1.0E-3F) {
                continue;
            }

            float ux = dx / len;
            float uy = dy / len;
            float t = carry;
            for (; t <= len; t += step) {
                float px = xs[i - 1] + ux * t;
                float py = ys[i - 1] + uy * t;
                sinceChevron += step;
                if (sinceChevron >= chevronEvery) {
                    sinceChevron = 0.0F;
                    float a = 4.5F * scale;
                    float b = 5.0F * scale;
                    float f = 2.2F * scale;
                    c.polyline(new float[]{px - ux * a - uy * b, py - uy * a + ux * b, px + ux * f, py + uy * f,
                            px - ux * a + uy * b, py - uy * a - ux * b}, 3.2F * scale, 0.0F, 0.0F, ACCENT);
                } else {
                    c.circle(px, py, 2.8F * scale, ACCENT);
                }
            }

            carry = t - len;
        }
    }

    /** The rough part: round beads along the line. */
    private static void dots(Ui6Canvas c, float[] xs, float[] ys, int n, float scale) {
        float step = 14.0F * scale;
        float carry = 0.0F;
        for (int i = 1; i < n; i++) {
            float dx = xs[i] - xs[i - 1];
            float dy = ys[i] - ys[i - 1];
            float len = (float) Math.hypot(dx, dy);
            if (len < 1.0E-3F) {
                continue;
            }

            float t = carry;
            for (; t <= len; t += step) {
                float px = xs[i - 1] + dx * t / len;
                float py = ys[i - 1] + dy * t / len;
                c.circle(px, py, 5.0F * scale, 0xF2FFFFFF);
                c.circle(px, py, 3.4F * scale, ACCENT);
            }

            carry = t - len;
        }
    }

    /** Ribbon on the map: the time every 30 s of the trip, from the engine's time per node. */
    private static void times(Ui6Context ui, AiTerrainMap map, AiRoute route, RouteView r, float scale) {
        if (r.detail().isEmpty() || r.detail().size() != route.n) {
            return;
        }

        int last = 0;
        for (int i = 1; i < route.n; i++) {
            int step = (int) (r.detail().ticksAt(i) / 600.0F);
            if (step > last) {
                last = step;
                String words = AiWords.clock((long) (r.detail().ticksAt(i) * 50.0F));
                float size = 12.0F * scale;
                float tw = ui.textWidth(AiLook.medium(), words, size) + 14.0F * scale;
                float th = 22.0F * scale;
                float px = map.sx(route.x(i)) - tw / 2.0F;
                float py = map.sy(route.z(i)) - th - 10.0F * scale;
                ui.canvas().roundRect(px, py, tw, th, th / 2.0F, ACCENT);
                ui.textMiddle(AiLook.medium(), words, px + tw / 2.0F, py + th / 2.0F, size, 0xFFFFFFFF, Ui6Canvas.Align.CENTER);
            }
        }
    }

    /** Screen points of a path, one every few units, ending on its last node. */
    private static float[][] points(AiTerrainMap map, List<BlockPos> path) {
        float[] xs = new float[path.size()];
        float[] ys = new float[path.size()];
        int n = 0;
        for (BlockPos b : path) {
            float px = map.sx(b.getX() + 0.5);
            float py = map.sy(b.getZ() + 0.5);
            if (n == 0 || Math.hypot(px - xs[n - 1], py - ys[n - 1]) > 2.0F) {
                xs[n] = px;
                ys[n] = py;
                n++;
            }
        }

        if (n > 1) {
            BlockPos last = path.getLast();
            xs[n - 1] = map.sx(last.getX() + 0.5);
            ys[n - 1] = map.sy(last.getZ() + 0.5);
        }

        return new float[][]{Arrays.copyOf(xs, n), Arrays.copyOf(ys, n)};
    }

    private static float[] interleave(float[][] pts, int n) {
        float[] out = new float[n * 2];
        for (int i = 0; i < n; i++) {
            out[i * 2] = pts[0][i];
            out[i * 2 + 1] = pts[1][i];
        }

        return out;
    }

    private static int withAlpha(int color, float a) {
        return Math.round(a * 255.0F) << 24 | color & 0xFFFFFF;
    }
}
