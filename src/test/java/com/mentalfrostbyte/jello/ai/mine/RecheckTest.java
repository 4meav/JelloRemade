package com.mentalfrostbyte.jello.ai.mine;

import com.mentalfrostbyte.jello.ai.plan.Pos;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The look back over a dug area (CR-B5-AI-RECHECK): lag is dug again, protection ends it. */
class RecheckTest {
    private static Recheck dug(int n) {
        Recheck r = new Recheck();
        for (int x = 0; x < n; x++) {
            r.dug(Pos.pack(x, 10, 0));
        }
        return r;
    }

    /** One round: digs all that came back; {@code gone} says which stay gone. Returns how many it dug. */
    private static int round(Recheck r, LongOpenHashSet world, boolean stays) {
        int n = 0;
        for (long p = r.next(Pos.pack(0, 10, 0)); p != Long.MIN_VALUE; p = r.next(Pos.pack(0, 10, 0))) {
            if (stays) {
                world.remove(p);
            }
            r.drop(p);
            n++;
        }
        return n;
    }

    @Test
    void nothingCameBack() {
        Recheck r = dug(20);
        assertFalse(r.look(p -> false));
        assertEquals(Long.MIN_VALUE, r.next(0));
        assertEquals(20, r.count());
    }

    @Test
    void lagIsDugAgainNearestFirst() {
        Recheck r = dug(20);
        LongOpenHashSet world = new LongOpenHashSet(new long[]{Pos.pack(15, 10, 0), Pos.pack(3, 10, 0)});
        assertTrue(r.look(world::contains));
        assertEquals(Pos.pack(3, 10, 0), r.next(Pos.pack(0, 10, 0)));
        assertEquals(2, round(r, world, true));
        assertFalse(r.look(world::contains), "all gone now");
        r.dug(Pos.pack(3, 10, 0));
        assertEquals(20, r.count(), "a block dug twice counts once");
    }

    @Test
    void aProtectedAreaEndsAfterOneRound() {
        Recheck r = dug(500);
        LongOpenHashSet world = new LongOpenHashSet();
        for (int x = 0; x < 500; x++) {
            world.add(Pos.pack(x, 10, 0));
        }
        assertTrue(r.look(world::contains));
        assertEquals(500, round(r, world, false));
        assertFalse(r.look(world::contains), "every block came back again: no use");
    }

    @Test
    void whatLiesBehindAStubbornBlockIsDugToo() {
        Recheck r = dug(10);
        long stuck = Pos.pack(5, 10, 0);
        long behind = Pos.pack(5, 10, 1);
        r.stubborn(stuck);
        r.skipped(stuck);
        r.skipped(behind);
        LongOpenHashSet world = new LongOpenHashSet(new long[]{stuck, behind});
        assertTrue(r.look(world::contains));
        assertEquals(2, round(r, world, false));
        r.dug(behind);
        world.remove(behind);
        assertTrue(r.look(world::contains), "the stubborn one gets its rounds");
        assertFalse(r.hopeless(world::contains), "the rest stays gone");
        assertEquals(11, r.count());
    }

    @Test
    void aProtectedAreaIsLeftEarly() {
        Recheck r = new Recheck();
        LongOpenHashSet world = new LongOpenHashSet();
        for (int row = 0; row < Recheck.STUBBORN; row++) {
            assertFalse(r.hopeless(world::contains), "row " + row);
            long first = Pos.pack(0, 10, row);
            world.add(first);
            world.add(Pos.pack(1, 10, row));
            r.dug(first);
            r.stubborn(first);
            r.skipped(Pos.pack(1, 10, row));
        }
        assertTrue(r.hopeless(world::contains));
        // a small one ends by itself: one more try of the dug ones, none of the skipped
        assertTrue(r.look(world::contains));
        assertEquals(Recheck.STUBBORN, round(r, world, false));
        assertFalse(r.look(world::contains));
    }

    @Test
    void aFewStubbornBlocksEndAfterTheRounds() {
        Recheck r = dug(5);
        LongOpenHashSet world = new LongOpenHashSet(new long[]{Pos.pack(2, 10, 0)});
        for (int i = 0; i < Recheck.ROUNDS; i++) {
            assertTrue(r.look(world::contains), "round " + i);
            assertEquals(1, round(r, world, false));
        }
        assertFalse(r.look(world::contains));
    }
}
