package com.mentalfrostbyte.jello.ai.plan;

import com.mentalfrostbyte.jello.ai.world.Nav;
import com.mentalfrostbyte.jello.ai.world.NavGrid;
import com.mentalfrostbyte.jello.ai.world.NavSection;
import com.mentalfrostbyte.jello.ai.world.NavTable;
import com.mentalfrostbyte.jello.ai.world.ColumnSummary;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Plan 3.7 budgets on a generated hilly world with caves. The strict budgets run with {@code -Djello.perf=true}
 * (a loaded CI machine would make them flaky); the always-on check is loose.
 */
class PlannerPerfTest {
    private static final int SIZE = 320;

    /** Hills of dirt over stone with noise caves, as a live {@link NavGrid}. */
    static NavGrid world(long seed) {
        NavTable table = new NavTable();
        int stone = table.intern(Nav.entry(Nav.SHAPE_FULL, 0, 1.5f, Nav.TOOL_PICKAXE, true, 0));
        int dirt = table.intern(Nav.entry(Nav.SHAPE_FULL, 0, 0.5f, Nav.TOOL_SHOVEL, false, 0));
        int water = table.intern(Nav.entry(Nav.SHAPE_OPEN, Nav.F_WATER | Nav.F_SOURCE | Nav.F_REPLACEABLE, -1, 0, false, 0));
        int leaves = table.intern(Nav.entry(Nav.SHAPE_FULL, 0, 0.2f, Nav.TOOL_HOE, false, 0));
        NavGrid grid = new NavGrid(table, 0, 128);
        int chunks = SIZE / 16;
        for (int cx = 0; cx < chunks; cx++) {
            for (int cz = 0; cz < chunks; cz++) {
                short[] surface = new short[256];
                for (int sy = 0; sy < 8; sy++) {
                    byte[] ids = new byte[4096];
                    for (int lx = 0; lx < 16; lx++) {
                        for (int lz = 0; lz < 16; lz++) {
                            int x = cx * 16 + lx;
                            int z = cz * 16 + lz;
                            int h = height(seed, x, z);
                            surface[lz << 4 | lx] = (short) h;
                            for (int ly = 0; ly < 16; ly++) {
                                int y = sy * 16 + ly;
                                int id;
                                if (y > h) {
                                    id = y <= 60 ? water : NavTable.ID_AIR;
                                    if (y == h + 1 && h > 62 && hash(seed + 7, x, 0, z) % 97 == 0) {
                                        id = leaves;
                                    }
                                } else if (y > h - 3) {
                                    id = dirt;
                                } else {
                                    id = cave(seed, x, y, z) ? NavTable.ID_AIR : stone;
                                }
                                ids[NavSection.index(lx, ly, lz)] = (byte) id;
                            }
                        }
                    }
                    grid.put(cx, sy, cz, NavSection.of(ids));
                }
                grid.putColumn(cx, cz, new ColumnSummary(surface, 0, 0, true));
            }
        }
        return grid;
    }

    private static int hash(long seed, int x, int y, int z) {
        long h = seed ^ x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L;
        h ^= h >>> 31;
        h *= 0xBF58476D1CE4E5B9L;
        h ^= h >>> 29;
        return (int) (h & 0x7FFFFFFF);
    }

    private static double smooth(long seed, double x, double z, int cell) {
        int x0 = (int) Math.floor(x / cell);
        int z0 = (int) Math.floor(z / cell);
        double fx = x / cell - x0;
        double fz = z / cell - z0;
        double a = hash(seed, x0, 0, z0) / (double) Integer.MAX_VALUE;
        double b = hash(seed, x0 + 1, 0, z0) / (double) Integer.MAX_VALUE;
        double c = hash(seed, x0, 0, z0 + 1) / (double) Integer.MAX_VALUE;
        double d = hash(seed, x0 + 1, 0, z0 + 1) / (double) Integer.MAX_VALUE;
        double sx = fx * fx * (3 - 2 * fx);
        double sz = fz * fz * (3 - 2 * fz);
        return (a * (1 - sx) + b * sx) * (1 - sz) + (c * (1 - sx) + d * sx) * sz;
    }

    private static int height(long seed, int x, int z) {
        return 58 + (int) (smooth(seed, x, z, 32) * 14 + smooth(seed + 1, x, z, 9) * 4);
    }

    private static boolean cave(long seed, int x, int y, int z) {
        double n = smooth(seed + 3, x + y * 0.7, z - y * 0.5, 12) + smooth(seed + 5, x - y * 0.4, z + y * 0.9, 7) * 0.5;
        return y > 4 && n > 1.05;
    }

    private static int surfaceY(NavGrid grid, int x, int z) {
        for (int y = 127; y > 1; y--) {
            int e = grid.entry(x, y - 1, z);
            if (Nav.floor(e) && Nav.passable(grid.entry(x, y, z), false) && Nav.passable(grid.entry(x, y + 1, z), false)) {
                return y;
            }
        }
        return 70;
    }

    private static long[] timings(int runs, int distance, PlanOptions options) {
        NavGrid grid = world(42);
        Planner planner = new Planner();
        long[] micros = new long[runs];
        int ok = 0;
        for (int i = 0; i < runs; i++) {
            int sx = 40 + i * 7 % 200;
            int sz = 60 + i * 13 % 150;
            int gx = Math.min(SIZE - 10, sx + distance);
            int gz = sz + i % 9 - 4;
            long start = Pos.pack(sx, surfaceY(grid, sx, sz), sz);
            PathResult r = planner.plan(grid, start, Goals.near(gx, surfaceY(grid, gx, gz), gz, 1), options);
            micros[i] = r.micros();
            if (r.status() == PathResult.Status.FOUND) {
                ok++;
            }
        }
        assertTrue(ok >= runs * 3 / 4, "most plans must be found, found " + ok + " of " + runs);
        Arrays.sort(micros);
        return micros;
    }

    private static final PlanOptions OPTIONS = PlanOptions.defaults().withPlace(true, 64)
            .withTools(BreakTime.with(Nav.TOOL_PICKAXE, 8f, 3)).withBudget(200_000, 2_000);

    @Test
    void hundredBlocksLoose() {
        long[] micros = timings(12, 100, OPTIONS);
        long median = micros[micros.length / 2];
        System.out.println("[ai-perf] 100-block plans, micros sorted: " + Arrays.toString(micros));
        assertTrue(median < 1_000_000, "median " + median + " us");
    }

    @Test
    @EnabledIfSystemProperty(named = "jello.perf", matches = "true")
    void hundredBlocksBudget() {
        // Warm up the JIT first, as a long session would be.
        timings(20, 100, OPTIONS);
        long[] micros = timings(40, 100, OPTIONS);
        long median = micros[micros.length / 2];
        long p95 = micros[(int) (micros.length * 0.95) - 1];
        System.out.println("[ai-perf] median " + median + " us, p95 " + p95 + " us");
        assertTrue(median <= 30_000, "median " + median);
        assertTrue(p95 <= 100_000, "p95 " + p95);
    }
}
