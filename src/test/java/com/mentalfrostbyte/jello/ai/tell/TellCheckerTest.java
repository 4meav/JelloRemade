package com.mentalfrostbyte.jello.ai.tell;

import com.mentalfrostbyte.jello.ai.api.Estimate;
import com.mentalfrostbyte.jello.ai.api.Permission;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The server's rules on each card (PLAN.md section 6); the checker never loosens them. */
class TellCheckerTest {
    private final FakeTellWorld world = new FakeTellWorld();
    private final FakeJelloAi ai = new FakeJelloAi();

    @BeforeAll
    static void bootstrap() {
        MinecraftBootstrap.init();
    }

    private List<TellCard> cards(String... calls) {
        TellParser.Result result = new TellParser(this.world, this.ai).parse(TellParserTest.reply(calls));
        return TellChecker.check(result.drafts(), this.ai);
    }

    @Test
    void allowedCardsAreReadyWithAnEstimate() {
        List<TellCard> cards = this.cards("mine", "{\"blocks\":[\"iron\"],\"count\":20}", "go_to", "{\"place\":\"Home\"}");
        assertEquals(2, cards.size());
        for (TellCard card : cards) {
            assertTrue(card.ready());
            assertEquals(Permission.Value.ALLOWED, card.permission());
            assertSame(this.ai.estimate, card.estimate());
        }
        assertTrue(cards.get(0).mining());
        assertFalse(cards.get(1).mining());
    }

    @Test
    void miningOffOnThisServerRefusesOnlyMiningCards() {
        this.ai.permissions.put(Permission.Activity.MINE, new Permission(Permission.Value.OFF, "Example SMP", "No auto mining."));
        this.ai.permissions.put(Permission.Activity.WALK, new Permission(Permission.Value.ASK, "Example SMP", null));
        List<TellCard> cards = this.cards("follow", "{\"target\":\"Steve\",\"kind\":\"player\"}",
                "mine", "{\"blocks\":[\"diamond\"]}");
        TellCard follow = cards.get(0);
        assertTrue(follow.ready());
        assertEquals(List.of("Jello asks once whether it may run here"), follow.notes());

        TellCard mine = cards.get(1);
        assertFalse(mine.ready());
        assertEquals("Mining is off on Example SMP: No auto mining.", mine.refusal());
        assertEquals(Estimate.UNKNOWN, mine.estimate());
    }

    @Test
    void notesForEveryOtherRule() {
        this.ai.permissions.put(Permission.Activity.WALK, new Permission(Permission.Value.GUIDE_ONLY, null, null));
        assertEquals(List.of("Guide line only here"), this.cards("explore", "{\"direction\":\"north\"}").get(0).notes());
        this.ai.permissions.put(Permission.Activity.WALK, new Permission(Permission.Value.WARN, null, null));
        assertEquals(List.of("This server bans bots: Jello asks before it starts"),
                this.cards("explore", "{\"direction\":\"north\"}").get(0).notes());
        this.ai.permissions.put(Permission.Activity.WALK, new Permission(Permission.Value.AGAINST_RULES, null, null));
        assertEquals(List.of("Against this server's rules"), this.cards("explore", "{\"direction\":\"north\"}").get(0).notes());
        this.ai.permissions.put(Permission.Activity.WALK, new Permission(Permission.Value.OFF, null, null));
        assertEquals("Walking jobs are off on this server", this.cards("explore", "{\"direction\":\"north\"}").get(0).refusal());
    }

    @Test
    void refusedDraftsStayRefusedWithoutAsking() {
        List<TellCard> cards = this.cards("go_to", "{\"place\":\"Base\"}");
        TellCard card = cards.get(0);
        assertFalse(card.ready());
        assertNull(card.spec());
        assertNull(card.permission());
        assertEquals("No saved place called “Base”", card.refusal());
    }
}
