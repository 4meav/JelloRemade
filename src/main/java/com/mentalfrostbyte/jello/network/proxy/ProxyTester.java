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
 * The Test button: connects to the proxy and runs its handshake, then reads the exit IP through it. It contacts the proxy
 * and, through the proxy, {@code api.ipify.org}; never a game server. Blocking; run it off the render thread.
 *
 * <ul>
 *   <li>The latency is the probe's: SOCKS5 stops right after the login, so the proxy connects nowhere. SOCKS4 and HTTP have
 *   no login-only step: they ask for {@code 127.0.0.1:443}, the proxy's own machine. Any proper answer counts (the proxy
 *   refusing that address too), as long as the login and the protocol are right.</li>
 *   <li>The exit IP: a second connection asks the proxy for {@code api.ipify.org:443} by name (so this PC looks nothing up),
 *   then HTTPS over the tunnel, checked like any HTTPS. When that fails the proxy still works; the result says the exit
 *   IP is unknown and why.</li>
 * </ul>
 * Sockets are made with {@link Proxy#NO_PROXY} so Java's own proxy settings never send them elsewhere.
 */
public final class ProxyTester {
    static final int CONNECT_TIMEOUT_MS = 5_000;
    static final int READ_TIMEOUT_MS = (int) ProxyTunnelHandler.HANDSHAKE_TIMEOUT_MS;
    /** Where SOCKS4 and HTTP probes ask to go: the proxy's own machine. */
    static final InetSocketAddress PROBE_TARGET = new InetSocketAddress(InetAddress.getLoopbackAddress(), 443);

    /** Where Test reads the exit IP, through the proxy. */
    record ExitIpService(String host, int port, boolean tls) {
        static final ExitIpService IPIFY = new ExitIpService("api.ipify.org", 443, true);
    }

    /** The exit-IP service; null turns the lookup off. Tests point it at loopback without TLS. */
    static volatile @Nullable ExitIpService exitIpService = ExitIpService.IPIFY;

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
            proxy = proxyAddress(entry);
        } catch (ProxyException e) {
            return failed(at, e);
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
        } catch (ProxyException e) {
            if (probeOnly || !answeredProperly(e.failure())) {
                return failed(at, e);
            }
        } catch (IOException e) {
            return failed(at, new ProxyException(ProxyFailure.CLOSED, entry.label(), entry.type(), String.valueOf(e.getMessage()), e));
        }
        long latency = (System.nanoTime() - start) / 1_000_000L;
        ExitIpService service = exitIpService;
        if (service == null) {
            return new ProxyEntry.TestResult(at, latency, null, null, JelloText.t("proxy.test.lookupOff", "lookup off"));
        }
        try {
            return new ProxyEntry.TestResult(at, latency, exitIp(entry, password, proxy, service), null, null);
        } catch (ProxyException e) {
            return new ProxyEntry.TestResult(at, latency, null, null, e.title() + ": " + e.detail());
        } catch (IOException e) {
            return new ProxyEntry.TestResult(at, latency, null, null,
                    JelloText.t("proxy.test.exitIpFailed", "{0} gave no address through it", service.host()));
        }
    }

    /**
     * Asks {@code service} for this connection's public address, through the proxy. The proxy gets the service's name, never
     * an address looked up here.
     *
     * @return the address, as the service wrote it
     * @throws ProxyException the proxy wouldn't connect there
     * @throws IOException    the service didn't answer with an address
     */
    static String exitIp(ProxyEntry entry, @Nullable String password, InetSocketAddress proxy, ExitIpService service) throws IOException {
        ProxyHttp.Response reply = ProxyHttp.exchange(entry, password, proxy, service.host(), service.port(), service.tls(),
                "GET", "/", java.util.List.of("User-Agent: Jello", "Accept: text/plain"), null);
        return parseExitIp(reply);
    }

    /** The address in an exit-IP service's answer: status 200 and a body that is only an IP address. */
    static String parseExitIp(ProxyHttp.Response reply) throws IOException {
        if (reply.status() != 200) {
            throw new IOException("status " + reply.status());
        }
        String body = reply.text().trim();
        if (ProxyHandshake.Target.literal(body) == null) {
            throw new IOException("the answer isn't an address");
        }
        return body;
    }

    /** The proxy's own address; its name is looked up here, since this PC has to reach it. */
    static InetSocketAddress proxyAddress(ProxyEntry entry) throws ProxyException {
        try {
            return new InetSocketAddress(InetAddress.getByName(entry.host()), entry.port());
        } catch (UnknownHostException e) {
            throw new ProxyException(ProxyFailure.PROXY_UNKNOWN_HOST, entry.label(), entry.type(),
                    JelloText.t("proxy.detail.unknownProxyHost", "{0} isn't a known address", entry.host()), e);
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
