package com.mentalfrostbyte.jello.network.proxy;

import net.minecraft.client.multiplayer.resolver.AddressCheck;
import net.minecraft.client.multiplayer.resolver.ResolvedServerAddress;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.multiplayer.resolver.ServerRedirectHandler;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Proxy DNS: the server's name is left for the proxy, and nothing about it is looked up on this PC, not even the host
 * name of a typed IP address (a reverse lookup). The redirect handler here is a stub, so nothing leaves the machine.
 */
class ProxyDnsTest {
    private static final AddressCheck ALLOW_ALL = check(true);
    private static final ServerRedirectHandler NO_SRV = address -> Optional.empty();

    private static AddressCheck check(boolean allowed) {
        return new AddressCheck() {
            @Override
            public boolean isAllowed(ResolvedServerAddress address) {
                return allowed;
            }

            @Override
            public boolean isAllowed(ServerAddress address) {
                return allowed;
            }
        };
    }

    @Test
    void aNameStaysUnresolved() {
        InetSocketAddress a = ProxyRoutes.resolveRemotely(ServerAddress.parseString("mc.example.net"), ALLOW_ALL, NO_SRV)
                .orElseThrow().asInetSocketAddress();
        assertTrue(a.isUnresolved());
        assertEquals("mc.example.net", a.getHostString());
        assertEquals(25565, a.getPort());
        assertEquals(new ProxyHandshake.Target("mc.example.net", 25565, null), ProxyHandshake.Target.of(a), "the proxy gets the name");
    }

    @Test
    void anIpKeepsTheTypedTextAsItsHostName() {
        InetSocketAddress a = ProxyRoutes.resolveRemotely(ServerAddress.parseString("203.0.113.7:25570"), ALLOW_ALL, NO_SRV)
                .orElseThrow().asInetSocketAddress();
        assertFalse(a.isUnresolved());
        // getHostName() would do a reverse lookup if the address had no name; it has the typed text instead.
        // toString() shows the stored name ("name/address", or "/address" without one) and never looks anything up.
        assertEquals("203.0.113.7/203.0.113.7", a.getAddress().toString());
        assertEquals("203.0.113.7", a.getAddress().getHostName());
        assertEquals("203.0.113.7", a.getHostName());
        assertEquals(25570, a.getPort());
    }

    @Test
    void anSrvRedirectIsFollowedAndStaysUnresolved() {
        ServerRedirectHandler srv = address -> Optional.of(ServerAddress.parseString("play.example.net:25570"));
        InetSocketAddress a = ProxyRoutes.resolveRemotely(ServerAddress.parseString("example.net"), ALLOW_ALL, srv)
                .orElseThrow().asInetSocketAddress();
        assertTrue(a.isUnresolved());
        assertEquals("play.example.net", a.getHostString());
        assertEquals(25570, a.getPort());
    }

    @Test
    void aBlockedServerIsStillBlocked() {
        assertTrue(ProxyRoutes.resolveRemotely(ServerAddress.parseString("mc.example.net"), check(false), NO_SRV).isEmpty());
    }

    @Test
    void aBrokenRouteLooksNothingUp() {
        ProxyEntry entry = new ProxyEntry("x", "X", ProxyType.SOCKS5, "127.0.0.1", 1080, "", false, null);
        ProxyRoute broken = new ProxyRoute(entry, "", ProxyRoute.Source.SERVER,
                new ProxyException(ProxyFailure.MISSING, entry, ""));
        Optional<ResolvedServerAddress> r = ProxyRoutes.resolve(broken, ServerAddress.parseString("mc.example.net"), ALLOW_ALL, NO_SRV,
                () -> {
                    throw new AssertionError("Minecraft's lookup must not run");
                });
        assertTrue(r.orElseThrow().asInetSocketAddress().isUnresolved());
    }

    @Test
    void proxyDnsOffUsesMinecraftsLookup() {
        ProxyEntry entry = new ProxyEntry("x", "X", ProxyType.SOCKS5, "127.0.0.1", 1080, "", false, null);
        ProxyRoute route = new ProxyRoute(entry, "", ProxyRoute.Source.SERVER, null);
        Optional<ResolvedServerAddress> mine = Optional.empty();
        assertTrue(ProxyRoutes.resolve(route, ServerAddress.parseString("mc.example.net"), ALLOW_ALL, NO_SRV, () -> mine) == mine);
        ProxyEntry http = new ProxyEntry("y", "Y", ProxyType.HTTP, "127.0.0.1", 8080, "", false, null);
        assertTrue(ProxyRoutes.resolve(new ProxyRoute(http, "", ProxyRoute.Source.SERVER, null), ServerAddress.parseString("mc.example.net"),
                ALLOW_ALL, NO_SRV, () -> {
                    throw new AssertionError("HTTP CONNECT always sends the name");
                }).isPresent());
    }
}
