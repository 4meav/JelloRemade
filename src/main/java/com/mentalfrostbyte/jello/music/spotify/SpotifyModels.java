package com.mentalfrostbyte.jello.music.spotify;

import java.util.List;
import java.util.Set;

/**
 * What Jello reads from Spotify's Web API, as plain records. Nothing here is written to disk: Spotify's terms allow
 * metadata to be kept only while it is needed (Developer Terms IV.3.2.a), so these live in memory for the session.
 */
public final class SpotifyModels {
    private SpotifyModels() {
    }

    /** A song or a podcast episode. {@code artUrls} run from the largest image to the smallest. */
    public record Track(String id, String uri, String name, List<String> artists, String album, List<Image> art,
                        long durationMs, boolean explicit, boolean episode, String externalUrl) {
        public Track {
            artists = artists == null ? List.of() : List.copyOf(artists);
            art = art == null ? List.of() : List.copyOf(art);
            name = name == null ? "" : name;
            album = album == null ? "" : album;
            externalUrl = externalUrl == null ? "" : externalUrl;
        }

        /** "Artist, Artist" (the show's name for an episode). */
        public String artistLine() {
            return String.join(", ", this.artists);
        }

        /** The art closest to {@code size} pixels that is at least that big, else the biggest; null when none. */
        public String artUrl(int size) {
            return Image.pick(this.art, size);
        }
    }

    /** One cover image as Spotify lists it (width and height may be 0 when Spotify doesn't say). */
    public record Image(String url, int width, int height) {
        static String pick(List<Image> images, int size) {
            if (images == null || images.isEmpty()) {
                return null;
            }
            Image best = null;
            for (Image image : images) {
                if (image.width() >= size && (best == null || image.width() < best.width())) {
                    best = image;
                }
            }
            if (best == null) {
                for (Image image : images) {
                    if (best == null || image.width() > best.width()) {
                        best = image;
                    }
                }
            }
            return best.url();
        }
    }

    /** A Spotify Connect device. {@code restricted}: Spotify takes no Web API commands for it. */
    public record Device(String id, String name, String type, boolean active, boolean restricted, boolean supportsVolume,
                         int volumePercent) {
        public Device {
            name = name == null ? "" : name;
            type = type == null ? "" : type;
        }

        /** True for this computer's own Spotify app. */
        public boolean computer() {
            return "Computer".equalsIgnoreCase(this.type);
        }
    }

    /**
     * Controls Spotify says it won't take right now ({@code actions.disallows}): pausing, resuming, seeking,
     * skipping_next, skipping_prev, toggling_repeat_context, toggling_repeat_track, toggling_shuffle, ...
     */
    public record Disallows(Set<String> actions) {
        public static final Disallows NONE = new Disallows(Set.of());

        public Disallows {
            actions = actions == null ? Set.of() : Set.copyOf(actions);
        }

        public boolean seek() {
            return this.actions.contains("seeking");
        }

        public boolean next() {
            return this.actions.contains("skipping_next");
        }

        public boolean previous() {
            return this.actions.contains("skipping_prev");
        }

        public boolean shuffle() {
            return this.actions.contains("toggling_shuffle");
        }

        public boolean repeat() {
            return this.actions.contains("toggling_repeat_context") && this.actions.contains("toggling_repeat_track");
        }
    }

    public enum Repeat {
        OFF("off"), CONTEXT("context"), TRACK("track");

        public final String wire;

        Repeat(String wire) {
            this.wire = wire;
        }

        public static Repeat parse(String s) {
            if ("context".equals(s)) {
                return CONTEXT;
            }
            return "track".equals(s) ? TRACK : OFF;
        }
    }

    /**
     * What Spotify is doing ({@code GET /me/player}). {@code track} is null when nothing is loaded; {@code device} is
     * null when no device is active. {@code fetchedAt} is the local clock (ms) when the answer arrived, so progress can
     * run on between polls.
     */
    public record Playback(Track track, Device device, boolean playing, long progressMs, boolean shuffle, Repeat repeat,
                           Disallows disallows, String contextUri, String contextType, long fetchedAt) {
        public static final Playback EMPTY = new Playback(null, null, false, 0, false, Repeat.OFF, Disallows.NONE, null, null, 0);

        public Playback {
            disallows = disallows == null ? Disallows.NONE : disallows;
            repeat = repeat == null ? Repeat.OFF : repeat;
        }

        public boolean hasTrack() {
            return this.track != null;
        }

        /** Where the song is at {@code now}: the polled progress plus the time since, while playing. */
        public long progressAt(long now) {
            if (this.track == null) {
                return 0;
            }
            long p = this.progressMs + (this.playing ? Math.max(0, now - this.fetchedAt) : 0);
            return Math.min(p, this.track.durationMs());
        }

        public Playback withPlaying(boolean playing, long now) {
            return new Playback(this.track, this.device, playing, this.progressAt(now), this.shuffle, this.repeat, this.disallows,
                    this.contextUri, this.contextType, now);
        }

        public Playback withProgress(long progressMs, long now) {
            return new Playback(this.track, this.device, this.playing, progressMs, this.shuffle, this.repeat, this.disallows,
                    this.contextUri, this.contextType, now);
        }

        public Playback withShuffle(boolean shuffle) {
            return new Playback(this.track, this.device, this.playing, this.progressMs, shuffle, this.repeat, this.disallows,
                    this.contextUri, this.contextType, this.fetchedAt);
        }

        public Playback withRepeat(Repeat repeat) {
            return new Playback(this.track, this.device, this.playing, this.progressMs, this.shuffle, repeat, this.disallows,
                    this.contextUri, this.contextType, this.fetchedAt);
        }

        public Playback withVolume(int volume) {
            Device d = this.device;
            Device changed = d == null ? null : new Device(d.id(), d.name(), d.type(), d.active(), d.restricted(), d.supportsVolume(), volume);
            return new Playback(this.track, changed, this.playing, this.progressMs, this.shuffle, this.repeat, this.disallows,
                    this.contextUri, this.contextType, this.fetchedAt);
        }
    }

    /** One of the player's playlists ({@code tracks} = how many items it has). */
    public record Playlist(String id, String uri, String name, int tracks, List<Image> art, String externalUrl) {
        public Playlist {
            art = art == null ? List.of() : List.copyOf(art);
            name = name == null ? "" : name;
        }
    }

    /** An album in search results. */
    public record Album(String id, String uri, String name, List<String> artists, List<Image> art, String externalUrl) {
        public Album {
            artists = artists == null ? List.of() : List.copyOf(artists);
            art = art == null ? List.of() : List.copyOf(art);
            name = name == null ? "" : name;
        }

        public String artistLine() {
            return String.join(", ", this.artists);
        }
    }

    /** One page of a list and how many there are in all. */
    public record Page<T>(List<T> items, int total) {
        public Page {
            items = items == null ? List.of() : List.copyOf(items);
        }

        public static <T> Page<T> empty() {
            return new Page<>(List.of(), 0);
        }
    }

    /** Search results: songs and albums, at most 10 of each (Spotify's limit for personal apps). */
    public record SearchResult(Page<Track> tracks, Page<Album> albums) {
    }

    /** What Spotify plays next ({@code GET /me/player/queue}). */
    public record Queue(Track current, List<Track> next) {
        public Queue {
            next = next == null ? List.of() : List.copyOf(next);
        }
    }
}
