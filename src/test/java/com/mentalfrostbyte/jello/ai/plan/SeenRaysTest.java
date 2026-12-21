package com.mentalfrostbyte.jello.ai.plan;

import com.mentalfrostbyte.jello.ai.world.NavGrid;
import com.mentalfrostbyte.jello.ai.world.NavWorld;
import com.mentalfrostbyte.jello.ai.world.SeenMap;
import com.mentalfrostbyte.jello.ai.world.SeenRays;
import com.mentalfrostbyte.jello.ai.world.SeenView;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Jello Legit's seen map: eye rays and sky floors (plan 3.1, 4.2). */
class SeenRaysTest {
    private static final PlanOptions BREAKING = PlanOptions.defaults().withPlace(false, 0).withBudget(500_000, 5_000);

    /** A closed stone room 9 wide (x -4..4, z 0..8), floor at y 0, roof at y 4, with a cave behind the far wall. */
    private static TestWorld room() {
        TestWorld w = new TestWorld();
        w.fill(-10, -5, -10, 10, 10, 20, '#');
        w.fill(-4, 1, 0, 4, 3, 8, '.');
        w.fill(-2, 1, 10, 2, 3, 12, '.'); // behind the wall at z 9
        return w;
    }

    @Test
    void raysSeeTheRoomButNotBehindItsWalls() {
        TestWorld w = room();
        SeenMap seen = new SeenMap();
        SeenRays rays = new SeenRays(seen);
        // standing at (0, 1, 1) looking +Z (yaw 0) level
        for (int tick = 0; tick < 20; tick++) {
            rays.cast(w, 0.5, 2.62, 1.5, 0, 0, 70, 16 / 9f, 200, 64);
        }
        assertTrue(seen.seen(0, 2, 8), "air in front is seen");
        assertTrue(seen.seen(0, 2, 9), "the far wall's face is seen");
        assertFalse(seen.seen(0, 2, 10), "nothing behind the wall");
        assertFalse(seen.seen(0, 2, 11));
        assertFalse(seen.seen(0, 2, -1), "nothing behind the player");
        assertTrue(seen.seen(-4, 2, 8) || seen.seen(4, 2, 8), "the view spreads sideways");
    }

    @Test
    void lookingDownSeesTheFloor() {
        TestWorld w = room();
        SeenMap seen = new SeenMap();
        SeenRays rays = new SeenRays(seen);
        for (int tick = 0; tick < 10; tick++) {
            rays.cast(w, 0.5, 2.62, 1.5, 0, 60, 70, 16 / 9f, 200, 64);
        }
        assertTrue(seen.seen(0, 0, 3), "floor ahead");
        assertFalse(seen.seen(0, -1, 3), "not under the floor");
    }

    @Test
    void aroundMarksThePlayersBlocks() {
        SeenMap seen = new SeenMap();
        new SeenRays(seen).around(5, 1, 5, 1);
        assertTrue(seen.seen(5, 0, 5));
        assertTrue(seen.seen(6, 2, 4));
        assertTrue(seen.seen(5, 3, 5));
        assertFalse(seen.seen(7, 1, 5));
    }

    @Test
    void skyFloorCountsAsSeenForPlanning() {
        TestWorld w = new TestWorld();
        w.fill(-32, -16, -32, 32, 0, 32, '#');
        // without a sky floor, the open air over the surface counts as stone in Legit
        SeenMap seen = new SeenMap();
        PathResult blind = new Planner().plan(new SeenView(w, seen), Pos.pack(0, 1, 0), Goals.block(0, 1, 12), BREAKING);
        assertTrue(blind.breakCount() > 0);

        short[] floor = new short[256];
        java.util.Arrays.fill(floor, (short) 0);
        for (int cx = -2; cx <= 1; cx++) {
            for (int cz = -2; cz <= 1; cz++) {
                seen.setSky(cx, cz, floor);
            }
        }
        assertTrue(seen.seen(3, 0, 3));
        assertTrue(seen.seen(3, 40, 3));
        assertFalse(seen.seen(3, -1, 3));
        PathResult open = new Planner().plan(new SeenView(w, seen), Pos.pack(0, 1, 0), Goals.block(0, 1, 12), BREAKING);
        assertEquals(PathResult.Status.FOUND, open.status());
        assertEquals(0, open.breakCount());
    }

    @Test
    void trimDropsFarSections() {
        SeenMap seen = new SeenMap();
        seen.mark(0, 0, 0);
        seen.mark(-40 * 16, 0, 0);
        seen.mark(0, 70, 70 * 16);
        seen.setSky(-70, 0, new short[256]);
        seen.trim(0, 0, 64);
        assertTrue(seen.seen(0, 0, 0));
        assertTrue(seen.seen(-40 * 16, 0, 0));
        assertFalse(seen.seen(0, 70, 70 * 16));
        assertEquals(null, seen.sky(-70, 0));
    }

    /**
     * Rays through the live nav cache (which keeps the sections of one cast) mark the same bits as through a world read
     * block by block, over a mixed cave with water, lava, glass and gaps of unknown.
     */
    @Test
    void theNavCacheSeesTheSameAsBlockByBlock() {
        TestWorld w = new TestWorld();
        java.util.Random random = new java.util.Random(7);
        char[] kinds = "...................................................#wGLHS".toCharArray();
        for (int x = -32; x <= 32; x++) {
            for (int z = -32; z <= 32; z++) {
                for (int y = -16; y < 48; y++) {
                    w.set(x, y, z, kinds[random.nextInt(kinds.length)]);
                }
            }
        }
        double[][] eyes = {{0.5, 2.62, 1.5}, {-20.3, 30.1, 7.7}, {15.9, -10.4, -25.2}, {3.3, 15.5, 3.3}};
        assertTrue(sameMarks(w, 3, eyes) > 20, "the rays reached many sections");
    }

    /** As above over open land wider than the cast's cache (16 sections), so far sections share its slots. */
    @Test
    void farRaysSeeTheSameAsBlockByBlock() {
        TestWorld w = new TestWorld(-200, -200, 200, 200, -16, 48);
        java.util.Random random = new java.util.Random(8);
        w.fill(-200, -16, -200, 200, -1, 200, '#');
        for (int i = 0; i < 3000; i++) {
            int x = random.nextInt(401) - 200;
            int z = random.nextInt(401) - 200;
            w.fill(x, 0, z, x, random.nextInt(30), z, "#wGS".charAt(random.nextInt(4)));
        }
        double[][] eyes = {{0.5, 20.6, 0.5}, {-70.2, 40.1, 60.8}, {120.5, 10.6, -90.5}};
        assertTrue(sameMarks(w, 13, eyes) > 200, "the rays reached many sections");
    }

    /** Casts from each eye at many angles both ways; returns how many sections got bits. */
    private static int sameMarks(TestWorld w, int range, double[][] eyes) {
        NavGrid grid = new NavGrid(w.table(), w.minY(), w.maxY());
        for (int sx = -range; sx < range; sx++) {
            for (int sz = -range; sz < range; sz++) {
                for (int sy = -1; sy <= 2; sy++) {
                    if ((sx + sz + sy & 7) != 0 && w.section(sx, sy, sz) != null) { // some sections stay unknown
                        grid.put(sx, sy, sz, w.section(sx, sy, sz));
                    }
                }
            }
        }
        // The same sections read block by block (the default NavWorld.entry), as every ray did before.
        NavWorld plain = new NavWorld() {
            @Override
            public com.mentalfrostbyte.jello.ai.world.NavTable table() {
                return grid.table();
            }

            @Override
            public com.mentalfrostbyte.jello.ai.world.NavSection section(int sx, int sy, int sz) {
                return grid.section(sx, sy, sz);
            }

            @Override
            public int minY() {
                return grid.minY();
            }

            @Override
            public int maxY() {
                return grid.maxY();
            }

            @Override
            public boolean columnLoaded(int x, int z) {
                return grid.columnLoaded(x, z);
            }
        };
        SeenMap bySection = new SeenMap();
        SeenMap reference = new SeenMap();
        SeenRays b = new SeenRays(bySection);
        SeenRays c = new SeenRays(reference);
        for (double[] eye : eyes) {
            for (int yaw = 0; yaw < 360; yaw += 45) {
                for (int pitch = -90; pitch <= 90; pitch += 30) {
                    b.cast(grid, eye[0], eye[1], eye[2], yaw, pitch, 70, 16 / 9f, 200, 128);
                    c.cast(plain, eye[0], eye[1], eye[2], yaw, pitch, 70, 16 / 9f, 200, 128);
                }
            }
        }
        int sections = 0;
        for (int sx = -range; sx < range; sx++) {
            for (int sz = -range; sz < range; sz++) {
                for (int sy = -1; sy <= 2; sy++) {
                    long key = NavWorld.sectionKey(sx, sy, sz);
                    assertArrayEquals(reference.words(key), bySection.words(key), "section " + sx + " " + sy + " " + sz);
                    sections += bySection.words(key) != null ? 1 : 0;
                }
            }
        }
        return sections;
    }
}
