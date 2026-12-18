package com.mentalfrostbyte.jello.music.spotify;

import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Device;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Page;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Playback;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Playlist;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Queue;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Repeat;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.SearchResult;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Track;

import java.util.List;

/**
 * The part of Spotify's Web API Jello uses: only endpoints a personal ("Personal" tier) app may call (plan F6). Every
 * call blocks, so callers run it on the "Jello Spotify" thread, never the render thread. {@link HttpSpotifyWebApi}
 * talks to Spotify (or a stand-in); tests and captures can use their own.
 *
 * <p>Calls throw {@link SpotifyError} sorted by what to do: see its kinds.
 */
public interface SpotifyWebApi {
    /** {@code GET /me/player?additional_types=episode}; {@link Playback#EMPTY} when nothing is active (204). */
    Playback playback() throws SpotifyError;

    /** {@code GET /me/player/devices}. */
    List<Device> devices() throws SpotifyError;

    /** {@code GET /me/player/queue}. */
    Queue queue() throws SpotifyError;

    /** The account's display name ({@code GET /me}), or "" when Spotify doesn't give one. */
    String displayName() throws SpotifyError;

    // ---- playback control (needs Premium) ----

    /** Resumes on {@code deviceId} (null: the active device). */
    void play(String deviceId) throws SpotifyError;

    /** Plays a playlist or album from its start, or from track {@code offsetUri} in it. */
    void playContext(String contextUri, String offsetUri, String deviceId) throws SpotifyError;

    /** Plays these tracks (by URI), starting with the first. */
    void playTracks(List<String> uris, String deviceId) throws SpotifyError;

    void pause() throws SpotifyError;

    void next() throws SpotifyError;

    void previous() throws SpotifyError;

    void seek(long positionMs) throws SpotifyError;

    void volume(int percent) throws SpotifyError;

    void shuffle(boolean on) throws SpotifyError;

    void repeat(Repeat mode) throws SpotifyError;

    /** Moves playback to {@code deviceId}, playing if {@code play}. */
    void transfer(String deviceId, boolean play) throws SpotifyError;

    /** {@code POST /me/player/queue}. */
    void addToQueue(String uri) throws SpotifyError;

    // ---- library ----

    /** The player's playlists, {@code limit} from {@code offset}. */
    Page<Playlist> playlists(int offset, int limit) throws SpotifyError;

    /** A playlist's items (songs and episodes), {@code limit} from {@code offset}. */
    Page<Track> playlistItems(String playlistId, int offset, int limit) throws SpotifyError;

    /** Liked Songs, newest first. */
    Page<Track> likedSongs(int offset, int limit) throws SpotifyError;

    /** Recently played, newest first (at most 50). */
    List<Track> recentlyPlayed(int limit) throws SpotifyError;

    /** Songs and albums matching {@code query}, at most 10 of each. */
    SearchResult search(String query, int limit) throws SpotifyError;

    /** Whether each URI is in the player's library (Liked Songs for tracks), in order. */
    List<Boolean> inLibrary(List<String> uris) throws SpotifyError;

    /** Adds to or removes from the library (the "+" like). */
    void setInLibrary(List<String> uris, boolean saved) throws SpotifyError;
}
