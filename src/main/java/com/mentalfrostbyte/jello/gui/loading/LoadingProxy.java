package com.mentalfrostbyte.jello.gui.loading;

import com.mentalfrostbyte.jello.gui.impl.jello.settings.ProxyEditScreen;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.network.proxy.ProxyEntry;
import com.mentalfrostbyte.jello.network.proxy.ProxyException;
import com.mentalfrostbyte.jello.network.proxy.ProxyFailure;
import com.mentalfrostbyte.jello.network.proxy.ProxyRoute;
import com.mentalfrostbyte.jello.network.proxy.ProxyRoutes;
import net.minecraft.client.gui.screens.Screen;
import org.jetbrains.annotations.Nullable;

/**
 * What b5-proxy's boards 05 and 06 put on L1 and L6: the proxy a join goes through, and why a join through it failed.
 *
 * <p>The two reads below take b5-proxy's read-only API ({@link ProxyRoutes#viaLabel()}, {@link ProxyRoutes#lastFailure()}
 * and {@link ProxyRoutes#lastFailedRoute()}); L6's Edit proxy button opens b5-proxy's sheet
 * ({@link ProxyRoutes#lastFailedEntry()}, {@link ProxyEditScreen#openOver}). {@link #sample} is the capture runner's
 * stand-in (dev only) and wins while it is set.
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
        return s != null ? s.proxy() : ProxyRoutes.viaLabel();
    }

    /** Why the last join failed at its proxy, or null when it did not. */
    static @Nullable Failure failure() {
        Failure s = sample;
        if (s != null) {
            return s;
        }
        ProxyException e = ProxyRoutes.lastFailure();
        if (e == null) {
            return null;
        }
        // the failed join's route names the proxy's kind, address and who chose it
        ProxyRoute route = ProxyRoutes.lastFailedRoute();
        String kind = route != null ? route.entry().type().label() : "";
        String address = route != null ? route.entry().address() : "";
        String chosenBy = route == null ? "" : switch (route.source()) {
            case SERVER -> JelloText.t("proxy.chosen.server", "server's choice");
            case ACCOUNT -> JelloText.t("proxy.chosen.account", "account's proxy");
            case TRANSFER -> JelloText.t("proxy.chosen.transfer", "kept from the last server");
        };
        ProxyFailure f = e.failure();
        boolean wrongLogin = f == ProxyFailure.AUTH_FAILED || f == ProxyFailure.AUTH_REQUIRED || f == ProxyFailure.NO_PASSWORD;
        return new Failure(e.proxyName(), kind, address, chosenBy, e.title(), e.detail(), f.needsAFix(), wrongLogin);
    }

    /** The failed join's proxy as it is saved now, for L6's Edit proxy button; null without one, or with the sample. */
    static @Nullable ProxyEntry editable() {
        return sample != null ? null : ProxyRoutes.lastFailedEntry();
    }

    /** Edit proxy: b5-proxy's sheet over {@code back} (L6), which comes back when the sheet closes. */
    static void edit(Screen back) {
        ProxyEntry entry = editable();
        if (entry != null) {
            ProxyEditScreen.openOver(back, entry);
        }
    }
}
