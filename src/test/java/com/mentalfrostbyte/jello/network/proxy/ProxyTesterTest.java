package com.mentalfrostbyte.jello.network.proxy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The Test button, against fake proxies on 127.0.0.1. The exit-IP lookup is off unless a test points it at a fake service on
 * this machine, so nothing here reaches api.ipify.org.
 */
class ProxyTesterTest {

    @BeforeEach
    void lookupOff() {
        ProxyTester.exitIpService = null;
    }

    @AfterEach
    void lookupBack() {
        ProxyTester.exitIpService = ProxyTester.ExitIpService.IPIFY;
    }

    @Test
    void socks5StopsAfterTheLogin() throws Exception {
        try (FakeProxy proxy = new FakeProxy(FakeProxy.Mode.SOCKS5).login("player", "s3cret")) {
            ProxyEntry.TestResult r = ProxyTester.test(proxy.entry(ProxyType.SOCKS5, "player", true), "s3cret");
            assertTrue(r.ok(), String.valueOf(r.detail()));
            assertTrue(r.latencyMs() >= 0);
            assertNull(r.exitIp(), "the lookup is off");
            assertEquals("lookup off", r.detail());
            Thread.sleep(100);
            assertEquals(0, proxy.requests.get(), "it never asked the proxy to connect anywhere");
            assertEquals(0, proxy.relayed.get());
        }
    }

    @Test
    void socks5WrongPassword() throws Exception {
        try (FakeProxy proxy = new FakeProxy(FakeProxy.Mode.SOCKS5).login("player", "s3cret")) {
            ProxyEntry.TestResult r = ProxyTester.test(proxy.entry(ProxyType.SOCKS5, "player", true), "nope");
            assertFalse(r.ok());
            assertEquals(ProxyFailure.AUTH_FAILED, r.failure());
            assertEquals(-1L, r.latencyMs());
        }
    }

    @Test
    void httpProbeCountsAProperAnswer() throws Exception {
        try (FakeProxy proxy = new FakeProxy(FakeProxy.Mode.HTTP).login("player", "s3cret").refuseWith(503)) {
            ProxyEntry.TestResult r = ProxyTester.test(proxy.entry(ProxyType.HTTP, "player", true), "s3cret");
            assertTrue(r.ok(), "a 503 for the probe still shows the proxy works and took the login");
            assertEquals("127.0.0.1", proxy.requestedHost, "the probe asks for the proxy's own machine");
            assertEquals(0, proxy.relayed.get());
        }
    }

    @Test
    void httpWrongPassword() throws Exception {
        try (FakeProxy proxy = new FakeProxy(FakeProxy.Mode.HTTP).login("player", "s3cret")) {
            ProxyEntry.TestResult r = ProxyTester.test(proxy.entry(ProxyType.HTTP, "player", true), "nope");
            assertEquals(ProxyFailure.AUTH_FAILED, r.failure());
        }
    }

    @Test
    void socks4ProbeCountsARejection() throws Exception {
        try (FakeProxy proxy = new FakeProxy(FakeProxy.Mode.SOCKS4).refuseWith(91)) {
            assertTrue(ProxyTester.test(proxy.entry(ProxyType.SOCKS4, "", true), null).ok());
        }
    }

    @Test
    void notAProxy() throws Exception {
        try (FakeProxy proxy = new FakeProxy(FakeProxy.Mode.NOT_A_PROXY)) {
            assertEquals(ProxyFailure.PROTOCOL, ProxyTester.test(proxy.entry(ProxyType.SOCKS5, "", true), null).failure());
            assertEquals(ProxyFailure.PROTOCOL, ProxyTester.test(proxy.entry(ProxyType.HTTP, "", true), null).failure());
        }
    }

    @Test
    void refused() throws Exception {
        int closedPort;
        try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            closedPort = s.getLocalPort();
        }
        ProxyEntry entry = new ProxyEntry("x", "Dead", ProxyType.SOCKS5, "127.0.0.1", closedPort, "", true, null);
        ProxyEntry.TestResult r = ProxyTester.test(entry, null);
        assertEquals(ProxyFailure.PROXY_REFUSED, r.failure());
        assertEquals("127.0.0.1:" + closedPort + " refused the connection", r.detail());
    }

    @Test
    void aLoginWithoutItsPasswordIsNotSent() throws Exception {
        try (FakeProxy proxy = new FakeProxy(FakeProxy.Mode.SOCKS5).login("player", "s3cret")) {
            ProxyEntry.TestResult r = ProxyTester.test(proxy.entry(ProxyType.SOCKS5, "player", true), null);
            assertEquals(ProxyFailure.NO_PASSWORD, r.failure());
            Thread.sleep(50);
            assertEquals(0, proxy.accepted.get(), "the proxy wasn't contacted");
        }
    }

    @Test
    void socks5ReadsTheExitIpThroughTheProxyByName() throws Exception {
        try (FakeProxy proxy = new FakeProxy(FakeProxy.Mode.SOCKS5).login("player", "s3cret");
             FakeIpService service = new FakeIpService("HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\n\r\n203.0.113.24")) {
            ProxyTester.exitIpService = new ProxyTester.ExitIpService("localhost", service.port(), false);
            ProxyEntry.TestResult r = ProxyTester.test(proxy.entry(ProxyType.SOCKS5, "player", true), "s3cret");
            assertTrue(r.ok(), String.valueOf(r.detail()));
            assertEquals("203.0.113.24", r.exitIp());
            assertNull(r.detail());
            assertEquals("localhost", proxy.requestedHost, "the proxy gets the service's name, not an address looked up here");
            assertEquals(3, proxy.requestedType);
            assertEquals(1, proxy.requests.get(), "one connect: the lookup's, never a game server");
            assertTrue(service.request.startsWith("GET / HTTP/1.0\r\n"), service.request);
            assertTrue(service.request.contains("\r\nHost: localhost\r\n"), service.request);
        }
    }

    @Test
    void httpReadsTheExitIp() throws Exception {
        try (FakeProxy proxy = new FakeProxy(FakeProxy.Mode.HTTP).login("player", "s3cret");
             FakeIpService service = new FakeIpService("HTTP/1.0 200 OK\r\n\r\n2001:db8::24\n")) {
            ProxyTester.exitIpService = new ProxyTester.ExitIpService("localhost", service.port(), false);
            ProxyEntry.TestResult r = ProxyTester.test(proxy.entry(ProxyType.HTTP, "player", true), "s3cret");
            assertTrue(r.ok());
            assertEquals("2001:db8::24", r.exitIp());
            assertEquals("localhost", proxy.requestedHost);
        }
    }

    @Test
    void theProxyStillWorksWhenTheLookupIsRefused() throws Exception {
        try (FakeProxy proxy = new FakeProxy(FakeProxy.Mode.SOCKS5).refuseWith(2)) {
            ProxyTester.exitIpService = new ProxyTester.ExitIpService("localhost", 9, false);
            ProxyEntry.TestResult r = ProxyTester.test(proxy.entry(ProxyType.SOCKS5, "", true), null);
            assertTrue(r.ok(), "the probe passed");
            assertTrue(r.latencyMs() >= 0);
            assertNull(r.exitIp());
            assertTrue(r.detail() != null && r.detail().startsWith("The proxy doesn't allow this server"), r.detail());
        }
    }

    @Test
    void aStrangeAnswerLeavesTheExitIpUnknown() throws Exception {
        try (FakeProxy proxy = new FakeProxy(FakeProxy.Mode.SOCKS5);
             FakeIpService service = new FakeIpService("HTTP/1.1 200 OK\r\n\r\n<html>hello</html>")) {
            ProxyTester.exitIpService = new ProxyTester.ExitIpService("localhost", service.port(), false);
            ProxyEntry.TestResult r = ProxyTester.test(proxy.entry(ProxyType.SOCKS5, "", true), null);
            assertTrue(r.ok());
            assertNull(r.exitIp());
            assertEquals("localhost gave no address through it", r.detail());
        }
    }

    @Test
    void parseExitIp() throws Exception {
        assertEquals("203.0.113.24", ProxyTester.parseExitIp(bytes("HTTP/1.1 200 OK\r\nA: b\r\n\r\n 203.0.113.24 \r\n")));
        assertThrows(IOException.class, () -> ProxyTester.parseExitIp(bytes("HTTP/1.1 404 Not Found\r\n\r\n203.0.113.24")));
        assertThrows(IOException.class, () -> ProxyTester.parseExitIp(bytes("HTTP/1.1 200 OK\r\n\r\nexample.com")));
        assertThrows(IOException.class, () -> ProxyTester.parseExitIp(bytes("203.0.113.24")));
        assertThrows(IOException.class, () -> ProxyTester.parseExitIp(bytes("")));
    }

    private static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.ISO_8859_1);
    }

    /** One-shot plain-HTTP stand-in for the exit-IP service, on 127.0.0.1. */
    private static final class FakeIpService implements AutoCloseable {
        private final ServerSocket server = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());
        final AtomicInteger served = new AtomicInteger();
        volatile String request = "";

        FakeIpService(String reply) throws IOException {
            Thread t = new Thread(() -> {
                try (Socket client = this.server.accept()) {
                    InputStream in = client.getInputStream();
                    StringBuilder head = new StringBuilder();
                    int c;
                    while ((c = in.read()) >= 0) {
                        head.append((char) c);
                        if (head.toString().endsWith("\r\n\r\n")) {
                            break;
                        }
                    }
                    this.request = head.toString();
                    client.getOutputStream().write(reply.getBytes(StandardCharsets.ISO_8859_1));
                    this.served.incrementAndGet();
                } catch (IOException ignored) {
                    // closed by the test
                }
            }, "fake-ip-service");
            t.setDaemon(true);
            t.start();
        }

        int port() {
            return this.server.getLocalPort();
        }

        @Override
        public void close() throws IOException {
            this.server.close();
        }
    }
}
