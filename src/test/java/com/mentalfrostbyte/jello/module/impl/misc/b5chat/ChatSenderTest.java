package com.mentalfrostbyte.jello.module.impl.misc.b5chat;

import net.minecraft.SharedConstants;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.EntityTypes;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Who a chat line's head belongs to (board 05c): never a guess. */
class ChatSenderTest {
    private static final UUID KITE = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID MIRO = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final List<String> TAB = List.of("RiverKite", "miro", "Blaze_77");
    private static final GuiMessageSource SERVER = GuiMessageSource.SYSTEM_SERVER;

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static String name(String text) {
        ChatSender.Pick pick = ChatSender.pick(SERVER, null, text, Set.of(), TAB);
        return pick == null ? null : pick.name();
    }

    @Test
    void signedChatIsItsSenderWhateverTheText() {
        assertEquals(KITE, ChatSender.pick(GuiMessageSource.PLAYER, KITE, "* RiverKite waves", Set.of(), TAB).id());
        // the signer wins over a name in the text
        assertEquals(KITE, ChatSender.pick(GuiMessageSource.PLAYER, KITE, "<miro> hi", Set.of(MIRO), TAB).id());
        // unsigned player chat (disguised) falls back to the line's speaker
        assertEquals("miro", ChatSender.pick(GuiMessageSource.PLAYER, null, "<miro> hi", Set.of(), TAB).name());
    }

    @Test
    void theClientsOwnLinesHaveNoHead() {
        assertNull(ChatSender.pick(GuiMessageSource.SYSTEM_CLIENT, null, "<miro> hi", Set.of(), TAB));
        assertNull(ChatSender.pick(GuiMessageSource.SYSTEM_CLIENT, KITE, "<miro> hi", Set.of(MIRO), TAB));
    }

    @Test
    void serverLinesByTheNameBeforeTheColon() {
        assertEquals("RiverKite", name("[MVP+] RiverKite: anyone up for bedwars?"));
        assertEquals("Blaze_77", name("Party > [VIP] Blaze_77: ty, on my way"));
        assertEquals("RiverKite", name("From [MVP+] RiverKite: psst, got a minute?"));
        assertEquals("miro", name("<miro> back from the nether"));
        assertEquals("RiverKite", name("[MVP+] riverkite: case does not matter"));
    }

    @Test
    void noHeadRatherThanAGuess() {
        assertNull(name("[Guild] Kite: gg"));                       // nobody called Kite here
        assertNull(name("RiverKite joined the game"));              // not someone talking
        assertNull(name("[Server] Restarting in 5 minutes"));
        assertNull(name("Welcome back to the server!"));
        assertNull(ChatSender.pick(SERVER, null, "Kite: gg", Set.of(), List.of("Kite", "kite")));
        // a join line with the player's hover is still not someone talking
        assertNull(ChatSender.pick(SERVER, null, "RiverKite joined the game", Set.of(KITE), TAB));
        // two players on the speaker part: not sure who talks
        assertNull(ChatSender.pick(SERVER, null, "[RiverKite -> miro]: hi", Set.of(KITE, MIRO), TAB));
    }

    @Test
    void theServersHoverOnTheSpeakerWins() {
        // a nickname the tab list does not know, with the player the server put on it
        assertEquals(KITE, ChatSender.pick(SERVER, null, "[VIP] Kitty: hi", Set.of(KITE), TAB).id());
    }

    @Test
    void speakerHoversOnlyBeforeTheBody() {
        MutableComponent line = Component.literal("[MVP+] ")
                .append(player("RiverKite", KITE))
                .append(": hi ")
                .append(player("miro", MIRO))
                .append(Component.literal(" and a zombie").withStyle(s -> s.withHoverEvent(new HoverEvent.ShowEntity(
                        new HoverEvent.EntityTooltipInfo(EntityTypes.ZOMBIE, UUID.randomUUID(), Component.literal("Zombie"))))));
        String text = line.getString();
        assertEquals(Set.of(KITE), ChatSender.speakerPlayers(line, ChatRules.speakerEnd(text)));
        assertEquals(Set.of(KITE, MIRO), ChatSender.speakerPlayers(line, text.length()));
    }

    private static Component player(String name, UUID id) {
        return Component.literal(name).withStyle(s -> s.withHoverEvent(new HoverEvent.ShowEntity(
                new HoverEvent.EntityTooltipInfo(EntityTypes.PLAYER, id, Component.literal(name)))));
    }
}
