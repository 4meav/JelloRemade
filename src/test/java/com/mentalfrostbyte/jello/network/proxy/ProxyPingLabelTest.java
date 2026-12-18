package com.mentalfrostbyte.jello.network.proxy;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** I3: a server list ping that failed at its proxy says so, in a few words, instead of "Can't reach server". */
class ProxyPingLabelTest {

    @Test
    void everyFailureHasAShortProxyLine() {
        for (ProxyFailure failure : ProxyFailure.values()) {
            String label = failure.pingLabel(ProxyType.SOCKS5);
            assertTrue(label.startsWith("Proxy: "), label);
            assertTrue(label.length() > "Proxy: ".length() && label.length() <= 40, label);
            assertTrue(!label.contains("{"), label);
        }
    }

    @Test
    void theLinesReadAsTheBoardSays() {
        assertEquals("Proxy: wrong username or password", ProxyFailure.AUTH_FAILED.pingLabel(ProxyType.SOCKS5));
        assertEquals("Proxy: can't reach it", ProxyFailure.PROXY_REFUSED.pingLabel(ProxyType.HTTP));
        assertEquals("Proxy: not a SOCKS4 proxy", ProxyFailure.PROTOCOL.pingLabel(ProxyType.SOCKS4));
        ProxyException e = new ProxyException(ProxyFailure.TIMEOUT, "Slow SOCKS", ProxyType.SOCKS5, "", null);
        assertEquals("Proxy: no answer", e.pingLabel());
    }

    @Test
    void theProxyFailureIsFoundUnderWhateverWrapsIt() {
        ProxyException e = new ProxyException(ProxyFailure.AUTH_FAILED, "Home", ProxyType.SOCKS5, "", null);
        assertSame(e, ProxyException.in(e));
        assertSame(e, ProxyException.in(new CompletionException(new RuntimeException(e))));
        assertNull(ProxyException.in(new java.net.ConnectException("Connection refused")));
        assertNull(ProxyException.in(null));
    }
}
