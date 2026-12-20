package com.mentalfrostbyte.jello.ai.tell;

import org.jspecify.annotations.Nullable;

import javax.net.ssl.SSLHandshakeException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpConnectTimeoutException;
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

    /**
     * Sends one request whose answer streams (server-sent events): each line of a 200 answer goes to {@code lines} as
     * it arrives; any other status comes back whole, for the error. The returned body holds every line either way.
     * Fakes that don't stream hand the whole answer over line by line.
     */
    default Response stream(String method, URI uri, Map<String, String> headers, @Nullable String body, Duration timeout,
                            java.util.function.Consumer<String> lines) throws IOException, InterruptedException {
        Response response = this.send(method, uri, headers, body, timeout);
        if (response.status() == 200) {
            response.body().lines().forEach(lines);
        }
        return response;
    }

    /**
     * {@code to}, running {@code out} each time a request has left: once its answer is there, or once it failed with a
     * connection made, since some of it may have gone out by then.
     */
    static Transport noting(Transport to, Runnable out) {
        return new Transport() {
            @Override
            public Response send(String method, URI uri, Map<String, String> headers, @Nullable String body, Duration timeout)
                    throws IOException, InterruptedException {
                return this.note(() -> to.send(method, uri, headers, body, timeout));
            }

            @Override
            public Response stream(String method, URI uri, Map<String, String> headers, @Nullable String body, Duration timeout,
                                   java.util.function.Consumer<String> lines) throws IOException, InterruptedException {
                return this.note(() -> to.stream(method, uri, headers, body, timeout, lines));
            }

            private Response note(Exchange exchange) throws IOException, InterruptedException {
                Response response;
                try {
                    response = exchange.run();
                } catch (IOException e) {
                    if (!neverLeft(e)) {
                        out.run();
                    }
                    throw e;
                }
                out.run();
                return response;
            }
        };
    }

    /** True when {@code e} means no connection was made, so nothing was sent. */
    static boolean neverLeft(IOException e) {
        return e instanceof ConnectException || e instanceof HttpConnectTimeoutException || e instanceof UnknownHostException
                || e instanceof SSLHandshakeException;
    }

    /** One exchange, waiting to be made. */
    @FunctionalInterface
    interface Exchange {
        Response run() throws IOException, InterruptedException;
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
