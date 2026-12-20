package com.mentalfrostbyte.jello.ai.api;

import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Per-node detail of {@link RouteView#path()} for the route looks (Waymarks, Ribbon, the Trip strip): how each node is
 * reached, when, the parts where that changes, hazards next to the route and the dig plan of a mining job.
 * <p>
 * Immutable and built once per plan by the engine; every read below is a lookup that allocates nothing, so it is fine
 * to read every frame. Node {@code i} is {@code route.path().get(i)}; node 0 is where the route starts.
 */
public final class RouteDetail {

    /** How a node is reached from the one before. */
    public enum Move {
        /** Walking or sprinting, also a step down. */
        WALK,
        /** A jump: up a block or over a gap. */
        JUMP,
        /** Up or down a ladder, vine or scaffolding. */
        CLIMB,
        /** Swimming, up or down. */
        SWIM,
        /** Breaking blocks to get through (tunnels, staircases, digging down). */
        DIG,
        /** Placing blocks to get across or up (bridges, pillars). */
        PLACE,
        /** A drop of two or more blocks. */
        FALL,
        /** Through a door, gate or trapdoor it opens. */
        DOOR,
        /** By boat over open water, getting in and out included (CR-B5-AI-BOATS). */
        BOAT;

        private static final Move[] VALUES = values();
    }

    /**
     * A run of nodes reached the same way: the polyline {@code path[from..to]} (both inclusive, {@code from < to}).
     * Consecutive parts share their end node.
     */
    public record Part(Move move, int from, int to) {
        public int nodes() {
            return this.to - this.from + 1;
        }
    }

    /**
     * Something dangerous next to the route.
     *
     * @param kind   see {@link Kind}
     * @param pos    where it is (a mob: its block when last seen)
     * @param node   the nearest route node, for placing it on the Trip strip
     * @param height {@link Kind#DROP}: blocks down from the route; else 0
     */
    public record Hazard(Kind kind, BlockPos pos, int node, int height) {
        public enum Kind {
            LAVA,
            FIRE,
            /** An edge next to the route with a drop that would hurt. */
            DROP,
            /** A hostile mob near the route (refreshed every few ticks while a job runs). */
            MOB
        }

        public Hazard {
            Objects.requireNonNull(kind);
            pos = pos.immutable();
        }
    }

    /**
     * A box the mining job still plans to dig, both corners inclusive.
     *
     * @param kind see {@link Kind}
     */
    public record DigBox(Kind kind, BlockPos min, BlockPos max) {
        public enum Kind {
            /** A planned tunnel or branch (strip and branch mining, tunnels). */
            TUNNEL,
            /** An area job's box, or its layer being dug. */
            AREA,
            /** Around target ores the job is going for. */
            ORE
        }

        public DigBox {
            Objects.requireNonNull(kind);
            BlockPos a = min;
            BlockPos b = max;
            min = new BlockPos(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()));
            max = new BlockPos(Math.max(a.getX(), b.getX()), Math.max(a.getY(), b.getY()), Math.max(a.getZ(), b.getZ()));
        }

        public int volume() {
            return (this.max.getX() - this.min.getX() + 1) * (this.max.getY() - this.min.getY() + 1)
                    * (this.max.getZ() - this.min.getZ() + 1);
        }
    }

    public static final RouteDetail NONE = new RouteDetail(new byte[0], new float[0], List.of(), List.of(), List.of());

    private final byte[] moves;
    private final float[] ticks;
    private final List<Part> parts;
    private final List<Hazard> hazards;
    private final List<DigBox> digBoxes;

    private RouteDetail(byte[] moves, float[] ticks, List<Part> parts, List<Hazard> hazards, List<DigBox> digBoxes) {
        this.moves = moves;
        this.ticks = ticks;
        this.parts = parts;
        this.hazards = hazards;
        this.digBoxes = digBoxes;
    }

    /**
     * @param moves    how each node is reached, one per path node ({@code moves[0]}, the start, is ignored and taken
     *                 from {@code moves[1]})
     * @param ticksAt  game ticks from the start to each node, not decreasing; {@code ticksAt[0]} is 0
     * @param hazards  hazards next to the route
     * @param digBoxes what a mining job still plans to dig
     */
    public static RouteDetail of(Move[] moves, float[] ticksAt, List<Hazard> hazards, List<DigBox> digBoxes) {
        if (moves.length != ticksAt.length) {
            throw new IllegalArgumentException("moves and ticksAt differ in length");
        }
        int n = moves.length;
        byte[] m = new byte[n];
        float[] t = new float[n];
        for (int i = 0; i < n; i++) {
            Move move = i == 0 && n > 1 ? moves[1] : moves[i];
            m[i] = (byte) Objects.requireNonNull(move).ordinal();
            t[i] = i == 0 ? 0 : Math.max(t[i - 1], ticksAt[i]);
        }
        List<Part> parts = new ArrayList<>();
        int from = 0;
        for (int i = 2; i <= n; i++) {
            if (i == n || m[i] != m[from + 1]) {
                parts.add(new Part(Move.VALUES[m[from + 1]], from, i - 1));
                from = i - 1;
            }
        }
        return new RouteDetail(m, t, List.copyOf(parts), List.copyOf(hazards), List.copyOf(digBoxes));
    }

    /** The same route with new hazards (mobs move); shares everything else. */
    public RouteDetail withHazards(List<Hazard> hazards) {
        return new RouteDetail(this.moves, this.ticks, this.parts, List.copyOf(hazards), this.digBoxes);
    }

    /** Nodes described: {@code route.path().size()}, or 0 when there is no detail. */
    public int size() {
        return this.moves.length;
    }

    public boolean isEmpty() {
        return this.moves.length == 0;
    }

    /** How node {@code i} is reached; node 0 reports the first move. */
    public Move move(int i) {
        return Move.VALUES[this.moves[i]];
    }

    /** Game ticks from the start of the route to node {@code i}. */
    public float ticksAt(int i) {
        return this.ticks[i];
    }

    /** Game ticks from node {@code from} to node {@code to} (0 when {@code to <= from}). */
    public float ticksBetween(int from, int to) {
        return to <= from ? 0 : this.ticks[to] - this.ticks[from];
    }

    /** Game ticks for the whole fine route. */
    public float totalTicks() {
        return this.ticks.length == 0 ? 0 : this.ticks[this.ticks.length - 1];
    }

    /** The parts, in order; each starts where the one before ends. */
    public List<Part> parts() {
        return this.parts;
    }

    /** Index into {@link #parts()} of the part that reaches node {@code i} (node 0: the first part), or -1. */
    public int partOf(int i) {
        if (this.parts.isEmpty() || i < 0 || i >= this.moves.length) {
            return -1;
        }
        int lo = 0;
        int hi = this.parts.size() - 1;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (this.parts.get(mid).to() < i) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        return lo;
    }

    public List<Hazard> hazards() {
        return this.hazards;
    }

    public List<DigBox> digBoxes() {
        return this.digBoxes;
    }
}
