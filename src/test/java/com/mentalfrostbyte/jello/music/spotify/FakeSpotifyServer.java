package com.mentalfrostbyte.jello.music.spotify;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A local stand-in for Spotify's Web API and accounts service (127.0.0.1, any port), so no test reaches Spotify.
 * Each "METHOD /path" (query left out) answers from a queue of scripted replies; the last reply repeats. Every request
 * is recorded with its query, headers and body.
 */
final class FakeSpotifyServer implements AutoCloseable {
    record Reply(int status, String body, Map<String, String> headers) {
        static Reply json(int status, String body) {
            return new Reply(status, body, Map.of());
        }

        Reply header(String name, String value) {
            Map<String, String> h = new HashMap<>(this.headers);
            h.put(name, value);
            return new Reply(this.status, this.body, h);
        }
    }

    record Request(String method, String path, String query, String authorization, String contentType, String body) {
    }

    private final HttpServer server;
    private final Map<String, Deque<Reply>> replies = new HashMap<>();
    private final List<Request> requests = new ArrayList<>();

    FakeSpotifyServer() throws IOException {
        this.server = HttpServer.create(new InetSocketAddress(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}), 0), 0);
        this.server.createContext("/", this::handle);
        this.server.start();
    }

    String base() {
        return "http://127.0.0.1:" + this.server.getAddress().getPort();
    }

    /** Endpoints with the API under /v1 and the accounts service at the root, like Spotify's. */
    SpotifyEndpoints endpoints() {
        return new SpotifyEndpoints(this.base() + "/v1", this.base());
    }

    /** Scripts "METHOD /path", replacing what it had: the replies in order, the last one repeating. */
    synchronized FakeSpotifyServer on(String methodAndPath, Reply... in) {
        Deque<Reply> q = new ArrayDeque<>();
        this.replies.put(methodAndPath, q);
        for (Reply r : in) {
            q.add(r);
        }
        return this;
    }

    synchronized FakeSpotifyServer on(String methodAndPath, int status, String body) {
        return this.on(methodAndPath, Reply.json(status, body));
    }

    synchronized List<Request> requests() {
        return new ArrayList<>(this.requests);
    }

    synchronized List<Request> requests(String methodAndPath) {
        List<Request> out = new ArrayList<>();
        for (Request r : this.requests) {
            if ((r.method() + " " + r.path()).equals(methodAndPath)) {
                out.add(r);
            }
        }
        return out;
    }

    private void handle(HttpExchange ex) throws IOException {
        String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String key = ex.getRequestMethod() + " " + ex.getRequestURI().getPath();
        Reply reply;
        synchronized (this) {
            this.requests.add(new Request(ex.getRequestMethod(), ex.getRequestURI().getPath(), ex.getRequestURI().getRawQuery(),
                    ex.getRequestHeaders().getFirst("Authorization"), ex.getRequestHeaders().getFirst("Content-Type"), body));
            Deque<Reply> q = this.replies.get(key);
            if (q == null || q.isEmpty()) {
                reply = Reply.json(404, "{\"error\":{\"status\":404,\"message\":\"no script for " + key + "\"}}");
            } else {
                reply = q.size() > 1 ? q.poll() : q.peek();
            }
        }
        reply.headers().forEach((k, v) -> ex.getResponseHeaders().add(k, v));
        byte[] out = reply.body() == null ? new byte[0] : reply.body().getBytes(StandardCharsets.UTF_8);
        if (out.length > 0) {
            ex.getResponseHeaders().add("Content-Type", "application/json");
        }
        ex.sendResponseHeaders(reply.status(), reply.status() == 204 || out.length == 0 ? -1 : out.length);
        if (out.length > 0 && reply.status() != 204) {
            try (OutputStream os = ex.getResponseBody()) {
                os.write(out);
            }
        }
        ex.close();
    }

    private boolean closed;

    @Override
    public synchronized void close() {
        if (!this.closed) {
            this.closed = true;
            this.server.stop(0);
        }
    }

    // ---- canned answers ----

    static String token(String access, String refresh) {
        return "{\"access_token\":\"" + access + "\",\"token_type\":\"Bearer\",\"expires_in\":3600"
                + (refresh == null ? "" : ",\"refresh_token\":\"" + refresh + "\"") + "}";
    }

    static String playback(boolean playing, String trackName) {
        return "{\"device\":{\"id\":\"dev1\",\"is_active\":true,\"is_restricted\":false,\"name\":\"This PC\",\"type\":\"Computer\","
                + "\"volume_percent\":64,\"supports_volume\":true},\"repeat_state\":\"context\",\"shuffle_state\":true,"
                + "\"context\":{\"type\":\"playlist\",\"uri\":\"spotify:playlist:p1\"},\"progress_ms\":84000,\"is_playing\":" + playing + ","
                + "\"item\":{\"id\":\"t1\",\"uri\":\"spotify:track:t1\",\"name\":\"" + trackName + "\",\"duration_ms\":221000,\"explicit\":false,"
                + "\"type\":\"track\",\"artists\":[{\"name\":\"Maren Vale\"}],\"album\":{\"name\":\"Tidal\",\"images\":["
                + "{\"url\":\"http://img/640\",\"width\":640,\"height\":640},{\"url\":\"http://img/300\",\"width\":300,\"height\":300},"
                + "{\"url\":\"http://img/64\",\"width\":64,\"height\":64}]},\"external_urls\":{\"spotify\":\"https://open.spotify.com/track/t1\"}},"
                + "\"currently_playing_type\":\"track\",\"actions\":{\"disallows\":{\"resuming\":true}}}";
    }

    static String error(int status, String reason) {
        return "{\"error\":{\"status\":" + status + ",\"message\":\"Player command failed\",\"reason\":\"" + reason + "\"}}";
    }
}
