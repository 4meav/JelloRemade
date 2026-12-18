package com.mentalfrostbyte.jello.gui.loading;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LoadingScreensTest {
    @Test
    void theDotsAreTheChunksNearestFirst() {
        int[][] dots = LoadingScreens.take(10);
        assertEquals(441, dots.length);
        assertArrayEquals(new int[]{0, 0}, dots[0]);
        for (int i = 1; i < dots.length; i++) {
            int before = dots[i - 1][0] * dots[i - 1][0] + dots[i - 1][1] * dots[i - 1][1];
            int now = dots[i][0] * dots[i][0] + dots[i][1] * dots[i][1];
            assertTrue(before <= now, "dot " + i + " is nearer than the one before it");
        }
    }

    @Test
    void aSmallSpawnAreaHasOneDotPerChunk() {
        assertEquals(25, LoadingScreens.take(2).length);
        assertEquals(441, LoadingScreens.take(20).length);
    }

    @Test
    void durationsReadAsHoursAndMinutes() {
        assertEquals("1 min", LoadingScreens.duration(5_000L));
        assertEquals("48 min", LoadingScreens.duration(48 * 60_000L));
        assertEquals("1 h 12 min", LoadingScreens.duration(72 * 60_000L));
        assertEquals("2 h 5 min", LoadingScreens.duration(125 * 60_000L));
    }
}
