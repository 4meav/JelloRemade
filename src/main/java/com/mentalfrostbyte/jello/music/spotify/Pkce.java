package com.mentalfrostbyte.jello.music.spotify;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Authorization Code with PKCE (RFC 7636), which Spotify asks desktop apps to use: no client secret ships with Jello.
 * The verifier is 64 characters from {@link SecureRandom}, sent as an S256 challenge; {@code state} guards the
 * loopback redirect against a forged answer.
 */
public final class Pkce {
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Base64.Encoder URL = Base64.getUrlEncoder().withoutPadding();

    private Pkce() {
    }

    /** A fresh code verifier: 48 random bytes, base64url without padding, so 64 characters of [A-Za-z0-9-_]. */
    public static String verifier() {
        byte[] bytes = new byte[48];
        RANDOM.nextBytes(bytes);
        return URL.encodeToString(bytes);
    }

    /** The S256 challenge: base64url(SHA-256(verifier)) without padding. */
    public static String challenge(String verifier) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII));
            return URL.encodeToString(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is missing", e);
        }
    }

    /** A random {@code state} value (128 bits). */
    public static String state() {
        byte[] bytes = new byte[16];
        RANDOM.nextBytes(bytes);
        return URL.encodeToString(bytes);
    }
}
