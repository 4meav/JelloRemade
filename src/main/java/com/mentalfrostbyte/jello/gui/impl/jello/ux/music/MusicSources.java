package com.mentalfrostbyte.jello.gui.impl.jello.ux.music;

import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.managers.MusicManager;
import com.mentalfrostbyte.jello.music.spotify.SpotifyRemote;
import com.mentalfrostbyte.jello.music.spotify.client.SpotifyHub;
import com.mentalfrostbyte.jello.util.system.other.GsonUtil;

/**
 * Where the music player gets its songs: Jello Music (the YouTube player inside Jello) or Spotify (a remote for the
 * Spotify app). One source plays at a time (Spotify Developer Policy III.7): switching pauses the other one, and no
 * list ever mixes the two. The choice is saved as {@code music.source} in {@code config.json}.
 *
 * <p>Spotify counts only while it may run ({@link SpotifyHub#allowed()}): with the Spotify switch off, or in No
 * Addons, the player is Jello Music whatever was saved.
 */
public final class MusicSources {
    public static final String JELLO = "jello";
    public static final String SPOTIFY = "spotify";

    private static volatile String chosen = JELLO;
    private static SpotifySource spotify;

    static {
        SpotifySpotlight.register(); // the Spotlight's Spotify rows; each hides itself while Spotify can't be used
    }

    private MusicSources() {
    }

    /** The saved choice ("jello" or "spotify"), whether or not Spotify may run now. */
    public static String chosen() {
        return chosen;
    }

    /** True when the player is Spotify now. */
    public static boolean spotifyActive() {
        return SPOTIFY.equals(chosen) && SpotifyHub.allowed();
    }

    public static synchronized SpotifySource spotify() {
        if (spotify == null) {
            spotify = new SpotifySource();
        }
        return spotify;
    }

    /** Switches the player, pausing the other source first. */
    public static void use(String id) {
        String next = SPOTIFY.equals(id) ? SPOTIFY : JELLO;
        if (next.equals(chosen) && (next.equals(JELLO) || spotifyActive())) {
            return;
        }
        if (SPOTIFY.equals(next)) {
            MusicManager music = music();
            if (music != null && music.isPlayingSong()) {
                music.setPlaying(false);
            }
        } else {
            SpotifyRemote remote = SpotifyHub.active();
            if (remote != null) {
                remote.pauseIfPlaying();
            }
        }
        chosen = next;
        sync();
        MusicManager music = music();
        if (music != null) {
            music.saveMusicSettings();
            Client.getInstance().saveClientData();
        }
    }

    /**
     * Keeps the installed {@link NowPlayingSource} in step with the choice and the switch (each tick). A source a
     * harness installed is left alone.
     */
    public static void sync() {
        NowPlayingSource installed = NowPlayingSource.installed();
        boolean want = spotifyActive();
        if (want && installed == null) {
            NowPlayingSource.install(spotify());
        } else if (!want && installed != null && installed == spotify) {
            NowPlayingSource.install(null);
        }
    }

    /** Jello Music is about to play (a song picked in its list): Spotify pauses and the player switches back. */
    public static void jelloStarting() {
        if (SPOTIFY.equals(chosen)) {
            use(JELLO);
        }
    }

    public static void load(JsonObject music) {
        chosen = SPOTIFY.equals(GsonUtil.getStringOrDefault(music, "source", JELLO)) ? SPOTIFY : JELLO;
    }

    public static void save(JsonObject music) {
        music.addProperty("source", chosen);
    }

    private static MusicManager music() {
        Client client = Client.getInstance();
        return client == null ? null : client.musicManager;
    }
}
