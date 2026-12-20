package com.mentalfrostbyte.jello.atlas.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

/** How high a farm dragged on the Atlas is: the map has no heights, the ground under it has. */
class AiFarmViewTest {
    @Test
    void theGroundWithALittleOverAndUnderIt() {
        assertArrayEquals(new int[]{62, 68}, AiFarmView.heights(new int[]{64, 66, 65, 64}, null));
    }

    @Test
    void aPlayerInTheBoxFarmsTheirOwnFloor() {
        // a greenhouse: the map shows its roof at 75, the player stands at 64
        assertArrayEquals(new int[]{60, 77}, AiFarmView.heights(new int[]{75, 75, 64}, 64));
    }

    @Test
    void neverHigherThanAFarmMayBe() {
        int[] cliff = {64, 64, 65, 120};
        int[] range = AiFarmView.heights(cliff, null);
        assertArrayEquals(new int[]{62, 92}, range);
        assertArrayEquals(new int[]{92, 122}, AiFarmView.heights(new int[]{64, 119, 120, 120}, null));
        assertArrayEquals(new int[]{85, 115}, AiFarmView.heights(new int[]{64, 100, 160}, 100));
    }
}
