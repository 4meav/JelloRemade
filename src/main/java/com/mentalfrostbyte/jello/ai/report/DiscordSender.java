package com.mentalfrostbyte.jello.ai.report;

import com.google.gson.JsonParser;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Sends messages to the webhook one after the other on a thread of its own, so a job never waits for Discord. Slow on
 * purpose: a gap between two messages, so many an hour, a few more tries when it fails. The address is asked for at each
 * message and never kept, logged or named in an error.
 */
final class DiscordSender {
    private static final Logger LOGGER = LogManager.getLogger("Jello AI");

    enum Result {
        SENT,
        /** No webhook is set. */
        NO_ADDRESS,
        /** Discord doesn't know the webhook (any more). */
        GONE,
        /** Too many messages: this one was left out. */
        TOO_MANY,
        FAILED
    }

    /**
     * @param gapMs     between two messages
     * @param perHour   messages in an hour; more are left out
     * @param retries   the wait before each further try
     * @param longestMs the longest wait Discord may ask for before the message is given up
     * @param timeoutMs one request
     */
    record Timing(long gapMs, int perHour, List<Long> retries, long longestMs, long timeoutMs) {
        static final Timing REAL = new Timing(3_000, 30, List.of(3_000L, 15_000L), 60_000, 15_000);
    }

    private record Item(long notBefore, Supplier<DiscordMessage> message, Consumer<Result> done) {
    }

    private static final int WAITING = 20;

    private final Supplier<@Nullable URI> address;
    private final Timing timing;
    private final Deque<Item> queue = new ArrayDeque<>();
    private final Deque<Long> sent = new ArrayDeque<>();
    private @Nullable Thread worker;
    private boolean closing;
    private long lastSent;

    /** @param address the address to post to, or null when there is none; asked for on the sender's thread */
    DiscordSender(Supplier<@Nullable URI> address, Timing timing) {
        this.address = address;
        this.timing = timing;
    }

    /**
     * Puts a message in the queue and returns at once.
     *
     * @param afterMs waits this long first (a picture that is still being taken)
     * @param message made on the sender's thread, right before it goes
     * @param done    told how it went, on the sender's thread
     */
    synchronized void send(long afterMs, Supplier<DiscordMessage> message, Consumer<Result> done) {
        if (this.closing || this.queue.size() >= WAITING) {
            done.accept(Result.TOO_MANY);
            return;
        }
        this.queue.add(new Item(System.currentTimeMillis() + afterMs, message, done));
        if (this.worker == null) {
            this.worker = new Thread(this::run, "Jello AI Discord");
            this.worker.setDaemon(true);
            this.worker.start();
        }
        this.notifyAll();
    }

    /** The game closes: what waits goes out now, without pauses or further tries; not a moment longer than {@code mostMs}. */
    void close(long mostMs) {
        Thread thread;
        synchronized (this) {
            this.closing = true;
            this.notifyAll();
            thread = this.worker;
        }
        if (thread != null) {
            try {
                thread.join(Math.max(1, mostMs));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void run() {
        HttpClient client = null;
        while (true) {
            Item item;
            synchronized (this) {
                while (this.queue.isEmpty() && !this.closing) {
                    try {
                        this.wait();
                    } catch (InterruptedException e) {
                        return;
                    }
                }
                item = this.queue.poll();
                if (item == null) {
                    return;
                }
            }
            Result result;
            try {
                this.pause(Math.max(item.notBefore(), this.lastSent + this.timing.gapMs()) - System.currentTimeMillis());
                if (client == null) {
                    client = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(this.timing.timeoutMs()))
                            .followRedirects(HttpClient.Redirect.NEVER).build();
                }
                result = this.deliver(client, item.message());
            } catch (InterruptedException e) {
                return;
            } catch (RuntimeException e) {
                LOGGER.warn("A message to Discord failed ({})", e.getClass().getSimpleName());
                result = Result.FAILED;
            }
            try {
                item.done().accept(result);
            } catch (RuntimeException e) {
                LOGGER.warn("After a message to Discord: {}", e.getClass().getSimpleName());
            }
        }
    }

    private Result deliver(HttpClient client, Supplier<DiscordMessage> maker) throws InterruptedException {
        URI to = this.address.get();
        if (to == null) {
            return Result.NO_ADDRESS;
        }
        long now = System.currentTimeMillis();
        while (!this.sent.isEmpty() && now - this.sent.peek() > 3_600_000L) {
            this.sent.poll();
        }
        if (this.sent.size() >= this.timing.perHour()) {
            return Result.TOO_MANY;
        }
        this.sent.add(now);
        HttpRequest request = this.request(to, maker.get());
        for (int attempt = 0; ; attempt++) {
            long wait = attempt < this.timing.retries().size() ? this.timing.retries().get(attempt) : -1;
            String why;
            try {
                HttpResponse<String> answer = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                this.lastSent = System.currentTimeMillis();
                int status = answer.statusCode();
                if (status >= 200 && status < 300) {
                    return Result.SENT;
                }
                if (status == 401 || status == 403 || status == 404) {
                    LOGGER.warn("Discord doesn't take the webhook ({})", status);
                    return Result.GONE;
                }
                if (status == 429) {
                    wait = wait < 0 ? -1 : Math.max(wait, retryAfter(answer));
                } else if (status < 500) {
                    wait = -1; // The message itself is refused: the same one again won't do.
                }
                why = "status " + status;
            } catch (IOException e) {
                // Not the exception's own text: it can name the address.
                why = e.getClass().getSimpleName();
            }
            if (wait < 0 || wait > this.timing.longestMs() || this.isClosing()) {
                LOGGER.warn("A message to Discord wasn't sent ({})", why);
                return Result.FAILED;
            }
            this.pause(wait);
        }
    }

    private HttpRequest request(URI to, DiscordMessage message) {
        HttpRequest.Builder request = HttpRequest.newBuilder(to).timeout(Duration.ofMillis(this.timing.timeoutMs()));
        if (message.picture() != null) {
            try {
                byte[] jpeg = Files.readAllBytes(message.picture());
                String boundary = "jello-" + UUID.randomUUID();
                return request.header("Content-Type", "multipart/form-data; boundary=" + boundary)
                        .POST(HttpRequest.BodyPublishers.ofByteArray(DiscordMessage.form(message.text(), jpeg, boundary))).build();
            } catch (IOException e) {
                LOGGER.warn("The picture for Discord can't be read, so the message goes without it");
            }
        }
        return request.header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(DiscordMessage.json(message.text()), StandardCharsets.UTF_8)).build();
    }

    /** How long Discord wants to be left alone. */
    private static long retryAfter(HttpResponse<String> answer) {
        try {
            return (long) (JsonParser.parseString(answer.body()).getAsJsonObject().get("retry_after").getAsDouble() * 1000) + 100;
        } catch (RuntimeException e) {
            try {
                return (long) (Double.parseDouble(answer.headers().firstValue("Retry-After").orElse("5")) * 1000) + 100;
            } catch (NumberFormatException notANumber) {
                return 5_000;
            }
        }
    }

    private synchronized boolean isClosing() {
        return this.closing;
    }

    /** Waits, unless the game closes. */
    private synchronized void pause(long ms) throws InterruptedException {
        long until = System.currentTimeMillis() + ms;
        for (long left = ms; left > 0 && !this.closing; left = until - System.currentTimeMillis()) {
            this.wait(left);
        }
    }
}
