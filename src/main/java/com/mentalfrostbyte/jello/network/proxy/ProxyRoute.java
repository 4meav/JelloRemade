package com.mentalfrostbyte.jello.network.proxy;

import org.jetbrains.annotations.Nullable;

/**
 * The proxy one connection goes through, picked once when it starts ({@link ProxyRoutes}).
 *
 * @param entry    the proxy, or a placeholder when {@code failure} is set
 * @param password the login's password from the vault ("" without a login); kept out of {@link #toString()}
 * @param source   who picked it
 * @param failure  set when the route can't be used (the proxy was deleted, its password is gone): the connection fails
 *                 with it instead of going direct
 */
public record ProxyRoute(ProxyEntry entry, String password, Source source, @Nullable ProxyException failure) {
    /** Who picked the proxy: the server entry, the account, or a server transfer that keeps the last join's proxy. */
    public enum Source { SERVER, ACCOUNT, TRANSFER }

    public ProxyRoute {
        password = password == null ? "" : password;
    }

    /** The proxy's name for "via …" lines. */
    public String label() {
        return this.entry.label();
    }

    /** True when the proxy looks up server names (SOCKS4a/5 with Proxy DNS on; HTTP CONNECT always does). */
    public boolean remoteDns() {
        return this.entry.type() == ProxyType.HTTP || this.entry.remoteDns();
    }

    public ProxyRoute as(Source source) {
        return new ProxyRoute(this.entry, this.password, source, this.failure);
    }

    @Override
    public String toString() {
        return "ProxyRoute[" + this.entry.label() + " " + this.entry.type() + " " + this.entry.address() + ", " + this.source
                + (this.failure != null ? ", " + this.failure.failure() : "") + "]";
    }
}
