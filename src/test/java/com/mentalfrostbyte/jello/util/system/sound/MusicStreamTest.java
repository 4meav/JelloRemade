package com.mentalfrostbyte.jello.util.system.sound;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URL;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Range-chunked download against a local server: chunk requests, an expired URL (HTTP 403) and closing. */
class MusicStreamTest {
    private static final Pattern RANGE = Pattern.compile("bytes=(\\d+)-(\\d+)");
    private final byte[] file = new byte[AudioStreamer.CHUNK_SIZE * 2 + 12345];
    private final List<String> requests = new CopyOnWriteArrayList<>();
    private HttpServer server;
    private volatile boolean slow;

    @BeforeEach
    void start() throws IOException {
        new Random(7).nextBytes(this.file);
        this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        this.server.createContext("/expired", exchange -> {
            this.requests.add("expired " + exchange.getRequestHeaders().getFirst("Range"));
            exchange.sendResponseHeaders(403, -1);
            exchange.close();
        });
        this.server.createContext("/song", this::serve);
        this.server.start();
    }

    @AfterEach
    void stop() {
        this.server.stop(0);
    }

    private void serve(HttpExchange exchange) throws IOException {
        String range = exchange.getRequestHeaders().getFirst("Range");
        this.requests.add("song " + range);
        Matcher matcher = RANGE.matcher(range == null ? "" : range);
        if (!matcher.matches()) {
            exchange.sendResponseHeaders(400, -1);
            exchange.close();
            return;
        }

        int from = Integer.parseInt(matcher.group(1));
        int to = Math.min(Integer.parseInt(matcher.group(2)), this.file.length - 1);
        exchange.getResponseHeaders().add("Content-Range", "bytes " + from + "-" + to + "/" + this.file.length);
        exchange.sendResponseHeaders(206, to - from + 1);
        try (OutputStream out = exchange.getResponseBody()) {
            for (int position = from; position <= to; position += 65536) {
                out.write(this.file, position, Math.min(65536, to + 1 - position));
                if (this.slow) {
                    try {
                        Thread.sleep(50L);
                    } catch (InterruptedException exception) {
                        return;
                    }
                }
            }
        } catch (IOException ignored) {
            // The client went away.
        }
    }

    private URL url(String path) throws IOException {
        return URI.create("http://127.0.0.1:" + this.server.getAddress().getPort() + path).toURL();
    }

    @Test
    void downloadsInRangeChunksAndRefreshesExpiredUrl() throws Exception {
        AtomicInteger refreshes = new AtomicInteger();
        URL expired = this.url("/expired");
        URL song = this.url("/song");
        MusicStream stream = new MusicStream(new AudioStreamer.UrlSource() {
            @Override
            public URL get() {
                return expired;
            }

            @Override
            public URL refresh() {
                refreshes.incrementAndGet();
                return song;
            }
        }, new BasicAudioProcessor());

        // Random access blocks until the bytes arrive.
        byte[] tail = new byte[100];
        int read = 0;
        while (read < tail.length) {
            read += stream.read(this.file.length - 100L + read, tail, read, tail.length - read);
        }

        byte[] expectedTail = new byte[100];
        System.arraycopy(this.file, this.file.length - 100, expectedTail, 0, 100);
        assertArrayEquals(expectedTail, tail);
        assertTrue(stream.awaitStreamer(10_000L));
        assertEquals(this.file.length, stream.length());
        assertEquals(this.file.length, stream.buffered());
        assertEquals(-1, stream.read(this.file.length, new byte[1], 0, 1));

        byte[] all = new byte[this.file.length];
        int done = 0;
        while (done < all.length) {
            done += stream.read(done, all, done, all.length - done);
        }

        assertArrayEquals(this.file, all);
        assertEquals(1, refreshes.get());
        int first = AudioStreamer.FIRST_CHUNK_SIZE;
        int chunk = AudioStreamer.CHUNK_SIZE;
        assertEquals(List.of(
                "expired bytes=0-" + (first - 1),
                "song bytes=0-" + (first - 1),
                "song bytes=" + first + "-" + (first + chunk - 1),
                "song bytes=" + (first + chunk) + "-" + (this.file.length - 1)
        ), this.requests);
        stream.close();
    }

    @Test
    void closeUnblocksReaders() throws Exception {
        this.slow = true;
        URL song = this.url("/song");
        MusicStream stream = new MusicStream(new AudioStreamer.UrlSource() {
            @Override
            public URL get() {
                return song;
            }

            @Override
            public URL refresh() {
                return song;
            }
        }, new BasicAudioProcessor());

        Thread closer = new Thread(() -> {
            try {
                Thread.sleep(300L);
                stream.close();
            } catch (InterruptedException | IOException ignored) {
            }
        });
        closer.start();
        long started = System.nanoTime();
        assertThrows(InterruptedIOException.class, () -> stream.read(this.file.length - 1L, new byte[1], 0, 1));
        assertTrue(System.nanoTime() - started < 5_000_000_000L, "close unblocked the read quickly");
        assertTrue(stream.awaitStreamer(5_000L), "download thread ended");
    }
}
