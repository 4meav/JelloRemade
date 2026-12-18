package com.mentalfrostbyte.jello.music.spotify;

import com.mentalfrostbyte.jello.music.spotify.FakeSpotifyServer.Reply;
import com.mentalfrostbyte.jello.music.spotify.SpotifyModels.Playback;
import com.mentalfrostbyte.jello.music.spotify.vault.MemoryVault;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.http.HttpClient;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Web API client against the local stand-in: answers, errors, retries, refresh. Never Spotify itself. */
class HttpSpotifyWebApiTest {
    private static final String CLIENT = "4f9c2a8d0b6e41c3a5d7f1e2b9c07e21";

    private FakeSpotifyServer server;
    private final AtomicLong clock = new AtomicLong(1_000_000);
    private final List<Long> slept = new ArrayList<>();
    private MemoryVault vault;
    private SpotifyTokens tokens;
    private HttpSpotifyWebApi api;

    @BeforeEach
    void setUp() throws Exception {
        this.server = new FakeSpotifyServer();
        HttpClient http = HttpSpotifyWebApi.newHttpClient();
        this.vault = new MemoryVault();
        this.vault.write(SpotifyTokens.target(CLIENT), "refresh-1");
        SpotifyAuth auth = new SpotifyAuth(this.server.endpoints(), http, this.clock::get);
        this.tokens = new SpotifyTokens(CLIENT, this.vault, auth, this.clock::get);
        this.api = new HttpSpotifyWebApi(this.server.endpoints(), this.tokens, http, this.slept::add, this.clock::get);
        this.server.on("POST /api/token", 200, FakeSpotifyServer.token("access-1", null));
    }

    @AfterEach
    void tearDown() {
        this.server.close();
    }

    @Test
    void readsPlaybackWithBearerTokenAndEpisodes() throws Exception {
        this.server.on("GET /v1/me/player", 200, FakeSpotifyServer.playback(true, "Low Tide Lights"));
        Playback p = this.api.playback();
        assertTrue(p.playing());
        assertEquals("Low Tide Lights", p.track().name());
        assertEquals("Maren Vale", p.track().artistLine());
        assertEquals(221_000, p.track().durationMs());
        assertEquals("http://img/300", p.track().artUrl(300));
        assertEquals("http://img/64", p.track().artUrl(64));
        assertEquals("This PC", p.device().name());
        assertEquals(64, p.device().volumePercent());
        assertTrue(p.shuffle());
        assertEquals(SpotifyModels.Repeat.CONTEXT, p.repeat());
        assertTrue(p.disallows().actions().contains("resuming"));
        assertFalse(p.disallows().seek());
        FakeSpotifyServer.Request r = this.server.requests("GET /v1/me/player").get(0);
        assertEquals("Bearer access-1", r.authorization());
        assertEquals("additional_types=episode", r.query());
        // progress runs on between polls while playing
        assertEquals(84_000 + 1500, p.progressAt(this.clock.get() + 1500));
    }

    @Test
    void nothingActiveIs204() throws Exception {
        this.server.on("GET /v1/me/player", Reply.json(204, ""));
        assertEquals(Playback.EMPTY, this.api.playback());
    }

    @Test
    void readsEpisodes() {
        String body = "{\"is_playing\":false,\"progress_ms\":5,\"item\":{\"id\":\"e1\",\"uri\":\"spotify:episode:e1\",\"name\":\"Ep. 42: Building with Light\","
                + "\"type\":\"episode\",\"duration_ms\":1000,\"images\":[{\"url\":\"http://img/e\",\"width\":300,\"height\":300}],"
                + "\"show\":{\"name\":\"The Blockworks Show\"}}}";
        Playback p = SpotifyJson.playback(body, 0);
        assertTrue(p.track().episode());
        assertEquals("The Blockworks Show", p.track().artistLine());
        assertEquals("http://img/e", p.track().artUrl(64));
        assertNull(p.device());
    }

    @Test
    void refreshesOnceAfter401ThenRetries() throws Exception {
        this.server.on("GET /v1/me/player", Reply.json(401, FakeSpotifyServer.error(401, "")),
                Reply.json(200, FakeSpotifyServer.playback(false, "A")));
        this.server.on("POST /api/token", 200, FakeSpotifyServer.token("access-2", null));
        this.tokens.accept(new SpotifyAuth.Tokens("stale", null, this.clock.get() + 3_600_000));
        Playback p = this.api.playback();
        assertEquals("A", p.track().name());
        List<FakeSpotifyServer.Request> calls = this.server.requests("GET /v1/me/player");
        assertEquals("Bearer stale", calls.get(0).authorization());
        assertEquals("Bearer access-2", calls.get(1).authorization());
    }

    @Test
    void secondUnauthorizedIsSignedOut() {
        this.server.on("GET /v1/me/player", 401, FakeSpotifyServer.error(401, ""));
        SpotifyError e = assertThrows(SpotifyError.class, () -> this.api.playback());
        assertEquals(SpotifyError.Kind.SIGNED_OUT, e.kind());
    }

    @Test
    void premiumRequired() {
        this.server.on("PUT /v1/me/player/play", 403, FakeSpotifyServer.error(403, "PREMIUM_REQUIRED"));
        SpotifyError e = assertThrows(SpotifyError.class, () -> this.api.play(null));
        assertEquals(SpotifyError.Kind.PREMIUM_REQUIRED, e.kind());
    }

    @Test
    void restrictedDevice() {
        this.server.on("PUT /v1/me/player/pause", 403, FakeSpotifyServer.error(403, "DEVICE_NOT_CONTROLLABLE"));
        SpotifyError e = assertThrows(SpotifyError.class, () -> this.api.pause());
        assertEquals(SpotifyError.Kind.RESTRICTED, e.kind());
    }

    @Test
    void userNotOnTheAppsList() {
        this.server.on("GET /v1/me", 403, "{\"error\":{\"status\":403,\"message\":\"User not registered in the Developer Dashboard\"}}");
        SpotifyError e = assertThrows(SpotifyError.class, () -> this.api.displayName());
        assertEquals(SpotifyError.Kind.BAD_APP, e.kind());
    }

    @Test
    void noActiveDevice() {
        this.server.on("POST /v1/me/player/next", 404, FakeSpotifyServer.error(404, "NO_ACTIVE_DEVICE"));
        SpotifyError e = assertThrows(SpotifyError.class, () -> this.api.next());
        assertEquals(SpotifyError.Kind.NO_DEVICE, e.kind());
    }

    @Test
    void burstLimitWaitsRetryAfterAndTriesAgain() throws Exception {
        this.server.on("GET /v1/me/player/devices",
                Reply.json(429, "").header("Retry-After", "2"),
                Reply.json(429, "").header("Retry-After", "1"),
                Reply.json(200, "{\"devices\":[{\"id\":\"d\",\"name\":\"Phone\",\"type\":\"Smartphone\",\"is_restricted\":true}]}"));
        var devices = this.api.devices();
        assertEquals(1, devices.size());
        assertTrue(devices.get(0).restricted());
        assertEquals(List.of(2000L, 1000L), this.slept);
    }

    @Test
    void burstLimitGivesUpAfterThreeRetries() {
        this.server.on("GET /v1/me/player/devices", Reply.json(429, "").header("Retry-After", "1"));
        SpotifyError e = assertThrows(SpotifyError.class, () -> this.api.devices());
        assertEquals(SpotifyError.Kind.BUSY, e.kind());
        assertEquals(4, this.server.requests("GET /v1/me/player/devices").size());
        assertEquals(3, this.slept.size());
    }

    @Test
    void quotaIsNeverRetried() {
        this.server.on("GET /v1/me/player", Reply.json(429, FakeSpotifyServer.error(429, "QUOTA_EXCEEDED")).header("Retry-After", "3600"));
        SpotifyError e = assertThrows(SpotifyError.class, () -> this.api.playback());
        assertEquals(SpotifyError.Kind.QUOTA, e.kind());
        assertEquals(3_600_000, e.retryAfterMs());
        assertEquals(1, this.server.requests("GET /v1/me/player").size());
        assertTrue(this.slept.isEmpty());
    }

    @Test
    void serverErrorAndNoConnectionAreOffline() {
        this.server.on("GET /v1/me/player", 503, "");
        assertEquals(SpotifyError.Kind.OFFLINE, assertThrows(SpotifyError.class, () -> this.api.playback()).kind());
        this.server.close();
        assertEquals(SpotifyError.Kind.OFFLINE, assertThrows(SpotifyError.class, () -> this.api.playback()).kind());
        assertEquals("refresh-1", this.vault.read(SpotifyTokens.target(CLIENT)), "tokens stay when offline");
    }

    @Test
    void commandsSendWhatSpotifyExpects() throws Exception {
        this.server.on("PUT /v1/me/player/play", Reply.json(204, ""));
        this.server.on("PUT /v1/me/player", Reply.json(204, ""));
        this.server.on("PUT /v1/me/player/seek", Reply.json(204, ""));
        this.server.on("PUT /v1/me/player/volume", Reply.json(204, ""));
        this.server.on("POST /v1/me/player/queue", Reply.json(204, ""));
        this.server.on("GET /v1/search", 200, "{\"tracks\":{\"items\":[],\"total\":0},\"albums\":{\"items\":[{\"id\":\"a\",\"uri\":\"spotify:album:a\","
                + "\"name\":\"Night Drive\",\"artists\":[{\"name\":\"Ada Moreno\"}],\"images\":[]}],\"total\":1}}");

        this.api.playContext("spotify:playlist:p1", "spotify:track:t2", "dev 2");
        FakeSpotifyServer.Request play = this.server.requests("PUT /v1/me/player/play").get(0);
        assertEquals("device_id=dev%202", play.query());
        assertEquals("application/json", play.contentType());
        assertEquals("{\"context_uri\":\"spotify:playlist:p1\",\"offset\":{\"uri\":\"spotify:track:t2\"}}", play.body());

        this.api.transfer("dev1", true);
        assertEquals("{\"device_ids\":[\"dev1\"],\"play\":true}", this.server.requests("PUT /v1/me/player").get(0).body());

        this.api.seek(-5);
        assertEquals("position_ms=0", this.server.requests("PUT /v1/me/player/seek").get(0).query());
        this.api.volume(150);
        assertEquals("volume_percent=100", this.server.requests("PUT /v1/me/player/volume").get(0).query());
        this.api.addToQueue("spotify:track:t9");
        assertEquals("uri=spotify%3Atrack%3At9", this.server.requests("POST /v1/me/player/queue").get(0).query());

        var result = this.api.search("night drive", 50);
        assertEquals("q=night%20drive&type=track,album&limit=10", this.server.requests("GET /v1/search").get(0).query());
        assertEquals("Night Drive", result.albums().items().get(0).name());
    }

    @Test
    void readsLibraryPages() throws Exception {
        this.server.on("GET /v1/me/tracks", 200, "{\"total\":214,\"items\":[{\"added_at\":\"x\",\"track\":{\"id\":\"t1\",\"uri\":\"spotify:track:t1\","
                + "\"name\":\"Low Tide Lights\",\"type\":\"track\",\"duration_ms\":221000,\"artists\":[{\"name\":\"Maren Vale\"}],\"album\":{\"images\":[]}}}]}");
        this.server.on("GET /v1/me/playlists", 200, "{\"total\":4,\"items\":[{\"id\":\"p1\",\"uri\":\"spotify:playlist:p1\",\"name\":\"Late Night Build\","
                + "\"items\":{\"total\":31},\"images\":[]}]}");
        this.server.on("GET /v1/me/library/contains", 200, "[true,false]");
        var liked = this.api.likedSongs(0, 20);
        assertEquals(214, liked.total());
        assertEquals("Low Tide Lights", liked.items().get(0).name());
        var lists = this.api.playlists(0, 20);
        assertEquals(31, lists.items().get(0).tracks());
        assertEquals(List.of(true, false), this.api.inLibrary(List.of("spotify:track:a", "spotify:track:b")));
    }
}
