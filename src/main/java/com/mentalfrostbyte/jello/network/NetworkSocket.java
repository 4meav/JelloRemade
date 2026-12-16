package com.mentalfrostbyte.jello.network;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;

/**
 * The WebSocket half: one connection, JSON text frames, a heartbeat every 25 seconds and a close after 60 seconds of
 * silence. Reconnecting (with backoff) is the client's job; this class only reports that the connection ended.
 */
final class NetworkSocket implements WebSocket.Listener {
    private static final long HEARTBEAT_MILLIS = 25_000;
    private static final long SILENCE_MILLIS = 60_000;
    private static final int MAX_MESSAGE = 1 << 20;

    private final Consumer<JsonObject> onMessage;
    private final Consumer<NetworkSocket> onClosed;
    private final StringBuilder buffer = new StringBuilder();
    private @Nullable WebSocket socket;
    private CompletableFuture<?> sending = CompletableFuture.completedFuture(null);
    private volatile long lastReceived;
    private long lastHeartbeat;
    private volatile long heartbeatSent;
    private volatile int latency = -1;
    private volatile boolean closed;

    private NetworkSocket(Consumer<JsonObject> onMessage, Consumer<NetworkSocket> onClosed) {
        this.onMessage = onMessage;
        this.onClosed = onClosed;
    }

    /** Connects and authenticates; the token goes in the first frame, never in the URL. Blocks the network thread. */
    static NetworkSocket connect(HttpClient http, String origin, String accessToken, Consumer<JsonObject> onMessage,
                                 Consumer<NetworkSocket> onClosed) throws Exception {
        String url = (origin.startsWith("https") ? "wss" + origin.substring(5) : "ws" + origin.substring(4)) + "/v1/ws";
        NetworkSocket out = new NetworkSocket(onMessage, onClosed);
        out.lastReceived = System.currentTimeMillis();
        out.socket = http.newWebSocketBuilder().connectTimeout(Duration.ofSeconds(5)).buildAsync(URI.create(url), out)
                .join();
        out.send(NetJson.of("type", "auth", "token", accessToken, "app", "mod"));
        return out;
    }

    /** The round trip of the last heartbeat in milliseconds, or -1 before the first one is answered. */
    int latency() {
        return this.latency;
    }

    boolean isClosed() {
        return this.closed;
    }

    /** Queues a frame; frames leave in the order they were queued. */
    synchronized void send(JsonObject frame) {
        WebSocket ws = this.socket;
        if (ws == null || this.closed) {
            return;
        }

        String text = frame.toString();
        this.sending = this.sending.thenCompose(ignored -> ws.sendText(text, true))
                .exceptionally(error -> null);
    }

    /** Called about once a second from the network thread. */
    void tick() {
        if (this.closed) {
            return;
        }

        long now = System.currentTimeMillis();
        if (now - this.lastReceived > SILENCE_MILLIS) {
            close();
            return;
        }

        if (now - this.lastHeartbeat >= HEARTBEAT_MILLIS) {
            heartbeat();
        }
    }

    void heartbeat() {
        this.lastHeartbeat = System.currentTimeMillis();
        this.heartbeatSent = System.nanoTime();
        send(NetJson.of("type", "heartbeat"));
    }

    void close() {
        WebSocket ws;
        synchronized (this) {
            if (this.closed) {
                return;
            }

            this.closed = true;
            ws = this.socket;
        }

        if (ws != null) {
            ws.sendClose(WebSocket.NORMAL_CLOSURE, "").exceptionally(error -> null);
            ws.abort();
        }

        this.onClosed.accept(this);
    }

    private void ended() {
        synchronized (this) {
            if (this.closed) {
                return;
            }

            this.closed = true;
        }

        this.onClosed.accept(this);
    }

    @Override
    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
        this.lastReceived = System.currentTimeMillis();
        this.buffer.append(data);
        if (this.buffer.length() > MAX_MESSAGE) {
            this.buffer.setLength(0);
            close();
            return null;
        }

        if (last) {
            String text = this.buffer.toString();
            this.buffer.setLength(0);
            handle(text);
        }

        webSocket.request(1);
        return null;
    }

    private void handle(String text) {
        try {
            JsonElement element = JsonParser.parseString(text);
            if (!element.isJsonObject()) {
                return;
            }

            JsonObject message = element.getAsJsonObject();
            if ("heartbeat_ack".equals(NetJson.str(message, "type"))) {
                this.latency = (int) Math.max(0, (System.nanoTime() - this.heartbeatSent) / 1_000_000L);
                return;
            }

            this.onMessage.accept(message);
        } catch (RuntimeException e) {
            // a frame this version does not understand
        }
    }

    @Override
    public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
        ended();
        return null;
    }

    @Override
    public void onError(WebSocket webSocket, Throwable error) {
        ended();
    }
}
