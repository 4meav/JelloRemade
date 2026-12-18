package com.mentalfrostbyte.jello.ai.tell;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpTimeoutException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * Anthropic's Messages API over plain HTTPS (PLAN.md sections 2 and 8). The key goes in the {@code x-api-key} header
 * to {@code api.anthropic.com} and nowhere else. Retries: once on 429 when Anthropic asks to wait 3 s or less, once on
 * 500 / 504 / 529 after 1.5 s, and once on 400 without the refusal fallback when it was asked for.
 */
public final class AnthropicModel implements TellModel {
    static final URI MESSAGES = URI.create("https://api.anthropic.com/v1/messages");
    static final URI MODELS = URI.create("https://api.anthropic.com/v1/models?limit=1");
    static final String API_VERSION = "2026-10-21";
    static final String FALLBACK_BETA = "server-side-fallback-2026-07-01";
    static final int MAX_RETRY_AFTER_S = 3;
    static final long BUSY_RETRY_MS = 1500;

    /** Waits between tries; tests replace it so they don't sleep. */
    public interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    private final Transport transport;
    private final BooleanSupplier fallback;
    private final Sleeper sleeper;

    /**
     * @param fallback whether to ask for the server-side refusal fallback (Settings; PLAN.md question 3)
     */
    public AnthropicModel(Transport transport, BooleanSupplier fallback) {
        this(transport, fallback, Thread::sleep);
    }

    public AnthropicModel(Transport transport, BooleanSupplier fallback, Sleeper sleeper) {
        this.transport = transport;
        this.fallback = fallback;
        this.sleeper = sleeper;
    }

    @Override
    public String provider() {
        return "Anthropic";
    }

    @Override
    public ModelReply ask(String key, TellModels.Model model, String userMessage) throws TellFailure, InterruptedException {
        boolean withFallback = this.fallback.getAsBoolean() && model.refusalFallback();
        boolean retried = false;
        while (true) {
            Transport.Response response = this.exchange("POST", MESSAGES, headers(key, withFallback),
                    TellRequest.json(TellRequest.body(model, userMessage, withFallback)));
            int status = response.status();
            if (status == 200) {
                return parse(response.body(), model);
            }
            if (!retried) {
                if (status == 400 && withFallback) {
                    withFallback = false;
                    retried = true;
                    continue;
                }
                if (status == 429) {
                    int wait = retryAfter(response);
                    if (wait >= 0 && wait <= MAX_RETRY_AFTER_S) {
                        this.sleeper.sleep(wait * 1000L);
                        retried = true;
                        continue;
                    }
                }
                if (status == 500 || status == 504 || status == 529) {
                    this.sleeper.sleep(BUSY_RETRY_MS);
                    retried = true;
                    continue;
                }
            }
            throw failure(response, model);
        }
    }

    @Override
    public boolean checkKey(String key) throws TellFailure, InterruptedException {
        Transport.Response response = this.exchange("GET", MODELS, headers(key, false), null);
        return switch (response.status()) {
            case 200 -> true;
            case 401 -> false;
            default -> throw failure(response, TellModels.DEFAULT);
        };
    }

    private Transport.Response exchange(String method, URI uri, Map<String, String> headers, @Nullable String body)
            throws TellFailure, InterruptedException {
        try {
            return this.transport.send(method, uri, headers, body);
        } catch (HttpTimeoutException e) {
            throw TellFailure.timeout();
        } catch (IOException e) {
            throw TellFailure.offline();
        }
    }

    static Map<String, String> headers(String key, boolean fallback) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("x-api-key", key);
        headers.put("anthropic-version", API_VERSION);
        headers.put("content-type", "application/json");
        if (fallback) {
            headers.put("anthropic-beta", FALLBACK_BETA);
        }
        return headers;
    }

    /** Seconds from {@code retry-after}, or -1. */
    static int retryAfter(Transport.Response response) {
        String value = response.header("retry-after");
        if (value == null) {
            return -1;
        }
        try {
            double seconds = Double.parseDouble(value.strip());
            return seconds < 0 ? -1 : (int) Math.ceil(seconds);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Branches on the status only; the provider's message is shown (cut) for a 400, never parsed. */
    static TellFailure failure(Transport.Response response, TellModels.Model model) {
        return switch (response.status()) {
            case 401 -> TellFailure.badKey();
            case 402 -> TellFailure.billing();
            case 403, 404 -> TellFailure.notAllowed(model.name());
            case 429 -> TellFailure.rateLimit(retryAfter(response));
            case 500, 502, 503, 504, 529 -> TellFailure.busy();
            default -> TellFailure.badRequest(errorMessage(response.body()));
        };
    }

    static String errorMessage(String body) {
        try {
            JsonObject root = JsonParser.parseString(body).getAsJsonObject();
            JsonObject error = root.getAsJsonObject("error");
            JsonElement message = error == null ? null : error.get("message");
            return message != null && message.isJsonPrimitive() ? message.getAsString() : "";
        } catch (RuntimeException e) {
            return "";
        }
    }

    static ModelReply parse(String body, TellModels.Model asked) throws TellFailure {
        JsonObject root;
        try {
            JsonElement parsed = JsonParser.parseString(body);
            if (!parsed.isJsonObject()) {
                throw TellFailure.unreadable();
            }
            root = parsed.getAsJsonObject();
        } catch (JsonParseException | IllegalStateException e) {
            throw TellFailure.unreadable();
        }
        String stop = string(root, "stop_reason");
        if ("refusal".equals(stop)) {
            throw TellFailure.refusal();
        }
        if ("max_tokens".equals(stop)) {
            throw TellFailure.cutOff();
        }
        JsonElement contentElement = root.get("content");
        if (contentElement == null || !contentElement.isJsonArray()) {
            throw TellFailure.unreadable();
        }
        JsonArray content = contentElement.getAsJsonArray();
        List<ModelReply.ToolCall> calls = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        for (JsonElement element : content) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject block = element.getAsJsonObject();
            String type = string(block, "type");
            if ("tool_use".equals(type)) {
                String name = string(block, "name");
                JsonElement input = block.get("input");
                if (name == null || input == null || !input.isJsonObject()) {
                    throw TellFailure.unreadable();
                }
                String id = string(block, "id");
                calls.add(new ModelReply.ToolCall(id == null ? "" : id, name, input.getAsJsonObject()));
            } else if ("text".equals(type)) {
                String part = string(block, "text");
                if (part != null) {
                    text.append(text.length() > 0 ? "\n" : "").append(part);
                }
            }
            // Thinking blocks and anything newer are skipped.
        }
        String served = string(root, "model");
        return new ModelReply(stop == null ? "" : stop, calls, text.toString(), usage(root.get("usage")),
                served == null ? asked.id() : served);
    }

    private static ModelReply.Usage usage(@Nullable JsonElement element) {
        if (element == null || !element.isJsonObject()) {
            return ModelReply.Usage.NONE;
        }
        JsonObject usage = element.getAsJsonObject();
        return new ModelReply.Usage(number(usage, "input_tokens"), number(usage, "output_tokens"),
                number(usage, "cache_read_input_tokens"), number(usage, "cache_creation_input_tokens"));
    }

    private static @Nullable String string(JsonObject object, String name) {
        JsonElement value = object.get(name);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() ? value.getAsString() : null;
    }

    private static long number(JsonObject object, String name) {
        JsonElement value = object.get(name);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber() ? value.getAsLong() : 0;
    }
}
