package com.mentalfrostbyte.jello.network.proxy;

import com.mentalfrostbyte.jello.util.vault.MemoryVault;
import com.mentalfrostbyte.jello.util.vault.TokenVault;

import io.netty.bootstrap.Bootstrap;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.MultiThreadIoEventLoopGroup;
import io.netty.channel.nio.NioIoHandler;
import io.netty.channel.socket.nio.NioSocketChannel;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The tunnel with real Netty channels, the way Minecraft's {@code Connection.connect} uses it: its bootstrap dials the
 * proxy, the wrapped initializer puts the tunnel first, and the game's handler sees {@code channelActive} only once the
 * tunnel is open. Everything runs on 127.0.0.1.
 */
class ProxyTunnelTest {
    private static EventLoopGroup group;

    @BeforeAll
    static void start() {
        group = new MultiThreadIoEventLoopGroup(1, NioIoHandler.newFactory());
    }

    @AfterAll
    static void stop() {
        group.shutdownGracefully(0, 1, TimeUnit.SECONDS).syncUninterruptibly();
    }

    /** Minecraft's side, reduced: it says hello as soon as the channel is active and keeps what comes back. */
    static final class Game extends ChannelInboundHandlerAdapter {
        final CountDownLatch active = new CountDownLatch(1);
        final StringBuffer received = new StringBuffer();
        final AtomicInteger inactiveWithoutActive = new AtomicInteger();

        @Override
        public void channelActive(ChannelHandlerContext ctx) {
            this.active.countDown();
            ctx.writeAndFlush(Unpooled.copiedBuffer("hello", StandardCharsets.US_ASCII));
        }

        @Override
        public void channelRead(ChannelHandlerContext ctx, Object msg) {
            ByteBuf buf = (ByteBuf) msg;
            this.received.append(buf.toString(StandardCharsets.US_ASCII));
            buf.release();
        }

        @Override
        public void channelInactive(ChannelHandlerContext ctx) {
            if (this.active.getCount() > 0) {
                this.inactiveWithoutActive.incrementAndGet();
            }
        }

        String await(String expected) throws InterruptedException {
            long end = System.currentTimeMillis() + 5_000;
            while (!this.received.toString().equals(expected) && System.currentTimeMillis() < end) {
                Thread.sleep(10);
            }
            return this.received.toString();
        }
    }

    private final List<InetSocketAddress> dialled = new CopyOnWriteArrayList<>();

    private ChannelFuture connect(ProxyRoute route, InetSocketAddress target, Game game, long timeoutMs) {
        Bootstrap bootstrap = new Bootstrap().group(group).channel(NioSocketChannel.class);
        return ProxyConnector.connect(route, target, proxy -> {
            this.dialled.add(proxy);
            // As in Connection.connect: handler(initializer), then connect to the address it was given.
            return bootstrap.handler(ProxyConnector.wrapInitializer(new ChannelInitializer<Channel>() {
                @Override
                protected void initChannel(Channel channel) {
                    channel.pipeline().addLast("game", game);
                }
            })).connect(proxy.getAddress(), proxy.getPort());
        }, timeoutMs);
    }

    private ChannelFuture connect(ProxyEntry entry, String password, InetSocketAddress target, Game game) {
        return this.connect(new ProxyRoute(entry, password, ProxyRoute.Source.SERVER, null), target, game, 5_000);
    }

    private static InetSocketAddress byName(EchoTarget echo) {
        return InetSocketAddress.createUnresolved("localhost", echo.port());
    }

    // =====================================================================================================
    // Working tunnels
    // =====================================================================================================

    @Test
    void socks5WithoutLoginSendsTheAddress() throws Exception {
        try (EchoTarget echo = new EchoTarget(); FakeProxy proxy = new FakeProxy(FakeProxy.Mode.SOCKS5)) {
            Game game = new Game();
            ChannelFuture tunnel = this.connect(proxy.entry(ProxyType.SOCKS5, "", false), "", echo.address(), game);
            tunnel.syncUninterruptibly();
            assertEquals("hello", game.await("hello"));
            assertEquals(1, proxy.requestedType);
            assertEquals("127.0.0.1", proxy.requestedHost);
            assertEquals(echo.port(), proxy.requestedPort);
            assertNull(tunnel.channel().pipeline().get(ProxyTunnelHandler.NAME), "the tunnel handler leaves once it's open");
            assertEquals(1, echo.connections.get());
            assertEquals(List.of(new InetSocketAddress(InetAddress.getLoopbackAddress(), proxy.port())), this.dialled);
            tunnel.channel().close().syncUninterruptibly();
        }
    }

    @Test
    void socks5WithLoginAndProxyDnsSendsTheName() throws Exception {
        try (EchoTarget echo = new EchoTarget(); FakeProxy proxy = new FakeProxy(FakeProxy.Mode.SOCKS5).login("player", "s3cret")) {
            Game game = new Game();
            ChannelFuture tunnel = this.connect(proxy.entry(ProxyType.SOCKS5, "player", true), "s3cret", byName(echo), game);
            tunnel.syncUninterruptibly();
            assertEquals("hello", game.await("hello"));
            assertEquals(3, proxy.requestedType, "Proxy DNS sends the name (ATYP 3)");
            assertEquals("localhost", proxy.requestedHost);
            assertEquals("player", proxy.requestedUser);
            tunnel.channel().close().syncUninterruptibly();
        }
    }

    @Test
    void socks4aSendsTheNameAndUserId() throws Exception {
        try (EchoTarget echo = new EchoTarget(); FakeProxy proxy = new FakeProxy(FakeProxy.Mode.SOCKS4)) {
            Game game = new Game();
            ChannelFuture tunnel = this.connect(proxy.entry(ProxyType.SOCKS4, "player", true), "", byName(echo), game);
            tunnel.syncUninterruptibly();
            assertEquals("hello", game.await("hello"));
            assertEquals(3, proxy.requestedType, "SOCKS4a");
            assertEquals("localhost", proxy.requestedHost);
            assertEquals("player", proxy.requestedUser);
            tunnel.channel().close().syncUninterruptibly();
        }
    }

    @Test
    void socks4SendsTheAddress() throws Exception {
        try (EchoTarget echo = new EchoTarget(); FakeProxy proxy = new FakeProxy(FakeProxy.Mode.SOCKS4)) {
            Game game = new Game();
            ChannelFuture tunnel = this.connect(proxy.entry(ProxyType.SOCKS4, "", false), "", echo.address(), game);
            tunnel.syncUninterruptibly();
            assertEquals("hello", game.await("hello"));
            assertEquals(1, proxy.requestedType);
            assertEquals("127.0.0.1", proxy.requestedHost);
            tunnel.channel().close().syncUninterruptibly();
        }
    }

    @Test
    void httpConnectWithBasicLogin() throws Exception {
        try (EchoTarget echo = new EchoTarget(); FakeProxy proxy = new FakeProxy(FakeProxy.Mode.HTTP).login("player", "s3cret")) {
            Game game = new Game();
            ChannelFuture tunnel = this.connect(proxy.entry(ProxyType.HTTP, "player", true), "s3cret", byName(echo), game);
            tunnel.syncUninterruptibly();
            assertEquals("hello", game.await("hello"));
            assertEquals("localhost", proxy.requestedHost);
            assertEquals(echo.port(), proxy.requestedPort);
            tunnel.channel().close().syncUninterruptibly();
        }
    }

    @Test
    void bytesTheServerSendsFirstReachTheGameAfterChannelActive() throws Exception {
        try (EchoTarget echo = new EchoTarget("welcome;"); FakeProxy proxy = new FakeProxy(FakeProxy.Mode.HTTP)) {
            Game game = new Game();
            ChannelFuture tunnel = this.connect(proxy.entry(ProxyType.HTTP, "", true), "", byName(echo), game);
            tunnel.syncUninterruptibly();
            assertEquals("welcome;hello", game.await("welcome;hello"));
            tunnel.channel().close().syncUninterruptibly();
        }
    }

    // =====================================================================================================
    // Failures: each has its reason, and the server is never dialled
    // =====================================================================================================

    private ProxyException fails(ChannelFuture tunnel, Game game, EchoTarget echo) throws InterruptedException {
        // Minecraft's connect thread: syncUninterruptibly() throws the failure itself.
        ProxyException e = assertThrows(ProxyException.class, tunnel::syncUninterruptibly);
        assertNull(e.getCause(), "no cause, so Minecraft's screen shows our message");
        Exception shown = e.getCause() instanceof Exception cause ? cause : e;
        assertEquals(e.getMessage(), shown.getMessage());
        assertTrue(e.getMessage().endsWith("Jello did not try a direct connection."), e.getMessage());
        assertTrue(game.active.getCount() > 0, "the game never saw channelActive");
        tunnel.channel().closeFuture().await(5, TimeUnit.SECONDS);
        assertFalse(tunnel.channel().isOpen());
        assertEquals(0, game.inactiveWithoutActive.get(), "nor channelInactive");
        assertEquals(0, echo.connections.get(), "no direct connection to the server");
        for (InetSocketAddress a : this.dialled) {
            assertTrue(a.getPort() != echo.port(), "only the proxy was dialled");
        }
        return e;
    }

    @Test
    void socks5WrongPassword() throws Exception {
        try (EchoTarget echo = new EchoTarget(); FakeProxy proxy = new FakeProxy(FakeProxy.Mode.SOCKS5).login("player", "s3cret")) {
            Game game = new Game();
            ProxyException e = this.fails(this.connect(proxy.entry(ProxyType.SOCKS5, "player", true), "nope", byName(echo), game), game, echo);
            assertEquals(ProxyFailure.AUTH_FAILED, e.failure());
            assertTrue(e.getMessage().contains("Wrong username or password"), e.getMessage());
            assertTrue(e.getMessage().startsWith("Couldn't connect through the proxy \"Test SOCKS5\"."), e.getMessage());
            assertEquals(0, proxy.requests.get());
        }
    }

    @Test
    void socks5NeedsALogin() throws Exception {
        try (EchoTarget echo = new EchoTarget(); FakeProxy proxy = new FakeProxy(FakeProxy.Mode.SOCKS5).login("player", "s3cret")) {
            Game game = new Game();
            ProxyException e = this.fails(this.connect(proxy.entry(ProxyType.SOCKS5, "", true), "", byName(echo), game), game, echo);
            assertEquals(ProxyFailure.AUTH_REQUIRED, e.failure());
        }
    }

    @Test
    void socks5TargetRefused() throws Exception {
        try (EchoTarget echo = new EchoTarget(); FakeProxy proxy = new FakeProxy(FakeProxy.Mode.SOCKS5).refuseWith(5)) {
            Game game = new Game();
            ProxyException e = this.fails(this.connect(proxy.entry(ProxyType.SOCKS5, "", true), "", byName(echo), game), game, echo);
            assertEquals(ProxyFailure.TARGET_REFUSED, e.failure());
        }
    }

    @Test
    void socks5RulesBlockTheServer() throws Exception {
        try (EchoTarget echo = new EchoTarget(); FakeProxy proxy = new FakeProxy(FakeProxy.Mode.SOCKS5).refuseWith(2)) {
            Game game = new Game();
            ProxyException e = this.fails(this.connect(proxy.entry(ProxyType.SOCKS5, "", true), "", byName(echo), game), game, echo);
            assertEquals(ProxyFailure.NOT_ALLOWED, e.failure());
        }
    }

    @Test
    void socks4Rejected() throws Exception {
        try (EchoTarget echo = new EchoTarget(); FakeProxy proxy = new FakeProxy(FakeProxy.Mode.SOCKS4).refuseWith(91)) {
            Game game = new Game();
            ProxyException e = this.fails(this.connect(proxy.entry(ProxyType.SOCKS4, "", true), "", byName(echo), game), game, echo);
            assertEquals(ProxyFailure.GENERAL, e.failure());
        }
    }

    @Test
    void httpWrongPasswordAndNoLogin() throws Exception {
        try (EchoTarget echo = new EchoTarget(); FakeProxy proxy = new FakeProxy(FakeProxy.Mode.HTTP).login("player", "s3cret")) {
            Game game = new Game();
            ProxyException wrong = this.fails(this.connect(proxy.entry(ProxyType.HTTP, "player", true), "nope", byName(echo), game), game, echo);
            assertEquals(ProxyFailure.AUTH_FAILED, wrong.failure());
            Game game2 = new Game();
            ProxyException none = this.fails(this.connect(proxy.entry(ProxyType.HTTP, "", true), "", byName(echo), game2), game2, echo);
            assertEquals(ProxyFailure.AUTH_REQUIRED, none.failure());
        }
    }

    @Test
    void httpForbidden() throws Exception {
        try (EchoTarget echo = new EchoTarget(); FakeProxy proxy = new FakeProxy(FakeProxy.Mode.HTTP).refuseWith(403)) {
            Game game = new Game();
            ProxyException e = this.fails(this.connect(proxy.entry(ProxyType.HTTP, "", true), "", byName(echo), game), game, echo);
            assertEquals(ProxyFailure.NOT_ALLOWED, e.failure());
            assertTrue(e.detail().contains("403"), e.detail());
        }
    }

    @Test
    void notAProxy() throws Exception {
        try (EchoTarget echo = new EchoTarget(); FakeProxy proxy = new FakeProxy(FakeProxy.Mode.NOT_A_PROXY)) {
            Game game = new Game();
            ProxyException socks = this.fails(this.connect(proxy.entry(ProxyType.SOCKS5, "", true), "", byName(echo), game), game, echo);
            assertEquals(ProxyFailure.PROTOCOL, socks.failure());
            assertEquals("That isn't a SOCKS5 proxy", socks.title());
            Game game2 = new Game();
            ProxyException http = this.fails(this.connect(proxy.entry(ProxyType.HTTP, "", true), "", byName(echo), game2), game2, echo);
            assertEquals("That isn't a HTTP proxy", http.title());
        }
    }

    @Test
    void proxyRefusesTheConnection() throws Exception {
        int closedPort;
        try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            closedPort = s.getLocalPort();
        }
        try (EchoTarget echo = new EchoTarget()) {
            ProxyEntry entry = new ProxyEntry("dead", "Dead proxy", ProxyType.SOCKS5, "127.0.0.1", closedPort, "", true, null);
            Game game = new Game();
            ProxyException e = this.fails(this.connect(entry, "", byName(echo), game), game, echo);
            assertEquals(ProxyFailure.PROXY_REFUSED, e.failure());
            assertEquals("Can't reach the proxy", e.title());
            assertTrue(e.detail().contains("127.0.0.1:" + closedPort), e.detail());
            assertEquals(1, this.dialled.size(), "dialled once, the proxy, and nothing after");
            assertEquals(closedPort, this.dialled.getFirst().getPort());
        }
    }

    @Test
    void silentProxyTimesOut() throws Exception {
        try (EchoTarget echo = new EchoTarget(); FakeProxy proxy = new FakeProxy(FakeProxy.Mode.SILENT)) {
            Game game = new Game();
            ChannelFuture tunnel = this.connect(new ProxyRoute(proxy.entry(ProxyType.SOCKS5, "", true), "", ProxyRoute.Source.SERVER, null),
                    byName(echo), game, 300);
            ProxyException e = this.fails(tunnel, game, echo);
            assertEquals(ProxyFailure.TIMEOUT, e.failure());
        }
    }

    @Test
    void cancellingTheJoinClosesTheChannel() throws Exception {
        try (EchoTarget echo = new EchoTarget(); FakeProxy proxy = new FakeProxy(FakeProxy.Mode.SILENT)) {
            Game game = new Game();
            ChannelFuture tunnel = this.connect(proxy.entry(ProxyType.SOCKS5, "", true), "", byName(echo), game);
            long end = System.currentTimeMillis() + 5_000;
            while (proxy.accepted.get() == 0 && System.currentTimeMillis() < end) {
                Thread.sleep(10);
            }
            assertTrue(tunnel.cancel(true));
            assertTrue(tunnel.channel().closeFuture().await(5, TimeUnit.SECONDS));
            assertEquals(0, echo.connections.get());
        }
    }

    @Test
    void aBrokenRouteNeverDials() throws IOException {
        try (EchoTarget echo = new EchoTarget()) {
            ProxyStore store = new ProxyStore(java.nio.file.Files.createTempDirectory("proxy-test").resolve("proxies.json"), new MemoryVault());
            ProxyRoute missing = ProxyRoutes.route(store, "gone", ProxyRoute.Source.ACCOUNT);
            Game game = new Game();
            ProxyException e = assertThrows(ProxyException.class, () -> this.connect(missing, byName(echo), game, 5_000));
            assertEquals(ProxyFailure.MISSING, e.failure());
            assertTrue(this.dialled.isEmpty());
            assertEquals(0, echo.connections.get());
        }
    }

    @Test
    void anOrdinaryConnectionIsLeftAlone() {
        ChannelInitializer<Channel> original = new ChannelInitializer<>() {
            @Override
            protected void initChannel(Channel channel) {
            }
        };
        assertInstanceOf(ChannelInitializer.class, ProxyConnector.wrapInitializer(original));
        assertTrue(ProxyConnector.wrapInitializer(original) == original, "no pending route: Minecraft's own initializer, unchanged");
    }
}
