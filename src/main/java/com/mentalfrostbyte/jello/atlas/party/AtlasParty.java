package com.mentalfrostbyte.jello.atlas.party;

import com.mentalfrostbyte.jello.atlas.AtlasPartyFeed;
import org.jspecify.annotations.Nullable;

/** The party feed the Atlas reads; none until something installs one. */
public final class AtlasParty {
    private static volatile @Nullable AtlasPartyFeed feed;

    private AtlasParty() {
    }

    public static @Nullable AtlasPartyFeed current() {
        return feed;
    }

    /** Installs the feed (Jello Network's, or the demo); null removes it. */
    public static void install(@Nullable AtlasPartyFeed next) {
        feed = next;
    }

    /** True when a feed is installed and in a party. */
    public static boolean active() {
        AtlasPartyFeed current = feed;
        return current != null && current.connected();
    }
}
