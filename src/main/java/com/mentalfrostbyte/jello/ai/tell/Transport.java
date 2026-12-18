package com.mentalfrostbyte.jello.ai.tell;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;

/**
 * One HTTP exchange. {@link HttpTransport} is the only class in Tell Jello that touches the network; tests use a fake
 * that plays back recorded answers.
 */
public interface Transport {
    Duration DEFAULT_TIMEOUT = Duration.ofSeconds(30);

    /**
     * Sends one request and waits for the answer.
     *
     * @param body    JSON for POST, null for GET
     * @param timeout the whole exchange
     * @throws java.net.http.HttpTimeoutException no answer in time
     * @throws IOException                       no connection, or an address that isn't allowed
     */
    Response send(String method, URI uri, Map<String, String> headers, @Nullable String body, Duration timeout)
            throws IOException, InterruptedException;

    /** {@link #send(String, URI, Map, String, Duration)} with the 30-second timeout. */
    default Response send(String method, URI uri, Map<String, String> headers, @Nullable String body)
            throws IOException, InterruptedException {
        return this.send(method, uri, headers, body, DEFAULT_TIMEOUT);
    }

    /** Status, headers (names in lower case) and body. */
    record Response(int status, Map<String, String> headers, String body) {
        public Response {
            headers = Map.copyOf(headers);
        }

        public @Nullable String header(String name) {
            return this.headers.get(name.toLowerCase(Locale.ROOT));
        }
    }
}
