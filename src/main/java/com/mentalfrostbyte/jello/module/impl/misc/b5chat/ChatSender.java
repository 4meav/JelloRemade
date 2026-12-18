package com.mentalfrostbyte.jello.module.impl.misc.b5chat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.EntityTypes;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Who said a chat line, for the head Chat's "Player heads" draws before it. It never guesses: no head rather than the
 * wrong head.
 * <ul>
 * <li>Signed player chat: the sender vanilla was given with the message, by UUID.</li>
 * <li>Other lines that look like someone talking ("&lt;name&gt;", "[Rank] name: ", "Party &gt; name: ", "From name: "):
 *     the one player the server put on the speaker's name (a hover showing that player); else the name just before
 *     ": ", ranks, tags and "Party &gt;" skipped, when exactly one player on the tab list has it.</li>
 * <li>The client's own lines ({@code SYSTEM_CLIENT}), lines where nobody talks, and everything unsure: nobody.</li>
 * </ul>
 * Call {@link #of} while vanilla adds the line, from a rewrite at the start of {@code ChatComponent.addMessage}: the
 * line's source and signed sender are known only then ({@code mixin.b5chat.ChatComponentSourceMixin},
 * {@code mixin.b5chat.ChatListenerSenderMixin}). The head itself comes from the tab-list entry, with its skin.
 */
public final class ChatSender {
    private static @Nullable GuiMessageSource source;
    private static @Nullable UUID signed;

    /** What to look the sender up by: a UUID or an exact tab-list name. */
    record Pick(@Nullable UUID id, @Nullable String name) {
    }

    private ChatSender() {
    }

    /** Set while vanilla adds a line from this source; null after. */
    public static void adding(@Nullable GuiMessageSource from) {
        source = from;
    }

    /** Set while vanilla shows a signed chat message from this player; null after. */
    public static void signedBy(@Nullable UUID sender) {
        signed = sender;
    }

    /**
     * The tab-list entry of whoever said {@code line}, or null when that is not sure. {@code text} is the line's plain
     * text, or a start of it that holds the speaker (Chat passes the line before its " (x2)").
     */
    public static @Nullable PlayerInfo of(Component line, String text) {
        ClientPacketListener connection = Minecraft.getInstance().getConnection();
        if (connection == null) {
            return null;
        }
        int end = ChatRules.speakerEnd(text);
        List<String> names = new ArrayList<>();
        for (PlayerInfo info : connection.getOnlinePlayers()) {
            names.add(info.getProfile().name());
        }
        Pick pick = pick(source, signed, text, end < 0 ? Set.of() : speakerPlayers(line, end), names);
        if (pick == null) {
            return null;
        }
        return pick.id() != null ? connection.getPlayerInfo(pick.id()) : connection.getPlayerInfo(pick.name());
    }

    /**
     * The decision, without the game: {@code speakerPlayers} are the players the server put on the speaker part of the
     * line, {@code tabNames} the names on the tab list.
     */
    static @Nullable Pick pick(@Nullable GuiMessageSource source, @Nullable UUID signed, String text, Set<UUID> speakerPlayers,
            Iterable<String> tabNames) {
        if (source == GuiMessageSource.SYSTEM_CLIENT) {
            return null;
        }
        if (source == GuiMessageSource.PLAYER && signed != null) {
            return new Pick(signed, null);
        }
        if (ChatRules.speakerEnd(text) < 0) {
            return null;
        }
        if (speakerPlayers.size() == 1) {
            return new Pick(speakerPlayers.iterator().next(), null);
        }
        if (speakerPlayers.size() > 1) {
            // "[RiverKite -> miro]": two players on the speaker part, so not sure which one talks
            return null;
        }
        String name = ChatRules.uniqueName(ChatRules.sender(text), tabNames);
        return name == null ? null : new Pick(null, name);
    }

    /** The players shown by hovers on the line's first {@code end} characters, in order. */
    static Set<UUID> speakerPlayers(Component line, int end) {
        Set<UUID> found = new LinkedHashSet<>();
        int[] at = {0};
        line.visitUnbounded((style, part) -> {
            if (at[0] < end && !part.isEmpty() && style.getHoverEvent() instanceof HoverEvent.ShowEntity show
                    && show.entity().type == EntityTypes.PLAYER) {
                found.add(show.entity().uuid);
            }
            at[0] += part.length();
            return Optional.empty();
        }, Style.EMPTY);
        return found;
    }
}
