package com.mentalfrostbyte.jello.module.impl.combat.b5;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class AcceptParserTest {
    private static final List<String> FRIENDS = List.of("Steve", "Alex", "Alexander");

    @Test
    void aPartyInviteWithAnAcceptButtonUsesTheButtonsCommand() {
        AcceptParser.Request request = AcceptParser.parse(
                "[MVP+] Steve has invited you to join their party! Click here to join!",
                List.of("/party accept Steve"), FRIENDS);
        assertEquals(AcceptParser.Kind.PARTY, request.kind());
        assertEquals("Steve", request.friend());
        assertEquals("party accept Steve", request.command());
    }

    @Test
    void theDenyButtonIsSkipped() {
        AcceptParser.Request request = AcceptParser.parse("Steve has requested to teleport to you. [ACCEPT] [DENY]",
                List.of("/tpdeny Steve", "/tpaccept Steve"), FRIENDS);
        assertEquals(AcceptParser.Kind.TELEPORT, request.kind());
        assertEquals("tpaccept Steve", request.command());
    }

    @Test
    void withoutAButtonTheUsualCommandIsUsed() {
        assertEquals("tpaccept Alex",
                AcceptParser.parse("Alex has requested to teleport to you.", List.of(), FRIENDS).command());
        assertEquals("duel accept Steve",
                AcceptParser.parse("Steve has challenged you to a duel!", List.of(), FRIENDS).command());
        assertEquals("party accept Steve",
                AcceptParser.parse("Steve invited you to their party", List.of(), FRIENDS).command());
    }

    @Test
    void strangersAreIgnored() {
        assertNull(AcceptParser.parse("Notch has invited you to join their party!", List.of("/party accept Notch"), FRIENDS));
    }

    @Test
    void aLineThatAsksNothingIsIgnored() {
        assertNull(AcceptParser.parse("Steve joined the party.", List.of(), FRIENDS));
        assertNull(AcceptParser.parse("Steve: anyone up to teleport later?", List.of(), FRIENDS));
        assertNull(AcceptParser.parse("Steve won the duel", List.of(), FRIENDS));
    }

    @Test
    void friendNamesMatchWholeWordsAndTheLongestWins() {
        assertEquals("Alexander", AcceptParser.friendIn("Alexander has invited you to their party", FRIENDS));
        assertEquals("Alex", AcceptParser.friendIn("alex has invited you to their party", FRIENDS));
        assertNull(AcceptParser.friendIn("Alexandra has invited you", FRIENDS));
        assertNull(AcceptParser.friendIn("Steve_2 has invited you", FRIENDS));
    }

    @Test
    void duelBeatsPartyWhenBothAreNamed() {
        assertEquals(AcceptParser.Kind.DUEL, AcceptParser.kind("steve wants to duel your party"));
        assertNull(AcceptParser.kind("hello there"));
    }
}
