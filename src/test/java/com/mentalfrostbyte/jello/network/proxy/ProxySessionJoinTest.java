package com.mentalfrostbyte.jello.network.proxy;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.exceptions.AuthenticationException;
import com.mojang.authlib.exceptions.AuthenticationUnavailableException;
import com.mojang.authlib.exceptions.InsufficientPrivilegesException;
import com.mojang.authlib.exceptions.InvalidCredentialsException;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The Mojang session join through the proxy, against a fake proxy and a fake session server, both on 127.0.0.1. */
class ProxySessionJoinTest {
    private static final UUID PROFILE = UUID.fromString("0f1e2d3c-4b5a-6978-8796-a5b4c3d2e1f0");

    private static ProxySessionJoin.Endpoint at(FakeHttpServer session) {
        return new ProxySessionJoin.Endpoint(URI.create("http://localhost:" + session.port() + "/session/minecraft/join"), "26.4.1");
    }

    private static ProxyRoute route(FakeProxy proxy, ProxyType type, String user, String password) {
        return new ProxyRoute(proxy.entry(type, user, true), password, ProxyRoute.Source.ACCOUNT, null);
    }

    @Test
    void theJoinGoesThroughTheProxy() throws Exception {
        try (FakeProxy proxy = new FakeProxy(FakeProxy.Mode.SOCKS5).login("player", "s3cret");
             FakeHttpServer session = new FakeHttpServer("HTTP/1.1 204 No Content\r\n\r\n")) {
            ProxySessionJoin.join(route(proxy, ProxyType.SOCKS5, "player", "s3cret"), at(session), PROFILE, "token-123", "-5c1f");
            assertEquals("localhost", proxy.requestedHost, "the proxy gets the session server's name");
            assertEquals(session.port(), proxy.requestedPort);
            assertEquals(1, session.served.get());
            assertTrue(session.head.startsWith("POST /session/minecraft/join HTTP/1.1\r\n"), session.head);
            assertTrue(session.head.contains("\r\nContent-Type: application/json; charset=utf-8\r\n"), session.head);
            assertTrue(session.head.contains("\r\nX-Client-Version: 26.4.1\r\n"), session.head);
            JsonObject body = JsonParser.parseString(session.body).getAsJsonObject();
            assertEquals("token-123", body.get("accessToken").getAsString());
            assertEquals("0f1e2d3c4b5a69788796a5b4c3d2e1f0", body.get("selectedProfile").getAsString());
            assertEquals("-5c1f", body.get("serverId").getAsString());
        }
    }

    @Test
    void httpConnectToo() throws Exception {
        try (FakeProxy proxy = new FakeProxy(FakeProxy.Mode.HTTP);
             FakeHttpServer session = new FakeHttpServer("HTTP/1.1 204 No Content\r\n\r\n")) {
            ProxySessionJoin.join(route(proxy, ProxyType.HTTP, "", ""), at(session), PROFILE, "t", "s");
            assertEquals(1, session.served.get());
        }
    }

    @Test
    void mojangsAnswersBecomeAuthlibsExceptions() throws Exception {
        assertInstanceOf(InvalidCredentialsException.class, refusal(403, "{\"error\":\"ForbiddenOperationException\",\"errorMessage\":\"Invalid session\"}"));
        assertInstanceOf(InsufficientPrivilegesException.class, refusal(403, "{\"error\":\"InsufficientPrivilegesException\"}"));
        assertInstanceOf(InvalidCredentialsException.class, refusal(401, ""));
        assertInstanceOf(AuthenticationUnavailableException.class, refusal(500, "oops"));
    }

    private static AuthenticationException refusal(int status, String body) throws Exception {
        try (FakeProxy proxy = new FakeProxy(FakeProxy.Mode.SOCKS5);
             FakeHttpServer session = new FakeHttpServer("HTTP/1.1 " + status + " No\r\nContent-Length: " + body.length() + "\r\n\r\n" + body)) {
            return assertThrows(AuthenticationException.class,
                    () -> ProxySessionJoin.join(route(proxy, ProxyType.SOCKS5, "", ""), at(session), PROFILE, "t", "s"));
        }
    }

    @Test
    void aProxyFailureSaysSoAndNeverJoinsDirectly() throws Exception {
        try (FakeProxy proxy = new FakeProxy(FakeProxy.Mode.SOCKS5).login("player", "s3cret");
             FakeHttpServer session = new FakeHttpServer("HTTP/1.1 204 No Content\r\n\r\n")) {
            AuthenticationException e = assertThrows(AuthenticationException.class,
                    () -> ProxySessionJoin.join(route(proxy, ProxyType.SOCKS5, "player", "wrong"), at(session), PROFILE, "t", "s"));
            assertTrue(e.getMessage().startsWith("Couldn't connect through the proxy \""), e.getMessage());
            assertTrue(e.getMessage().contains("Wrong username or password"), e.getMessage());
            assertTrue(e.getMessage().endsWith("Jello did not try a direct connection."), e.getMessage());
            Thread.sleep(50);
            assertEquals(0, session.served.get(), "the session server was never reached");
        }
    }

    @Test
    void aBrokenRouteContactsNothing() throws Exception {
        try (FakeProxy proxy = new FakeProxy(FakeProxy.Mode.SOCKS5);
             FakeHttpServer session = new FakeHttpServer("HTTP/1.1 204 No Content\r\n\r\n")) {
            ProxyEntry entry = proxy.entry(ProxyType.SOCKS5, "player", true);
            ProxyRoute broken = new ProxyRoute(entry, "", ProxyRoute.Source.SERVER,
                    new ProxyException(ProxyFailure.NO_PASSWORD, entry, "type it again"));
            assertThrows(AuthenticationException.class, () -> ProxySessionJoin.join(broken, at(session), PROFILE, "t", "s"));
            Thread.sleep(50);
            assertEquals(0, proxy.accepted.get());
            assertEquals(0, session.served.get());
        }
    }

    @Test
    void errorBodies() {
        assertEquals("ForbiddenOperationException", ProxySessionJoin.errorResponse("{\"error\":\"ForbiddenOperationException\"}").error());
        assertEquals(null, ProxySessionJoin.errorResponse("<html>"));
        assertEquals(null, ProxySessionJoin.errorResponse(""));
    }
}
