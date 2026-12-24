package com.mentalfrostbyte.jello.ai.jobs;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KnownBlocksTest {
    /** Stone fills the list with one section: that must be the player's, not the bottom of the world. */
    @Test
    void sectionsAroundThePlayerComeFirst() {
        assertArrayEquals(new int[]{2, 1, 3, 0, 4, 5}, KnownBlocks.nearestFirst(6, 2));
        assertArrayEquals(new int[]{0, 1, 2}, KnownBlocks.nearestFirst(3, -4), "below the world");
        assertArrayEquals(new int[]{2, 1, 0}, KnownBlocks.nearestFirst(3, 9), "above it");
    }

    /** A pass from another place doesn't answer for here, and an old one doesn't end a job. */
    @Test
    void anOldLookDoesNotCount() {
        assertTrue(KnownBlocks.far(0, 0, 5, 0));
        assertFalse(KnownBlocks.far(0, 0, 4, -4));
        KnownBlocks known = new KnownBlocks();
        assertFalse(known.published(known.again()));
    }
}
