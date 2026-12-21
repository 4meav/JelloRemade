package com.mentalfrostbyte.jello.ai.plan;

import com.mentalfrostbyte.jello.ai.world.NavWorld;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Weighted A* over feet positions (plan 3.3). Positions are packed longs; nodes live in primitive arrays with an
 * open-addressing index and a binary heap, so the hot path makes no objects. The heuristic is blocks times the flat
 * move cost, weighted 1.0 near the goal up to 1.5 far away.
 * <p>Budgets: {@link PlanOptions#maxNodes()} and {@link PlanOptions#budgetMs()}. Out of budget, the node closest to the
 * goal becomes a PARTIAL path when it is at least {@link PlanOptions#minPartial()} blocks closer than the start.
 * <p>Any thread; one plan at a time per instance. Reads the world only through a {@link NavReader}.
 */
public final class Planner {
    private static final double FAR_BLOCKS = 64;

    // node arrays
    private long[] pos = new long[4096];
    private double[] g = new double[4096];
    private double[] h = new double[4096];
    private int[] parent = new int[4096];
    private byte[] kind = new byte[4096];
    private int[] heapIndex = new int[4096];
    private int count;

    // index: pos -> node
    private long[] keys = new long[8192];
    private int[] vals = new int[8192];
    private int mask = 8191;
    private int used;

    // heap of node ids by f
    private int[] heap = new int[4096];
    private int heapSize;

    private double weightScale;
    private double perBlock;
    private int current;
    private Moves moves;
    private Goal goal;

    private static final int CLOSED = -2;

    public PathResult plan(NavWorld world, long start, Goal goal, PlanOptions options) {
        return this.plan(world, start, goal, options, () -> false);
    }

    public PathResult plan(NavWorld world, long start, Goal goal, PlanOptions options, BooleanSupplier cancelled) {
        long probe = com.mentalfrostbyte.jello.ai.dev.PerfProbe.start(); // TODO(release-remove)
        try {
            return planBody(world, start, goal, options, cancelled);
        } finally {
            com.mentalfrostbyte.jello.ai.dev.PerfProbe.stop("ai.plan", probe);
        }
    }

    private PathResult planBody(NavWorld world, long start, Goal goal, PlanOptions options, BooleanSupplier cancelled) {
        PathResult swim = this.onFoot(world, start, goal, options, cancelled);
        Boats.Use use = options.boat();
        if (use == Boats.Use.NO || !options.swim() || swim.status() == PathResult.Status.CANCELLED) {
            return swim;
        }
        NavReader reader = new NavReader(world);
        boolean dry = options.avoidWater();
        PathResult best = boarded(reader, swim, use, dry);
        // "Keep out of water": what still has to be swum, the way to the boat included.
        int swims = dry ? Boats.swims(reader, best.steps()) : 0;
        boolean quick = swims == 0 && best.status() == PathResult.Status.FOUND && best.cost() < Costs.BOAT_IN + Costs.BOAT_OUT;
        boolean boatThenSwim = swims > 0 && best.steps().stream().anyMatch(s -> s.kind() == MoveKind.BOAT);
        if (!boatThenSwim && (quick || !Boats.worthIt(reader, start, goal))) {
            return best;
        }
        // A quicker way may lie over water the swimmer kept off: look again at a boat's prices.
        PathResult over = this.search(world, start, goal,
                options.withBudget(options.maxNodes() / 2, Math.max(1, options.budgetMs() / 2)), cancelled, true, true);
        if (over.status() == PathResult.Status.CANCELLED) {
            return over;
        }
        if (!over.usable()) {
            return best;
        }
        over = boarded(reader, over, use, dry);
        boolean better = !best.usable() || ticks(over, goal, start) < ticks(best, goal, start);
        if (dry && best.usable()) {
            // The least swimming first, then the quickest. A way that only gets part of the way doesn't beat a whole one.
            int left = Boats.swims(reader, over.steps());
            better = left < swims ? over.status() == PathResult.Status.FOUND || best.status() != PathResult.Status.FOUND
                    : left == swims && better;
        }
        PathResult result = better ? over : best;
        return new PathResult(result.status(), start, result.steps(), Boats.cost(result.steps()), swim.nodes() + over.nodes(),
                swim.micros() + over.micros());
    }

    /** {@code path} with its crossings by boat, where those pay. */
    private static PathResult boarded(NavReader reader, PathResult path, Boats.Use use, boolean dry) {
        if (!path.usable()) {
            return path;
        }
        List<PathStep> steps = Boats.board(reader, path.steps(), use, dry);
        return new PathResult(path.status(), path.start(), steps, Boats.cost(steps), path.nodes(), path.micros());
    }

    /** The ticks of a path, and for one that ends early a guess at the rest. */
    private static double ticks(PathResult path, Goal goal, long start) {
        long end = path.steps().isEmpty() ? start : path.steps().getLast().to();
        return Boats.cost(path.steps()) + goal.heuristic(Pos.x(end), Pos.y(end), Pos.z(end)) * Costs.WALK;
    }

    private PathResult onFoot(NavWorld world, long start, Goal goal, PlanOptions options, BooleanSupplier cancelled) {
        PathResult first = this.search(world, start, goal, options, cancelled, false, false);
        if (!first.usable() || !this.moves.airless(first.steps(), start)) {
            return first;
        }
        // The way found swims a sealed stretch longer than one bar of air (only when nothing cheaper went round it):
        // look again without such stretches. With no way in the budget, refuse rather than swim in and leave it to
        // the safety stop under a ceiling.
        PathResult strict = this.search(world, start, goal, options, cancelled, true, false);
        if (strict.status() == PathResult.Status.FOUND || strict.status() == PathResult.Status.CANCELLED
                || first.status() == PathResult.Status.PARTIAL && strict.usable()) {
            return strict;
        }
        return new PathResult(PathResult.Status.NO_AIR, start, List.of(), first.cost(), first.nodes() + strict.nodes(),
                first.micros() + strict.micros());
    }

    private PathResult search(NavWorld world, long start, Goal goal, PlanOptions options, BooleanSupplier cancelled,
                              boolean noAirless, boolean boat) {
        long t0 = System.nanoTime();
        long deadline = t0 + options.budgetMs() * 1_000_000L;
        this.reset();
        NavReader reader = new NavReader(world);
        this.moves = new Moves(reader, options, noAirless);
        this.goal = goal;
        this.perBlock = boat ? Math.min(Costs.BOAT, this.moves.flatCost()) : this.moves.flatCost();
        this.weightScale = 1.0 / FAR_BLOCKS;

        int startNode = this.add(start, 0, goal.heuristic(Pos.x(start), Pos.y(start), Pos.z(start)), -1, 0);
        this.push(startNode);
        int best = startNode;
        int found = -1;
        int expanded = 0;
        boolean outOfBudget = false;
        boolean wasCancelled = false;
        boolean riding = options.boat() == Boats.Use.RIDING;
        Moves.Sink sink = !boat ? this::relax : (x, y, z, cost, moveKind) -> {
            double price = Boats.price(reader, this.pos[this.current], x, y, z, cost, riding, options.avoidWater());
            if (price != Moves.INF) {
                this.relax(x, y, z, price, moveKind);
            }
        };

        while (this.heapSize > 0) {
            int node = this.pop();
            this.heapIndex[node] = CLOSED;
            long p = this.pos[node];
            int x = Pos.x(p);
            int y = Pos.y(p);
            int z = Pos.z(p);
            if (goal.isAt(x, y, z)) {
                found = node;
                break;
            }
            if (this.h[node] < this.h[best] || this.h[node] == this.h[best] && this.g[node] < this.g[best]) {
                best = node;
            }
            if (++expanded >= options.maxNodes()) {
                outOfBudget = true;
                break;
            }
            if ((expanded & 511) == 0) {
                if (cancelled.getAsBoolean()) {
                    wasCancelled = true;
                    break;
                }
                if (System.nanoTime() > deadline) {
                    outOfBudget = true;
                    break;
                }
            }
            this.current = node;
            this.moves.expand(x, y, z, sink);
        }

        long micros = (System.nanoTime() - t0) / 1000;
        if (found >= 0) {
            List<PathStep> steps = this.steps(found);
            return new PathResult(PathResult.Status.FOUND, start, steps, this.g[found], expanded, micros);
        }
        List<PathStep> steps = this.steps(best);
        double progress = this.h[startNode] - this.h[best];
        if (wasCancelled) {
            return new PathResult(PathResult.Status.CANCELLED, start, steps, this.g[best], expanded, micros);
        }
        if (outOfBudget && progress >= options.minPartial() && best != startNode) {
            return new PathResult(PathResult.Status.PARTIAL, start, steps, this.g[best], expanded, micros);
        }
        return new PathResult(PathResult.Status.NO_PATH, start, steps, this.g[best], expanded, micros);
    }

    private void relax(int x, int y, int z, double cost, int moveKind) {
        double ng = this.g[this.current] + cost;
        long p = Pos.pack(x, y, z);
        int node = this.find(p);
        if (node < 0) {
            node = this.add(p, ng, this.goal.heuristic(x, y, z), this.current, moveKind);
            this.push(node);
            return;
        }
        if (this.heapIndex[node] == CLOSED || ng >= this.g[node]) {
            return;
        }
        this.g[node] = ng;
        this.parent[node] = this.current;
        this.kind[node] = (byte) moveKind;
        this.siftUp(this.heapIndex[node]);
    }

    private double f(int node) {
        double hb = this.h[node];
        double w = 1.0 + 0.5 * Math.min(1.0, hb * this.weightScale);
        return this.g[node] + hb * this.perBlock * w;
    }

    private List<PathStep> steps(int end) {
        int n = 0;
        for (int i = end; this.parent[i] >= 0; i = this.parent[i]) {
            n++;
        }
        int[] chain = new int[n + 1];
        int k = n;
        for (int i = end; i >= 0; i = this.parent[i]) {
            chain[k--] = i;
        }
        List<PathStep> out = new ArrayList<>(n);
        for (int i = 1; i <= n; i++) {
            int a = chain[i - 1];
            int b = chain[i];
            out.add(this.moves.effects(this.pos[a], this.pos[b], MoveKind.of(this.kind[b])));
        }
        return out;
    }

    // ---- node storage ----

    private void reset() {
        this.count = 0;
        this.heapSize = 0;
        Arrays.fill(this.vals, -1);
        this.used = 0;
    }

    private int add(long p, double gv, double hv, int par, int moveKind) {
        if (this.count == this.pos.length) {
            int n = this.count * 2;
            this.pos = Arrays.copyOf(this.pos, n);
            this.g = Arrays.copyOf(this.g, n);
            this.h = Arrays.copyOf(this.h, n);
            this.parent = Arrays.copyOf(this.parent, n);
            this.kind = Arrays.copyOf(this.kind, n);
            this.heapIndex = Arrays.copyOf(this.heapIndex, n);
            this.heap = Arrays.copyOf(this.heap, n);
        }
        int node = this.count++;
        this.pos[node] = p;
        this.g[node] = gv;
        this.h[node] = hv;
        this.parent[node] = par;
        this.kind[node] = (byte) moveKind;
        this.heapIndex[node] = -1;
        this.index(p, node);
        return node;
    }

    private static int hash(long p) {
        long x = p * 0x9E3779B97F4A7C15L;
        return (int) (x ^ x >>> 32);
    }

    private int find(long p) {
        int i = hash(p) & this.mask;
        while (true) {
            int v = this.vals[i];
            if (v < 0) {
                return -1;
            }
            if (this.keys[i] == p) {
                return v;
            }
            i = i + 1 & this.mask;
        }
    }

    private void index(long p, int node) {
        if (this.used * 10 >= this.keys.length * 6) {
            this.grow();
        }
        int i = hash(p) & this.mask;
        while (this.vals[i] >= 0) {
            i = i + 1 & this.mask;
        }
        this.keys[i] = p;
        this.vals[i] = node;
        this.used++;
    }

    private void grow() {
        long[] oldKeys = this.keys;
        int[] oldVals = this.vals;
        int n = oldKeys.length * 2;
        this.keys = new long[n];
        this.vals = new int[n];
        Arrays.fill(this.vals, -1);
        this.mask = n - 1;
        for (int i = 0; i < oldKeys.length; i++) {
            if (oldVals[i] >= 0) {
                int j = hash(oldKeys[i]) & this.mask;
                while (this.vals[j] >= 0) {
                    j = j + 1 & this.mask;
                }
                this.keys[j] = oldKeys[i];
                this.vals[j] = oldVals[i];
            }
        }
    }

    // ---- heap ----

    private void push(int node) {
        int i = this.heapSize++;
        this.heap[i] = node;
        this.heapIndex[node] = i;
        this.siftUp(i);
    }

    private int pop() {
        int top = this.heap[0];
        int last = this.heap[--this.heapSize];
        if (this.heapSize > 0) {
            this.heap[0] = last;
            this.heapIndex[last] = 0;
            this.siftDown(0);
        }
        return top;
    }

    private void siftUp(int i) {
        int node = this.heap[i];
        double f = this.f(node);
        while (i > 0) {
            int up = i - 1 >> 1;
            int other = this.heap[up];
            if (this.f(other) <= f) {
                break;
            }
            this.heap[i] = other;
            this.heapIndex[other] = i;
            i = up;
        }
        this.heap[i] = node;
        this.heapIndex[node] = i;
    }

    private void siftDown(int i) {
        int node = this.heap[i];
        double f = this.f(node);
        int half = this.heapSize >> 1;
        while (i < half) {
            int child = 2 * i + 1;
            int right = child + 1;
            if (right < this.heapSize && this.f(this.heap[right]) < this.f(this.heap[child])) {
                child = right;
            }
            if (f <= this.f(this.heap[child])) {
                break;
            }
            this.heap[i] = this.heap[child];
            this.heapIndex[this.heap[i]] = i;
            i = child;
        }
        this.heap[i] = node;
        this.heapIndex[node] = i;
    }
}
