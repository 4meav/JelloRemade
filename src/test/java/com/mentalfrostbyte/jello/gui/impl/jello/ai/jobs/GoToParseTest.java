package com.mentalfrostbyte.jello.gui.impl.jello.ai.jobs;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GoToParseTest {
    @Test
    void readsTheUsualForms() {
        assertEquals(new GoToParse.Coords(120, 64, -340), GoToParse.coords("120 64 -340"));
        assertEquals(new GoToParse.Coords(120, null, -340), GoToParse.coords("120, -340"));
        assertEquals(new GoToParse.Coords(120, null, -340), GoToParse.coords("x120 z-340"));
        assertEquals(new GoToParse.Coords(120, 64, -340), GoToParse.coords("X: 120 Y: 64 Z: -340"));
        assertEquals(new GoToParse.Coords(120, 64, -341), GoToParse.coords("XYZ: 120.500 / 64.00000 / -340.300"));
        assertEquals(new GoToParse.Coords(120, 64, -340), GoToParse.coords("Block: 120 64 -340"));
        assertEquals(new GoToParse.Coords(120, 64, -340), GoToParse.coords("120 64 −340"));
    }

    @Test
    void refusesWhatIsNotCoordinates() {
        assertNull(GoToParse.coords(""));
        assertNull(GoToParse.coords("village"));
        assertNull(GoToParse.coords("120"));
        assertNull(GoToParse.coords("1 2 3 4"));
        assertNull(GoToParse.coords("x120 y64"));
        assertNull(GoToParse.coords("mine 32"));
    }

    @Test
    void bearings() {
        assertEquals(0.0F, GoToParse.bearing(180.0F));
        assertEquals(90.0F, GoToParse.bearing(-90.0F));
        assertEquals(180.0F, GoToParse.bearing(0.0F));
        assertEquals("north-west", GoToParse.compass(322.0F));
        assertEquals("north", GoToParse.compass(350.0F));
        assertEquals(315.0F, GoToParse.bearing("North-west"));
        assertEquals(315.0F, GoToParse.bearing("nw"));
        assertEquals(322.0F, GoToParse.bearing("322°"));
        assertTrue(Float.isNaN(GoToParse.bearing("village")));
    }

    @Test
    void aheadFollowsTheBearing() {
        assertArrayEquals(new int[]{0, -500}, GoToParse.ahead(0.5, 0.5, 0.0F, 500));
        assertArrayEquals(new int[]{500, 0}, GoToParse.ahead(0.5, 0.5, 90.0F, 500));
        int[] nw = GoToParse.ahead(0.0, 0.0, 315.0F, 100);
        assertTrue(nw[0] < 0 && nw[1] < 0);
    }
}
