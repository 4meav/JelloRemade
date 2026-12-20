package com.mentalfrostbyte.jello.ai.safety;

import com.mentalfrostbyte.jello.ai.api.AiStatus.SafetyStop.Reason;
import com.mentalfrostbyte.jello.ai.api.Permission;
import com.mentalfrostbyte.jello.ai.safety.KeepAway.Act;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Keeping away from mobs after a low-health stop, until the player takes over (CR-B5-AI-KEEP-AWAY). */
class KeepAwayTest {
    private static KeepAway stopped() {
        KeepAway k = new KeepAway();
        k.stopped(Reason.LOW_HEALTH);
        return k;
    }

    @Test
    void getsAwayThenStandsStillAgain() {
        KeepAway k = stopped();
        assertEquals(Act.STAND, k.tick(1, false, true, false, false), "nobody near");
        assertEquals(Act.GO, k.tick(2, false, true, true, false));
        assertEquals(Act.WALK, k.tick(3, false, true, true, true));
        assertEquals(Act.WALK, k.tick(4, false, true, false, true), "far enough is for the walk to say");
        k.ended(false, 5);
        assertEquals(Act.STAND, k.tick(5, false, true, false, false));
        assertEquals(Act.GO, k.tick(6, false, true, true, false), "it came after the player");
    }

    @Test
    void takingOverIsForGood() {
        KeepAway k = stopped();
        assertEquals(Act.WALK, k.tick(1, false, true, true, true));
        assertEquals(Act.STAND, k.tick(2, true, true, true, true), "a key pressed while it walks");
        for (int t = 3; t < 500; t++) {
            assertEquals(Act.STAND, k.tick(t, false, true, true, false), "the key let go, the mob beside the player");
        }
        assertFalse(k.on());

        KeepAway standing = stopped();
        standing.tick(1, true, true, false, false);
        assertEquals(Act.STAND, standing.tick(2, false, true, true, false), "taken over while it stood still");

        KeepAway ended = stopped();
        ended.end();
        assertEquals(Act.STAND, ended.tick(1, false, true, true, false), "N, Stop or another job");
        ended.stopped(Reason.LOW_HEALTH);
        assertEquals(Act.GO, ended.tick(2, false, true, true, false), "the next low-health stop");
    }

    @Test
    void neverWalksWhereTheRulesBanAutoWalking() {
        for (Permission.Value v : Permission.Value.values()) {
            assertEquals(v == Permission.Value.ALLOWED, KeepAway.mayWalk(v), v.name());
        }
        KeepAway k = stopped();
        assertEquals(Act.STAND, k.tick(1, false, false, true, false));
        assertEquals(Act.STAND, k.tick(2, false, false, true, true), "a walk under way ends");
        assertTrue(k.on());
    }

    @Test
    void otherStopsStandStill() {
        KeepAway k = new KeepAway();
        for (Reason reason : Reason.values()) {
            k.stopped(reason);
            assertEquals(reason == Reason.LOW_HEALTH, k.on(), reason.name());
        }
        assertEquals(Act.STAND, new KeepAway().tick(1, false, true, true, false));
    }

    @Test
    void waitsAMomentWhenThereIsNoWayOut() {
        KeepAway k = stopped();
        assertEquals(Act.GO, k.tick(10, false, true, true, false));
        k.ended(true, 10);
        assertEquals(Act.STAND, k.tick(10 + KeepAway.RETRY - 1, false, true, true, false));
        assertEquals(Act.GO, k.tick(10 + KeepAway.RETRY, false, true, true, false));
    }
}
