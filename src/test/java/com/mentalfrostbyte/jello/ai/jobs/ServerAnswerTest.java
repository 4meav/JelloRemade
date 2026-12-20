package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.Permission;
import com.mentalfrostbyte.jello.ai.api.Permission.Activity;
import com.mentalfrostbyte.jello.ai.api.Permission.Value;
import com.mentalfrostbyte.jello.ai.safety.KeepAway;
import com.mentalfrostbyte.jello.network.ServerRules;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What Jello AI may do on a server (board 15: "Elsewhere: asks once"). */
class ServerAnswerTest {
    private static final ServerRules.Verdict BANNED = new ServerRules.Verdict(ServerRules.Kind.BANNED, "No bots", false);
    private static final ServerRules.Verdict OLD_BAN = new ServerRules.Verdict(ServerRules.Kind.BANNED, "No bots", true);
    private static final ServerRules.Verdict UNCLEAR = new ServerRules.Verdict(ServerRules.Kind.UNCLEAR, "They don't say", false);
    private static final ServerRules.Verdict FINE = new ServerRules.Verdict(ServerRules.Kind.ALLOWED, "Bots are fine", false);

    private static Value legit(Activity activity, ServerRules.@Nullable Verdict verdict, @Nullable Boolean answer) {
        return ServerAnswer.of(activity, true, verdict, "play.example.net", answer, false).value();
    }

    private static Value jello(ServerRules.@Nullable Verdict verdict, boolean acknowledged) {
        return ServerAnswer.of(Activity.WALK, false, verdict, "play.example.net", null, acknowledged).value();
    }

    @Test
    void legitAsksOnceOnAServerThatIsNotOnTheList() {
        for (Activity activity : Activity.values()) {
            assertEquals(Value.ASK, legit(activity, null, null), activity.name());
            assertEquals(Value.ALLOWED, legit(activity, null, true), activity.name());
        }
        assertEquals(Value.GUIDE_ONLY, legit(Activity.WALK, null, false));
        assertEquals(Value.GUIDE_ONLY, legit(Activity.FARM, null, false));
        assertEquals(Value.OFF, legit(Activity.MINE, null, false));
        Permission asks = ServerAnswer.of(Activity.WALK, true, null, "play.example.net", null, false);
        assertEquals("play.example.net", asks.server());
    }

    @Test
    void legitFollowsTheRulesThatAreKnown() {
        assertEquals(Value.ASK, legit(Activity.WALK, UNCLEAR, null));
        assertEquals(Value.ASK, legit(Activity.WALK, OLD_BAN, null));
        assertEquals(Value.ALLOWED, legit(Activity.MINE, UNCLEAR, true));
        assertEquals(Value.ALLOWED, legit(Activity.MINE, FINE, null));
        assertEquals(Value.GUIDE_ONLY, legit(Activity.WALK, BANNED, true), "an answer doesn't lift a ban");
        assertEquals(Value.GUIDE_ONLY, legit(Activity.FARM, BANNED, null), "marks the ripe crops, the player harvests");
        assertEquals(Value.OFF, legit(Activity.MINE, BANNED, null));
    }

    @Test
    void afterALowHealthStopNothingWalksWhereBotsAreBanned() {
        for (boolean legit : new boolean[]{false, true}) {
            for (boolean acknowledged : new boolean[]{false, true}) {
                assertFalse(KeepAway.mayWalk(ServerAnswer.of(Activity.WALK, legit, BANNED, "play.example.net", true, acknowledged)
                        .value()), "legit " + legit + ", started anyway " + acknowledged);
            }
            assertTrue(KeepAway.mayWalk(ServerAnswer.of(Activity.WALK, legit, FINE, "play.example.net", null, false).value()));
        }
        assertFalse(KeepAway.mayWalk(legit(Activity.WALK, UNCLEAR, false)), "the player answered Guide only");
    }

    @Test
    void jelloModeLocksNothing() {
        assertEquals(Value.ALLOWED, jello(null, false));
        assertEquals(Value.ALLOWED, jello(UNCLEAR, false));
        assertEquals(Value.WARN, jello(BANNED, false));
        assertEquals(Value.AGAINST_RULES, jello(BANNED, true));
    }
}
