package com.mentalfrostbyte.jello.music.spotify.client;

import com.mentalfrostbyte.jello.music.spotify.SpotifyError;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Album;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Device;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Disallows;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Image;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Page;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Playback;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Playlist;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Queue;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Repeat;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.SearchResult;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Track;
import com.mentalfrostbyte.jello.music.spotify.SpotifyWebApi;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A made-up Spotify account for captures: the songs, devices and playlists on the boards, and a player that follows
 * the commands. It never touches the network, and its art is drawn locally ({@code demo:} URLs). Capture commands
 * switch it between the states the boards show (Premium needed, no device, a device that takes no commands).
 */
public final class DemoSpotifyApi implements SpotifyWebApi {
    private static final String CONTEXT = "spotify:user:juno:collection";

    private final List<Track> songs = List.of(
            song("1", "Low Tide Lights", "Maren Vale", "Harbour Hours", "#2f6f8f", "#f0a35e", 214_000),
            song("2", "Glass Orchard", "The Quiet Fields", "Orchard", "#6c8f4e", "#e8d48b", 198_000),
            song("3", "Night Drive Home", "Oren Lake", "Overpass", "#1d2b53", "#c86fc9", 241_000),
            song("4", "Paper Satellites", "Juniper & Moss", "Small Orbit", "#3b3f6b", "#9fd3e6", 187_000),
            song("5", "Copper Skies", "Ada Rowe", "Weathervane", "#8a3b2e", "#f2c57c", 226_000),
            song("6", "Slow Signal", "Maren Vale", "Harbour Hours", "#24525f", "#d6e7c8", 205_000),
            song("7", "Lanterns", "Fenwick", "Lanterns", "#40263f", "#ffb45a", 233_000),
            song("8", "Static Bloom", "Kiyo Hart", "Bloom", "#5a2a4a", "#e98aa8", 192_000));

    private final List<Device> deviceList = new ArrayList<>(List.of(
            new Device("pc", "This PC", "Computer", true, false, true, 64),
            new Device("speaker", "Living Room Speaker", "Speaker", false, false, true, 40),
            new Device("phone", "Phone", "Smartphone", false, false, false, 100),
            new Device("tv", "Bedroom TV", "TV", false, true, false, 30)));

    private final Set<String> liked = new HashSet<>(Set.of("spotify:track:demo-1", "spotify:track:demo-3", "spotify:track:demo-7"));
    private int index;
    private boolean playing = true;
    private long progressMs = 74_000;
    private long progressAt = System.currentTimeMillis();
    private boolean shuffle;
    private Repeat repeat = Repeat.OFF;
    private boolean premium = true;
    private boolean nothing;
    private boolean podcast;
    private final Track episode = new Track("demo-ep42", "spotify:episode:demo-42", "Ep. 42: Building with Light", List.of("The Blockworks Show"),
            "The Blockworks Show", List.of(new Image("demo:#e9e6f2:#b9c6e8", 300, 300)), 2_460_000, false, true, "https://open.spotify.com/");

    private static Track song(String id, String name, String artist, String album, String from, String to, long ms) {
        return new Track("demo-" + id, "spotify:track:demo-" + id, name, List.of(artist), album,
                List.of(new Image("demo:" + from + ":" + to, 300, 300)), ms, false, false, "https://open.spotify.com/");
    }

    // ---- capture switches ----

    /** Commands answer "Premium required" (a Free account). */
    public synchronized void premium(boolean premium) {
        this.premium = premium;
    }

    /** No device is active and nothing plays. */
    public synchronized void nothingPlaying(boolean nothing) {
        this.nothing = nothing;
    }

    /** Moves playback to the device with this name, for the "on Living Room Speaker" and restricted-device states. */
    public synchronized void playOn(String name) {
        for (int i = 0; i < this.deviceList.size(); i++) {
            Device d = this.deviceList.get(i);
            this.deviceList.set(i, new Device(d.id(), d.name(), d.type(), d.name().equalsIgnoreCase(name), d.restricted(), d.supportsVolume(),
                    d.volumePercent()));
        }
    }

    /** A podcast episode plays instead of the song. */
    public synchronized void podcast(boolean podcast) {
        this.podcast = podcast;
    }

    public synchronized void pausedAt(long ms) {
        this.playing = false;
        this.progressMs = ms;
        this.progressAt = System.currentTimeMillis();
    }

    // ---- reads ----

    private long progress() {
        long p = this.progressMs + (this.playing ? System.currentTimeMillis() - this.progressAt : 0);
        long length = this.songs.get(this.index).durationMs();
        return Math.min(p, length);
    }

    private Device activeDevice() {
        for (Device d : this.deviceList) {
            if (d.active()) {
                return d;
            }
        }
        return null;
    }

    @Override
    public synchronized Playback playback() {
        Device device = this.activeDevice();
        if (this.nothing || device == null) {
            return Playback.EMPTY;
        }
        Set<String> disallowed = device.restricted() ? Set.of("seeking", "skipping_next", "skipping_prev") : Set.of();
        return new Playback(this.podcast ? this.episode : this.songs.get(this.index), device, this.playing, this.progress(), this.shuffle, this.repeat,
                new Disallows(disallowed), CONTEXT, "collection", System.currentTimeMillis());
    }

    @Override
    public synchronized List<Device> devices() {
        if (this.nothing) {
            List<Device> idle = new ArrayList<>();
            for (Device d : this.deviceList) {
                idle.add(new Device(d.id(), d.name(), d.type(), false, d.restricted(), d.supportsVolume(), d.volumePercent()));
            }
            return idle;
        }
        return List.copyOf(this.deviceList);
    }

    @Override
    public synchronized Queue queue() {
        if (this.nothing) {
            return new Queue(null, List.of());
        }
        List<Track> next = new ArrayList<>();
        for (int i = 1; i < this.songs.size(); i++) {
            next.add(this.songs.get((this.index + i) % this.songs.size()));
        }
        return new Queue(this.songs.get(this.index), next);
    }

    @Override
    public String displayName() {
        return "Juno";
    }

    // ---- control ----

    private void control() throws SpotifyError {
        if (!this.premium) {
            throw new SpotifyError(SpotifyError.Kind.PREMIUM_REQUIRED, 403, "PREMIUM_REQUIRED", 0);
        }
        Device d = this.activeDevice();
        if (this.nothing || d == null) {
            throw new SpotifyError(SpotifyError.Kind.NO_DEVICE, 404, "NO_ACTIVE_DEVICE", 0);
        }
        if (d.restricted()) {
            throw new SpotifyError(SpotifyError.Kind.RESTRICTED, 403, "DEVICE_NOT_CONTROLLABLE", 0);
        }
    }

    private void jump(int to) {
        this.index = Math.floorMod(to, this.songs.size());
        this.progressMs = 0;
        this.progressAt = System.currentTimeMillis();
        this.playing = true;
    }

    @Override
    public synchronized void play(String deviceId) throws SpotifyError {
        this.control();
        this.progressMs = this.progress();
        this.progressAt = System.currentTimeMillis();
        this.playing = true;
    }

    @Override
    public synchronized void playContext(String contextUri, String offsetUri, String deviceId) throws SpotifyError {
        this.control();
        this.jump(Math.max(0, this.find(offsetUri)));
    }

    @Override
    public synchronized void playTracks(List<String> uris, String deviceId) throws SpotifyError {
        this.control();
        this.jump(uris.isEmpty() ? 0 : Math.max(0, this.find(uris.get(0))));
    }

    private int find(String uri) {
        for (int i = 0; i < this.songs.size(); i++) {
            if (this.songs.get(i).uri().equals(uri)) {
                return i;
            }
        }
        return -1;
    }

    @Override
    public synchronized void pause() throws SpotifyError {
        this.control();
        this.progressMs = this.progress();
        this.progressAt = System.currentTimeMillis();
        this.playing = false;
    }

    @Override
    public synchronized void next() throws SpotifyError {
        this.control();
        this.jump(this.index + 1);
    }

    @Override
    public synchronized void previous() throws SpotifyError {
        this.control();
        this.jump(this.progress() > 3000 ? this.index : this.index - 1);
    }

    @Override
    public synchronized void seek(long positionMs) throws SpotifyError {
        this.control();
        this.progressMs = positionMs;
        this.progressAt = System.currentTimeMillis();
    }

    @Override
    public synchronized void volume(int percent) throws SpotifyError {
        this.control();
        Device d = this.activeDevice();
        int i = this.deviceList.indexOf(d);
        this.deviceList.set(i, new Device(d.id(), d.name(), d.type(), true, d.restricted(), d.supportsVolume(), percent));
    }

    @Override
    public synchronized void shuffle(boolean on) throws SpotifyError {
        this.control();
        this.shuffle = on;
    }

    @Override
    public synchronized void repeat(Repeat mode) throws SpotifyError {
        this.control();
        this.repeat = mode;
    }

    @Override
    public synchronized void transfer(String deviceId, boolean play) throws SpotifyError {
        if (!this.premium) {
            throw new SpotifyError(SpotifyError.Kind.PREMIUM_REQUIRED, 403, "PREMIUM_REQUIRED", 0);
        }
        this.nothing = false;
        for (int i = 0; i < this.deviceList.size(); i++) {
            Device d = this.deviceList.get(i);
            this.deviceList.set(i, new Device(d.id(), d.name(), d.type(), d.id().equals(deviceId), d.restricted(), d.supportsVolume(),
                    d.volumePercent()));
        }
        this.playing = this.playing || play;
    }

    @Override
    public synchronized void addToQueue(String uri) throws SpotifyError {
        this.control();
    }

    // ---- library ----

    @Override
    public Page<Playlist> playlists(int offset, int limit) {
        List<Playlist> all = List.of(
                playlist("late-night-build", "Late Night Build", 48, "#1d2b53", "#f0a35e"),
                playlist("redstone-focus", "Redstone Focus", 31, "#7a1f1f", "#f26b5b"),
                playlist("calm-mornings", "Calm Mornings", 26, "#4f7d6a", "#f3e6b5"),
                playlist("road-trip-mix", "Road Trip Mix", 62, "#2e4a7a", "#8fd0ff"));
        return new Page<>(slice(all, offset, limit), all.size());
    }

    private static Playlist playlist(String id, String name, int count, String from, String to) {
        return new Playlist(id, "spotify:playlist:demo-" + id, name, count, List.of(new Image("demo:" + from + ":" + to, 300, 300)),
                "https://open.spotify.com/");
    }

    @Override
    public Page<Track> playlistItems(String playlistId, int offset, int limit) {
        return new Page<>(slice(this.songs, offset, limit), 48);
    }

    @Override
    public synchronized Page<Track> likedSongs(int offset, int limit) {
        List<Track> mine = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            mine.add(this.songs.get(i % this.songs.size()));
        }
        return new Page<>(slice(mine, offset, limit), 214);
    }

    @Override
    public List<Track> recentlyPlayed(int limit) {
        List<Track> recent = new ArrayList<>(this.songs);
        java.util.Collections.reverse(recent);
        return slice(recent, 0, limit);
    }

    @Override
    public SearchResult search(String query, int limit) {
        String q = query.toLowerCase(Locale.ROOT).trim();
        List<Track> tracks = new ArrayList<>();
        for (Track t : this.songs) {
            if (q.isEmpty() || t.name().toLowerCase(Locale.ROOT).contains(q) || t.artistLine().toLowerCase(Locale.ROOT).contains(q)
                    || q.contains("night")) {
                tracks.add(t);
            }
        }
        List<Album> albums = List.of(new Album("overpass", "spotify:album:demo-overpass", "Overpass", List.of("Oren Lake"),
                List.of(new Image("demo:#1d2b53:#c86fc9", 300, 300)), "https://open.spotify.com/"));
        return new SearchResult(new Page<>(slice(tracks, 0, limit), tracks.size() + 40), new Page<>(albums, 1));
    }

    @Override
    public synchronized List<Boolean> inLibrary(List<String> uris) {
        List<Boolean> out = new ArrayList<>();
        for (String uri : uris) {
            out.add(this.liked.contains(uri));
        }
        return out;
    }

    @Override
    public synchronized void setInLibrary(List<String> uris, boolean saved) {
        if (saved) {
            this.liked.addAll(uris);
        } else {
            uris.forEach(this.liked::remove);
        }
    }

    private static <T> List<T> slice(List<T> all, int offset, int limit) {
        int from = Math.min(Math.max(0, offset), all.size());
        int to = Math.min(all.size(), from + Math.max(0, limit));
        return List.copyOf(all.subList(from, to));
    }
}
