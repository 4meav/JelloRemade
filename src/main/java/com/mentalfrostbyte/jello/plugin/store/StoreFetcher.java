package com.mentalfrostbyte.jello.plugin.store;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Gets a plugin's jar. */
interface StoreFetcher {
    /** The bytes at {@code url}, never more than {@code size}; {@code progress} hears from 0 to 1. */
    byte[] get(String url, long size, Consumer<Float> progress) throws IOException;

    /** Over https only, redirects included (GitHub sends a release's download on to its file host). */
    StoreFetcher HTTPS = new Http("https");

    /** {@code scheme} is {@code https}; the tests use a local http server. */
    record Http(String scheme) implements StoreFetcher {
        private static final int MINUTES = 5;

        @Override
        public byte[] get(String url, long size, Consumer<Float> progress) throws IOException {
            this.check(URI.create(url));
            HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(20)).build();
            HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofMinutes(1)).header("User-Agent", "Jello").GET().build();
            HttpResponse<InputStream> response;
            try {
                response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("interrupted", e);
            }
            try (InputStream in = response.body()) {
                this.check(response.uri());
                if (response.statusCode() != 200) {
                    throw new IOException("HTTP " + response.statusCode());
                }
                // The request's own timeout ends with the headers: a body that stops coming is closed here.
                CompletableFuture.delayedExecutor(MINUTES, TimeUnit.MINUTES).execute(() -> close(in));
                ByteArrayOutputStream out = new ByteArrayOutputStream((int) Math.min(size, 1 << 20));
                byte[] buffer = new byte[16384];
                int n;
                while ((n = in.read(buffer)) >= 0) {
                    out.write(buffer, 0, n);
                    if (out.size() > size) {
                        throw new IOException("bigger than the list says");
                    }
                    progress.accept(out.size() / (float) size);
                }
                return out.toByteArray();
            }
        }

        private void check(URI uri) throws IOException {
            if (!this.scheme.equals(uri.getScheme())) {
                throw new IOException("not an " + this.scheme + " address");
            }
        }

        private static void close(InputStream in) {
            try {
                in.close();
            } catch (IOException ignored) {
                // It was read to its end long ago, or the read that waits on it says so.
            }
        }
    }
}
