package com.mentalfrostbyte.jello.music.spotify;

import com.mentalfrostbyte.jello.music.spotify.vault.TokenVault;

import java.util.function.LongSupplier;

/**
 * The sign-in for one Client ID. The refresh token lives in the {@link TokenVault} (target
 * {@code Jello/spotify/<clientId>}); the access token only in memory. Access tokens last an hour: a fresh one is
 * fetched five minutes before that, or at once after a 401. A refresh token Spotify rotates is saved before the new
 * access token is used; {@code invalid_grant} removes the sign-in. Network errors, 429 and 5xx keep it.
 *
 * <p>Not thread-safe by design: only the "Jello Spotify" thread calls it.
 */
public final class SpotifyTokens implements HttpSpotifyWebApi.AccessTokens {
    static final long EARLY_MS = 5 * 60 * 1000L;

    private final String clientId;
    private final TokenVault vault;
    private final SpotifyAuth auth;
    private final LongSupplier clock;
    private String access;
    private long expiresAt;
    /** Kept in memory too, so a vault that refuses a write (or the memory vault) still works this launch. */
    private String refresh;

    public SpotifyTokens(String clientId, TokenVault vault, SpotifyAuth auth, LongSupplier clock) {
        this.clientId = clientId;
        this.vault = vault;
        this.auth = auth;
        this.clock = clock;
    }

    public static String target(String clientId) {
        return "Jello/spotify/" + clientId;
    }

    public String clientId() {
        return this.clientId;
    }

    /** True when there is a sign-in to use (in memory or in the vault). */
    public boolean signedIn() {
        return this.refreshToken() != null;
    }

    private String refreshToken() {
        if (this.refresh == null) {
            this.refresh = this.vault.read(target(this.clientId));
        }
        return this.refresh;
    }

    /** Keeps a fresh sign-in from the browser. */
    public void accept(SpotifyAuth.Tokens tokens) {
        if (tokens.refresh() != null) {
            this.refresh = tokens.refresh();
            this.vault.write(target(this.clientId), tokens.refresh());
        }
        this.access = tokens.access();
        this.expiresAt = tokens.expiresAt();
    }

    @Override
    public String get() throws SpotifyError {
        if (this.access != null && this.clock.getAsLong() < this.expiresAt - EARLY_MS) {
            return this.access;
        }
        String r = this.refreshToken();
        if (r == null) {
            throw new SpotifyError(SpotifyError.Kind.SIGNED_OUT, "no sign-in");
        }
        SpotifyAuth.Tokens tokens;
        try {
            tokens = this.auth.refresh(this.clientId, r);
        } catch (SpotifyError e) {
            if (e.kind() == SpotifyError.Kind.SIGNED_OUT || e.kind() == SpotifyError.Kind.BAD_APP) {
                this.forget();
            }
            throw e;
        }
        if (tokens.refresh() != null && !tokens.refresh().equals(r)) {
            this.refresh = tokens.refresh();
            this.vault.write(target(this.clientId), tokens.refresh()); // before the new access token is used
        }
        this.access = tokens.access();
        this.expiresAt = tokens.expiresAt();
        return this.access;
    }

    @Override
    public void expired() {
        this.access = null;
    }

    /** Removes the sign-in from memory and the vault (Disconnect, or Spotify refused it). */
    public void forget() {
        this.access = null;
        this.refresh = null;
        this.expiresAt = 0;
        this.vault.delete(target(this.clientId));
    }
}
