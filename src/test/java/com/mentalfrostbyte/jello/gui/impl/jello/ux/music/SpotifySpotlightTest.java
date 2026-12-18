package com.mentalfrostbyte.jello.gui.impl.jello.ux.music;

import com.mentalfrostbyte.jello.music.spotify.HttpSpotifyWebApi;
import com.mentalfrostbyte.jello.music.spotify.SpotifyConfig;
import com.mentalfrostbyte.jello.music.spotify.SpotifyEndpoints;
import com.mentalfrostbyte.jello.music.spotify.SpotifyRemote;
import com.mentalfrostbyte.jello.music.spotify.SpotifyTokens;
import com.mentalfrostbyte.jello.util.vault.MemoryVault;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpotifySpotlightTest {
    private static final String CLIENT = "4f9c2a8d0b6e41c3a5d7f1e2b9c07e21";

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

    @Test
    void playRowsShowOnlyForASignedInPremiumAccount() {
        assertFalse(SpotifySpotlight.canPlay(null));
        MemoryVault vault = new MemoryVault();
        SpotifyRemote signedOut = remote(vault);
        try {
            assertFalse(SpotifySpotlight.canPlay(signedOut), "not signed in");
        } finally {
            signedOut.shutdown();
        }

        vault.write(SpotifyTokens.target(CLIENT), "refresh");
        SpotifyRemote r = remote(vault);
        try {
            assertTrue(SpotifySpotlight.canPlay(r), "signed in, no Premium answer yet");
            r.acceptViewOnly(); // what a Free account ends up as ("Premium required", or "Show what's playing only")
            assertFalse(SpotifySpotlight.canPlay(r), "Free: Spotify allows no playback control");
        } finally {
            r.shutdown();
        }
    }

    /** A remote that never calls out: nothing here polls or sends a command. */
    private static SpotifyRemote remote(MemoryVault vault) {
        SpotifyConfig config = SpotifyConfig.inMemory();
        config.setClientId(CLIENT);
        SpotifyEndpoints nowhere = new SpotifyEndpoints("http://127.0.0.1:9/v1", "http://127.0.0.1:9");
        return new SpotifyRemote(config, vault, nowhere, HttpSpotifyWebApi.newHttpClient(), () -> 0L, () -> true);
    }
}
