package com.mentalfrostbyte.jello.gui.impl.jello.ux.maps;

import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.pathing.PathingService;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender.alpha;

/**
 * The Baritone route, on the map and in the world. Points come from {@link #install(Supplier) a node source}: W1's
 * planned path once it exposes one (see docs/ux-patches, {@code PathingService.currentPath()}); until then the route
 * is the straight line to the goal, drawn dashed on the map so it reads as an estimate.
 */
public final class RouteOverlay {
    private static volatile Supplier<List<BlockPos>> nodes = () -> null;
    private static boolean worldRegistered;

    private RouteOverlay() {
    }

    /** Installs the planned-path source: the remaining path nodes in order, or null when unknown. */
    public static void install(Supplier<List<BlockPos>> source) {
        nodes = source == null ? () -> null : source;
    }

    /** One route: world points from the player to the goal, and whether they are the planned path or a guess. */
    public record Route(List<Vec3> points, boolean planned) {
    }

    /** The current route in the player's dimension, or null. */
    public static Route current() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            return null;
        }
        PathStatus status = PathingService.get().status();
        if (!status.isActive()) {
            return null;
        }
        List<Vec3> points = new ArrayList<>();
        points.add(mc.player.position());
        List<BlockPos> planned = null;
        try {
            planned = nodes.get();
        } catch (RuntimeException ignored) {
            // a source mid-replan; fall back to the straight line this frame
        }
        if (planned != null && !planned.isEmpty()) {
            for (BlockPos pos : planned) {
                points.add(Vec3.atBottomCenterOf(pos));
            }
            return new Route(points, true);
        }
        BlockPos goal = status.goalPos();
        if (goal == null || (status.goalDimension() != null && !status.goalDimension().equals(mc.level.dimension()))) {
            return null;
        }
        points.add(Vec3.atBottomCenterOf(goal));
        return new Route(points, false);
    }

    // ---- map ----

    /**
     * Draws the route on a map: a white casing and an accent line, dashed for an estimate, with a slow flow of dots
     * along it. {@code ox, oy} is the view's centre on screen.
     */
    public static void drawOnMap(MapView view, float ox, float oy, float alpha) {
        Route route = current();
        if (route == null || alpha <= 0) {
            return;
        }
        List<Vec3> pts = route.points();
        float[] xy = new float[pts.size() * 2];
        for (int i = 0; i < pts.size(); i++) {
            xy[i * 2] = ox + view.screenX(pts.get(i).x);
            xy[i * 2 + 1] = oy + view.screenY(pts.get(i).z);
        }
        if (route.planned()) {
            UxRender.polyline(xy, 7, alpha(UxRender.WHITE, 0.9F * alpha));
            UxRender.polyline(xy, 4, alpha(UxRender.ACCENT, alpha));
        } else {
            dashed(xy, 10, 7, alpha(UxRender.WHITE, 0.9F * alpha), 7);
            dashed(xy, 10, 7, alpha(UxRender.ACCENT, alpha), 4);
        }
        // flow dots
        float length = 0;
        for (int i = 2; i < xy.length; i += 2) {
            length += (float) Math.hypot(xy[i] - xy[i - 2], xy[i + 1] - xy[i - 1]);
        }
        float spacing = 46, offset = (SigmaClock.millis() % 1400) / 1400.0F * spacing;
        for (float d = offset; d < length; d += spacing) {
            float[] p = along(xy, d);
            UxRender.circle(p[0], p[1], 2.2F, alpha(UxRender.WHITE, 0.95F * alpha));
        }
    }

    private static void dashed(float[] xy, float dash, float gap, int color, float w) {
        float total = 0;
        for (int i = 2; i < xy.length; i += 2) {
            total += (float) Math.hypot(xy[i] - xy[i - 2], xy[i + 1] - xy[i - 1]);
        }
        for (float d = 0; d < total; d += dash + gap) {
            float[] a = along(xy, d), b = along(xy, Math.min(total, d + dash));
            UxRender.line(a[0], a[1], b[0], b[1], w, color, true);
        }
    }

    /** The point {@code distance} pixels along a polyline. */
    private static float[] along(float[] xy, float distance) {
        for (int i = 2; i < xy.length; i += 2) {
            float seg = (float) Math.hypot(xy[i] - xy[i - 2], xy[i + 1] - xy[i - 1]);
            if (distance <= seg || i == xy.length - 2) {
                float t = seg <= 0 ? 0 : Math.min(1, distance / seg);
                return new float[]{xy[i - 2] + (xy[i] - xy[i - 2]) * t, xy[i - 1] + (xy[i + 1] - xy[i - 1]) * t};
            }
            distance -= seg;
        }
        return new float[]{xy[0], xy[1]};
    }

    // ---- world ----

    /** Registers the in-world route (once): an accent line at waist height (above Baritone's own path), fading with distance. */
    public static void registerWorld() {
        if (!worldRegistered) {
            worldRegistered = true;
            UxRender.onWorldPass(RouteOverlay::drawInWorld);
        }
    }

    private static void drawInWorld() {
        if (!UxRender.jello()) {
            return;
        }
        Route route = current();
        if (route == null) {
            return;
        }
        Vec3 cam = UxRender.camera();
        List<Vec3> pts = route.points();
        if (!route.planned()) {
            // the straight guess: only the first 48 blocks, so it reads as a direction, not a promise
            Vec3 a = pts.get(0), b = pts.get(1);
            double len = a.distanceTo(b);
            if (len > 48) {
                pts = List.of(a, a.add(b.subtract(a).scale(48 / len)));
            }
        }
        double[] xyz = new double[pts.size() * 3];
        float[] alphas = new float[pts.size()];
        Vec3 from = pts.get(0);
        for (int i = 0; i < pts.size(); i++) {
            Vec3 p = pts.get(i);
            xyz[i * 3] = p.x - cam.x;
            xyz[i * 3 + 1] = p.y + 0.6 - cam.y;
            xyz[i * 3 + 2] = p.z - cam.z;
            alphas[i] = (float) Math.max(0.0, 0.9 - p.distanceTo(from) / 64.0);
        }
        UxRender.worldStrip(xyz, alphas, 4.0F, UxRender.ACCENT);
    }
}
