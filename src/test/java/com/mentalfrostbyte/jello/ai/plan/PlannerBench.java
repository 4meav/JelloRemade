package com.mentalfrostbyte.jello.ai.plan;

import com.mentalfrostbyte.jello.ai.world.Nav;
import com.mentalfrostbyte.jello.ai.world.NavGrid;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * TODO(release-remove): b5-perf-ai-atlas's planning benchmark (dev only, not a test). Plans Go to segments, mining
 * digs, lake crossings, trips past mobs and by boat on {@link PlannerPerfTest}'s generated world with the engine's
 * own options, and prints the time, nodes and allocation of each kind, plus a fingerprint of every planned path
 * (status, cost, every step, block broken and placed), so a change to the planner can be checked to plan exactly the
 * same paths. {@code java ... PlannerBench <rounds> [fingerprint file]}.
 */
public final class PlannerBench {
    private PlannerBench() {
    }

    /** The engine's options ({@code JelloAiEngine#planOptions}) with a diamond pickaxe and 64 blocks, no time limit. */
    static PlanOptions engine() {
        return new PlanOptions(true, true, 64, true, 3, true, true, false, true, true,
                BreakTime.with(Nav.TOOL_PICKAXE, 8f, 3), 400_000, 600_000, PlanOptions.defaults().minPartial(), null, null);
    }

    record Trip(String kind, long start, Goal goal, PlanOptions options) {
    }

    static int surfaceY(NavGrid grid, int x, int z) {
        for (int y = 127; y > 1; y--) {
            int e = grid.entry(x, y - 1, z);
            if (Nav.floor(e) && Nav.passable(grid.entry(x, y, z), false) && Nav.passable(grid.entry(x, y + 1, z), false)) {
                return y;
            }
        }
        return 70;
    }

    static List<Trip> trips(NavGrid grid) {
        List<Trip> out = new ArrayList<>();
        PlanOptions o = engine();
        int size = PlannerPerfTest.SIZE;
        for (int i = 0; i < 16; i++) {
            // Go to segments of up to 112 blocks (Trip.FINE_RADIUS) in all directions
            double a = i * 2.399;
            int sx = size / 2 + (int) (Math.cos(a * 1.7) * 40);
            int sz = size / 2 + (int) (Math.sin(a * 1.3) * 40);
            int gx = Math.max(8, Math.min(size - 8, sx + (int) (Math.cos(a) * 105)));
            int gz = Math.max(8, Math.min(size - 8, sz + (int) (Math.sin(a) * 105)));
            out.add(new Trip("goto", Pos.pack(sx, surfaceY(grid, sx, sz), sz), Goals.near(gx, surfaceY(grid, gx, gz), gz, 2), o));
        }
        for (int i = 0; i < 8; i++) {
            // mining: to a block 12 to 40 below the surface, 10 to 30 away
            int sx = 60 + i * 23 % 180;
            int sz = 70 + i * 37 % 160;
            int bx = sx + 10 + i * 3;
            int bz = sz - 8 + i * 2;
            int by = surfaceY(grid, bx, bz) - 12 - i * 4;
            out.add(new Trip("mine", Pos.pack(sx, surfaceY(grid, sx, sz), sz), Goals.reach(bx, Math.max(6, by), bz, 4.5), o));
        }
        for (int i = 0; i < 6; i++) {
            // Keep out of water, and swimming
            int sx = 30 + i * 41 % 200;
            int sz = 40 + i * 29 % 200;
            int gx = Math.min(size - 10, sx + 100);
            int gz = Math.min(size - 10, sz + 60);
            PlanOptions dry = o.withMovement(true, 3, true, i % 2 == 0, true);
            out.add(new Trip(i % 2 == 0 ? "dry" : "swim", Pos.pack(sx, surfaceY(grid, sx, sz), sz),
                    Goals.near(gx, surfaceY(grid, gx, gz), gz, 2), dry));
        }
        for (int i = 0; i < 6; i++) {
            // past mobs: eight zombies and a creeper strewn along the way
            int sx = 50 + i * 19 % 120;
            int sz = 50 + i * 31 % 150;
            int gx = sx + 100;
            int gz = sz + 30;
            List<MobField.Mob> mobs = new ArrayList<>();
            for (int m = 0; m < 9; m++) {
                int mx = sx + 10 + m * 10;
                int mz = sz + 3 * m + (m % 3 - 1) * 4;
                mobs.add(new MobField.Mob(mx + 0.5, surfaceY(grid, mx, mz), mz + 0.5,
                        m == 4 ? MobField.CREEPER_RANGE : MobField.RANGE, m == 4 ? MobField.CREEPER_COST : MobField.COST));
            }
            out.add(new Trip("mobs", Pos.pack(sx, surfaceY(grid, sx, sz), sz), Goals.near(gx, surfaceY(grid, gx, gz), gz, 2),
                    o.withMobs(new MobField(mobs))));
        }
        for (int i = 0; i < 4; i++) {
            int sx = 40 + i * 53 % 200;
            int sz = 30 + i * 47 % 200;
            int gx = Math.min(size - 10, sx + 110);
            int gz = Math.min(size - 10, sz + 40);
            out.add(new Trip("boat", Pos.pack(sx, surfaceY(grid, sx, sz), sz), Goals.near(gx, surfaceY(grid, gx, gz), gz, 2),
                    o.withBoat(Boats.Use.CARRIED)));
        }
        return out;
    }

    static long fingerprint(PathResult r) {
        long h = 0xcbf29ce484222325L;
        h = mix(h, r.status().ordinal());
        h = mix(h, Double.doubleToLongBits(r.cost()));
        h = mix(h, r.nodes());
        for (PathStep s : r.steps()) {
            h = mix(h, s.from());
            h = mix(h, s.to());
            h = mix(h, s.kind().ordinal());
            h = mix(h, Double.doubleToLongBits(s.cost()));
            for (long b : s.breaks()) {
                h = mix(h, b);
            }
            h = mix(h, -1);
            for (long p : s.places()) {
                h = mix(h, p);
            }
            h = mix(h, -2);
        }
        return h;
    }

    private static long mix(long h, long v) {
        for (int i = 0; i < 8; i++) {
            h ^= (v >>> (i * 8)) & 0xFF;
            h *= 0x100000001b3L;
        }
        return h;
    }

    public static void main(String[] args) throws IOException {
        int rounds = args.length > 0 ? Integer.parseInt(args[0]) : 5;
        NavGrid grid = PlannerPerfTest.world(42);
        List<Trip> trips = trips(grid);
        var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long tid = Thread.currentThread().threadId();
        String[] kinds = {"goto", "mine", "dry", "swim", "mobs", "boat"};
        StringBuilder prints = new StringBuilder();
        for (int round = 0; round < rounds; round++) {
            long[][] micros = new long[kinds.length][];
            long[] bytes = new long[kinds.length];
            long[] nodes = new long[kinds.length];
            int[] n = new int[kinds.length];
            for (int k = 0; k < kinds.length; k++) {
                micros[k] = new long[trips.size()];
            }
            prints.setLength(0);
            for (Trip t : trips) {
                int k = Arrays.asList(kinds).indexOf(t.kind());
                Planner planner = new Planner();
                long b0 = threads.getThreadAllocatedBytes(tid);
                // thread CPU time: the machine is shared, wall time would count other processes' turns
                long t0 = threads.getCurrentThreadCpuTime();
                PathResult r = planner.plan(grid, t.start(), t.goal(), t.options());
                long us = (threads.getCurrentThreadCpuTime() - t0) / 1000;
                bytes[k] += threads.getThreadAllocatedBytes(tid) - b0;
                micros[k][n[k]++] = us;
                nodes[k] += r.nodes();
                prints.append(String.format(Locale.ROOT, "%s %s %d %d %016x%n", t.kind(), r.status(), r.nodes(), r.steps().size(),
                        fingerprint(r)));
            }
            StringBuilder line = new StringBuilder("round " + round + ":");
            long all = 0;
            for (int k = 0; k < kinds.length; k++) {
                long[] m = Arrays.copyOf(micros[k], n[k]);
                Arrays.sort(m);
                long sum = Arrays.stream(m).sum();
                all += sum;
                line.append(String.format(Locale.ROOT, "  %s n%d total %.1f ms p50 %.1f max %.1f ms, %d knodes, %.1f MB alloc;",
                        kinds[k], m.length, sum / 1e3, m[m.length / 2] / 1e3, m[m.length - 1] / 1e3, nodes[k] / 1000,
                        bytes[k] / 1e6));
            }
            line.append(String.format(Locale.ROOT, "  ALL %.1f ms", all / 1e3));
            System.out.println(line);
        }
        System.out.print(prints);
        if (args.length > 1) {
            Files.writeString(Path.of(args[1]), prints.toString());
        }
    }
}
