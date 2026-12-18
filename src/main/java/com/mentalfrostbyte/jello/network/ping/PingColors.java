package com.mentalfrostbyte.jello.network.ping;

import com.mentalfrostbyte.jello.network.NetModels;
import com.mentalfrostbyte.jello.network.NetworkClient;

import java.util.List;
import java.util.UUID;

/**
 * Who a ping (or a member's marker) is, as a colour. Colours go by party order, the same list on every member's PC, so
 * everyone sees the same colour for the same person, themselves included. The kind is never colour alone: the badge's
 * shape and glyph say it.
 */
public final class PingColors {
    public static final int[] PARTY = {0xFF3D99F6, 0xFF1FA463, 0xFFD9A21B, 0xFF8E3FE0, 0xFF14998A, 0xFFE5532D, 0xFFD6437A};
    /** Okabe and Ito's set, easier to tell apart with red-green colour blindness. */
    public static final int[] COLOUR_BLIND = {0xFF0072B2, 0xFFE69F00, 0xFF009E73, 0xFFCC79A7, 0xFF56B4E9, 0xFFD55E00,
            0xFFF0E442};

    private PingColors() {
    }

    /** The colour of {@code who}, by their place in {@code order}; someone not in it gets the first colour. */
    public static int of(List<UUID> order, UUID who, boolean colourBlind) {
        int[] palette = colourBlind ? COLOUR_BLIND : PARTY;
        int index = order.indexOf(who);
        return palette[Math.max(0, index) % palette.length];
    }

    /** The colour of {@code who} in the current party, with the player's palette. */
    public static int of(UUID who) {
        NetModels.Party party = NetworkClient.get().party();
        List<UUID> order = party == null ? List.of() : party.members().stream().map(NetModels.Member::uuid).toList();
        return of(order, who, PingOptions.colourBlind());
    }

    /** A light colour (the colour-blind yellow) takes a dark glyph; the rest take white. */
    public static int glyphOn(int color) {
        int r = color >> 16 & 0xFF;
        int g = color >> 8 & 0xFF;
        int b = color & 0xFF;
        return 0.299 * r + 0.587 * g + 0.114 * b > 186 ? 0xFF1F2330 : 0xFFFFFFFF;
    }
}
