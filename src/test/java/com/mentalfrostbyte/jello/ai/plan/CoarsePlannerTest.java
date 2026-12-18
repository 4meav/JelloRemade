package com.mentalfrostbyte.jello.ai.plan;

import com.mentalfrostbyte.jello.ai.world.ColumnSummary;
import com.mentalfrostbyte.jello.ai.world.NavWorld;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoarsePlannerTest {
    private static ColumnSummary land(int water) {
        return new ColumnSummary(new short[256], water, 0, true);
    }

    @Test
    void goesAroundALake() {
        Map<Long, ColumnSummary> columns = new HashMap<>();
        for (int x = -20; x <= 20; x++) {
            for (int z = -20; z <= 20; z++) {
                boolean lake = x >= -3 && x <= 3 && z >= -6 && z <= 6;
                columns.put(NavWorld.columnKey(x, z), land(lake ? 255 : 0));
            }
        }
        List<Long> path = CoarsePlanner.corridor((cx, cz) -> columns.get(NavWorld.columnKey(cx, cz)), -10, 0, 10, 0);
        assertEquals(NavWorld.columnKey(10, 0), path.getLast());
        for (long key : path) {
            int x = (int) (key >> 32);
            int z = (int) key;
            assertTrue(!(x >= -3 && x <= 3 && Math.abs(z) <= 6), "crossed the lake at " + x + " " + z);
        }
    }

    @Test
    void farGoalsAreClamped() {
        List<Long> path = CoarsePlanner.corridor((cx, cz) -> null, 0, 0, 1000, 0);
        int lastX = (int) (path.getLast() >> 32);
        assertEquals(CoarsePlanner.REACH, lastX);
    }

    @Test
    void frontierFollowsTheDirection() {
        Map<Long, ColumnSummary> columns = new HashMap<>();
        for (int x = -5; x <= 5; x++) {
            for (int z = -5; z <= 5; z++) {
                columns.put(NavWorld.columnKey(x, z), land(0));
            }
        }
        long north = CoarsePlanner.frontier((cx, cz) -> columns.get(NavWorld.columnKey(cx, cz)), 0, 0, 10, 0, -1);
        assertNotEquals(Long.MIN_VALUE, north);
        assertEquals(-6, (int) north);
        long any = CoarsePlanner.frontier((cx, cz) -> columns.get(NavWorld.columnKey(cx, cz)), 0, 0, 10, 0, 0);
        assertNotEquals(Long.MIN_VALUE, any);
    }
}
