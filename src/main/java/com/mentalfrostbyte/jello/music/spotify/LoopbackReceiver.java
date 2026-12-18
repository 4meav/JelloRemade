package com.mentalfrostbyte.jello.music.spotify;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Catches the browser's redirect after the player agrees on Spotify's page: a plain socket on {@code 127.0.0.1}
 * (never another interface), on the port the setup sheet names if it is free, else any free port (Spotify accepts any
 * loopback port as long as the path matches). It answers one request on {@code /callback} with a short "go back to the
 * game" page, then closes; it also closes after the timeout (5 minutes) or {@link #close()}. Other paths get a 404 and
 * it keeps waiting.
 */
public final class LoopbackReceiver implements AutoCloseable {
    /** What the redirect brought: a code, or Spotify's error ("access_denied"), or nothing (timed out, closed). */
    public record Result(String code, String error, boolean stateMatched, boolean timedOut) {
        public boolean ok() {
            return this.code != null && this.stateMatched;
        }

        static Result timeout() {
            return new Result(null, null, false, true);
        }
    }

    private static final String PAGE_OK = "<!doctype html><meta charset=utf-8><title>Jello</title>"
            + "<body style=\"font-family:Helvetica Neue,Helvetica,Arial,sans-serif;background:#f4f5f7;color:#1c1c22;"
            + "display:flex;align-items:center;justify-content:center;height:100vh;margin:0\"><div style=\"text-align:center\">"
            + "<h1 style=\"font-weight:500\">You can go back to the game</h1><p style=\"color:#77777f\">Jello got Spotify's answer. "
            + "You can close this tab.</p></div>";
    private static final String PAGE_ERROR = "<!doctype html><meta charset=utf-8><title>Jello</title>"
            + "<body style=\"font-family:Helvetica Neue,Helvetica,Arial,sans-serif;background:#f4f5f7;color:#1c1c22;"
            + "display:flex;align-items:center;justify-content:center;height:100vh;margin:0\"><div style=\"text-align:center\">"
            + "<h1 style=\"font-weight:500\">Spotify didn't connect</h1><p style=\"color:#77777f\">Go back to the game to see why. "
            + "You can close this tab.</p></div>";

    private final ServerSocket socket;
    private final String state;
    private final long deadline;
    private final CompletableFuture<Result> result = new CompletableFuture<>();
    private final Thread thread;

    private LoopbackReceiver(ServerSocket socket, String state, long timeoutMs) {
        this.socket = socket;
        this.state = state;
        this.deadline = System.currentTimeMillis() + timeoutMs;
        this.thread = new Thread(this::serve, "Jello Spotify sign-in");
        this.thread.setDaemon(true);
        this.thread.start();
    }

    /** Listens on {@code preferredPort} if free, else any free port (0 asks for any from the start). */
    public static LoopbackReceiver start(int preferredPort, String state, long timeoutMs) throws IOException {
        InetAddress loopback = InetAddress.getByAddress(new byte[]{127, 0, 0, 1});
        ServerSocket socket = new ServerSocket();
        socket.setReuseAddress(false);
        try {
            socket.bind(new InetSocketAddress(loopback, preferredPort), 4);
        } catch (IOException busy) {
            socket.close();
            socket = new ServerSocket();
            socket.bind(new InetSocketAddress(loopback, 0), 4);
        }
        return new LoopbackReceiver(socket, state, timeoutMs);
    }

    public int port() {
        return this.socket.getLocalPort();
    }

    /** The redirect URI for this listener's port. */
    public String redirectUri() {
        return "http://127.0.0.1:" + this.port() + SpotifyEndpoints.CALLBACK_PATH;
    }

    /** Completes once, with the redirect's answer or a time-out. */
    public CompletableFuture<Result> result() {
        return this.result;
    }

    /** Seconds until it gives up (for "gives up in 4:32"). */
    public long secondsLeft() {
        return Math.max(0, (this.deadline - System.currentTimeMillis() + 999) / 1000);
    }

    private void serve() {
        try {
            while (!this.result.isDone()) {
                long left = this.deadline - System.currentTimeMillis();
                if (left <= 0) {
                    this.result.complete(Result.timeout());
                    break;
                }
                this.socket.setSoTimeout((int) Math.min(left, 1000));
                Socket client;
                try {
                    client = this.socket.accept();
                } catch (SocketTimeoutException tick) {
                    continue;
                }
                try (client) {
                    this.handle(client);
                } catch (IOException ignored) {
                    // a broken request; keep waiting
                }
            }
        } catch (IOException closed) {
            this.result.complete(Result.timeout());
        } finally {
            this.closeSocket();
        }
    }

    private void handle(Socket client) throws IOException {
        client.setSoTimeout(5000);
        BufferedReader in = new BufferedReader(new InputStreamReader(client.getInputStream(), StandardCharsets.US_ASCII));
        String line = in.readLine();
        if (line == null) {
            return;
        }
        String[] parts = line.split(" ");
        String target = parts.length >= 2 ? parts[1] : "";
        int q = target.indexOf('?');
        String path = q >= 0 ? target.substring(0, q) : target;
        if (!"GET".equals(parts[0]) || !SpotifyEndpoints.CALLBACK_PATH.equals(path)) {
            respond(client, 404, "Not found");
            return;
        }
        Map<String, String> query = query(q >= 0 ? target.substring(q + 1) : "");
        boolean stateOk = this.state.equals(query.get("state"));
        String code = query.get("code");
        String error = query.get("error");
        if (code == null && error == null) {
            respond(client, 400, PAGE_ERROR);
            return; // not Spotify's redirect; keep waiting
        }
        respond(client, 200, stateOk && code != null ? PAGE_OK : PAGE_ERROR);
        this.result.complete(new Result(code, error, stateOk, false));
    }

    private static void respond(Socket client, int status, String html) throws IOException {
        byte[] body = html.getBytes(StandardCharsets.UTF_8);
        String head = "HTTP/1.1 " + status + (status == 200 ? " OK" : status == 404 ? " Not Found" : " Bad Request") + "\r\n"
                + "Content-Type: text/html; charset=utf-8\r\nContent-Length: " + body.length + "\r\nConnection: close\r\n"
                + "Cache-Control: no-store\r\nReferrer-Policy: no-referrer\r\n\r\n";
        OutputStream out = client.getOutputStream();
        out.write(head.getBytes(StandardCharsets.US_ASCII));
        out.write(body);
        out.flush();
    }

    static Map<String, String> query(String q) {
        Map<String, String> out = new HashMap<>();
        for (String pair : q.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            int eq = pair.indexOf('=');
            String k = URLDecoder.decode(eq >= 0 ? pair.substring(0, eq) : pair, StandardCharsets.UTF_8);
            String v = eq >= 0 ? URLDecoder.decode(pair.substring(eq + 1), StandardCharsets.UTF_8) : "";
            out.putIfAbsent(k, v);
        }
        return out;
    }

    private void closeSocket() {
        try {
            this.socket.close();
        } catch (IOException ignored) {
            // closing anyway
        }
    }

    /** Stops listening (Cancel); {@link #result()} completes as timed out if nothing came. */
    @Override
    public void close() {
        this.result.complete(Result.timeout());
        this.closeSocket();
    }
}
