package com.mentalfrostbyte.jello.gui.impl.jello.ux.music;

import org.newdawn.slick.opengl.Texture;

import java.util.List;

/**
 * What the Now Playing screen and the status pill's mini player need from a music player. Lane UX codes only against
 * this; {@link MusicManagerSource} adapts the Jello MusicManager on main, and the music lane's richer player plugs in
 * with {@link #install} (see docs/ux-patches for its adapter).
 */
public interface NowPlayingSource {
    enum Repeat {OFF, ALL, ONE}

    /** One queued song. */
    record Track(String title, String artist, double durationSeconds) {
    }

    /** True when a song is loaded (playing or paused). */
    boolean hasTrack();

    boolean isPlaying();

    /** Full title as the player has it; {@link #title()} and {@link #artist()} split "Artist - Title". */
    String rawTitle();

    default String title() {
        String raw = this.rawTitle();
        int dash = raw.indexOf(" - ");
        return dash > 0 ? raw.substring(dash + 3).trim() : raw;
    }

    default String artist() {
        String raw = this.rawTitle();
        int dash = raw.indexOf(" - ");
        return dash > 0 ? raw.substring(0, dash).trim() : "";
    }

    /** Seconds into the song, or -1 when unknown. */
    double position();

    /** Song length in seconds, or -1 when unknown. */
    double duration();

    /** Album art (the video thumbnail), or null. */
    Texture artwork();

    /**
     * Fills {@code bands} with the current spectrum, each 0..1 (low to high frequencies). Returns false when there is
     * no live data (paused, or the player has no analyser), leaving the array untouched.
     */
    boolean spectrum(float[] bands);

    void setPlaying(boolean playing);

    void next();

    void previous();

    /** Seeks to {@code seconds}; ignored when the player cannot seek. */
    void seek(double seconds);

    /** 0..100. */
    int volume();

    void setVolume(int volume);

    Repeat repeat();

    void setRepeat(Repeat repeat);

    boolean shuffle();

    /** False when the player has no shuffle mode; the button is then hidden. */
    default boolean supportsShuffle() {
        return false;
    }

    void setShuffle(boolean shuffle);

    /** The songs after the current one, at most {@code max}. */
    List<Track> upNext(int max);

    /** Plays song {@code index} of {@link #upNext}. */
    default void playUpNext(int index) {
        for (int i = 0; i <= index; i++) {
            this.next();
        }
    }

    // ---- sources (beta 5: Jello Music and Spotify; see MusicSources) ----

    /** "jello" (Jello Music, the YouTube player) or "spotify". */
    default String id() {
        return MusicSources.JELLO;
    }

    /** The source's name in the "Play from" menu. */
    default String displayName() {
        return "Jello Music";
    }

    /** False when the player may only look (Spotify without Premium, or a device Spotify won't let apps control). */
    default boolean canControl() {
        return true;
    }

    default boolean canSeek() {
        return this.duration() > 0;
    }

    default boolean canSetVolume() {
        return true;
    }

    /**
     * True when the art follows Spotify's rules: drawn as it is (no scaling with the beat, no blur, no spectrum or
     * glyph over it), with 4 px corners when small and 8 px when large.
     */
    default boolean strictArt() {
        return false;
    }

    /** Whether the status pill shows this source now (Jello Music: while it plays). */
    default boolean showInPill() {
        return this.isPlaying();
    }

    // ---- registry ----

    static NowPlayingSource get() {
        return Holder.source != null ? Holder.source : Holder.fallback();
    }

    /** What {@link #install} put in, or null for the MusicManager adapter. */
    static NowPlayingSource installed() {
        return Holder.source;
    }

    /** Installs a player adapter (the music lane's player); null restores the MusicManager adapter. */
    static void install(NowPlayingSource source) {
        Holder.source = source;
    }

    final class Holder {
        private static volatile NowPlayingSource source;
        private static NowPlayingSource fallback;

        private Holder() {
        }

        private static synchronized NowPlayingSource fallback() {
            if (fallback == null) {
                fallback = new MusicManagerSource();
            }
            return fallback;
        }
    }
}
