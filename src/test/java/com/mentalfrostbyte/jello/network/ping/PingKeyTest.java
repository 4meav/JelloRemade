package com.mentalfrostbyte.jello.network.ping;

import com.mentalfrostbyte.jello.network.ping.PingKey.Action;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PingKeyTest {
    private final PingKey key = new PingKey();
    private long now = 1_000_000L;

    private Action tick(boolean pressed, boolean down) {
        this.now += 50L;
        return this.key.update(pressed, down, this.now, true, true);
    }

    @Test
    void aShortPressIsATap() {
        assertEquals(Action.PRESS, tick(true, true));
        assertEquals(Action.NONE, tick(false, true));
        assertEquals(Action.TAP, tick(false, false));
        assertEquals(Action.NONE, tick(false, false));
    }

    @Test
    void holdingOpensTheWheelOnceAndReleaseSendsNothingMore() {
        assertEquals(Action.PRESS, tick(true, true));
        assertEquals(Action.NONE, tick(false, true));
        assertEquals(Action.NONE, tick(false, true));
        assertEquals(Action.NONE, tick(false, true));
        assertEquals(Action.WHEEL, tick(false, true)); // 200 ms
        assertEquals(Action.NONE, tick(false, true));
        assertEquals(Action.NONE, tick(false, false));
    }

    @Test
    void withTheWheelOffAHoldIsATap() {
        assertEquals(Action.PRESS, this.key.update(true, true, 0L, false, true));
        assertEquals(Action.NONE, this.key.update(false, true, 600L, false, true));
        assertEquals(Action.TAP, this.key.update(false, false, 700L, false, true));
    }

    @Test
    void aSecondTapSoonAfterIsADoubleTap() {
        assertEquals(Action.PRESS, tick(true, true));
        assertEquals(Action.TAP, tick(false, false));
        assertEquals(Action.NONE, tick(false, false));
        assertEquals(Action.PRESS, tick(true, true)); // 150 ms after the first went down
        assertEquals(Action.DOUBLE_TAP, tick(false, false));
        // a third tap starts over
        assertEquals(Action.PRESS, tick(true, true));
        assertEquals(Action.TAP, tick(false, false));
    }

    @Test
    void aSecondTapTooLateIsATap() {
        assertEquals(Action.PRESS, this.key.update(true, true, 0L, true, true));
        assertEquals(Action.TAP, this.key.update(false, false, 80L, true, true));
        assertEquals(Action.PRESS, this.key.update(true, true, 500L, true, true));
        assertEquals(Action.TAP, this.key.update(false, false, 560L, true, true));
    }

    @Test
    void doubleTapOffMeansTwoTaps() {
        assertEquals(Action.PRESS, this.key.update(true, true, 0L, true, false));
        assertEquals(Action.TAP, this.key.update(false, false, 50L, true, false));
        assertEquals(Action.PRESS, this.key.update(true, true, 100L, true, false));
        assertEquals(Action.TAP, this.key.update(false, false, 150L, true, false));
    }

    @Test
    void aPressAndReleaseBetweenTwoTicksStillTaps() {
        assertEquals(Action.PRESS, tick(true, false));
        assertEquals(Action.TAP, tick(false, false));
    }

    @Test
    void cancelForgetsAPressAndWaitsForTheKeyToComeUp() {
        assertEquals(Action.PRESS, tick(true, true));
        this.key.cancel();
        // still held after a screen closed: nothing until it is let go and pressed again
        assertEquals(Action.NONE, tick(false, true));
        assertEquals(Action.NONE, tick(false, true));
        assertEquals(Action.NONE, tick(false, false));
        assertEquals(Action.PRESS, tick(true, true));
        assertEquals(Action.TAP, tick(false, false));
    }
}
