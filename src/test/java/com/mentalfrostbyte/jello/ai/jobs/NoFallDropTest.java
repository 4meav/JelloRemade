package com.mentalfrostbyte.jello.ai.jobs;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** With NoFall on, a route drops only as far as you would live through if NoFall did nothing. */
class NoFallDropTest {
    @Test
    void fullHealthDropsFarButLives() {
        // 20 health: a 19-block drop does 16 if NoFall fails, leaving 4.
        assertEquals(19, JelloAiEngine.noFallDrop(20f));
    }

    @Test
    void lowHealthKeepsDropsShort() {
        assertEquals(5, JelloAiEngine.noFallDrop(6f));
        assertEquals(0, JelloAiEngine.noFallDrop(0.5f));
    }

    @Test
    void absorptionCountsButCapped() {
        assertEquals(JelloAiEngine.NOFALL_DROP, JelloAiEngine.noFallDrop(80f));
    }
}
