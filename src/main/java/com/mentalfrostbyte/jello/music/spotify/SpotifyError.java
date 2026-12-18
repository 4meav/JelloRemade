package com.mentalfrostbyte.jello.music.spotify;

/**
 * A Spotify call that failed, sorted into what Jello does about it. Messages never carry tokens, song names or ids:
 * only the kind, the HTTP status and Spotify's own short reason.
 */
public final class SpotifyError extends Exception {
    public enum Kind {
        /** 401 after a refresh, or the refresh token was refused ({@code invalid_grant}): sign in again. */
        SIGNED_OUT,
        /** 403 {@code PREMIUM_REQUIRED}: playback control needs Premium; reading still works. */
        PREMIUM_REQUIRED,
        /** 403 for a device Spotify won't let apps control ({@code is_restricted}, DEVICE_NOT_CONTROLLABLE ...). */
        RESTRICTED,
        /** 404 {@code NO_ACTIVE_DEVICE}. */
        NO_DEVICE,
        /** 429 without {@code QUOTA_EXCEEDED}, still there after the retries. */
        BUSY,
        /** 429 {@code QUOTA_EXCEEDED}: the app's quota is used up; never retried on its own. */
        QUOTA,
        /** 5xx or no connection. Tokens stay. */
        OFFLINE,
        /** The command can't be done now (NO_NEXT_TRACK, ALREADY_PAUSED ...), or another 4xx. */
        REFUSED,
        /** The Client ID was refused ({@code invalid_client}) or the redirect URI doesn't match. */
        BAD_APP
    }

    private final Kind kind;
    private final int status;
    private final String reason;
    private final long retryAfterMs;

    public SpotifyError(Kind kind, int status, String reason, long retryAfterMs) {
        super(kind + (status > 0 ? " (HTTP " + status + ")" : "") + (reason == null || reason.isEmpty() ? "" : ": " + reason));
        this.kind = kind;
        this.status = status;
        this.reason = reason == null ? "" : reason;
        this.retryAfterMs = retryAfterMs;
    }

    public SpotifyError(Kind kind, String reason) {
        this(kind, 0, reason, 0);
    }

    public Kind kind() {
        return this.kind;
    }

    public int status() {
        return this.status;
    }

    /** Spotify's own short text ({@code reason} or {@code error_description}), for the "Spotify said" line. */
    public String reason() {
        return this.reason;
    }

    /** From {@code Retry-After}, for {@link Kind#BUSY} and {@link Kind#QUOTA}; 0 when not given. */
    public long retryAfterMs() {
        return this.retryAfterMs;
    }
}
