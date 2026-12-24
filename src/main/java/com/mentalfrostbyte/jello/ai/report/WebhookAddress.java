package com.mentalfrostbyte.jello.ai.report;

import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A Discord webhook's address: {@code https://discord.com/api/webhooks/<number>/<token>} (or discordapp.com, or with a
 * version, {@code /api/v10/webhooks/}). Whoever has it can post there, so it is kept like a key: only ever in the
 * {@link com.mentalfrostbyte.jello.util.vault.TokenVault}, never in a log, an error or on screen in full.
 */
final class WebhookAddress {
    /** Its place in the vault. */
    static final String TARGET = "Jello/ai-report/discord";

    private static final Pattern PATH = Pattern.compile("/api/(?:v\\d{1,2}/)?webhooks/(\\d{15,22})/([A-Za-z0-9_-]{30,120})/?");

    private final String id;
    private final String token;

    private WebhookAddress(String id, String token) {
        this.id = id;
        this.token = token;
    }

    /** The address in what was pasted, or null when it isn't one of a Discord webhook. */
    static @Nullable WebhookAddress of(@Nullable String pasted) {
        if (pasted == null || pasted.length() > 400) {
            return null;
        }
        URI uri;
        try {
            uri = new URI(pasted.strip());
        } catch (URISyntaxException e) {
            return null;
        }
        String host = uri.getHost();
        if (!"https".equalsIgnoreCase(uri.getScheme()) || host == null
                || !host.equalsIgnoreCase("discord.com") && !host.equalsIgnoreCase("discordapp.com")
                || uri.getRawUserInfo() != null || uri.getPort() != -1 || uri.getRawQuery() != null || uri.getRawFragment() != null) {
            return null;
        }
        Matcher m = PATH.matcher(uri.getRawPath() == null ? "" : uri.getRawPath());
        return m.matches() ? new WebhookAddress(m.group(1), m.group(2)) : null;
    }

    /** Built from its checked parts, so nothing else that was pasted gets into a request. */
    URI uri() {
        return URI.create("https://discord.com/api/webhooks/" + this.id + "/" + this.token + "?wait=true");
    }

    /** The address as the vault keeps it. */
    String secret() {
        return "https://discord.com/api/webhooks/" + this.id + "/" + this.token;
    }

    /** What the settings show: "discord.com/api/webhooks/…7e21". */
    String masked() {
        return "discord.com/api/webhooks/…" + this.token.substring(this.token.length() - 4);
    }

    /** Never the address: this ends up in logs. */
    @Override
    public String toString() {
        return "Discord webhook";
    }
}
