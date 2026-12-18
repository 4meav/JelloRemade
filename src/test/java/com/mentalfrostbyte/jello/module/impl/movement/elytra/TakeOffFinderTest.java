package com.mentalfrostbyte.jello.module.impl.movement.elytra;

import java.util.function.IntBinaryOperator;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** "Walk to a high spot first": which spot it walks to before taking off. Flat ground at 64, the destination far east. */
class TakeOffFinderTest {
    private static final double TO_X = 500.5;
    private static final double TO_Z = 0.5;

    /** Solid everywhere; columns higher than {@code leavesAbove} are a tree's leaves. */
    private static TerrainView view(IntBinaryOperator ground, int leavesAbove) {
        return new TerrainView() {
            @Override
            public int ground(int x, int z) {
                return ground.applyAsInt(x, z);
            }

            @Override
            public Surface surface(int x, int z) {
                return this.ground(x, z) > leavesAbove ? Surface.LEAVES : Surface.SOLID;
            }
        };
    }

    private static TerrainView view(IntBinaryOperator ground) {
        return view(ground, Integer.MAX_VALUE);
    }

    /** A 5 × 5 hilltop {@code height} above the plain, its west edge {@code at} blocks east of you. */
    private static IntBinaryOperator hill(int at, int height) {
        return (x, z) -> x >= at && x < at + 5 && Math.abs(z) <= 2 ? 64 + height : 64;
    }

    private static TakeOffFinder.Spot find(TerrainView terrain) {
        return TakeOffFinder.find(terrain, 0.5, 64.0, 0.5, TO_X, TO_Z);
    }

    @Test
    void flatGroundTakesOffWhereYouStand() {
        assertNull(find(view((x, z) -> 64)));
    }

    @Test
    void aHillAheadIsWorthTheWalk() {
        assertEquals(new TakeOffFinder.Spot(10, 74, 0), find(view(hill(10, 10))));
    }

    @Test
    void aSmallBumpIsNot() {
        assertNull(find(view(hill(6, TakeOffFinder.MIN_GAIN - 1))));
    }

    @Test
    void aHillTowardsTheDestinationBeatsOneBehindYou() {
        IntBinaryOperator ahead = hill(12, 10);
        IntBinaryOperator behind = hill(-16, 10);
        TakeOffFinder.Spot spot = find(view((x, z) -> Math.max(ahead.applyAsInt(x, z), behind.applyAsInt(x, z))));
        assertEquals(new TakeOffFinder.Spot(12, 74, 0), spot);
    }

    @Test
    void underATreeItWalksOutToOpenSky() {
        // leaves to Y 72 within 3 blocks of you: the nearest open spot with no leaves beside it, towards the destination
        TerrainView forest = view((x, z) -> Math.abs(x) <= 3 && Math.abs(z) <= 3 ? 72 : 64, 64);
        assertEquals(new TakeOffFinder.Spot(5, 64, 0), find(forest));
    }

    @Test
    void aWallAheadSendsYouOnTop() {
        // a cliff to Y 80 from 3 blocks east: the climb from here would hit it
        assertEquals(new TakeOffFinder.Spot(3, 80, 0), find(view((x, z) -> x >= 3 ? 80 : 64)));
    }
}
