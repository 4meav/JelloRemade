package com.mentalfrostbyte.jello.ai.exec;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
    void freecamSharesTheKeysOnlyWhileJelloAiWalks() {
        assertEquals(MoveKeys.Share.PLAYER, MoveKeys.share(false, false));
        assertEquals(MoveKeys.Share.PLAYER, MoveKeys.share(false, true), "no camera: Jello AI's walk as always");
        assertEquals(MoveKeys.Share.CAMERA, MoveKeys.share(true, false), "Freecam alone: the player stands still");
        assertEquals(MoveKeys.Share.BOTH, MoveKeys.share(true, true));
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
