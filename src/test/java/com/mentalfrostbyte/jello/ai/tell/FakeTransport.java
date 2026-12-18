package com.mentalfrostbyte.jello.ai.tell;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;

/** Plays back answers in order and keeps every request. No network. */
final class FakeTransport implements Transport {
    record Sent(String method, URI uri, Map<String, String> headers, @Nullable String body, Duration timeout) {
    }

    private final Deque<Object> answers = new ArrayDeque<>();
    final List<Sent> sent = new ArrayList<>();

    /** A recorded answer (Anthropic, Chat Completions or Ollama's shape) from {@code src/test/resources/tell/<name>.json}. */
    static String fixture(String name) {
        try (InputStream in = FakeTransport.class.getResourceAsStream("/tell/" + name + ".json")) {
            if (in == null) {
                throw new IllegalArgumentException("no fixture " + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    FakeTransport ok(String fixture) {
        return this.reply(200, fixture(fixture));
    }

    FakeTransport reply(int status, String body) {
        this.answers.add(new Response(status, Map.of(), body));
        return this;
    }

    FakeTransport reply(int status, String body, Map<String, String> headers) {
        this.answers.add(new Response(status, headers, body));
        return this;
    }

    FakeTransport fail(IOException failure) {
        this.answers.add(failure);
        return this;
    }

    @Override
    public Response send(String method, URI uri, Map<String, String> headers, @Nullable String body, Duration timeout)
            throws IOException {
        this.sent.add(new Sent(method, uri, Map.copyOf(headers), body, timeout));
        Object next = this.answers.poll();
        if (next == null) {
            throw new AssertionError("no answer left for request " + this.sent.size());
        }
        if (next instanceof IOException failure) {
            throw failure;
        }
        return (Response) next;
    }
}
