package com.mentalfrostbyte.jello.ai.jobs;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** After a low-health stop it goes on well over the line that stopped it. */
class HealedTest {
    @Test
    void goesOnTwoHeartsOverTheLine() {
        assertEquals(14f, JelloAiEngine.healedAt(20, 4), 1.0E-4, "never under 70%");
        assertEquals(16f, JelloAiEngine.healedAt(20, 6), 1.0E-4);
        assertEquals(20f, JelloAiEngine.healedAt(20, 8), 1.0E-4);
        assertEquals(20f, JelloAiEngine.healedAt(20, 10), 1.0E-4, "never more than there is");
    }
}
