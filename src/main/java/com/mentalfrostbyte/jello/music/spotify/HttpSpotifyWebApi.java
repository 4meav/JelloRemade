package com.mentalfrostbyte.jello.music.spotify;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Device;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Page;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Playback;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Playlist;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Queue;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Repeat;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.SearchResult;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Track;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.function.LongSupplier;

/**
 * {@link SpotifyWebApi} over HTTP ({@code java.net.http}), to Spotify or a stand-in ({@link SpotifyEndpoints}).
 *
 * <p>What each answer turns into:
 * <ul>
 *   <li>401: one refresh, then the call again; a second 401 is {@link SpotifyError.Kind#SIGNED_OUT}.</li>
 *   <li>403 {@code PREMIUM_REQUIRED}: {@link SpotifyError.Kind#PREMIUM_REQUIRED}. 403 for a device apps may not
 *   control: {@link SpotifyError.Kind#RESTRICTED}. "User not registered": {@link SpotifyError.Kind#BAD_APP}.</li>
 *   <li>404 {@code NO_ACTIVE_DEVICE}: {@link SpotifyError.Kind#NO_DEVICE}.</li>
 *   <li>429 without a reason (a burst limit): wait {@code Retry-After} and try again, at most 3 times, then
 *   {@link SpotifyError.Kind#BUSY}. 429 {@code QUOTA_EXCEEDED}: {@link SpotifyError.Kind#QUOTA} at once, never
 *   retried here (Spotify asks apps to stop calling, plan F12).</li>
 *   <li>5xx or no connection: {@link SpotifyError.Kind#OFFLINE}; the caller backs off.</li>
 * </ul>
 */
public final class HttpSpotifyWebApi implements SpotifyWebApi {
    /** Burst 429s retried before giving up. */
    static final int RATE_RETRIES = 3;
    /** Longest wait for one burst retry; longer {@code Retry-After}s give up at once. */
    static final long MAX_RETRY_WAIT_MS = 10_000;

    /** The access token, refreshed when needed. */
    public interface AccessTokens {
        String get() throws SpotifyError;

        /** The last token got a 401. */
        void expired();
    }

    /** Waits between burst retries (tests skip the wait). */
    public interface Sleeper {
        void sleep(long ms) throws InterruptedException;
    }

    private final SpotifyEndpoints endpoints;
    private final AccessTokens tokens;
    private final HttpClient http;
    private final Sleeper sleeper;
    private final LongSupplier clock;

    public HttpSpotifyWebApi(SpotifyEndpoints endpoints, AccessTokens tokens, HttpClient http, Sleeper sleeper, LongSupplier clock) {
        this.endpoints = endpoints;
        this.tokens = tokens;
        this.http = http;
        this.sleeper = sleeper;
        this.clock = clock;
    }

    public static HttpClient newHttpClient() {
        return HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).followRedirects(HttpClient.Redirect.NORMAL).build();
    }

    // ---- reading ----

    @Override
    public Playback playback() throws SpotifyError {
        String body = this.call("GET", "/me/player?additional_types=episode", null);
        return body.isBlank() ? Playback.EMPTY : SpotifyJson.playback(body, this.clock.getAsLong());
    }

    @Override
    public List<Device> devices() throws SpotifyError {
        return SpotifyJson.devices(this.call("GET", "/me/player/devices", null));
    }

    @Override
    public Queue queue() throws SpotifyError {
        return SpotifyJson.queue(this.call("GET", "/me/player/queue", null));
    }

    @Override
    public String displayName() throws SpotifyError {
        return SpotifyJson.displayName(this.call("GET", "/me", null));
    }

    // ---- control ----

    @Override
    public void play(String deviceId) throws SpotifyError {
        this.call("PUT", "/me/player/play" + device(deviceId, '?'), null);
    }

    @Override
    public void playContext(String contextUri, String offsetUri, String deviceId) throws SpotifyError {
        JsonObject body = new JsonObject();
        body.addProperty("context_uri", contextUri);
        if (offsetUri != null) {
            JsonObject offset = new JsonObject();
            offset.addProperty("uri", offsetUri);
            body.add("offset", offset);
        }
        this.call("PUT", "/me/player/play" + device(deviceId, '?'), body.toString());
    }

    @Override
    public void playTracks(List<String> uris, String deviceId) throws SpotifyError {
        JsonObject body = new JsonObject();
        JsonArray list = new JsonArray();
        uris.forEach(list::add);
        body.add("uris", list);
        this.call("PUT", "/me/player/play" + device(deviceId, '?'), body.toString());
    }

    @Override
    public void pause() throws SpotifyError {
        this.call("PUT", "/me/player/pause", null);
    }

    @Override
    public void next() throws SpotifyError {
        this.call("POST", "/me/player/next", null);
    }

    @Override
    public void previous() throws SpotifyError {
        this.call("POST", "/me/player/previous", null);
    }

    @Override
    public void seek(long positionMs) throws SpotifyError {
        this.call("PUT", "/me/player/seek?position_ms=" + Math.max(0, positionMs), null);
    }

    @Override
    public void volume(int percent) throws SpotifyError {
        this.call("PUT", "/me/player/volume?volume_percent=" + Math.max(0, Math.min(100, percent)), null);
    }

    @Override
    public void shuffle(boolean on) throws SpotifyError {
        this.call("PUT", "/me/player/shuffle?state=" + on, null);
    }

    @Override
    public void repeat(Repeat mode) throws SpotifyError {
        this.call("PUT", "/me/player/repeat?state=" + mode.wire, null);
    }

    @Override
    public void transfer(String deviceId, boolean play) throws SpotifyError {
        JsonObject body = new JsonObject();
        JsonArray ids = new JsonArray();
        ids.add(deviceId);
        body.add("device_ids", ids);
        body.addProperty("play", play);
        this.call("PUT", "/me/player", body.toString());
    }

    @Override
    public void addToQueue(String uri) throws SpotifyError {
        this.call("POST", "/me/player/queue?uri=" + SpotifyAuth.enc(uri), null);
    }

    // ---- library ----

    @Override
    public Page<Playlist> playlists(int offset, int limit) throws SpotifyError {
        return SpotifyJson.playlists(this.call("GET", "/me/playlists?limit=" + limit + "&offset=" + offset, null));
    }

    @Override
    public Page<Track> playlistItems(String playlistId, int offset, int limit) throws SpotifyError {
        return SpotifyJson.savedTracks(this.call("GET", "/playlists/" + SpotifyAuth.enc(playlistId) + "/items?limit=" + limit
                + "&offset=" + offset + "&additional_types=episode", null));
    }

    @Override
    public Page<Track> likedSongs(int offset, int limit) throws SpotifyError {
        return SpotifyJson.savedTracks(this.call("GET", "/me/tracks?limit=" + limit + "&offset=" + offset, null));
    }

    @Override
    public List<Track> recentlyPlayed(int limit) throws SpotifyError {
        return SpotifyJson.recentlyPlayed(this.call("GET", "/me/player/recently-played?limit=" + limit, null));
    }

    @Override
    public SearchResult search(String query, int limit) throws SpotifyError {
        int capped = Math.max(1, Math.min(10, limit)); // personal apps: at most 10 per type
        return SpotifyJson.search(this.call("GET", "/search?q=" + SpotifyAuth.enc(query) + "&type=track,album&limit=" + capped, null));
    }

    @Override
    public List<Boolean> inLibrary(List<String> uris) throws SpotifyError {
        if (uris.isEmpty()) {
            return List.of();
        }
        return SpotifyJson.booleans(this.call("GET", "/me/library/contains?uris=" + SpotifyAuth.enc(String.join(",", uris)), null));
    }

    @Override
    public void setInLibrary(List<String> uris, boolean saved) throws SpotifyError {
        if (!uris.isEmpty()) {
            this.call(saved ? "PUT" : "DELETE", "/me/library?uris=" + SpotifyAuth.enc(String.join(",", uris)), null);
        }
    }

    private static String device(String deviceId, char join) {
        return deviceId == null || deviceId.isEmpty() ? "" : join + "device_id=" + SpotifyAuth.enc(deviceId);
    }

    // ---- the one place requests go out ----

    /** Sends a request and returns its body ("" for 204), or throws the sorted error. */
    String call(String method, String pathAndQuery, String jsonBody) throws SpotifyError {
        boolean refreshed = false;
        int rateTries = 0;
        while (true) {
            String token = this.tokens.get();
            HttpRequest.BodyPublisher publisher = jsonBody == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(jsonBody);
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(this.endpoints.api() + pathAndQuery))
                    .timeout(Duration.ofSeconds(10))
                    .header("Authorization", "Bearer " + token)
                    .method(method, publisher);
            if (jsonBody != null) {
                b.header("Content-Type", "application/json");
            }
            HttpResponse<String> response;
            try {
                response = this.http.send(b.build(), HttpResponse.BodyHandlers.ofString());
            } catch (IOException e) {
                throw new SpotifyError(SpotifyError.Kind.OFFLINE, 0, e.getClass().getSimpleName(), 0);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new SpotifyError(SpotifyError.Kind.OFFLINE, 0, "interrupted", 0);
            }
            int status = response.statusCode();
            String body = response.body() == null ? "" : response.body();
            if (status >= 200 && status < 300) {
                return status == 204 ? "" : body;
            }
            String reason = SpotifyJson.errorReason(body);
            String upper = reason.toUpperCase(Locale.ROOT);
            switch (status) {
                case 401 -> {
                    if (refreshed) {
                        throw new SpotifyError(SpotifyError.Kind.SIGNED_OUT, status, reason, 0);
                    }
                    refreshed = true;
                    this.tokens.expired();
                    continue;
                }
                case 403 -> {
                    if (upper.contains("PREMIUM_REQUIRED") || upper.contains("PREMIUM REQUIRED")) {
                        throw new SpotifyError(SpotifyError.Kind.PREMIUM_REQUIRED, status, reason, 0);
                    }
                    if (upper.contains("NOT_CONTROLLABLE") || upper.contains("REMOTE_CONTROL_DISALLOW")
                            || upper.contains("VOLUME_CONTROL_DISALLOW") || upper.contains("RESTRICT")) {
                        throw new SpotifyError(SpotifyError.Kind.RESTRICTED, status, reason, 0);
                    }
                    if (upper.contains("NOT REGISTERED") || upper.contains("NOT_REGISTERED")) {
                        throw new SpotifyError(SpotifyError.Kind.BAD_APP, status, reason, 0);
                    }
                    throw new SpotifyError(SpotifyError.Kind.REFUSED, status, reason, 0);
                }
                case 404 -> {
                    if (upper.contains("NO_ACTIVE_DEVICE") || upper.contains("NO ACTIVE DEVICE")) {
                        throw new SpotifyError(SpotifyError.Kind.NO_DEVICE, status, reason, 0);
                    }
                    throw new SpotifyError(SpotifyError.Kind.REFUSED, status, reason, 0);
                }
                case 429 -> {
                    long wait = retryAfter(response);
                    if (upper.contains("QUOTA_EXCEEDED")) {
                        throw new SpotifyError(SpotifyError.Kind.QUOTA, status, reason, wait);
                    }
                    if (rateTries >= RATE_RETRIES || wait > MAX_RETRY_WAIT_MS) {
                        throw new SpotifyError(SpotifyError.Kind.BUSY, status, reason, wait);
                    }
                    rateTries++;
                    try {
                        this.sleeper.sleep(Math.max(250, wait));
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new SpotifyError(SpotifyError.Kind.BUSY, status, reason, wait);
                    }
                    continue;
                }
                default -> {
                    if (status >= 500) {
                        throw new SpotifyError(SpotifyError.Kind.OFFLINE, status, reason, 0);
                    }
                    throw new SpotifyError(SpotifyError.Kind.REFUSED, status, reason, 0);
                }
            }
        }
    }

    /** {@code Retry-After} in ms (Spotify sends whole seconds); 1 s when missing or unreadable. */
    static long retryAfter(HttpResponse<?> response) {
        String value = response.headers().firstValue("Retry-After").orElse("");
        try {
            return Math.max(0, Long.parseLong(value.trim())) * 1000L;
        } catch (NumberFormatException e) {
            return 1000L;
        }
    }
}
