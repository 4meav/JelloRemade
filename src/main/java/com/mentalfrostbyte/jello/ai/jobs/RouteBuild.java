package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.RouteDetail;
import com.mentalfrostbyte.jello.ai.api.RouteView;
import com.mentalfrostbyte.jello.ai.mine.DigPattern;
import com.mentalfrostbyte.jello.ai.plan.MoveKind;
import com.mentalfrostbyte.jello.ai.plan.NavReader;
import com.mentalfrostbyte.jello.ai.plan.PathStep;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.ai.world.Nav;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongToIntFunction;

/** Turns planned steps into what screens draw: {@link RouteView} and its {@link RouteDetail}. */
final class RouteBuild {
    /** Hazards shown at most, nearest first along the route. */
    static final int MAX_HAZARDS = 64;
    /** A drop beside the route that hurts: deeper than this. */
    static final int DROP_HURTS = 3;

    private RouteBuild() {
    }

    static BlockPos pos(long p) {
        return new BlockPos(Pos.x(p), Pos.y(p), Pos.z(p));
    }

    /** How a step's end is reached, for the route look. {@code toEntry} is the nav entry at the step's end. */
    static RouteDetail.Move move(PathStep step, int toEntry) {
        if (step.placesAny() || step.kind() == MoveKind.TOWER) {
            return RouteDetail.Move.PLACE;
        }
        if (step.breaksAny() || step.kind() == MoveKind.DIG_DOWN) {
            return RouteDetail.Move.DIG;
        }
        if (Nav.shape(toEntry) == Nav.SHAPE_DOOR) {
            return RouteDetail.Move.DOOR;
        }
        return switch (step.kind()) {
            case ASCEND, PARKOUR -> RouteDetail.Move.JUMP;
            case FALL, BUCKET_FALL -> RouteDetail.Move.FALL;
            case CLIMB_UP, CLIMB_DOWN -> RouteDetail.Move.CLIMB;
            case SWIM_UP, SWIM_DOWN -> RouteDetail.Move.SWIM;
            case BOAT -> RouteDetail.Move.BOAT;
            default -> Nav.has(toEntry, Nav.F_WATER) ? RouteDetail.Move.SWIM : RouteDetail.Move.WALK;
        };
    }

    /**
     * Lava and fire within 2 blocks of the route, and edges beside it that drop more than {@value DROP_HURTS} blocks.
     * Runs on the planner thread against the nav cache.
     */
    static List<RouteDetail.Hazard> hazards(NavReader world, long start, List<PathStep> steps) {
        Long2IntOpenHashMap found = new Long2IntOpenHashMap();
        Long2IntOpenHashMap height = new Long2IntOpenHashMap();
        List<Long> order = new ArrayList<>();
        int n = steps.size() + 1;
        for (int i = 0; i < n && order.size() < MAX_HAZARDS; i++) {
            long node = i == 0 ? start : steps.get(i - 1).to();
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    for (int dy = -1; dy <= 2; dy++) {
                        long p = Pos.offset(node, dx, dy, dz);
                        int e = world.entry(p);
                        int kind = Nav.has(e, Nav.F_LAVA) ? 1 : Nav.has(e, Nav.F_FIRE) ? 2 : 0;
                        if (kind != 0 && !found.containsKey(p)) {
                            found.put(p, i << 2 | kind);
                            order.add(p);
                        }
                    }
                }
            }
            for (int face = 0; face < 4; face++) {
                long side = Pos.offset(node, face == 0 ? 1 : face == 1 ? -1 : 0, 0, face == 2 ? 1 : face == 3 ? -1 : 0);
                if (found.containsKey(side) || !Nav.passable(world.entry(side), false)) {
                    continue;
                }
                int depth = 0;
                while (depth <= 16 && Nav.passable(world.entry(Pos.offset(side, 0, -1 - depth, 0)), false)
                        && !Nav.liquid(world.entry(Pos.offset(side, 0, -1 - depth, 0)))) {
                    depth++;
                }
                if (depth > DROP_HURTS && !Nav.unknown(world.entry(Pos.offset(side, 0, -1 - depth, 0)))) {
                    found.put(side, i << 2 | 3);
                    height.put(side, depth);
                    order.add(side);
                }
            }
        }
        List<RouteDetail.Hazard> out = new ArrayList<>(Math.min(order.size(), MAX_HAZARDS));
        for (long p : order) {
            if (out.size() >= MAX_HAZARDS) {
                break;
            }
            int v = found.get(p);
            RouteDetail.Hazard.Kind kind = switch (v & 3) {
                case 1 -> RouteDetail.Hazard.Kind.LAVA;
                case 2 -> RouteDetail.Hazard.Kind.FIRE;
                default -> RouteDetail.Hazard.Kind.DROP;
            };
            out.add(new RouteDetail.Hazard(kind, pos(p), v >>> 2, kind == RouteDetail.Hazard.Kind.DROP ? height.get(p) : 0));
        }
        return out;
    }

    /** Facts of a route for the HUD numbers. */
    record Numbers(double distance, double ticks, int climb, int maxDrop, boolean swims) {
    }

    static Numbers numbers(long start, List<PathStep> steps, int from) {
        double distance = 0;
        double ticks = 0;
        int climb = 0;
        int maxDrop = 0;
        boolean swims = false;
        for (int i = from; i < steps.size(); i++) {
            PathStep s = steps.get(i);
            distance += Pos.dist(s.from(), s.to());
            ticks += s.cost();
            int dy = Pos.y(s.to()) - Pos.y(s.from());
            if (dy > 0) {
                climb += dy;
            } else {
                maxDrop = Math.max(maxDrop, -dy);
            }
            swims |= s.kind() == MoveKind.SWIM_UP || s.kind() == MoveKind.SWIM_DOWN;
        }
        return new Numbers(distance, ticks, climb, maxDrop, swims);
    }

    /**
     * The route of a running or previewed job.
     *
     * @param start      where the steps start
     * @param index      steps already walked
     * @param entries    nav entry at a position (doors and water), or null
     * @param goal       the goal block, or null
     * @param finalGoal  where the whole trip ends when the steps are one segment of it (drawn as the rough part), or null
     * @param hazards    from planning, or empty
     * @param pattern    a mining pattern for its dig boxes, or null
     */
    static RouteView view(RouteView.State state, @Nullable ResourceKey<Level> dimension, long start, List<PathStep> steps,
                          int index, @Nullable LongToIntFunction entries, @Nullable BlockPos goal, @Nullable BlockPos finalGoal,
                          List<RouteDetail.Hazard> hazards, @Nullable DigPattern pattern, List<BlockPos> nextDig,
                          List<BlockPos> seenOres, @Nullable BlockPos blockedAt, long planMillis, @Nullable String note,
                          @Nullable String failure) {
        List<BlockPos> path = new ArrayList<>(steps.size() + 1);
        path.add(pos(start));
        List<BlockPos> toBreak = new ArrayList<>();
        List<BlockPos> toPlace = new ArrayList<>();
        RouteDetail.Move[] moves = new RouteDetail.Move[steps.size() + 1];
        float[] ticks = new float[steps.size() + 1];
        moves[0] = RouteDetail.Move.WALK;
        double t = 0;
        for (int i = 0; i < steps.size(); i++) {
            PathStep s = steps.get(i);
            path.add(pos(s.to()));
            t += s.cost();
            ticks[i + 1] = (float) t;
            moves[i + 1] = move(s, entries != null ? entries.applyAsInt(s.to()) : 0);
            if (i >= index) {
                for (long b : s.breaks()) {
                    toBreak.add(pos(b));
                }
                for (long p : s.places()) {
                    toPlace.add(pos(p));
                }
            }
        }
        List<RouteDetail.DigBox> boxes = new ArrayList<>();
        if (pattern != null) {
            for (DigPattern.Box box : pattern.boxes()) {
                boxes.add(new RouteDetail.DigBox(box.kind() == DigPattern.Box.Kind.AREA
                        ? RouteDetail.DigBox.Kind.AREA : RouteDetail.DigBox.Kind.TUNNEL, pos(box.min()), pos(box.max())));
            }
        }
        for (BlockPos ore : seenOres) {
            if (boxes.size() >= 32) {
                break;
            }
            boxes.add(new RouteDetail.DigBox(RouteDetail.DigBox.Kind.ORE, ore, ore));
        }
        RouteDetail detail = steps.isEmpty() && boxes.isEmpty() && hazards.isEmpty()
                ? RouteDetail.NONE
                : RouteDetail.of(moves, ticks, hazards, boxes);
        Numbers numbers = numbers(start, steps, Math.min(index, steps.size()));
        List<BlockPos> rough = List.of();
        double distance = numbers.distance();
        double eta = numbers.ticks();
        if (finalGoal != null && !steps.isEmpty()) {
            BlockPos end = path.get(path.size() - 1);
            rough = List.of(end, finalGoal);
            double rest = Math.sqrt(end.distSqr(finalGoal));
            distance += rest;
            eta += rest * 4.6;
        }
        boolean lava = false;
        for (RouteDetail.Hazard h : hazards) {
            lava |= h.kind() == RouteDetail.Hazard.Kind.LAVA;
        }
        return new RouteView(state, dimension, List.copyOf(path), rough, index, List.copyOf(toBreak), List.copyOf(toPlace),
                goal, List.copyOf(nextDig), List.copyOf(seenOres), blockedAt, List.of(), distance, eta, numbers.climb(),
                numbers.maxDrop(), numbers.swims(), lava, planMillis, note, failure, detail);
    }
}
