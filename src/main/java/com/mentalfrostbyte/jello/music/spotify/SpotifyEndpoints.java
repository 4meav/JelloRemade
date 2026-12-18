package com.mentalfrostbyte.jello.music.spotify;

import java.util.List;

/**
 * Where Jello talks to Spotify, the redirect it registers, and the scopes it asks for.
 *
 * <p>The two base URLs can be pointed elsewhere with {@code -Djello.spotify.api} / {@code JELLO_SPOTIFY_API} and
 * {@code -Djello.spotify.accounts} / {@code JELLO_SPOTIFY_ACCOUNTS}, so tests and screenshot captures use a local
 * stand-in and never reach Spotify.
 */
public record SpotifyEndpoints(String api, String accounts) {
    public static final String API = "https://api.spotify.com/v1";
    public static final String ACCOUNTS = "https://accounts.spotify.com";

    /** The port the setup sheet tells players to register; any free port works too (Spotify allows any loopback port). */
    public static final int PREFERRED_PORT = 43821;
    public static final String CALLBACK_PATH = "/callback";

    /** The redirect URI players copy into their app's settings. */
    public static final String REDIRECT_URI = "http://127.0.0.1:" + PREFERRED_PORT + CALLBACK_PATH;

    /** The developer dashboard, where players make their own app. */
    public static final String DASHBOARD = "https://developer.spotify.com/dashboard";
    /** Where a player can remove Jello's access on Spotify's side. */
    public static final String MANAGE_APPS = "https://www.spotify.com/account/apps/";

    /** The least Jello needs (plan section 4.8). No email, profile details, follows or playlist editing. */
    public static final List<String> SCOPES = List.of(
            "user-read-playback-state",
            "user-modify-playback-state",
            "user-read-currently-playing",
            "user-read-recently-played",
            "playlist-read-private",
            "playlist-read-collaborative",
            "user-library-read",
            "user-library-modify");

    public SpotifyEndpoints {
        api = trim(api);
        accounts = trim(accounts);
    }

    /** Spotify's own, unless the overrides say otherwise. */
    public static SpotifyEndpoints standard() {
        return new SpotifyEndpoints(pick("jello.spotify.api", "JELLO_SPOTIFY_API", API),
                pick("jello.spotify.accounts", "JELLO_SPOTIFY_ACCOUNTS", ACCOUNTS));
    }

    /** True when either base URL is not Spotify's own (a test or capture stand-in). */
    public boolean standIn() {
        return !API.equals(this.api) || !ACCOUNTS.equals(this.accounts);
    }

    private static String pick(String property, String env, String fallback) {
        String value = System.getProperty(property);
        if (value == null || value.isBlank()) {
            value = System.getenv(env);
        }
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private static String trim(String url) {
        String u = url == null ? "" : url.trim();
        while (u.endsWith("/")) {
            u = u.substring(0, u.length() - 1);
        }
        return u;
    }
}
