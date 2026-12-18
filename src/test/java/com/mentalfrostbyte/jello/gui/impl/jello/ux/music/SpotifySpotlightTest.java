package com.mentalfrostbyte.jello.gui.impl.jello.ux.music;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class SpotifySpotlightTest {
    @Test
    void typedSearchTakesTheWordsAfterSpotify() {
        assertEquals("night drive", SpotifySpotlight.words("spotify night drive"));
        assertEquals("Night Drive", SpotifySpotlight.words("  Spotify   Night Drive  "));
        assertEquals("a".repeat(80), SpotifySpotlight.words("spotify " + "a".repeat(120)));
    }

    @Test
    void otherQueriesAreNotSpotifySearches() {
        assertNull(SpotifySpotlight.words("spotify"));
        assertNull(SpotifySpotlight.words("spotify "));
        assertNull(SpotifySpotlight.words("spotify    "));
        assertNull(SpotifySpotlight.words("spotifyx song"));
        assertNull(SpotifySpotlight.words("night drive"));
        assertNull(SpotifySpotlight.words(null));
    }
}
