package com.mentalfrostbyte.jello.ai.tell;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * {@link Transport} over {@code java.net.http}: HTTPS, or plain HTTP to this computer only ({@link TellAddress});
 * connect 10 s; no redirects, so a key is never carried to another address.
 */
public final class HttpTransport implements Transport {
    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(CONNECT_TIMEOUT)
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    @Override
    public Response send(String method, URI uri, Map<String, String> headers, @Nullable String body, Duration timeout)
            throws IOException, InterruptedException {
        if (!TellAddress.allowed(uri)) {
            throw new ConnectException("Address not allowed");
        }
        HttpRequest.Builder request = HttpRequest.newBuilder(uri).timeout(timeout);
        headers.forEach(request::header);
        request.method(method, body == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        HttpResponse<String> response = this.client.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        Map<String, String> out = new HashMap<>();
        for (Map.Entry<String, List<String>> header : response.headers().map().entrySet()) {
            if (!header.getValue().isEmpty()) {
                out.put(header.getKey().toLowerCase(Locale.ROOT), header.getValue().get(0));
            }
        }
        return new Response(response.statusCode(), out, response.body() == null ? "" : response.body());
    }

    @Override
    public Response stream(String method, URI uri, Map<String, String> headers, @Nullable String body, Duration timeout,
                           java.util.function.Consumer<String> lines) throws IOException, InterruptedException {
        if (!TellAddress.allowed(uri)) {
            throw new ConnectException("Address not allowed");
        }
        HttpRequest.Builder request = HttpRequest.newBuilder(uri).timeout(timeout);
        headers.forEach(request::header);
        request.method(method, body == null
                ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        HttpResponse<java.util.stream.Stream<String>> response = this.client.send(request.build(),
                HttpResponse.BodyHandlers.ofLines());
        Map<String, String> out = new HashMap<>();
        for (Map.Entry<String, List<String>> header : response.headers().map().entrySet()) {
            if (!header.getValue().isEmpty()) {
                out.put(header.getKey().toLowerCase(Locale.ROOT), header.getValue().get(0));
            }
        }
        StringBuilder all = new StringBuilder();
        boolean ok = response.statusCode() == 200;
        try (java.util.stream.Stream<String> stream = response.body()) {
            java.util.Iterator<String> it = stream.iterator();
            while (it.hasNext()) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new InterruptedException();
                }
                String line = it.next();
                all.append(line).append('\n');
                if (ok) {
                    lines.accept(line);
                }
            }
        } catch (java.io.UncheckedIOException e) {
            throw e.getCause();
        }
        return new Response(response.statusCode(), out, all.toString());
    }
}
