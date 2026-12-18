package com.mentalfrostbyte.jello.module.impl.misc.b5chat;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class B5ChatLogicTest {
    @Test
    void sendersFromCommonFormats() {
        assertEquals("miro", ChatRules.sender("<miro> back from the nether"));
        assertEquals("miro", ChatRules.sender("[21:02] <miro> hello: world"));
        assertEquals("RiverKite", ChatRules.sender("[MVP+] RiverKite: hi"));
        assertEquals("Blaze_77", ChatRules.sender("Party > [VIP] Blaze_77: anyone got spare rockets?"));
        assertEquals("miro", ChatRules.sender("[21:06] Party > miro: meet at 812 64 -1204"));
        assertEquals("RiverKite", ChatRules.sender("From [MVP+] RiverKite: psst"));
        assertNull(ChatRules.sender("RiverKite joined the game"));
    }

    @Test
    void speakerPartAndUniqueNames() {
        assertEquals(6, ChatRules.speakerEnd("<miro> back from the nether"));
        assertEquals(16, ChatRules.speakerEnd("[MVP+] RiverKite: anyone up for bedwars?"));
        assertEquals("Party > [VIP] Blaze_77".length(), ChatRules.speakerEnd("Party > [VIP] Blaze_77: ty, on my way"));
        assertEquals(-1, ChatRules.speakerEnd("RiverKite joined the game"));
        assertEquals(-1, ChatRules.speakerEnd("[Server] Restarting in 5 minutes"));
        List<String> tab = List.of("RiverKite", "miro", "Blaze_77");
        assertEquals("RiverKite", ChatRules.uniqueName("riverkite", tab));
        assertNull(ChatRules.uniqueName("Kite", tab));
        assertNull(ChatRules.uniqueName(null, tab));
        assertNull(ChatRules.uniqueName("kite", List.of("Kite", "kite")));
    }

    @Test
    void partyAndPrivateLines() {
        assertTrue(ChatRules.party("Party > miro: back from the nether"));
        assertTrue(ChatRules.party("[21:02] P > miro: hi"));
        assertTrue(ChatRules.party("[Party] miro: hi"));
        assertFalse(ChatRules.party("<miro> the party was fun"));
        assertTrue(ChatRules.privateMessage("From [MVP+] RiverKite: psst"));
        assertTrue(ChatRules.privateMessage("To miro: on my way"));
        assertTrue(ChatRules.privateMessage("RiverKite whispers to you: hi"));
        assertTrue(ChatRules.privateMessage("[RiverKite -> me] hi"));
        assertFalse(ChatRules.privateMessage("<miro> from here to there"));
    }

    @Test
    void wordsAreWholeWords() {
        assertTrue(ChatRules.anyWord("WTS 2 stacks of rockets", List.of("wts", "wtb")));
        assertFalse(ChatRules.anyWord("twtsx", List.of("wts")));
        assertTrue(ChatRules.anyWord("anyone trading?", List.of("trading")));
    }

    @Test
    void coordinatesInLines() {
        List<ChatRules.Coords> found = ChatRules.coords("meet at 812 64 -1204 by the lake");
        assertEquals(1, found.size());
        assertEquals("812 64 -1204", found.get(0).text());
        assertEquals("812 64 -1204", "meet at 812 64 -1204 by the lake".substring(found.get(0).start(), found.get(0).end()));
        assertEquals("10 -5 20", ChatRules.coords("at 10, -5, 20").get(0).text());
        assertTrue(ChatRules.coords("version 1.21.4 is out").isEmpty());
        assertTrue(ChatRules.coords("100 900 100").isEmpty());
        assertTrue(ChatRules.isCoords("812 64 -1204"));
        assertFalse(ChatRules.isCoords("812 64"));
    }

    @Test
    void guardSeesPlacesNearYou() {
        List<int[]> you = List.<int[]>of(new int[]{100, -140});
        assertTrue(ChatRules.namesPlace("my base is at 101 70 -150, come by", you, 128));
        assertTrue(ChatRules.namesPlace("at 101 -150", you, 128));
        assertFalse(ChatRules.namesPlace("at 5000 70 5000", you, 128));
        assertFalse(ChatRules.namesPlace("gg 2 3", you, 128));
        assertTrue(ChatRules.isPublic("my base is at 101 70 -150"));
        assertFalse(ChatRules.isPublic("/msg miro 101 70 -150"));
    }
}
