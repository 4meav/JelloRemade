package com.mentalfrostbyte.jello.atlas.hud;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClusterTest {
    private static List<List<Integer>> groups(float... xy) {
        float[] xs = new float[xy.length / 2];
        float[] ys = new float[xy.length / 2];
        for (int i = 0; i < xs.length; i++) {
            xs[i] = xy[i * 2];
            ys[i] = xy[i * 2 + 1];
        }
        return PingCluster.groups(xs, ys, PingCluster.RADIUS);
    }

    @Test
    void badgesWithin28PixelsStack() {
        assertEquals(List.of(List.of(0, 1), List.of(2)), groups(100, 100, 120, 110, 300, 100));
    }

    @Test
    void exactly28PixelsApartStillStacks() {
        assertEquals(1, groups(0, 0, 28, 0).size());
        assertEquals(2, groups(0, 0, 28.5F, 0).size());
    }

    @Test
    void aChainOfNearBadgesIsOneStack() {
        assertEquals(List.of(List.of(0, 1, 2, 3)), groups(0, 0, 20, 0, 40, 0, 60, 0));
    }

    @Test
    void groupsKeepInputOrder() {
        List<List<Integer>> out = groups(500, 500, 0, 0, 510, 505, 5, 5, 900, 0);
        assertEquals(List.of(List.of(0, 2), List.of(1, 3), List.of(4)), out);
    }

    @Test
    void nothingGivesNothing() {
        assertTrue(groups().isEmpty());
        assertEquals(List.of(List.of(0)), groups(1, 2));
    }
}
