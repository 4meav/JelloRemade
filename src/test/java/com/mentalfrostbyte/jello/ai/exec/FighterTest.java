package com.mentalfrostbyte.jello.ai.exec;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** When the fighter swings and when it goes back to the job (CR-B5-AI-MOBS). */
class FighterTest {
    @Test
    void swingsOnlyChargedInReachAndOnThatMob() {
        assertTrue(Fighter.strikes(true, 2.5, 1));
        assertFalse(Fighter.strikes(false, 2.5, 1), "somebody else is under the crosshair");
        assertFalse(Fighter.strikes(true, 3.2, 1), "out of vanilla's reach");
        assertFalse(Fighter.strikes(true, 2.5, 0.6f), "not charged");
    }

    @Test
    void goesBackToTheJob() {
        assertFalse(Fighter.over(100, 0));
        assertTrue(Fighter.over(100, Fighter.AWAY_TICKS + 1), "the mob is gone from reach");
        assertTrue(Fighter.over(Fighter.MAX_TICKS + 1, 0), "a mob nothing hurts");
    }
}
