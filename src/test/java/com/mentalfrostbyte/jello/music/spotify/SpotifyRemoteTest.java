package com.mentalfrostbyte.jello.music.spotify;

import com.mentalfrostbyte.jello.music.spotify.FakeSpotifyServer.Reply;
import com.mentalfrostbyte.jello.music.spotify.vault.MemoryVault;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The remote's states, polling and sign-in against the local stand-in. */
class SpotifyRemoteTest {
    private static final String CLIENT = "4f9c2a8d0b6e41c3a5d7f1e2b9c07e21";

    private FakeSpotifyServer server;
    private final AtomicLong clock = new AtomicLong(10_000_000);
    private final AtomicBoolean enabled = new AtomicBoolean(true);
    private final List<SpotifyRemote.Notice> notices = new CopyOnWriteArrayList<>();
    private MemoryVault vault;
    private SpotifyRemote remote;

    @BeforeEach
    void setUp() throws Exception {
        this.server = new FakeSpotifyServer();
        this.server.on("POST /api/token", 200, FakeSpotifyServer.token("access", null));
        this.server.on("GET /v1/me/player", 200, FakeSpotifyServer.playback(true, "Low Tide Lights"));
        this.server.on("GET /v1/me/library/contains", 200, "[true]");
        this.vault = new MemoryVault();
    }

    private SpotifyRemote remote(boolean signedIn) {
        SpotifyConfig config = SpotifyConfig.inMemory();
        config.setClientId(CLIENT);
        if (signedIn) {
            this.vault.write(SpotifyTokens.target(CLIENT), "refresh");
        }
        this.remote = new SpotifyRemote(config, this.vault, this.server.endpoints(), HttpSpotifyWebApi.newHttpClient(), this.clock::get,
                this.enabled::get);
        this.remote.setListener((n, t, s) -> this.notices.add(n));
        return this.remote;
    }

    @AfterEach
    void tearDown() {
        if (this.remote != null) {
            this.remote.shutdown();
        }
        this.server.close();
    }

    @Test
    void pollsOnlyWhileSomethingShowsSpotify() {
        SpotifyRemote r = this.remote(true);
        assertEquals(SpotifyRemote.State.READY, r.state());
        r.tick();
        assertTrue(this.server.requests("GET /v1/me/player").isEmpty(), "nothing shows Spotify: no calls");

        r.seen(SpotifyRemote.Surface.HUD);
        r.tick();
        assertEquals(1, this.server.requests("GET /v1/me/player").size());
        assertEquals("Low Tide Lights", r.playback().track().name());
        assertEquals(List.of(SpotifyRemote.Notice.NOW_PLAYING), this.notices);

        this.clock.addAndGet(1000);
        r.seen(SpotifyRemote.Surface.HUD);
        r.tick();
        assertEquals(1, this.server.requests("GET /v1/me/player").size(), "HUD: every 4 s");
        this.clock.addAndGet(3100);
        r.seen(SpotifyRemote.Surface.HUD);
        r.tick();
        assertEquals(2, this.server.requests("GET /v1/me/player").size());
        assertEquals(1, this.notices.size(), "same song: no second toast");

        // the open screen polls every second and asks about the like once per song
        this.clock.addAndGet(1000);
        r.seen(SpotifyRemote.Surface.FULL);
        r.tick();
        assertEquals(3, this.server.requests("GET /v1/me/player").size());
        assertEquals(Boolean.TRUE, r.liked());
        this.clock.addAndGet(1000);
        r.seen(SpotifyRemote.Surface.FULL);
        r.tick();
        assertEquals(1, this.server.requests("GET /v1/me/library/contains").size());
    }

    @Test
    void switchOffMeansNoCallsAtAll() throws Exception {
        SpotifyRemote r = this.remote(true);
        this.enabled.set(false);
        r.seen(SpotifyRemote.Surface.FULL);
        r.tick();
        r.setPlaying(false);
        r.refreshDevices();
        r.drain();
        assertTrue(this.server.requests().isEmpty());
    }

    @Test
    void premiumRequiredMakesItViewOnly() throws Exception {
        SpotifyRemote r = this.remote(true);
        r.seen(SpotifyRemote.Surface.FULL);
        r.tick();
        this.server.on("PUT /v1/me/player/pause", 403, FakeSpotifyServer.error(403, "PREMIUM_REQUIRED"));
        r.setPlaying(false);
        r.drain();
        assertTrue(r.viewOnly());
        assertFalse(r.canControl());
        assertTrue(this.notices.contains(SpotifyRemote.Notice.PREMIUM));
        r.next();
        r.drain();
        assertTrue(this.server.requests("POST /v1/me/player/next").isEmpty(), "no controls in view-only");
        // reading goes on
        this.clock.addAndGet(5000);
        r.seen(SpotifyRemote.Surface.FULL);
        r.tick();
        assertTrue(r.playback().hasTrack());
    }

    @Test
    void noDeviceAndQuota() throws Exception {
        SpotifyRemote r = this.remote(true);
        this.server.on("POST /v1/me/player/next", 404, FakeSpotifyServer.error(404, "NO_ACTIVE_DEVICE"));
        r.next();
        r.drain();
        assertEquals(SpotifyRemote.State.NO_DEVICE, r.state());
        assertTrue(this.notices.contains(SpotifyRemote.Notice.NO_DEVICE));

        this.server.on("GET /v1/me/player", Reply.json(429, FakeSpotifyServer.error(429, "QUOTA_EXCEEDED")).header("Retry-After", "120"));
        this.clock.addAndGet(5000);
        r.seen(SpotifyRemote.Surface.HUD);
        r.tick();
        assertEquals(SpotifyRemote.State.QUOTA, r.state());
        assertTrue(r.stale());
        assertEquals(this.clock.get() + 120_000, r.until());
        int calls = this.server.requests().size();
        this.clock.addAndGet(60_000);
        r.seen(SpotifyRemote.Surface.HUD);
        r.tick();
        assertEquals(calls, this.server.requests().size(), "no calls until the quota wait is over");
        this.server.on("GET /v1/me/player", 200, FakeSpotifyServer.playback(false, "Back"));
        this.clock.addAndGet(61_000);
        r.seen(SpotifyRemote.Surface.HUD);
        r.tick();
        assertEquals(SpotifyRemote.State.READY, r.state());
        assertEquals("Back", r.playback().track().name());
    }

    @Test
    void offlineBacksOffAndKeepsTheSignIn() {
        SpotifyRemote r = this.remote(true);
        this.server.on("GET /v1/me/player", 502, "");
        r.seen(SpotifyRemote.Surface.FULL);
        r.tick();
        assertEquals(SpotifyRemote.State.OFFLINE, r.state());
        this.clock.addAndGet(1500);
        r.seen(SpotifyRemote.Surface.FULL);
        r.tick();
        assertEquals(1, this.server.requests("GET /v1/me/player").size(), "waits 2 s after the first failure");
        this.clock.addAndGet(600);
        r.seen(SpotifyRemote.Surface.FULL);
        r.tick();
        assertEquals(2, this.server.requests("GET /v1/me/player").size());
        assertEquals("refresh", this.vault.read(SpotifyTokens.target(CLIENT)));
    }

    @Test
    void revokedSignInSignsOutOnce() {
        SpotifyRemote r = this.remote(true);
        this.server.on("POST /api/token", 400, "{\"error\":\"invalid_grant\",\"error_description\":\"Refresh token revoked\"}");
        r.seen(SpotifyRemote.Surface.HUD);
        r.tick();
        assertEquals(SpotifyRemote.State.SIGNED_OUT, r.state());
        assertNull(this.vault.read(SpotifyTokens.target(CLIENT)));
        assertEquals(List.of(SpotifyRemote.Notice.SIGNED_OUT), this.notices);
        r.tick();
        assertEquals(1, this.server.requests("POST /api/token").size(), "signed out: no more calls");
    }

    @Test
    void disconnectForgetsEverythingAtOnce() throws Exception {
        SpotifyRemote r = this.remote(true);
        r.config().setAccount("Juno");
        r.seen(SpotifyRemote.Surface.HUD);
        r.tick();
        assertTrue(r.playback().hasTrack());
        r.disconnect();
        assertFalse(r.playback().hasTrack());
        assertEquals(SpotifyRemote.State.SIGNED_OUT, r.state());
        r.drain();
        assertNull(this.vault.read(SpotifyTokens.target(CLIENT)));
        assertEquals("", r.account());
        assertEquals(CLIENT, r.clientId(), "the Client ID stays for a quick reconnect");
    }

    @Test
    void signsInThroughTheBrowserRedirect() throws Exception {
        SpotifyRemote r = this.remote(false);
        assertEquals(SpotifyRemote.State.SIGNED_OUT, r.state());
        this.server.on("POST /api/token", 200, FakeSpotifyServer.token("a1", "r1"));
        this.server.on("GET /v1/me", 200, "{\"display_name\":\"Juno\",\"id\":\"juno\"}");
        this.server.on("GET /v1/me/player/devices", 200, "{\"devices\":[{\"id\":\"d1\",\"name\":\"This PC\",\"type\":\"Computer\"},"
                + "{\"id\":\"d2\",\"name\":\"Phone\",\"type\":\"Smartphone\"}]}");
        HttpClient browser = HttpClient.newHttpClient();
        r.setOpener(url -> {
            // the "browser": agree on Spotify's page, which sends it back to Jello's loopback address
            Map<String, String> q = LoopbackReceiver.query(URI.create(url).getRawQuery());
            assertEquals("S256", q.get("code_challenge_method"));
            String back = q.get("redirect_uri") + "?code=granted&state=" + q.get("state");
            browser.sendAsync(HttpRequest.newBuilder(URI.create(back)).build(), HttpResponse.BodyHandlers.ofString());
        });
        SpotifyRemote.SignIn s = r.beginSignIn(CLIENT);
        for (int i = 0; i < 100 && s.step() == SpotifyRemote.SignIn.Step.WAITING; i++) {
            Thread.sleep(50);
        }
        assertEquals(SpotifyRemote.SignIn.Step.CONNECTED, s.step());
        assertEquals(SpotifyRemote.State.READY, r.state());
        assertEquals("Juno", r.account());
        assertEquals(2, r.devices().size());
        assertEquals("r1", this.vault.read(SpotifyTokens.target(CLIENT)));
        Map<String, String> form = LoopbackReceiver.query(this.server.requests("POST /api/token").get(0).body());
        assertEquals("granted", form.get("code"));
        assertEquals(s.redirectUri(), form.get("redirect_uri"));
    }

    @Test
    void signInFailsWhenTheAccountIsNotOnTheAppsList() throws Exception {
        SpotifyRemote r = this.remote(false);
        this.server.on("POST /api/token", 200, FakeSpotifyServer.token("a1", "r1"));
        this.server.on("GET /v1/me", 403, "{\"error\":{\"status\":403,\"message\":\"User not registered in the Developer Dashboard\"}}");
        HttpClient browser = HttpClient.newHttpClient();
        r.setOpener(url -> {
            Map<String, String> q = LoopbackReceiver.query(URI.create(url).getRawQuery());
            browser.sendAsync(HttpRequest.newBuilder(URI.create(q.get("redirect_uri") + "?code=c&state=" + q.get("state"))).build(),
                    HttpResponse.BodyHandlers.ofString());
        });
        SpotifyRemote.SignIn s = r.beginSignIn(CLIENT);
        for (int i = 0; i < 100 && s.step() == SpotifyRemote.SignIn.Step.WAITING; i++) {
            Thread.sleep(50);
        }
        assertEquals(SpotifyRemote.SignIn.Step.FAILED, s.step());
        assertEquals(SpotifyRemote.SignIn.Failure.NOT_ON_LIST, s.failure());
        assertNull(this.vault.read(SpotifyTokens.target(CLIENT)));
        assertEquals(SpotifyRemote.State.SIGNED_OUT, r.state());
    }

    @Test
    void cancelledSignInLeavesNothing() throws Exception {
        SpotifyRemote r = this.remote(false);
        SpotifyRemote.SignIn s = r.beginSignIn(CLIENT);
        s.cancel();
        Thread.sleep(300);
        r.drain();
        assertEquals(SpotifyRemote.State.SIGNED_OUT, r.state());
        assertTrue(this.server.requests("POST /api/token").isEmpty());
    }
}
