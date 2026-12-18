package com.mentalfrostbyte.jello.network.proxy;

import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jetbrains.annotations.Nullable;

/**
 * A connection through a proxy that did not start. Its message is what the "Failed to connect" screen shows: Minecraft's
 * connect thread puts {@code getMessage()} on the screen as the reason. It never carries a {@code cause}, because that
 * thread shows the cause's message instead of ours when there is one; the original error is kept in {@link #origin()}
 * for the log.
 */
public final class ProxyException extends RuntimeException {
    private final ProxyFailure failure;
    private final String proxyName;
    private final @Nullable ProxyType type;
    private final String detail;
    private final transient @Nullable Throwable origin;

    public ProxyException(ProxyFailure failure, String proxyName, @Nullable ProxyType type, String detail, @Nullable Throwable origin) {
        super(null, null, false, false);
        this.failure = failure;
        this.proxyName = proxyName == null ? "" : proxyName;
        this.type = type;
        this.detail = detail == null ? "" : detail;
        this.origin = origin;
    }

    public ProxyException(ProxyFailure failure, ProxyEntry entry, String detail) {
        this(failure, entry.label(), entry.type(), detail, null);
    }

    public ProxyFailure failure() {
        return this.failure;
    }

    public String proxyName() {
        return this.proxyName;
    }

    /** The short reason, e.g. "Wrong username or password". */
    public String title() {
        return this.failure.title(this.type);
    }

    /** What happened, e.g. "127.0.0.1:1080 refused the connection"; may be empty. */
    public String detail() {
        return this.detail;
    }

    public @Nullable Throwable origin() {
        return this.origin;
    }

    /** The server list's line for a ping that failed here, e.g. "Proxy: wrong username or password". */
    public String pingLabel() {
        return this.failure.pingLabel(this.type);
    }

    /** The proxy failure {@code error} is or was caused by, or null when it has nothing to do with a proxy. */
    public static @Nullable ProxyException in(@Nullable Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof ProxyException proxy) {
                return proxy;
            }
        }
        return null;
    }

    /** "Wrong username or password · the proxy said no to the login", or just the title. */
    public String summary() {
        return this.detail.isEmpty() ? this.title() : this.title() + " · " + this.detail;
    }

    /**
     * Three lines for the Disconnected screen: which proxy, the reason, and that no direct connection was tried.
     */
    @Override
    public String getMessage() {
        return JelloText.t("proxy.fail.screen.head", "Couldn't connect through the proxy \"{0}\".", this.proxyName) + "\n"
                + this.summary() + "\n"
                + JelloText.t("proxy.fail.screen.noDirect", "Jello did not try a direct connection.");
    }
}
