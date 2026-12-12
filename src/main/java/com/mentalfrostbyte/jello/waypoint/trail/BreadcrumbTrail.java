package com.mentalfrostbyte.jello.waypoint.trail;

import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.maps.MapView;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The breadcrumb trail: where the player walked, a point every {@link #SPACING} blocks, the newest {@code cap} points per
 * dimension of the current world. In memory only; a new world (or server) starts empty. Drawn in the world as a thin
 * line that fades with age, and on Maps. Client thread only.
 */
public final class BreadcrumbTrail {
    /** Blocks between recorded points. */
    public static final double SPACING = 2.0;
    /** A jump longer than this (teleport, portal, respawn) starts a new piece instead of drawing a line across. */
    private static final double BREAK = 12.0;
    /** World drawing stops this far from the camera, so long trails stay cheap. */
    private static final double WORLD_RANGE = 160.0;

    /** One recorded point; {@code start} marks the first point after a break. */
    public record Crumb(double x, double y, double z, boolean start) {
        Vec3 vec() {
            return new Vec3(this.x, this.y, this.z);
        }
    }

    private static final Map<ResourceKey<Level>, ArrayDeque<Crumb>> TRAILS = new HashMap<>();
    private static int cap = 2000;

    private BreadcrumbTrail() {
    }

    /** Forgets every trail (world change). */
    public static void clear() {
        TRAILS.clear();
    }

    public static void setCap(int newCap) {
        cap = Math.max(10, newCap);
        for (ArrayDeque<Crumb> trail : TRAILS.values()) {
            trim(trail);
        }
    }

    /** The current dimension's trail, oldest first. */
    public static List<Crumb> points() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return List.of();
        }
        ArrayDeque<Crumb> trail = TRAILS.get(mc.level.dimension());
        return trail == null ? List.of() : List.copyOf(trail);
    }

    /** Records the player's position when it moved {@link #SPACING} blocks from the last point. */
    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !mc.player.isAlive() || mc.player.isSpectator()) {
            return;
        }
        ArrayDeque<Crumb> trail = TRAILS.computeIfAbsent(mc.level.dimension(), key -> new ArrayDeque<>());
        Vec3 pos = mc.player.position();
        Crumb last = trail.peekLast();
        if (last != null) {
            double distance = last.vec().distanceTo(pos);
            if (distance < SPACING) {
                return;
            }
            trail.addLast(new Crumb(pos.x, pos.y, pos.z, distance > BREAK));
        } else {
            trail.addLast(new Crumb(pos.x, pos.y, pos.z, true));
        }
        trim(trail);
    }

    private static void trim(ArrayDeque<Crumb> trail) {
        while (trail.size() > cap) {
            trail.removeFirst();
        }
    }

    /** Draws the trail in the world (from a world pass): newest points brightest, fading out toward the oldest. */
    public static void drawInWorld(int color, boolean fade) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        List<Crumb> crumbs = points();
        if (crumbs.size() < 2) {
            return;
        }
        Vec3 cam = UxRender.camera();
        int n = crumbs.size();
        List<double[]> xyz = new ArrayList<>();
        List<float[]> alphas = new ArrayList<>();
        double[] pieceXyz = new double[n * 3 + 3];
        float[] pieceAlpha = new float[n + 1];
        int count = 0;
        for (int i = 0; i < n; i++) {
            Crumb c = crumbs.get(i);
            boolean far = Math.abs(c.x() - cam.x) > WORLD_RANGE || Math.abs(c.z() - cam.z) > WORLD_RANGE;
            if (c.start() || far) {
                count = flush(xyz, alphas, pieceXyz, pieceAlpha, count);
                if (far) {
                    continue;
                }
            }
            pieceXyz[count * 3] = c.x() - cam.x;
            pieceXyz[count * 3 + 1] = c.y() + 0.05 - cam.y;
            pieceXyz[count * 3 + 2] = c.z() - cam.z;
            pieceAlpha[count] = fade ? age(i, n) : 0.6F;
            count++;
        }
        // Join the newest point to the player's feet, so the line follows you.
        Crumb newest = crumbs.get(n - 1);
        Vec3 feet = mc.player.position();
        if (count > 0 && !newest.start() && newest.vec().distanceTo(feet) < BREAK) {
            pieceXyz[count * 3] = feet.x - cam.x;
            pieceXyz[count * 3 + 1] = feet.y + 0.05 - cam.y;
            pieceXyz[count * 3 + 2] = feet.z - cam.z;
            pieceAlpha[count] = fade ? age(n - 1, n) : 0.6F;
            count++;
        }
        flush(xyz, alphas, pieceXyz, pieceAlpha, count);
        for (int i = 0; i < xyz.size(); i++) {
            UxRender.worldStrip(xyz.get(i), alphas.get(i), 2.0F, color);
        }
    }

    private static int flush(List<double[]> xyz, List<float[]> alphas, double[] pieceXyz, float[] pieceAlpha, int count) {
        if (count >= 2) {
            xyz.add(java.util.Arrays.copyOf(pieceXyz, count * 3));
            alphas.add(java.util.Arrays.copyOf(pieceAlpha, count));
        }
        return 0;
    }

    /** Opacity by age: 0.85 at the newest point, fading to 0.08 at the oldest. */
    static float age(int index, int size) {
        float fresh = size <= 1 ? 1.0F : index / (float) (size - 1);
        return 0.08F + 0.77F * fresh * fresh;
    }

    /**
     * Draws the trail on a map (lane UX's MapView): a thin line, in pieces so older stretches are fainter.
     * {@code ox, oy} is the view's centre on screen.
     */
    public static void drawOnMap(MapView view, float ox, float oy, float alpha, int color) {
        List<Crumb> crumbs = points();
        int n = crumbs.size();
        if (n < 2 || alpha <= 0) {
            return;
        }
        int piece = 32;
        for (int from = 0; from < n - 1; from += piece) {
            int to = Math.min(n, from + piece + 1);
            List<float[]> runs = new ArrayList<>();
            float[] xy = new float[(to - from) * 2];
            int count = 0;
            for (int i = from; i < to; i++) {
                Crumb c = crumbs.get(i);
                if (c.start() && i != from && count >= 2) {
                    runs.add(java.util.Arrays.copyOf(xy, count * 2));
                    count = 0;
                }
                xy[count * 2] = ox + view.screenX(c.x());
                xy[count * 2 + 1] = oy + view.screenY(c.z());
                count++;
            }
            if (count >= 2) {
                runs.add(java.util.Arrays.copyOf(xy, count * 2));
            }
            float fade = alpha * age((from + to) / 2, n);
            int casing = UxRender.alpha(0xFF000000, 0.45F * fade);
            int shade = UxRender.alpha(color, fade);
            for (float[] run : runs) {
                UxRender.polyline(run, 5.0F, casing); // a dark edge, so a light trail reads on snow and sand
                UxRender.polyline(run, 2.5F, shade);
            }
        }
    }
}
