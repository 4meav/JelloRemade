package com.mentalfrostbyte.jello.module.impl.combat.b5;

import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jspecify.annotations.Nullable;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * AutoAccept's reading of a chat line: is it a party, teleport or duel request from a friend, and which command accepts
 * it. A clickable "accept" command in the message wins (every server words it differently, but most make the button run
 * the right command); without one, the usual command for that kind is used. Pure, for the tests.
 */
public final class AcceptParser {
    public enum Kind {
        PARTY,
        TELEPORT,
        DUEL;

        public String label() {
            return switch (this) {
                case PARTY -> JelloText.t("autoaccept.kind.party", "party invite");
                case TELEPORT -> JelloText.t("autoaccept.kind.teleport", "teleport request");
                case DUEL -> JelloText.t("autoaccept.kind.duel", "duel request");
            };
        }
    }

    public record Request(Kind kind, String friend, String command) {
    }

    private static final Pattern ASKS = Pattern.compile(
            "invited you|invites you|has invited|has requested|requested to|requests to|wants to|would like to|challenged you|sent you a|request from");

    private AcceptParser() {
    }

    /**
     * @param text          the line as plain text
     * @param clickCommands the run-command click actions in the line, without a leading slash
     * @param friends       your friends' names
     * @return the request, or null when the line is none (or not from a friend)
     */
    public static @Nullable Request parse(String text, List<String> clickCommands, Collection<String> friends) {
        String lower = text.toLowerCase(Locale.ROOT);
        Kind kind = kind(lower);
        if (kind == null) {
            return null;
        }
        String command = acceptCommand(clickCommands, kind);
        if (command == null && !ASKS.matcher(lower).find()) {
            return null;
        }
        String friend = friendIn(text, friends);
        if (friend == null) {
            return null;
        }
        if (command == null) {
            command = switch (kind) {
                case PARTY -> "party accept " + friend;
                case TELEPORT -> "tpaccept " + friend;
                case DUEL -> "duel accept " + friend;
            };
        }
        return new Request(kind, friend, command);
    }

    static @Nullable Kind kind(String lower) {
        if (lower.contains("duel")) {
            return Kind.DUEL;
        }
        if (lower.contains("party")) {
            return Kind.PARTY;
        }
        if (lower.contains("teleport") || lower.contains("tpa")) {
            return Kind.TELEPORT;
        }
        return null;
    }

    /** The first click command that accepts (and, for a duel or party, names that kind or nothing else). */
    static @Nullable String acceptCommand(List<String> clickCommands, Kind kind) {
        for (String raw : clickCommands) {
            String command = raw.startsWith("/") ? raw.substring(1) : raw;
            String lower = command.toLowerCase(Locale.ROOT);
            if (lower.contains("deny") || lower.contains("decline")) {
                continue;
            }
            boolean accepts = lower.contains("accept") || lower.startsWith("tpyes") || lower.startsWith("tpaccept");
            if (accepts) {
                return command;
            }
        }
        return null;
    }

    /** The friend named in {@code text} as a whole word, ignoring case; the longest name wins. */
    static @Nullable String friendIn(String text, Collection<String> friends) {
        String best = null;
        for (String friend : friends) {
            if (friend == null || friend.isBlank()) {
                continue;
            }
            Pattern word = Pattern.compile("(?<![A-Za-z0-9_])" + Pattern.quote(friend) + "(?![A-Za-z0-9_])", Pattern.CASE_INSENSITIVE);
            if (word.matcher(text).find() && (best == null || friend.length() > best.length())) {
                best = friend;
            }
        }
        return best;
    }
}
