package com.mentalfrostbyte.jello.music.spotify;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.StringJoiner;
import java.util.function.LongSupplier;

/**
 * Spotify's accounts service: the sign-in page's address, and trading a code or a refresh token for tokens. PKCE
 * only: requests carry the Client ID and the code verifier, never a client secret (Developer Terms Annex II.A.3).
 */
public final class SpotifyAuth {
    /** What the token endpoint gives back. {@code refresh} is null when Spotify kept the old one. */
    public record Tokens(String access, String refresh, long expiresAt) {
        @Override
        public String toString() {
            return "Tokens[expiresAt=" + this.expiresAt + "]"; // never the tokens themselves
        }
    }

    private final SpotifyEndpoints endpoints;
    private final HttpClient http;
    private final LongSupplier clock;

    public SpotifyAuth(SpotifyEndpoints endpoints, HttpClient http, LongSupplier clock) {
        this.endpoints = endpoints;
        this.http = http;
        this.clock = clock;
    }

    /** The page the browser opens: Spotify's "Agree" page for the player's own app. */
    public String authorizeUrl(String clientId, String redirectUri, String challenge, String state) {
        Map<String, String> q = new LinkedHashMap<>();
        q.put("response_type", "code");
        q.put("client_id", clientId);
        q.put("scope", String.join(" ", SpotifyEndpoints.SCOPES));
        q.put("redirect_uri", redirectUri);
        q.put("code_challenge_method", "S256");
        q.put("code_challenge", challenge);
        q.put("state", state);
        return this.endpoints.accounts() + "/authorize?" + form(q);
    }

    /** Trades the code from the redirect for tokens. */
    public Tokens exchange(String clientId, String code, String redirectUri, String verifier) throws SpotifyError {
        Map<String, String> f = new LinkedHashMap<>();
        f.put("grant_type", "authorization_code");
        f.put("code", code);
        f.put("redirect_uri", redirectUri);
        f.put("client_id", clientId);
        f.put("code_verifier", verifier);
        return this.post(f, false);
    }

    /**
     * A new access token. When the answer has a new refresh token the old one stops working, so the caller must save it
     * before using the access token. {@code invalid_grant} (revoked, or past its 180 days) is {@link SpotifyError.Kind#SIGNED_OUT}.
     */
    public Tokens refresh(String clientId, String refreshToken) throws SpotifyError {
        Map<String, String> f = new LinkedHashMap<>();
        f.put("grant_type", "refresh_token");
        f.put("refresh_token", refreshToken);
        f.put("client_id", clientId);
        return this.post(f, true);
    }

    private Tokens post(Map<String, String> fields, boolean refreshing) throws SpotifyError {
        HttpRequest request = HttpRequest.newBuilder(URI.create(this.endpoints.accounts() + "/api/token"))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form(fields)))
                .build();
        HttpResponse<String> response;
        try {
            response = this.http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new SpotifyError(SpotifyError.Kind.OFFLINE, 0, e.getClass().getSimpleName(), 0);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SpotifyError(SpotifyError.Kind.OFFLINE, 0, "interrupted", 0);
        }
        int status = response.statusCode();
        String body = response.body();
        if (status == 200) {
            var o = SpotifyJson.object(body);
            String access = SpotifyJson.str(o, "access_token");
            if (access.isEmpty()) {
                throw new SpotifyError(SpotifyError.Kind.OFFLINE, status, "no access token in the answer", 0);
            }
            String refresh = SpotifyJson.str(o, "refresh_token");
            long expiresIn = SpotifyJson.num(o, "expires_in");
            return new Tokens(access, refresh.isEmpty() ? null : refresh, this.clock.getAsLong() + (expiresIn > 0 ? expiresIn : 3600) * 1000L);
        }
        if (status == 429) {
            throw new SpotifyError(SpotifyError.Kind.BUSY, status, "", HttpSpotifyWebApi.retryAfter(response));
        }
        if (status >= 500) {
            throw new SpotifyError(SpotifyError.Kind.OFFLINE, status, "", 0);
        }
        String error = SpotifyJson.tokenError(body);
        String description = SpotifyJson.tokenErrorDescription(body);
        String said = description.isEmpty() ? error : (error.isEmpty() ? description : error + ": " + description);
        if ("invalid_client".equals(error) || description.toLowerCase(java.util.Locale.ROOT).contains("redirect")) {
            throw new SpotifyError(SpotifyError.Kind.BAD_APP, status, said, 0);
        }
        if ("invalid_grant".equals(error) && refreshing) {
            throw new SpotifyError(SpotifyError.Kind.SIGNED_OUT, status, said, 0);
        }
        throw new SpotifyError(refreshing ? SpotifyError.Kind.SIGNED_OUT : SpotifyError.Kind.REFUSED, status, said, 0);
    }

    static String form(Map<String, String> fields) {
        StringJoiner j = new StringJoiner("&");
        for (Map.Entry<String, String> e : fields.entrySet()) {
            j.add(enc(e.getKey()) + "=" + enc(e.getValue()));
        }
        return j.toString();
    }

    static String enc(String s) {
        return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
