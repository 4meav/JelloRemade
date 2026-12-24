package com.mentalfrostbyte.jello.ai.exec;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** One block the server keeps putting back (CR-B5-AI-RECHECK). */
class SameBlockTest {
    @Test
    void threeTimesIsEnough() {
        SameBlock s = new SameBlock();
        for (int i = 0; i < SameBlock.TIMES; i++) {
            assertFalse(s.tooOften(5, i * 40), "break " + i);
            s.broke(5, i * 40);
        }
        assertTrue(s.tooOften(5, 120));
        assertFalse(s.tooOften(6, 120), "only that block");
        s.forget();
        assertFalse(s.tooOften(5, 120));
    }

    @Test
    void aCropThatGrewAgainIsANewBlock() {
        SameBlock s = new SameBlock();
        for (int round = 0; round < 10; round++) {
            int now = round * (SameBlock.WINDOW + 1);
            assertFalse(s.tooOften(5, now), "round " + round);
            s.broke(5, now);
        }
    }

    @Test
    void aPillarPutThereAgainIsNoBlockThatComesBack() {
        SameBlock s = new SameBlock();
        for (int i = 0; i < 10; i++) {
            s.placed(5);
            assertFalse(s.tooOften(5, i * 40), "pillar " + i);
            s.broke(5, i * 40);
        }
    }

    @Test
    void aLongJobForgetsOldBlocksOnly() {
        SameBlock s = new SameBlock();
        for (int i = 0; i < 5000; i++) {
            s.broke(1000 + i, i);
        }
        for (int i = 0; i < SameBlock.TIMES; i++) {
            s.broke(5, 5000 + i);
        }
        s.broke(7, 5010);
        assertTrue(s.tooOften(5, 5011));
    }
}
