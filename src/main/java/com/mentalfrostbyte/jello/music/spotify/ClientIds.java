package com.mentalfrostbyte.jello.music.spotify;

import java.util.Locale;

/** Checks and shortens the Client ID a player pastes from their own Spotify app. */
public final class ClientIds {
    private ClientIds() {
    }

    /** What the pasted text looks like. */
    public enum Check {
        EMPTY,
        /** 32 hexadecimal characters, as Spotify's Client IDs are. */
        OK,
        /** Wrong length or characters. */
        WRONG
    }

    /** The pasted text without spaces, quotes or a "Client ID:" label around it, in lower case. */
    public static String clean(String pasted) {
        if (pasted == null) {
            return "";
        }
        String s = pasted.trim();
        int colon = s.lastIndexOf(':');
        if (colon >= 0 && colon < s.length() - 1) {
            s = s.substring(colon + 1);
        }
        StringBuilder out = new StringBuilder(32);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!Character.isWhitespace(c) && c != '"' && c != '\'') {
                out.append(c);
            }
        }
        return out.toString().toLowerCase(Locale.ROOT);
    }

    public static Check check(String pasted) {
        String s = clean(pasted);
        if (s.isEmpty()) {
            return Check.EMPTY;
        }
        if (s.length() != 32) {
            return Check.WRONG;
        }
        for (int i = 0; i < s.length(); i++) {
            if (Character.digit(s.charAt(i), 16) < 0) {
                return Check.WRONG;
            }
        }
        return Check.OK;
    }

    /** "4f9c…7e21": never shown or logged in full. */
    public static String mask(String id) {
        String s = clean(id);
        return s.length() <= 8 ? s : s.substring(0, 4) + "…" + s.substring(s.length() - 4);
    }
}
