package com.mentalfrostbyte.jello.network.proxy;

import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.ServerSocket;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Test button, against fake proxies on 127.0.0.1. It talks to the proxy and nothing else. */
class ProxyTesterTest {

    @Test
    void socks5StopsAfterTheLogin() throws Exception {
        try (FakeProxy proxy = new FakeProxy(FakeProxy.Mode.SOCKS5).login("player", "s3cret")) {
            ProxyEntry.TestResult r = ProxyTester.test(proxy.entry(ProxyType.SOCKS5, "player", true), "s3cret");
            assertTrue(r.ok(), String.valueOf(r.detail()));
            assertTrue(r.latencyMs() >= 0);
            assertNull(r.exitIp(), "no exit IP lookup");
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
}
