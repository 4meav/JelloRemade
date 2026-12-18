package com.mentalfrostbyte.jello.gui.impl.jello.ux.maps;

import com.mentalfrostbyte.jello.gui.host.SigmaClock;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender;
import com.mentalfrostbyte.jello.pathing.PathStatus;
import com.mentalfrostbyte.jello.pathing.PathingService;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import static com.mentalfrostbyte.jello.gui.impl.jello.ux.UxRender.alpha;

/**
 * The Baritone route, on the map and in the world. Points come from {@link #install(Supplier) a node source}: W1's
 * planned path once it exposes one (see docs/ux-patches, {@code PathingService.currentPath()}); until then the route
 * is the straight line to the goal, drawn dashed on the map so it reads as an estimate.
 * <p>
 * The route is built once a game tick and shared by the full map, the mini-map and the world pass; drawing it reuses
 * one scratch array, so a frame allocates nothing here.
 */
public final class RouteOverlay {
    private static volatile Supplier<List<BlockPos>> nodes = () -> null;
    private static boolean worldRegistered;

    // the route, rebuilt once a tick
    private static @Nullable Route cached;
    private static @Nullable Vec3 cachedGoal;
    private static @Nullable Object cachedPlayer;
    private static int cachedTick = Integer.MIN_VALUE;

    // drawing scratch
    private static float[] xy = new float[64];
    private static final float[] AT = new float[2];
    private static final float[] AT2 = new float[2];
    private static final ViewProjection VIEW = new ViewProjection();

    /** World X/Z to screen pixels: how a map places the route. */
    public interface Projection {
        float x(double worldX, double worldZ);

        float y(double worldX, double worldZ);
    }

    /** A {@link MapView} centred at {@code ox, oy} on screen. */
    private static final class ViewProjection implements Projection {
        private MapView view;
        private float ox;
        private float oy;

        @Override
        public float x(double worldX, double worldZ) {
            return this.ox + this.view.screenX(worldX);
        }

        @Override
        public float y(double worldX, double worldZ) {
            return this.oy + this.view.screenY(worldZ);
        }
    }

    private RouteOverlay() {
    }

    /** Installs the planned-path source: the remaining path nodes in order, or null when unknown. */
    public static void install(Supplier<List<BlockPos>> source) {
        nodes = source == null ? () -> null : source;
    }

    /** One route: world points from the player to the goal, and whether they are the planned path or a guess. */
    public record Route(List<Vec3> points, boolean planned) {
    }

    /** The current route in the player's dimension, or null. Built at most once a game tick. */
    public static @Nullable Route current() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) {
            cached = null;
            cachedGoal = null;
            cachedPlayer = null;
            return null;
        }
        if (mc.player == cachedPlayer && mc.player.tickCount == cachedTick) {
            return cached;
        }
        cachedPlayer = mc.player;
        cachedTick = mc.player.tickCount;
        cached = build(mc);
        cachedGoal = cached == null ? null : goalOf(mc, cached);
        return cached;
    }

    /**
     * The goal while a route runs: the goto's goal when it is in this dimension (Baritone plans in segments, so the
     * route can end short of it), else where the route ends. Null when nothing is running.
     */
    public static @Nullable Vec3 goal() {
        current();
        return cachedGoal;
    }

    private static Vec3 goalOf(Minecraft mc, Route route) {
        PathStatus status = PathingService.get().status();
        BlockPos goal = status.goalPos();
        if (goal != null && (status.goalDimension() == null || status.goalDimension().equals(mc.level.dimension()))) {
            return Vec3.atBottomCenterOf(goal);
        }
        return route.points().get(route.points().size() - 1);
    }

    private static @Nullable Route build(Minecraft mc) {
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
        VIEW.view = view;
        VIEW.ox = ox;
        VIEW.oy = oy;
        draw(VIEW, alpha, 1.0F);
    }

    /**
     * The route through any projection; {@code scale} sizes the line and the dots (1 on the full map, smaller on the
     * mini-map). The route starts at the player's live position, so it stays on the player's dot between ticks.
     */
    public static void draw(Projection projection, float alpha, float scale) {
        Route route = current();
        Minecraft mc = Minecraft.getInstance();
        if (route == null || alpha <= 0 || mc.player == null) {
            return;
        }
        List<Vec3> pts = route.points();
        int count = pts.size() * 2;
        if (xy.length < count) {
            xy = new float[Math.max(count, xy.length * 2)];
        }
        for (int i = 0; i < pts.size(); i++) {
            Vec3 p = pts.get(i);
            double wx = i == 0 ? mc.player.getX() : p.x, wz = i == 0 ? mc.player.getZ() : p.z;
            xy[i * 2] = projection.x(wx, wz);
            xy[i * 2 + 1] = projection.y(wx, wz);
        }
        if (route.planned()) {
            UxRender.polyline(xy, count, 7 * scale, alpha(UxRender.WHITE, 0.9F * alpha));
            UxRender.polyline(xy, count, 4 * scale, alpha(UxRender.ACCENT, alpha));
        } else {
            dashed(xy, count, 10 * scale, 7 * scale, alpha(UxRender.WHITE, 0.9F * alpha), 7 * scale);
            dashed(xy, count, 10 * scale, 7 * scale, alpha(UxRender.ACCENT, alpha), 4 * scale);
        }
        // flow dots
        float length = length(xy, count);
        float spacing = 46 * scale, offset = (SigmaClock.millis() % 1400) / 1400.0F * spacing;
        for (float d = offset; d < length; d += spacing) {
            along(xy, count, d, AT);
            UxRender.circle(AT[0], AT[1], 2.2F * Math.max(0.8F, scale), alpha(UxRender.WHITE, 0.95F * alpha));
        }
    }

    private static float length(float[] xy, int count) {
        float total = 0;
        for (int i = 2; i < count; i += 2) {
            total += (float) Math.hypot(xy[i] - xy[i - 2], xy[i + 1] - xy[i - 1]);
        }
        return total;
    }

    private static void dashed(float[] xy, int count, float dash, float gap, int color, float w) {
        float total = length(xy, count);
        for (float d = 0; d < total; d += dash + gap) {
            along(xy, count, d, AT);
            along(xy, count, Math.min(total, d + dash), AT2);
            UxRender.line(AT[0], AT[1], AT2[0], AT2[1], w, color, true);
        }
    }

    /** The point {@code distance} pixels along the first {@code count / 2} points, into {@code out}. */
    private static void along(float[] xy, int count, float distance, float[] out) {
        for (int i = 2; i < count; i += 2) {
            float seg = (float) Math.hypot(xy[i] - xy[i - 2], xy[i + 1] - xy[i - 1]);
            if (distance <= seg || i == count - 2) {
                float t = seg <= 0 ? 0 : Math.min(1, distance / seg);
                out[0] = xy[i - 2] + (xy[i] - xy[i - 2]) * t;
                out[1] = xy[i - 1] + (xy[i + 1] - xy[i - 1]) * t;
                return;
            }
            distance -= seg;
        }
        out[0] = xy[0];
        out[1] = xy[1];
    }

    // ---- world ----

    /** Jello AI draws its own job's path in the world ({@code ai.render.AiWorld}); this line then steps aside. */
    private static boolean jelloAiDraws() {
        com.mentalfrostbyte.jello.ai.api.JelloAi ai = com.mentalfrostbyte.jello.ai.api.JelloAi.get();
        return ai.status().active() && ai.route() != com.mentalfrostbyte.jello.ai.api.RouteView.NONE;
    }

    /** Registers the in-world route (once): an accent line at waist height (above Baritone's own path), fading with distance. */
    public static void registerWorld() {
        if (!worldRegistered) {
            worldRegistered = true;
            UxRender.onWorldPass(RouteOverlay::drawInWorld);
        }
    }

    private static void drawInWorld() {
        if (!UxRender.jello() || jelloAiDraws()) {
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
