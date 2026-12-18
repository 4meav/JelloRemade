package com.mentalfrostbyte.jello.ai.tell;

import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.net.URI;
import java.util.Locale;
import java.util.Map;

/**
 * One HTTPS exchange. {@link HttpTransport} is the only class in Tell Jello that touches the network; tests use a fake
 * that plays back recorded answers.
 */
public interface Transport {

    /**
     * Sends one request and waits for the answer.
     *
     * @param body JSON for POST, null for GET
     * @throws java.net.http.HttpTimeoutException no answer in time
     * @throws IOException                       no connection
     */
    Response send(String method, URI uri, Map<String, String> headers, @Nullable String body)
            throws IOException, InterruptedException;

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
