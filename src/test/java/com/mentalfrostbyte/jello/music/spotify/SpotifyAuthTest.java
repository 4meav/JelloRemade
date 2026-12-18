package com.mentalfrostbyte.jello.music.spotify;

import com.mentalfrostbyte.jello.music.spotify.vault.MemoryVault;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** PKCE sign-in and refresh against the local stand-in: no secret, rotation, invalid_grant, offline. */
class SpotifyAuthTest {
    private static final String CLIENT = "4f9c2a8d0b6e41c3a5d7f1e2b9c07e21";

    private FakeSpotifyServer server;
    private final AtomicLong clock = new AtomicLong(1_000_000);
    private SpotifyAuth auth;
    private MemoryVault vault;

    @BeforeEach
    void setUp() throws Exception {
        this.server = new FakeSpotifyServer();
        this.auth = new SpotifyAuth(this.server.endpoints(), HttpSpotifyWebApi.newHttpClient(), this.clock::get);
        this.vault = new MemoryVault();
    }

    @AfterEach
    void tearDown() {
        this.server.close();
    }

    @Test
    void authorizeUrlAsksForS256AndTheMinimumScopes() {
        String url = this.auth.authorizeUrl(CLIENT, "http://127.0.0.1:43821/callback", "chal", "st");
        Map<String, String> q = LoopbackReceiver.query(URI.create(url).getRawQuery());
        assertTrue(url.startsWith(this.server.base() + "/authorize?"));
        assertEquals("code", q.get("response_type"));
        assertEquals(CLIENT, q.get("client_id"));
        assertEquals("S256", q.get("code_challenge_method"));
        assertEquals("chal", q.get("code_challenge"));
        assertEquals("st", q.get("state"));
        assertEquals("http://127.0.0.1:43821/callback", q.get("redirect_uri"));
        assertEquals(String.join(" ", SpotifyEndpoints.SCOPES), q.get("scope"));
        assertFalse(q.get("scope").contains("user-read-email"));
        assertFalse(q.get("scope").contains("user-read-private"));
    }

    @Test
    void exchangeSendsVerifierAndNoSecret() throws Exception {
        this.server.on("POST /api/token", 200, FakeSpotifyServer.token("a1", "r1"));
        SpotifyAuth.Tokens t = this.auth.exchange(CLIENT, "the-code", "http://127.0.0.1:5555/callback", "verifier-xyz");
        assertEquals("a1", t.access());
        assertEquals("r1", t.refresh());
        assertEquals(this.clock.get() + 3_600_000, t.expiresAt());
        FakeSpotifyServer.Request r = this.server.requests("POST /api/token").get(0);
        Map<String, String> form = LoopbackReceiver.query(r.body());
        assertEquals("authorization_code", form.get("grant_type"));
        assertEquals("the-code", form.get("code"));
        assertEquals("verifier-xyz", form.get("code_verifier"));
        assertEquals(CLIENT, form.get("client_id"));
        assertEquals("http://127.0.0.1:5555/callback", form.get("redirect_uri"));
        assertFalse(form.containsKey("client_secret"));
        assertNull(r.authorization(), "no Basic auth either: PKCE has no secret");
        assertFalse(t.toString().contains("a1"), "tokens never show up in logs");
    }

    @Test
    void wrongRedirectAndUnknownClientAreBadApp() {
        this.server.on("POST /api/token", 400, "{\"error\":\"invalid_grant\",\"error_description\":\"Invalid redirect URI\"}");
        SpotifyError e = assertThrows(SpotifyError.class, () -> this.auth.exchange(CLIENT, "c", "http://127.0.0.1:1/callback", "v"));
        assertEquals(SpotifyError.Kind.BAD_APP, e.kind());
        assertEquals("invalid_grant: Invalid redirect URI", e.reason());
        this.server.on("POST /api/token", 400, "{\"error\":\"invalid_client\",\"error_description\":\"Invalid client\"}");
        e = assertThrows(SpotifyError.class, () -> this.auth.exchange(CLIENT, "c", "http://127.0.0.1:1/callback", "v"));
        assertEquals(SpotifyError.Kind.BAD_APP, e.kind());
    }

    @Test
    void rotatedRefreshTokenIsSavedBeforeUse() throws Exception {
        this.vault.write(SpotifyTokens.target(CLIENT), "r-old");
        this.server.on("POST /api/token", 200, FakeSpotifyServer.token("a-new", "r-new"));
        SpotifyTokens tokens = new SpotifyTokens(CLIENT, this.vault, this.auth, this.clock::get);
        assertEquals("a-new", tokens.get());
        assertEquals("r-new", this.vault.read(SpotifyTokens.target(CLIENT)));
        Map<String, String> form = LoopbackReceiver.query(this.server.requests("POST /api/token").get(0).body());
        assertEquals("refresh_token", form.get("grant_type"));
        assertEquals("r-old", form.get("refresh_token"));
        // cached for the hour, minus five minutes
        this.clock.addAndGet(54 * 60_000);
        assertEquals("a-new", tokens.get());
        assertEquals(1, this.server.requests("POST /api/token").size());
        this.clock.addAndGet(2 * 60_000);
        tokens.get();
        assertEquals(2, this.server.requests("POST /api/token").size());
    }

    @Test
    void refreshWithoutANewTokenKeepsTheOld() throws Exception {
        this.vault.write(SpotifyTokens.target(CLIENT), "r-old");
        this.server.on("POST /api/token", 200, FakeSpotifyServer.token("a-new", null));
        new SpotifyTokens(CLIENT, this.vault, this.auth, this.clock::get).get();
        assertEquals("r-old", this.vault.read(SpotifyTokens.target(CLIENT)));
    }

    @Test
    void invalidGrantSignsOutAndForgets() {
        this.vault.write(SpotifyTokens.target(CLIENT), "r-old");
        this.server.on("POST /api/token", 400, "{\"error\":\"invalid_grant\",\"error_description\":\"Refresh token revoked\"}");
        SpotifyTokens tokens = new SpotifyTokens(CLIENT, this.vault, this.auth, this.clock::get);
        SpotifyError e = assertThrows(SpotifyError.class, tokens::get);
        assertEquals(SpotifyError.Kind.SIGNED_OUT, e.kind());
        assertNull(this.vault.read(SpotifyTokens.target(CLIENT)));
        assertFalse(tokens.signedIn());
    }

    @Test
    void serverTroubleKeepsTheSignIn() {
        this.vault.write(SpotifyTokens.target(CLIENT), "r-old");
        this.server.on("POST /api/token", 503, "");
        SpotifyTokens tokens = new SpotifyTokens(CLIENT, this.vault, this.auth, this.clock::get);
        assertEquals(SpotifyError.Kind.OFFLINE, assertThrows(SpotifyError.class, tokens::get).kind());
        this.server.on("POST /api/token", FakeSpotifyServer.Reply.json(429, "").header("Retry-After", "5"));
        assertEquals(SpotifyError.Kind.BUSY, assertThrows(SpotifyError.class, tokens::get).kind());
        assertEquals("r-old", this.vault.read(SpotifyTokens.target(CLIENT)));
        assertTrue(tokens.signedIn());
    }
}
