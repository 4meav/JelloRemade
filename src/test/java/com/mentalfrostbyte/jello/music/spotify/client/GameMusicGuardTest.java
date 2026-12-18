package com.mentalfrostbyte.jello.music.spotify.client;

import com.mentalfrostbyte.jello.music.spotify.SpotifyConfig;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Disallows;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Playback;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Repeat;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Track;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameMusicGuardTest {
    private static final Track SONG = new Track("1", "spotify:track:1", "Song", List.of("Artist"), "Album", List.of(), 180_000, false, false, "");

    private static Playback playback(boolean playing) {
        return new Playback(SONG, null, playing, 1000, false, Repeat.OFF, Disallows.NONE, null, null, 1);
    }

    @Test
    void holdsOnlyWhileSpotifyPlays() {
        assertTrue(GameMusicGuard.hold(true, true, playback(true)));
        assertFalse(GameMusicGuard.hold(true, true, playback(false)), "paused: the game's music comes back");
        assertFalse(GameMusicGuard.hold(true, true, Playback.EMPTY), "nothing loaded");
        assertFalse(GameMusicGuard.hold(true, true, null));
    }

    @Test
    void settingOffOrSignedOutNeverHolds() {
        assertFalse(GameMusicGuard.hold(false, true, playback(true)));
        assertFalse(GameMusicGuard.hold(true, false, playback(true)));
    }

    @Test
    void settingIsOnByDefaultAndSaved(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("spotify.json");
        SpotifyConfig config = new SpotifyConfig(file).load();
        assertTrue(config.stopGameMusic(), "on by default");
        config.setStopGameMusic(false);
        assertTrue(Files.readString(file).contains("\"stopGameMusic\": false"));
        assertFalse(new SpotifyConfig(file).load().stopGameMusic());
    }
}
