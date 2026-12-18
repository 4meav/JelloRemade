package com.mentalfrostbyte.jello.network.proxy;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mojang.authlib.exceptions.AuthenticationException;
import com.mojang.authlib.exceptions.MinecraftClientHttpException;
import com.mojang.authlib.minecraft.SessionService;
import com.mojang.authlib.services.MinecraftServicesDiscoveryService;
import com.mojang.authlib.services.MinecraftServicesSessionService;
import com.mojang.authlib.services.response.ErrorResponse;
import com.mojang.authlib.services.response.discovery.Service;
import com.mojang.util.UndashedUuid;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.reflect.Field;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The Mojang session join ({@code SessionService.joinServer}) for a login that goes through a proxy: the same POST
 * authlib makes, sent through the same proxy, so Mojang sees the proxy's address for the join too. Its errors become the
 * same authlib exceptions, so Minecraft shows its usual reasons; a proxy failure shows the proxy's reason, and nothing
 * then tries the join directly.
 */
public final class ProxySessionJoin {
    private static final Logger LOGGER = LoggerFactory.getLogger("Jello Proxy");
    /** Where the join goes when authlib's own address for it can't be read. */
    static final String FALLBACK_URL = "https://sessionserver.mojang.com/session/minecraft/join";

    /** The join's address, and the client version authlib sends with it (null when unknown). */
    record Endpoint(URI url, @Nullable String clientVersion) {
    }

    private ProxySessionJoin() {
    }

    /** {@code SessionService.joinServer(profile, accessToken, serverId)}, through {@code route}'s proxy. */
    public static void join(ProxyRoute route, SessionService service, UUID profile, String accessToken, String serverId)
            throws AuthenticationException {
        join(route, endpoint(service), profile, accessToken, serverId);
    }

    static void join(ProxyRoute route, Endpoint endpoint, UUID profile, String accessToken, String serverId) throws AuthenticationException {
        if (route.failure() != null) {
            throw new AuthenticationException(route.failure().getMessage());
        }
        JsonObject request = new JsonObject();
        request.addProperty("accessToken", accessToken);
        request.addProperty("selectedProfile", UndashedUuid.toString(profile));
        request.addProperty("serverId", serverId);
        List<String> headers = new ArrayList<>();
        headers.add("Content-Type: application/json; charset=utf-8");
        headers.add("Accept: application/json");
        if (endpoint.clientVersion() != null) {
            headers.add("X-Client-Version: " + endpoint.clientVersion());
        }
        URI url = endpoint.url();
        boolean tls = "https".equalsIgnoreCase(url.getScheme());
        int port = url.getPort() >= 0 ? url.getPort() : (tls ? 443 : 80);
        String path = url.getRawPath() == null || url.getRawPath().isEmpty() ? "/" : url.getRawPath();
        if (url.getRawQuery() != null) {
            path += "?" + url.getRawQuery();
        }
        ProxyHttp.Response reply;
        try {
            reply = ProxyHttp.exchange(route.entry(), route.password(), ProxyTester.proxyAddress(route.entry()), url.getHost(), port, tls,
                    "POST", path, headers, request.toString().getBytes(StandardCharsets.UTF_8));
        } catch (ProxyException e) {
            ProxyRoutes.noteJoinFailure(e);
            throw new AuthenticationException(e.getMessage());
        } catch (IOException e) {
            throw new AuthenticationException(JelloText.t("proxy.session.unreachable",
                    "Couldn't reach Mojang's session server through the proxy \"{0}\": {1}\nJello did not try a direct connection.",
                    route.label(), String.valueOf(e.getMessage())));
        }
        if (reply.status() / 100 == 2) {
            return;
        }
        throw new MinecraftClientHttpException(reply.status(), errorResponse(reply.text())).toAuthenticationException();
    }

    /** authlib's error body ({@code path}, {@code error}, {@code errorMessage}), or null when it isn't one. */
    static @Nullable ErrorResponse errorResponse(String body) {
        try {
            JsonElement parsed = JsonParser.parseString(body);
            if (!parsed.isJsonObject()) {
                return null;
            }
            JsonObject o = parsed.getAsJsonObject();
            return new ErrorResponse(string(o, "path"), string(o, "error"), string(o, "errorMessage"), Map.of());
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static @Nullable String string(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
    }

    /** authlib's own address for the join, read from the session service; {@link #FALLBACK_URL} when that fails. */
    static Endpoint endpoint(SessionService service) {
        if (service instanceof MinecraftServicesSessionService) {
            try {
                Field field = MinecraftServicesSessionService.class.getDeclaredField("discoveryService");
                field.setAccessible(true);
                MinecraftServicesDiscoveryService discovery = (MinecraftServicesDiscoveryService) field.get(service);
                return new Endpoint(URI.create(discovery.getUrl(Service.SESSION, "join")), discovery.getClientVersion());
            } catch (ReflectiveOperationException | RuntimeException e) {
                LOGGER.warn("Couldn't read the session server's address; using {}", FALLBACK_URL, e);
            }
        }
        return new Endpoint(URI.create(FALLBACK_URL), null);
    }
}
