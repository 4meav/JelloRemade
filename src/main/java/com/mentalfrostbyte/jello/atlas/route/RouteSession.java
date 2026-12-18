package com.mentalfrostbyte.jello.atlas.route;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.atlas.data.TerrainStore;
import com.mentalfrostbyte.jello.pathing.GotoHandle;
import com.mentalfrostbyte.jello.pathing.GotoOptions;
import com.mentalfrostbyte.jello.pathing.PathingService;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import com.mentalfrostbyte.jello.waypoint.impl.DimensionMath;
import com.mentalfrostbyte.jello.waypoint.impl.JsonWaypointStore;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The route being planned or walked: its stops, the computed legs between them (with portal steps between the
 * Overworld and the Nether) and, after {@link #go}, Baritone walking it stop by stop. Lives beyond the screen.
 * Client thread.
 */
public final class RouteSession {
    private static final double ARRIVE = 5.0;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "atlas-route");
        thread.setDaemon(true);
        return thread;
    });

    public record Stop(String name, ResourceKey<Level> dim, BlockPos pos, int color) {
        public static Stop of(Waypoint waypoint) {
            return new Stop(waypoint.name(), waypoint.dim(), waypoint.pos(), waypoint.color());
        }
    }

    /** One step of a leg: a walk, or going through a portal. */
    public record Segment(boolean portal, ResourceKey<Level> dim, List<int[]> points, List<int[]> crossings,
                          double distance, double seconds, String title, String detail) {
    }

    public record Leg(List<Segment> segments, double distance, double seconds, int targetY) {
    }

    private final List<Stop> stops = new ArrayList<>();
    private List<Leg> legs = List.of();
    /** Index of the stop being walked to; stops before it are done. */
    private int next = 1;
    private boolean going;
    private int version;
    private boolean planning;
    private @Nullable TerrainStore store;
    private @Nullable String problem;
    /** Seconds the direct Overworld walk would take, when a leg goes through portals. */
    private double directSeconds;

    public List<Stop> stops() {
        return this.stops;
    }

    public List<Leg> legs() {
        return this.legs;
    }

    public int next() {
        return this.next;
    }

    public boolean isGoing() {
        return this.going;
    }

    public boolean isPlanning() {
        return this.planning;
    }

    public boolean isEmpty() {
        return this.stops.size() < 2;
    }

    public @Nullable String problem() {
        return this.problem;
    }

    public double directSeconds() {
        return this.directSeconds;
    }

    public double totalDistance() {
        return this.legs.stream().mapToDouble(Leg::distance).sum();
    }

    public double totalSeconds() {
        return this.legs.stream().mapToDouble(Leg::seconds).sum();
    }

    /** Starts a route at the player's position (called {@code startName}) with one destination. */
    public void start(TerrainStore store, Stop from, Stop to) {
        this.stop();
        this.stops.clear();
        this.stops.add(from);
        this.stops.add(to);
        this.next = 1;
        this.plan(store);
    }

    public void add(TerrainStore store, Stop stop) {
        this.stops.add(stop);
        this.plan(store);
    }

    public void remove(TerrainStore store, int index) {
        if (index < 0 || index >= this.stops.size()) {
            return;
        }
        this.stops.remove(index);
        if (index < this.next) {
            this.next = Math.max(1, this.next - 1);
        }
        if (this.stops.size() < 2) {
            this.clear();
        } else {
            this.plan(store);
        }
    }

    public void move(TerrainStore store, int from, int to) {
        if (from == to || from < 0 || to < 0 || from >= this.stops.size() || to >= this.stops.size()) {
            return;
        }
        this.stops.add(to, this.stops.remove(from));
        this.plan(store);
    }

    /** Reorders the stops still ahead to the shortest walk, keeping the current position first. */
    public void bestOrder(TerrainStore store) {
        int first = Math.min(this.next, this.stops.size());
        List<Stop> rest = new ArrayList<>(this.stops.subList(first, this.stops.size()));
        if (rest.size() < 2) {
            return;
        }
        Stop from = this.stops.get(first - 1);
        List<Stop> ordered = new ArrayList<>();
        while (!rest.isEmpty()) {
            Stop current = ordered.isEmpty() ? from : ordered.get(ordered.size() - 1);
            Stop best = rest.get(0);
            for (Stop candidate : rest) {
                if (straightDistance(current, candidate) < straightDistance(current, best)) {
                    best = candidate;
                }
            }
            rest.remove(best);
            ordered.add(best);
        }
        boolean changed = true;
        while (changed) { // 2-opt
            changed = false;
            for (int i = 0; i < ordered.size() - 1; i++) {
                for (int j = i + 1; j < ordered.size(); j++) {
                    Stop before = i == 0 ? from : ordered.get(i - 1);
                    double now = straightDistance(before, ordered.get(i))
                            + (j + 1 < ordered.size() ? straightDistance(ordered.get(j), ordered.get(j + 1)) : 0);
                    double swapped = straightDistance(before, ordered.get(j))
                            + (j + 1 < ordered.size() ? straightDistance(ordered.get(i), ordered.get(j + 1)) : 0);
                    if (swapped + 0.5 < now) {
                        java.util.Collections.reverse(ordered.subList(i, j + 1));
                        changed = true;
                    }
                }
            }
        }
        while (this.stops.size() > first) {
            this.stops.remove(this.stops.size() - 1);
        }
        this.stops.addAll(ordered);
        this.plan(store);
    }

    private static double straightDistance(Stop a, Stop b) {
        BlockPos to = DimensionMath.convert(b.pos(), b.dim(), a.dim()).orElse(b.pos());
        return Math.hypot(to.getX() - a.pos().getX(), to.getZ() - a.pos().getZ());
    }

    public void clear() {
        this.stop();
        this.stops.clear();
        this.legs = List.of();
        this.next = 1;
        this.version++;
        this.problem = null;
        this.planning = false;
    }

    // ------------------------------------------------------------------------------------------------ planning

    /** An Overworld portal and the Nether portal it leads to. */
    public record Portal(BlockPos overworld, BlockPos nether, String name) {
    }

    public static List<Portal> portals() {
        List<Portal> out = new ArrayList<>();
        WaypointStore waypoints = WaypointStore.current();
        for (Waypoint portal : waypoints.all()) {
            if (portal.type() != Waypoint.Type.PORTAL || !portal.dim().equals(Level.OVERWORLD)) {
                continue;
            }
            Waypoint other = waypoints instanceof JsonWaypointStore json ? json.linkedPortal(portal.id()).orElse(null) : null;
            if (other == null) {
                BlockPos expected = DimensionMath.toNether(portal.pos());
                for (Waypoint candidate : waypoints.all()) {
                    if (candidate.type() == Waypoint.Type.PORTAL && candidate.dim().equals(Level.NETHER)
                            && Math.hypot(candidate.pos().getX() - expected.getX(), candidate.pos().getZ() - expected.getZ()) < 24) {
                        other = candidate;
                        break;
                    }
                }
            }
            if (other != null && other.dim().equals(Level.NETHER)) {
                out.add(new Portal(portal.pos(), other.pos(), portal.name()));
            }
        }
        return out;
    }

    private void plan(TerrainStore store) {
        this.store = store;
        int mine = ++this.version;
        this.planning = true;
        this.problem = null;
        List<Stop> snapshot = List.copyOf(this.stops);
        List<Portal> portals = portals();
        WORKER.execute(() -> {
            List<Leg> planned = new ArrayList<>();
            String issue = null;
            double[] direct = {0};
            try {
                for (int i = 1; i < snapshot.size(); i++) {
                    Leg leg = leg(store, portals, snapshot.get(i - 1), snapshot.get(i), direct);
                    if (leg == null) {
                        issue = JelloText.t("atlas.routeSession.noPortalPair", "No portal pair to reach {0}", snapshot.get(i).name());
                        break;
                    }
                    planned.add(leg);
                }
            } catch (RuntimeException e) {
                Client.logger.warn("Atlas: route planning failed", e);
                issue = JelloText.t("atlas.routeSession.cannotPlan", "Could not plan this route");
            }
            String result = issue;
            Minecraft.getInstance().execute(() -> {
                if (mine != this.version) {
                    return;
                }
                this.legs = planned;
                this.problem = result;
                this.directSeconds = direct[0];
                this.planning = false;
            });
        });
    }

    private static Segment walk(TerrainStore store, ResourceKey<Level> dim, BlockPos from, BlockPos to, String title, String detail) {
        RoutePlanner.Path path = RoutePlanner.plan(store, dimensionId(dim), from.getX(), from.getZ(), to.getX(), to.getZ());
        return new Segment(false, dim, path.points(), path.crossings(), path.distance(), path.seconds(), title,
                detail == null ? DimensionMath.displayName(dim) + " · " + Math.round(path.distance()) + " m" : detail);
    }

    /** A leg between two stops; through a portal pair when the dimensions differ, or when that is much quicker. */
    private static @Nullable Leg leg(TerrainStore store, List<Portal> portals, Stop from, Stop to, double[] direct) {
        boolean sameDimension = from.dim().equals(to.dim());
        if (sameDimension) {
            Segment segment = walk(store, from.dim(), from.pos(), to.pos(), JelloText.t("atlas.routeSession.walkTo", "Walk to {0}", to.name()), null);
            return new Leg(List.of(segment), segment.distance(), segment.seconds(), to.pos().getY());
        }
        if (!DimensionMath.isPortalLinked(from.dim(), to.dim())) {
            return null;
        }
        boolean toNether = to.dim().equals(Level.NETHER);
        Portal best = null;
        double bestCost = Double.MAX_VALUE;
        for (Portal portal : portals) {
            BlockPos entry = toNether ? portal.overworld() : portal.nether();
            BlockPos exit = toNether ? portal.nether() : portal.overworld();
            double cost = Math.hypot(entry.getX() - from.pos().getX(), entry.getZ() - from.pos().getZ())
                    + Math.hypot(exit.getX() - to.pos().getX(), exit.getZ() - to.pos().getZ());
            if (cost < bestCost) {
                bestCost = cost;
                best = portal;
            }
        }
        if (best == null) {
            return null;
        }
        BlockPos entry = toNether ? best.overworld() : best.nether();
        BlockPos exit = toNether ? best.nether() : best.overworld();
        Segment first = walk(store, from.dim(), from.pos(), entry, JelloText.t("atlas.routeSession.walkTo", "Walk to {0}",
                best.name().replace("Portal to Nether", JelloText.t("atlas.routeSession.thePortal", "the portal"))), null);
        Segment through = new Segment(true, to.dim(), List.of(), List.of(), 0, 4, JelloText.t("atlas.routeSession.enterPortal", "Enter the portal"),
                DimensionMath.displayName(from.dim()) + " → " + DimensionMath.displayName(to.dim()) + ", " + (toNether ? "÷ 8" : "× 8"));
        Segment last = walk(store, to.dim(), exit, to.pos(), JelloText.t("atlas.routeSession.walkTo", "Walk to {0}", to.name()), null);
        BlockPos overworldTarget = DimensionMath.convert(to.pos(), to.dim(), from.dim()).orElse(to.pos());
        direct[0] += Math.hypot(overworldTarget.getX() - from.pos().getX(), overworldTarget.getZ() - from.pos().getZ()) / RoutePlanner.WALK;
        return new Leg(List.of(first, through, last), first.distance() + last.distance(),
                first.seconds() + through.seconds() + last.seconds(), to.pos().getY());
    }

    public static String dimensionId(ResourceKey<Level> dimension) {
        return dimension.identifier().toString().replace(':', '_').replace('/', '_');
    }

    // ------------------------------------------------------------------------------------------------ walking

    /** Starts Baritone towards the next stop. False, with {@link #problem}, when it cannot. */
    public boolean go() {
        if (this.stops.size() < 2 || this.next >= this.stops.size()) {
            return false;
        }
        PathingService pathing = PathingService.get();
        if (!pathing.isAvailable()) {
            this.problem = JelloText.t("atlas.routeSession.noBaritone", "Baritone is not installed");
            return false;
        }
        Stop target = this.stops.get(this.next);
        GotoHandle handle = pathing.goTo(target.pos(), target.dim(),
                new GotoOptions(GotoOptions.Precision.XZ_ONLY, 2, false, false, target.name()));
        if (!handle.accepted()) {
            this.problem = handle.failureReason();
            this.going = false;
            return false;
        }
        this.problem = null;
        this.going = true;
        return true;
    }

    public void stop() {
        if (this.going) {
            this.going = false;
            PathingService.get().stop();
        }
    }

    /** Marks arrivals and moves Baritone on to the following stop. */
    public void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null || this.next >= this.stops.size() || this.stops.size() < 2) {
            return;
        }
        Stop target = this.stops.get(this.next);
        if (target.dim().equals(mc.level.dimension())
                && Math.hypot(target.pos().getX() + 0.5 - mc.player.getX(), target.pos().getZ() + 0.5 - mc.player.getZ()) <= ARRIVE) {
            this.next++;
            if (this.going) {
                if (this.next >= this.stops.size()) {
                    this.stop();
                } else {
                    this.go();
                }
            }
        }
    }

    /**
     * How much of the current leg is left from the player's position, in blocks along the planned line; the whole leg
     * when the player is elsewhere.
     */
    public double remaining(Minecraft mc) {
        int leg = this.next - 1;
        if (mc.player == null || mc.level == null || leg < 0 || leg >= this.legs.size()) {
            return 0;
        }
        double total = 0;
        boolean found = false;
        for (Segment segment : this.legs.get(leg).segments()) {
            if (segment.portal()) {
                continue;
            }
            if (!found && segment.dim().equals(mc.level.dimension())) {
                total = along(segment.points(), mc.player.getX(), mc.player.getZ());
                found = true;
            } else if (found) {
                total += segment.distance();
            }
        }
        return found ? total : this.legs.get(leg).distance();
    }

    /** Length of the polyline from the point on it nearest to (x, z) to its end. */
    private static double along(List<int[]> points, double x, double z) {
        double bestDistance = Double.MAX_VALUE;
        double bestLeft = 0;
        double after = 0;
        for (int i = points.size() - 2; i >= 0; i--) {
            int[] a = points.get(i);
            int[] b = points.get(i + 1);
            double dx = b[0] - a[0];
            double dz = b[1] - a[1];
            double length = Math.hypot(dx, dz);
            double t = length == 0 ? 0 : Math.max(0, Math.min(1, ((x - a[0]) * dx + (z - a[1]) * dz) / (length * length)));
            double d = Math.hypot(x - a[0] - dx * t, z - a[1] - dz * t);
            if (d < bestDistance) {
                bestDistance = d;
                bestLeft = after + length * (1 - t) + d;
            }
            after += length;
        }
        return bestLeft;
    }
}
