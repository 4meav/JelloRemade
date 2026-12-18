package com.mentalfrostbyte.jello.network.proxy;

import com.mentalfrostbyte.jello.i18n.JelloText;

/**
 * Why a connection through a proxy did not start. Each has a short title (Test results, the failure screen's reason)
 * and a detail line that names what happened. None of them ever leads to a direct connection.
 */
public enum ProxyFailure {
    /** The proxy's host refused the TCP connection. */
    PROXY_REFUSED("proxy.fail.refused", "Can't reach the proxy"),
    /** No route to the proxy, or no answer to the TCP connection. */
    PROXY_UNREACHABLE("proxy.fail.unreachable", "Can't reach the proxy"),
    /** The proxy's own host name doesn't resolve. */
    PROXY_UNKNOWN_HOST("proxy.fail.unknownHost", "Can't reach the proxy"),
    /** The proxy took the connection but said nothing for the handshake timeout. */
    TIMEOUT("proxy.fail.timeout", "The proxy didn't answer"),
    /** The proxy closed the connection during the handshake. */
    CLOSED("proxy.fail.closed", "The proxy hung up"),
    /** The proxy wants a login and none is set. */
    AUTH_REQUIRED("proxy.fail.authRequired", "The proxy needs a username and password"),
    /** The proxy turned the login down. */
    AUTH_FAILED("proxy.fail.authFailed", "Wrong username or password"),
    /** The proxy has a login but its password isn't in this PC's vault. */
    NO_PASSWORD("proxy.fail.noPassword", "The password isn't on this PC"),
    /** The proxy couldn't reach the game server. */
    TARGET_UNREACHABLE("proxy.fail.targetUnreachable", "The proxy couldn't reach the server"),
    /** The game server refused the proxy's connection. */
    TARGET_REFUSED("proxy.fail.targetRefused", "The server refused the proxy"),
    /** The proxy's rules don't allow this server. */
    NOT_ALLOWED("proxy.fail.notAllowed", "The proxy doesn't allow this server"),
    /** The proxy can't connect to this kind of address (an IPv6 address on SOCKS4, say). */
    ADDRESS_UNSUPPORTED("proxy.fail.addressUnsupported", "The proxy can't use this address"),
    /** The other end isn't the kind of proxy it is set up as. */
    PROTOCOL("proxy.fail.protocol", "That isn't a {0} proxy"),
    /** The proxy reported a failure of its own. */
    GENERAL("proxy.fail.general", "The proxy failed"),
    /** The server or account names a proxy that no longer exists. */
    MISSING("proxy.fail.missing", "That proxy was deleted");

    private final String key;
    private final String english;

    ProxyFailure(String key, String english) {
        this.key = key;
        this.english = english;
    }

    /** The short title, e.g. "Wrong username or password" or "That isn't a SOCKS5 proxy". */
    public String title(ProxyType type) {
        return JelloText.t(this.key, this.english, type == null ? "" : type.label());
    }

    /**
     * The server list's line when a ping failed here (I3): "Proxy: " and the reason in a few words, so the card says it
     * was the proxy and not the server.
     */
    public String pingLabel(ProxyType type) {
        String english = switch (this) {
            case PROXY_REFUSED, PROXY_UNREACHABLE, PROXY_UNKNOWN_HOST -> "can't reach it";
            case TIMEOUT -> "no answer";
            case CLOSED -> "hung up";
            case AUTH_REQUIRED -> "needs a username and password";
            case AUTH_FAILED -> "wrong username or password";
            case NO_PASSWORD -> "password isn't on this PC";
            case TARGET_UNREACHABLE -> "can't reach the server";
            case TARGET_REFUSED -> "the server refused it";
            case NOT_ALLOWED -> "doesn't allow this server";
            case ADDRESS_UNSUPPORTED -> "can't use this address";
            case PROTOCOL -> "not a {0} proxy";
            case GENERAL -> "failed";
            case MISSING -> "deleted";
        };
        return JelloText.t("proxy.ping.label", "Proxy: {0}",
                JelloText.t(this.key + ".ping", english, type == null ? "" : type.label()));
    }

    /** True when trying again can't help until the player changes something (a login, the proxy's type). */
    public boolean needsAFix() {
        return switch (this) {
            case AUTH_REQUIRED, AUTH_FAILED, NO_PASSWORD, PROTOCOL, MISSING, ADDRESS_UNSUPPORTED, NOT_ALLOWED -> true;
            default -> false;
        };
    }
}
