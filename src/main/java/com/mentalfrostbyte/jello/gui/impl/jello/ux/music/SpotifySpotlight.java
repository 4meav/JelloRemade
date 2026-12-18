package com.mentalfrostbyte.jello.gui.impl.jello.ux.music;

import com.mentalfrostbyte.jello.gui.impl.jello.ingame.clickgui.musicplayer.SpotifyLibraryView;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.pill.StatusPill;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteIndex;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteItem;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Playback;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Track;
import com.mentalfrostbyte.jello.music.spotify.SpotifyRemote;
import com.mentalfrostbyte.jello.music.spotify.client.SpotifyHub;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Spotify in the Spotlight: "Spotify: play/pause", "Spotify: next song", "Spotify: previous song", "Play Liked Songs",
 * "Search Spotify for …", and, once "spotify " and some words are typed, "Search Spotify for “words”" at the top. They
 * show only while Spotify may run and is signed in. The four rows that play something also hide for a Free account
 * (once Spotify has answered "Premium required", or the player chose "Show what's playing only"): Spotify lets only
 * Premium control playback. A row that plays something makes Spotify the player first, which pauses Jello Music (one
 * source at a time).
 */
public final class SpotifySpotlight {
    /** What the typed row answers to: "spotify " and then the words to look for. */
    static final String PREFIX = "spotify ";
    private static final int MAX_WORDS = 80;
    private static final int LIKED_SONGS = 20;
    private static boolean registered;

    private SpotifySpotlight() {
    }

    /** Adds the rows once; each is rebuilt every time the Spotlight opens. */
    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        PaletteIndex.registerAction(() -> row("spotify:play-pause", JelloText.t("spotify.spotlight.playPause", "Spotify: play/pause"),
                "spotify music play pause resume stop", UxIcons.PLAY, SpotifySpotlight::playPause));
        PaletteIndex.registerAction(() -> row("spotify:next", JelloText.t("spotify.spotlight.next", "Spotify: next song"),
                "spotify music next skip forward track", UxIcons.NEXT, r -> r.next()));
        PaletteIndex.registerAction(() -> row("spotify:previous", JelloText.t("spotify.spotlight.previous", "Spotify: previous song"),
                "spotify music previous back last track", UxIcons.PREV, r -> r.previous()));
        PaletteIndex.registerAction(SpotifySpotlight::likedSongs);
        PaletteIndex.registerAction(SpotifySpotlight::searchRow);
        PaletteIndex.registerTyped(SpotifySpotlight::typedSearch);
    }

    /** The remote while the rows may show: Spotify allowed and signed in. */
    private static @Nullable SpotifyRemote ready() {
        SpotifyRemote r = SpotifyHub.active();
        return r != null && r.connected() ? r : null;
    }

    /** The remote while the play rows may show: as {@link #ready()}, and not a Free (view-only) account. */
    private static @Nullable SpotifyRemote player() {
        SpotifyRemote r = SpotifyHub.active();
        return canPlay(r) ? r : null;
    }

    /** Signed in and allowed to control playback: Spotify answers "Premium required" to a Free account. */
    static boolean canPlay(@Nullable SpotifyRemote r) {
        return r != null && r.connected() && !r.viewOnly();
    }

    private static @Nullable PaletteItem row(String key, String title, String alt, UxIcons icon, Consumer<SpotifyRemote> run) {
        SpotifyRemote r = player();
        if (r == null) {
            return null;
        }
        PaletteItem item = PaletteIndex.action(key, title, nowLine(r), icon, () -> {
            SpotifyRemote now = player();
            if (now != null) {
                run.accept(now);
            }
        });
        item.alt = alt;
        return item;
    }

    /** The song Spotify has loaded, as the rows' second line. */
    private static String nowLine(SpotifyRemote r) {
        Playback p = r.playback();
        Track t = p.track();
        if (t == null) {
            return JelloText.t("spotify.spotlight.nothing", "Nothing playing on Spotify");
        }
        String who = String.join(", ", t.artists());
        String song = who.isEmpty() ? t.name() : t.name() + " · " + who;
        return p.playing() ? song : JelloText.t("spotify.spotlight.paused", "Paused: {0}", song);
    }

    private static void playPause(SpotifyRemote r) {
        boolean wasPlayer = MusicSources.spotifyActive();
        becomePlayer();
        // picked while Jello Music was the player: the player wants Spotify on
        r.setPlaying(!(wasPlayer && r.playback().playing()));
    }

    private static void becomePlayer() {
        if (!MusicSources.spotifyActive()) {
            MusicSources.use(MusicSources.SPOTIFY);
        }
    }

    private static @Nullable PaletteItem likedSongs() {
        if (player() == null) {
            return null;
        }
        PaletteItem item = PaletteIndex.action("spotify:liked", JelloText.t("spotify.spotlight.liked", "Play Liked Songs"),
                JelloText.t("spotify.spotlight.liked.detail", "On Spotify, from your newest"), UxIcons.MUSIC, SpotifySpotlight::playLiked);
        item.alt = "spotify music liked songs favourites favorites saved";
        return item;
    }

    private static void playLiked() {
        SpotifyRemote r = player();
        if (r == null) {
            return;
        }
        becomePlayer();
        r.read("spotlight-liked", api -> api.likedSongs(0, LIKED_SONGS), page -> {
            List<String> uris = new ArrayList<>();
            for (Track t : page.items()) {
                uris.add(t.uri());
            }
            if (uris.isEmpty()) {
                Minecraft.getInstance().execute(() -> StatusPill.post(UxIcons.MUSIC,
                        JelloText.t("spotify.spotlight.liked.none", "No Liked Songs on Spotify yet"), null));
            } else {
                r.playTracks(uris);
            }
        }, e -> Minecraft.getInstance().execute(() -> StatusPill.post(UxIcons.ALERT,
                JelloText.t("spotify.spotlight.liked.failed", "Couldn't load Liked Songs"),
                JelloText.t("spotify.library.error", "Spotify didn't answer. Try again in a moment."))));
    }

    private static @Nullable PaletteItem searchRow() {
        if (ready() == null) {
            return null;
        }
        PaletteItem item = PaletteIndex.action("spotify:search", JelloText.t("spotify.spotlight.search", "Search Spotify for …"),
                JelloText.t("spotify.spotlight.search.detail", "Type “spotify” and the words, or pick this to search in the music panel"),
                UxIcons.SEARCH, () -> SpotifyLibraryView.openSearch(""));
        item.alt = "spotify music search find song album";
        return item;
    }

    private static @Nullable PaletteItem typedSearch(String typed) {
        String words = words(typed);
        if (words == null || ready() == null) {
            return null;
        }
        PaletteItem item = PaletteIndex.action("spotify:search-typed", JelloText.t("spotify.spotlight.searchFor", "Search Spotify for “{0}”", words),
                JelloText.t("spotify.spotlight.searchFor.detail", "Songs and albums, in the Click GUI music panel"), UxIcons.SEARCH,
                () -> SpotifyLibraryView.openSearch(words));
        item.header = JelloText.t("spotify.spotlight.header", "SPOTIFY");
        return item;
    }

    /** The words after "spotify ", or null when the query isn't a Spotify search. */
    static @Nullable String words(String typed) {
        if (typed == null) {
            return null;
        }
        String q = typed.stripLeading();
        if (q.length() <= PREFIX.length() || !q.toLowerCase(Locale.ROOT).startsWith(PREFIX)) {
            return null;
        }
        String words = q.substring(PREFIX.length()).strip();
        if (words.isEmpty()) {
            return null;
        }
        return words.length() > MAX_WORDS ? words.substring(0, MAX_WORDS) : words;
    }
}
