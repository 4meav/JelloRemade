package com.mentalfrostbyte.jello.gui.loading;

import org.jetbrains.annotations.Nullable;

/**
 * What b5-proxy's boards 05 and 06 put on L1 and L6: the proxy a join goes through, and why a join through it failed.
 *
 * <p>b5-proxy's read-only API ({@code ProxyRoutes.viaLabel()}, {@code ProxyRoutes.lastFailure()}) is not on main yet;
 * until it is, there is no proxy and the screens look as they do for a direct join. The two reads below are the only
 * place that changes when it lands. {@link #sample} is the capture runner's stand-in (dev only).
 */
public final class LoadingProxy {
    /**
     * A join that failed because of its proxy. {@code kind} ("SOCKS5"), {@code address} ("127.0.0.1:1080") and
     * {@code chosenBy} ("server's choice") may be empty when they are not known.
     */
    public record Failure(String proxy, String kind, String address, String chosenBy, String title, String detail,
                          boolean needsAFix, boolean wrongLogin) {
    }

    /** Set by the capture runner's {@code loading-proxy} command (dev only); null in play. */
    public static volatile @Nullable Failure sample;

    private LoadingProxy() {
    }

    /** The proxy's name for the join in progress, or null for a direct join. */
    static @Nullable String via() {
        Failure s = sample;
        return s != null ? s.proxy() : null;
    }

    /** Why the last join failed at its proxy, or null when it did not. */
    static @Nullable Failure failure() {
        return sample;
    }
}
