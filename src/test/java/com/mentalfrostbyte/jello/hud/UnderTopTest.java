package com.mentalfrostbyte.jello.hud;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The Look Info card keeps clear of the compass and the status pill at the top centre. */
class UnderTopTest {
    private static final int W = 260;
    private static final int H = 80;
    private static final int X = (1920 - W) / 2;
    private static final float[] COMPASS = {660, 30, 1260, 90};
    private static final float[] PILL = {860, 8, 1060, 40};

    @Test
    void withNothingThereTheCardKeepsItsPlace() {
        assertEquals(14, UnderTop.clear(14, X, W, H, 1080, null, null));
    }

    @Test
    void itGoesBelowWhatShows() {
        assertEquals(96, UnderTop.clear(14, X, W, H, 1080, COMPASS, null));
        assertEquals(46, UnderTop.clear(14, X, W, H, 1080, null, PILL));
    }

    @Test
    void itGoesBelowBothInEitherOrder() {
        float[] dropped = {660, 44, 1260, 104}; // the compass below the pill
        assertEquals(110, UnderTop.clear(14, X, W, H, 1080, dropped, PILL));
        assertEquals(110, UnderTop.clear(14, X, W, H, 1080, PILL, dropped));
        float[] lower = {660, 100, 1260, 160}; // only in the way once the card is below the pill
        assertEquals(166, UnderTop.clear(14, X, W, H, 1080, lower, PILL));
    }

    @Test
    void whatThePlayerPutElsewhereDoesNotMoveIt() {
        assertEquals(14, UnderTop.clear(14, X, W, H, 1080, new float[]{0, 30, 600, 90}, new float[]{860, 900, 1060, 932}));
    }

    @Test
    void itNeverGoesOntoTheCrosshair() {
        assertEquals(14, UnderTop.clear(14, X, W, H, 360, COMPASS, null));
    }
}
