package com.mentalfrostbyte.jello.pathing.hud;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

/** The Jello AI card and MiniMap 2 share the left side of the screen without lying on each other. */
class PathProgressElementTest {
    private static final int W = 360;
    private static final int H = 235;

    @Test
    void withoutAMapTheCardStaysWhereItWas() {
        assertArrayEquals(new int[]{10, 300}, PathProgressElement.place(null, W, H, 1080));
    }

    @Test
    void aMapThatEndsAboveTheCardLeavesItThere() {
        assertArrayEquals(new int[]{10, 300}, PathProgressElement.place(new int[]{10, 109, 150, 173}, W, H, 1080));
    }

    @Test
    void aMapUnderTabGuiPushesTheCardBelowIt() {
        assertArrayEquals(new int[]{10, 453}, PathProgressElement.place(new int[]{10, 270, 150, 173}, W, H, 1080));
        assertArrayEquals(new int[]{10, 453}, PathProgressElement.place(new int[]{10, 270, 150, 173}, W, H, 720));
    }

    @Test
    void aMapThePlayerPutElsewhereDoesNotMoveTheCard() {
        assertArrayEquals(new int[]{10, 300}, PathProgressElement.place(new int[]{1700, 300, 150, 173}, W, H, 1080));
        assertArrayEquals(new int[]{10, 300}, PathProgressElement.place(new int[]{10, 700, 150, 173}, W, H, 1080));
    }

    @Test
    void withNoRoomBelowTheCardStandsBesideTheMap() {
        assertArrayEquals(new int[]{170, 300}, PathProgressElement.place(new int[]{10, 270, 150, 173}, W, H, 480));
    }
}
