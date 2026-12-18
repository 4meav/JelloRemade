package com.mentalfrostbyte.jello.music.spotify.client;

import com.mentalfrostbyte.jello.gui.impl.jello.ux.music.MusicSources;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Playback;
import com.mentalfrostbyte.jello.music.spotify.SpotifyRemote;
import org.jspecify.annotations.Nullable;

/**
 * "Stop Minecraft's music while Spotify plays" (Settings › Music, on by default): while Spotify is the player and plays
 * something, Minecraft's own music (the menu and game soundtrack) is held by {@code mixin.b5spotify.GameMusicMixin}.
 * Jukeboxes, note blocks and every other sound are left alone. Nothing happens while the Spotify switch is off or the
 * client is not in Jello or Jello Legit.
 */
public final class GameMusicGuard {
    private GameMusicGuard() {
    }

    /** Asked by the game's music each tick: true holds it. */
    public static boolean holdGameMusic() {
        if (!SpotifyHub.allowed() || !MusicSources.spotifyActive()) {
            return false;
        }
        SpotifyRemote r = SpotifyHub.get();
        boolean on = r.config().stopGameMusic();
        if (on && r.connected()) {
            // the guard has to hear when Spotify stops, so Jello keeps checking at the HUD's pace even with the HUD hidden
            r.seen(SpotifyRemote.Surface.HUD);
        }
        return hold(on, r.connected(), r.playback());
    }

    /** True when the setting is on, Spotify is signed in and the last answer says something is playing. */
    static boolean hold(boolean on, boolean connected, @Nullable Playback playback) {
        return on && connected && playback != null && playback.hasTrack() && playback.playing();
    }
}
