package com.mentalfrostbyte.jello.module.impl.misc.b5chat;

import net.minecraft.SharedConstants;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Chat Tabs' tab editor (board 05b): the words typed, moving, the file written, and the preview count. */
class ChatTabsEditTest {
    private static final ChatTabs.Tab ALL = new ChatTabs.Tab("All", ChatTabs.Rule.ALL, List.of());

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void wordsAreSplitAtCommasOnceEach() {
        assertEquals(List.of("dungeon", "catacombs", "f7"), ChatTabs.words("dungeon, catacombs, f7"));
        assertEquals(List.of("wts", "wtb"), ChatTabs.words(" wts ,, WTS, wtb,"));
        assertEquals(List.of("dark auction"), ChatTabs.words("dark auction"));
        assertEquals(List.of(), ChatTabs.words(" , "));
    }

    @Test
    void allStaysFirst() {
        // tabs: All, Party, Private, Trade
        assertFalse(ChatTabs.canMove(4, 0, 1));   // All never moves
        assertFalse(ChatTabs.canMove(4, 1, -1));  // nothing goes before All
        assertTrue(ChatTabs.canMove(4, 1, 1));
        assertTrue(ChatTabs.canMove(4, 3, -1));
        assertFalse(ChatTabs.canMove(4, 3, 1));   // the last tab has nowhere right to go
    }

    @Test
    void theFileRoundTrips() {
        List<ChatTabs.Tab> tabs = List.of(ALL,
                new ChatTabs.Tab("Party", ChatTabs.Rule.PARTY, List.of()),
                new ChatTabs.Tab("Dungeons", ChatTabs.Rule.WORDS, List.of("dungeon", "catacombs", "f7")),
                new ChatTabs.Tab("Guild DMs", ChatTabs.Rule.PRIVATE, List.of()));
        String json = ChatTabs.json(tabs);
        assertFalse(json.contains("\"All\""), json);
        assertTrue(json.contains("\"rule\": \"party\""), json);
        assertEquals(tabs, ChatTabs.parse(json));
    }

    @Test
    void anEmptyFileStillHasAll() {
        assertEquals(List.of(ALL), ChatTabs.parse("{\"tabs\": []}"));
        // a words tab with no word, and a tab with no name, are skipped
        assertEquals(List.of(ALL), ChatTabs.parse("{\"tabs\": [{\"name\": \"Empty\", \"words\": []}, {\"rule\": \"party\"}]}"));
    }

    @Test
    void aRenamedRuleTabShowsItsName() {
        assertEquals("Guild DMs", ChatTabs.label(new ChatTabs.Tab("Guild DMs", ChatTabs.Rule.PRIVATE, List.of())));
        assertEquals("Party", ChatTabs.label(new ChatTabs.Tab("Party", ChatTabs.Rule.PARTY, List.of())));
        assertEquals("Dungeons", ChatTabs.label(new ChatTabs.Tab("Dungeons", ChatTabs.Rule.WORDS, List.of("f7"))));
    }

    @Test
    void thePreviewCountsMatchingLinesNewestFirst() {
        // the chat history is newest first
        List<GuiMessage> history = List.of(
                line("Party > miro: meet at the lake"),
                line("<Blaze_77> selling dungeon loot, msg me"),
                line("Party > miro: yes, 2 stacks in the shulker"),
                line("<RiverKite> anyone for f7 catacombs?"),
                line("Party > miro: back from the nether"));
        ChatTabs.Preview words = ChatTabs.preview(new ChatTabs.Tab("Dungeons", ChatTabs.Rule.WORDS,
                List.of("dungeon", "catacombs", "f7")), history, (message, text) -> false);
        assertEquals(2, words.count());
        assertEquals("<Blaze_77> selling dungeon loot, msg me", words.latest());
        ChatTabs.Preview party = ChatTabs.preview(new ChatTabs.Tab("Party", ChatTabs.Rule.PARTY, List.of()), history, (message, text) -> false);
        assertEquals(3, party.count());
        ChatTabs.Preview none = ChatTabs.preview(new ChatTabs.Tab("Ah", ChatTabs.Rule.WORDS, List.of("dung")), history, (message, text) -> false);
        assertEquals(0, none.count());   // whole words only
        assertNull(none.latest());
        // muted players' lines are not counted
        ChatTabs.Preview muted = ChatTabs.preview(new ChatTabs.Tab("Dungeons", ChatTabs.Rule.WORDS, List.of("dungeon", "f7")),
                history, (message, text) -> text.startsWith("<Blaze_77>"));
        assertEquals(1, muted.count());
        assertEquals("<RiverKite> anyone for f7 catacombs?", muted.latest());
    }

    private static GuiMessage line(String text) {
        return new GuiMessage(0, Component.literal(text), null, GuiMessageSource.SYSTEM_SERVER, null);
    }
}
