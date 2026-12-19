package com.mentalfrostbyte.jello.ai.exec;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MoveKeysTest {
    @Test
    void aMovementKeyCountsAsMoving() {
        MoveKeys keys = new MoveKeys();
        assertFalse(keys.moved(false, false));
        assertTrue(keys.moved(true, false));
        assertTrue(keys.moved(true, false), "held");
    }

    @Test
    void typingInAScreenOrFlyingFreecamDoesNot() {
        MoveKeys keys = new MoveKeys();
        assertFalse(keys.moved(true, true));
        assertFalse(keys.moved(false, true));
        assertFalse(keys.moved(true, true));
    }

    @Test
    void aKeyStillHeldWhenTheScreenClosesCountsOnlyOnceLetGoAndPressedAgain() {
        MoveKeys keys = new MoveKeys();
        keys.moved(true, true);
        assertFalse(keys.moved(true, false), "the W typed last, still down");
        assertFalse(keys.moved(true, false));
        assertFalse(keys.moved(false, false));
        assertTrue(keys.moved(true, false));
    }
}
