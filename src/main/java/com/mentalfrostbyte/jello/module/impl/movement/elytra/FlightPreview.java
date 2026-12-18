package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import com.mentalfrostbyte.jello.ai.api.FlightEstimate;
import com.mentalfrostbyte.jello.ai.api.FlightView;
import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.Util;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * Go to's "Preview in world" for a flight: the sky ribbon from where it would take off to where it would land, drawn
 * without flying. The course is built again every {@link #REBUILD_MS} (a take-off where you stand follows you); it ends
 * when a flight starts, on a world or dimension change, or when cancelled.
 */
final class FlightPreview {
    static final long REBUILD_MS = 500L;
    /** Steps when looking for the loaded edge along the course. */
    private static final int EDGE_STEP = 8;

    /**
     * One preview. {@code spot} is the take-off spot when it isn't where you stand (found once, when the preview
     * starts, so it matches the walk Jello AI previews).
     */
    private record Request(double toX, double toZ, int knownY, String label, ResourceKey<Level> dim,
                           TakeOffFinder.@Nullable Spot spot, WeakReference<ClientLevel> level) {
    }

    private static @Nullable Request request;
    private static SkyRibbon.@Nullable Plan plan;
    private static long builtAt;

    private FlightPreview() {
    }

    static void show(ClientLevel level, double toX, double toZ, int knownY, String label, TakeOffFinder.@Nullable Spot spot) {
        request = new Request(toX, toZ, knownY, label, level.dimension(), spot, new WeakReference<>(level));
        plan = null;
        builtAt = 0L;
    }

    static void clear() {
        request = null;
        plan = null;
    }

    /** True while a preview shows in this world and dimension. */
    static boolean showing() {
        return current() != null;
    }

    private static @Nullable Request current() {
        Request r = request;
        ClientLevel level = Minecraft.getInstance().level;
        if (r != null && (level == null || r.level().get() != level || !level.dimension().equals(r.dim()))) {
            clear();
            return null;
        }
        return r;
    }

    /** The ribbon to draw for the preview, or null when none shows. */
    static SkyRibbon.@Nullable Plan plan(@Nullable ElytraAutopilot module) {
        Request r = current();
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (r == null || module == null || player == null || mc.level == null) {
            return null;
        }
        long now = Util.getMillis();
        if (plan == null || now - builtAt >= REBUILD_MS) {
            builtAt = now;
            TakeOffFinder.Spot spot = r.spot();
            double sx = spot == null ? player.getX() : spot.x() + 0.5;
            double sy = spot == null ? player.getY() : spot.y();
            double sz = spot == null ? player.getZ() : spot.z() + 0.5;
            FlightEstimate e = module.estimate(sx, sy, sz, spot == null, r.toX(), r.toZ(), r.knownY(), r.label());
            plan = SkyRibbon.plan(view(new WorldTerrain(mc.level), e, sx, sz, r.toX(), r.toZ(), r.label()), sx, sy, sz);
        }
        return plan;
    }

    /** The flight as it would be at take-off from {@code (sx, sz)}, landing where the pilot would land now. */
    static FlightView view(TerrainView terrain, FlightEstimate e, double sx, double sz, double toX, double toZ, String label) {
        int tx = (int) Math.floor(toX);
        int tz = (int) Math.floor(toZ);
        LandingFinder.Spot spot = TerrainView.known(terrain.ground(tx, tz)) ? LandingFinder.find(terrain, tx, tz, FlightPilot.SEARCH_RADIUS) : null;
        FlightView.Landing landing = spot == null ? null
                : new FlightView.Landing(spot.x(), spot.y(), spot.z(), spot.surface() == TerrainView.Surface.WATER, true);
        FlightView.Course course = new FlightView.Course(FlightView.Course.Shape.STRAIGHT,
                landing == null ? toX : landing.x() + 0.5, landing == null ? toZ : landing.z() + 0.5, 0.0, 0.0, 0.0);
        int highest = FlightView.UNKNOWN;
        for (int ground : e.profile().ground()) {
            if (FlightView.known(ground)) {
                highest = Math.max(highest, ground);
            }
        }
        return new FlightView(FlightView.Phase.TAKE_OFF, FlightView.Note.NONE, toX, toZ, label, landing, course, e.cruiseY(),
                highest, loadedAhead(terrain, sx, sz, toX, toZ), e.profile(), e.distance(), e.airSeconds(), e.rockets(),
                e.rocketsKept(), e.rocketsNeeded(), e.elytraSeconds(), e.elytraSecondsNeeded(), e.roughRocketPoints());
    }

    /** How far along the straight line to {@code (toX, toZ)} the chunks are loaded: the last loaded step. */
    static int loadedAhead(TerrainView terrain, double sx, double sz, double toX, double toZ) {
        double length = Math.hypot(toX - sx, toZ - sz);
        for (int d = 0; d < length; d += EDGE_STEP) {
            double t = d / length;
            if (!TerrainView.known(terrain.ground((int) Math.floor(sx + (toX - sx) * t), (int) Math.floor(sz + (toZ - sz) * t)))) {
                return Math.max(0, d - EDGE_STEP);
            }
        }
        return (int) Math.ceil(length);
    }
}
