package com.mentalfrostbyte.jello.network.proxy;

import com.mentalfrostbyte.jello.i18n.JelloText;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelPromise;
import io.netty.channel.ConnectTimeoutException;
import org.jetbrains.annotations.Nullable;

import java.net.ConnectException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NoRouteToHostException;
import java.net.UnknownHostException;
import java.util.function.Function;

/**
 * Dials a proxy in place of the game server. {@code mixin.proxy.ConnectionProxyMixin} sends every
 * {@code Connection.connect} here; only a call that {@link ProxyRoutes#with} marked with a route goes through a proxy.
 *
 * <ol>
 *   <li>The proxy's own name is looked up (that's the proxy, not the game server).</li>
 *   <li>Minecraft's bootstrap connects to the proxy; {@link #wrapInitializer} puts a {@link ProxyTunnelHandler} first
 *   in the pipeline after Minecraft's own initializer (and anything mixed into it) has run.</li>
 *   <li>The caller gets a future that succeeds when the tunnel is open and fails with the proxy's reason otherwise. There
 *   is no path that dials the game server itself.</li>
 * </ol>
 */
public final class ProxyConnector {
    /** The tunnel handler for the {@code Bootstrap.handler} call running on this thread, set only inside {@link #connect}. */
    private static final ThreadLocal<ProxyTunnelHandler> PENDING_HANDLER = new ThreadLocal<>();

    private ProxyConnector() {
    }

    /**
     * Connects to {@code target} through {@code route}.
     *
     * @param dial Minecraft's own connect (its bootstrap), called with the proxy's address instead of the server's
     * @throws ProxyException when the route is broken (a deleted proxy, a missing password) or the proxy's name is unknown
     */
    public static ChannelFuture connect(ProxyRoute route, InetSocketAddress target, Function<InetSocketAddress, ChannelFuture> dial) {
        return connect(route, target, dial, ProxyTunnelHandler.HANDSHAKE_TIMEOUT_MS);
    }

    /** As {@link #connect(ProxyRoute, InetSocketAddress, Function)} with another handshake timeout (tests). */
    static ChannelFuture connect(ProxyRoute route, InetSocketAddress target, Function<InetSocketAddress, ChannelFuture> dial, long timeoutMs) {
        if (route.failure() != null) {
            throw route.failure();
        }
        ProxyEntry entry = route.entry();
        InetSocketAddress proxyAddress;
        try {
            proxyAddress = new InetSocketAddress(InetAddress.getByName(entry.host()), entry.port());
        } catch (UnknownHostException e) {
            throw new ProxyException(ProxyFailure.PROXY_UNKNOWN_HOST, entry.label(), entry.type(),
                    JelloText.t("proxy.detail.unknownProxyHost", "{0} isn't a known address", entry.host()), e);
        }
        ProxyTunnelHandler handler = new ProxyTunnelHandler(entry, ProxyHandshake.of(entry, route.password(), ProxyHandshake.Target.of(target), false), timeoutMs);
        ChannelFuture tcp;
        PENDING_HANDLER.set(handler);
        try {
            tcp = dial.apply(proxyAddress);
        } finally {
            PENDING_HANDLER.remove();
        }
        Channel channel = tcp.channel();
        ChannelPromise tunnel = channel.newPromise();
        handler.bind(tunnel);
        tcp.addListener((ChannelFutureListener) f -> {
            if (!f.isSuccess()) {
                tunnel.tryFailure(connectFailed(entry, f.cause()));
            }
        });
        tunnel.addListener((ChannelFutureListener) f -> {
            if (f.isCancelled()) {
                channel.close();
            }
        });
        return tunnel;
    }

    /**
     * Minecraft's channel initializer, wrapped so the tunnel handler goes first once the original has built the
     * pipeline. Without a pending route (an ordinary connection) the original comes back unchanged.
     */
    public static ChannelHandler wrapInitializer(ChannelHandler original) {
        ProxyTunnelHandler handler = PENDING_HANDLER.get();
        if (handler == null) {
            return original;
        }
        return new ChannelInitializer<>() {
            @Override
            protected void initChannel(Channel channel) {
                channel.pipeline().addLast(original);
                channel.pipeline().addFirst(ProxyTunnelHandler.NAME, handler);
            }
        };
    }

    /** The reason for a TCP connect to the proxy that failed. */
    static ProxyException connectFailed(ProxyEntry entry, @Nullable Throwable cause) {
        String where = entry.address();
        if (cause instanceof ConnectTimeoutException) {
            return new ProxyException(ProxyFailure.PROXY_UNREACHABLE, entry.label(), entry.type(),
                    JelloText.t("proxy.detail.noAnswer", "no answer from {0}", where), cause);
        }
        if (cause instanceof NoRouteToHostException) {
            return new ProxyException(ProxyFailure.PROXY_UNREACHABLE, entry.label(), entry.type(),
                    JelloText.t("proxy.detail.noRoute", "no route to {0}", where), cause);
        }
        if (cause instanceof ConnectException) {
            return new ProxyException(ProxyFailure.PROXY_REFUSED, entry.label(), entry.type(),
                    JelloText.t("proxy.detail.refused", "{0} refused the connection", where), cause);
        }
        return new ProxyException(ProxyFailure.PROXY_UNREACHABLE, entry.label(), entry.type(),
                cause == null ? where : where + ": " + cause.getMessage(), cause);
    }
}
