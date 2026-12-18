package com.mentalfrostbyte.jello.network.proxy;

import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jetbrains.annotations.Nullable;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NoRouteToHostException;
import java.net.Proxy;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;

/**
 * The Test button: connects to the proxy and runs its handshake, contacting nothing but the proxy. Blocking; run it off
 * the render thread.
 *
 * <ul>
 *   <li>SOCKS5 stops right after the login, so the proxy connects nowhere.</li>
 *   <li>SOCKS4 and HTTP have no login-only step: they ask for {@code 127.0.0.1:443}, the proxy's own machine. Any
 *   proper answer counts (the proxy refusing that address too), as long as the login and the protocol are right.</li>
 * </ul>
 * The socket is made with {@link Proxy#NO_PROXY} so Java's own proxy settings never send it elsewhere.
 */
public final class ProxyTester {
    static final int CONNECT_TIMEOUT_MS = 5_000;
    static final int READ_TIMEOUT_MS = (int) ProxyTunnelHandler.HANDSHAKE_TIMEOUT_MS;
    /** Where SOCKS4 and HTTP probes ask to go: the proxy's own machine. */
    static final InetSocketAddress PROBE_TARGET = new InetSocketAddress(InetAddress.getLoopbackAddress(), 443);

    private ProxyTester() {
    }

    /**
     * Tests {@code entry}.
     *
     * @param password the login's password, or null when the vault has none (a proxy with a login then fails
     *                 {@link ProxyFailure#NO_PASSWORD} without being contacted)
     */
    public static ProxyEntry.TestResult test(ProxyEntry entry, @Nullable String password) {
        long at = System.currentTimeMillis();
        if (entry.hasLogin() && entry.type().hasPassword() && password == null) {
            return failed(at, new ProxyException(ProxyFailure.NO_PASSWORD, entry,
                    JelloText.t("proxy.detail.noPassword", "type it again in Jello Settings → Proxies")));
        }
        InetSocketAddress proxy;
        try {
            proxy = new InetSocketAddress(InetAddress.getByName(entry.host()), entry.port());
        } catch (UnknownHostException e) {
            return failed(at, new ProxyException(ProxyFailure.PROXY_UNKNOWN_HOST, entry.label(), entry.type(),
                    JelloText.t("proxy.detail.unknownProxyHost", "{0} isn't a known address", entry.host()), e));
        }
        boolean probeOnly = entry.type() == ProxyType.SOCKS5;
        ProxyHandshake handshake = ProxyHandshake.of(entry, password, ProxyHandshake.Target.of(PROBE_TARGET), probeOnly);
        long start = System.nanoTime();
        try (Socket socket = new Socket(Proxy.NO_PROXY)) {
            try {
                socket.connect(proxy, CONNECT_TIMEOUT_MS);
            } catch (IOException e) {
                return failed(at, connectFailed(entry, e));
            }
            socket.setSoTimeout(READ_TIMEOUT_MS);
            socket.setTcpNoDelay(true);
            run(entry, handshake, socket);
            return new ProxyEntry.TestResult(at, (System.nanoTime() - start) / 1_000_000L, null, null, null);
        } catch (ProxyException e) {
            if (!probeOnly && answeredProperly(e.failure())) {
                return new ProxyEntry.TestResult(at, (System.nanoTime() - start) / 1_000_000L, null, null, null);
            }
            return failed(at, e);
        } catch (IOException e) {
            return failed(at, new ProxyException(ProxyFailure.CLOSED, entry.label(), entry.type(), String.valueOf(e.getMessage()), e));
        }
    }

    /** Runs the handshake on a connected socket until it's done; throws the proxy's reason when it fails. */
    static void run(ProxyEntry entry, ProxyHandshake handshake, Socket socket) throws IOException {
        OutputStream out = socket.getOutputStream();
        InputStream in = socket.getInputStream();
        out.write(handshake.start());
        out.flush();
        byte[] buf = new byte[ProxyHandshake.HttpConnect.MAX_HEAD + 512];
        int len = 0;
        while (true) {
            int n;
            try {
                n = in.read(buf, len, buf.length - len);
            } catch (SocketTimeoutException e) {
                throw new ProxyException(ProxyFailure.TIMEOUT, entry,
                        JelloText.t("proxy.detail.silent", "it took the connection but said nothing for {0} s", READ_TIMEOUT_MS / 1000));
            }
            if (n < 0) {
                throw new ProxyException(ProxyFailure.CLOSED, entry,
                        JelloText.t("proxy.detail.closed", "it closed the connection during the handshake"));
            }
            len += n;
            int off = 0;
            while (off < len) {
                ProxyHandshake.Step step = handshake.read(buf, off, len - off);
                if (step instanceof ProxyHandshake.NeedMore) {
                    break;
                }
                if (step instanceof ProxyHandshake.Reply reply) {
                    out.write(reply.bytes());
                    out.flush();
                    off += reply.consumed();
                } else if (step instanceof ProxyHandshake.Done) {
                    return;
                }
            }
            System.arraycopy(buf, off, buf, 0, len - off);
            len -= off;
            if (len == buf.length) {
                throw new ProxyException(ProxyFailure.PROTOCOL, entry, JelloText.t("proxy.detail.otherReply", "it answered something else"));
            }
        }
    }

    /** For a SOCKS4 or HTTP probe: the proxy understood and took the login, it just didn't connect to the probe. */
    static boolean answeredProperly(ProxyFailure failure) {
        return switch (failure) {
            case TARGET_UNREACHABLE, TARGET_REFUSED, NOT_ALLOWED, GENERAL -> true;
            default -> false;
        };
    }

    static ProxyException connectFailed(ProxyEntry entry, IOException e) {
        String where = entry.address();
        if (e instanceof SocketTimeoutException) {
            return new ProxyException(ProxyFailure.PROXY_UNREACHABLE, entry.label(), entry.type(),
                    JelloText.t("proxy.detail.noAnswer", "no answer from {0}", where), e);
        }
        if (e instanceof NoRouteToHostException) {
            return new ProxyException(ProxyFailure.PROXY_UNREACHABLE, entry.label(), entry.type(),
                    JelloText.t("proxy.detail.noRoute", "no route to {0}", where), e);
        }
        if (e instanceof ConnectException) {
            return new ProxyException(ProxyFailure.PROXY_REFUSED, entry.label(), entry.type(),
                    JelloText.t("proxy.detail.refused", "{0} refused the connection", where), e);
        }
        if (e instanceof EOFException) {
            return new ProxyException(ProxyFailure.CLOSED, entry,
                    JelloText.t("proxy.detail.closed", "it closed the connection during the handshake"));
        }
        return new ProxyException(ProxyFailure.PROXY_UNREACHABLE, entry.label(), entry.type(), where + ": " + e.getMessage(), e);
    }

    private static ProxyEntry.TestResult failed(long at, ProxyException e) {
        return new ProxyEntry.TestResult(at, -1L, null, e.failure(), e.detail());
    }
}
