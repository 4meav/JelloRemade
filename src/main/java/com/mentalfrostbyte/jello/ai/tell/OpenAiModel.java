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
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Chat Completions with function tools (PLAN.md section 15.1): OpenAI and every service that speaks its API
 * (OpenRouter, Groq, LM Studio), and Ollama through its OpenAI-compatible endpoint ({@link OllamaModel}). The base URL
 * is the player's ("https://api.openai.com/v1"); HTTPS, or HTTP to this computer only. The key, when there is one,
 * goes in {@code Authorization: Bearer} and nowhere else. Same retries as Anthropic: once on 429 with a wait of 3 s
 * or less, once on 500 / 502 / 503 / 504 after 1.5 s.
 */
public final class OpenAiModel implements TellModel {
    private final Transport transport;
    private final Supplier<@Nullable String> base;
    private final AnthropicModel.Sleeper sleeper;
    private final TellProvider provider;
    private final Duration timeout;
    private final Supplier<String> service;
    private final Function<String, TellFailure> offline;

    /** An OpenAI-compatible service at {@code base}. */
    public OpenAiModel(Transport transport, Supplier<@Nullable String> base) {
        this(transport, base, Thread::sleep);
    }

    public OpenAiModel(Transport transport, Supplier<@Nullable String> base, AnthropicModel.Sleeper sleeper) {
        this(transport, base, sleeper, TellProvider.OPENAI, Transport.DEFAULT_TIMEOUT,
                () -> TellAddress.shown(base.get()), TellFailure::offline);
    }

    OpenAiModel(Transport transport, Supplier<@Nullable String> base, AnthropicModel.Sleeper sleeper, TellProvider provider,
                Duration timeout, Supplier<String> service, Function<String, TellFailure> offline) {
        this.transport = transport;
        this.base = base;
        this.sleeper = sleeper;
        this.provider = provider;
        this.timeout = timeout;
        this.service = service;
        this.offline = offline;
    }

    @Override
    public TellProvider provider() {
        return this.provider;
    }

    @Override
    public String serviceName() {
        return this.service.get();
    }

    @Override
    public ModelReply ask(@Nullable String key, String model, String userMessage) throws TellFailure, InterruptedException {
        URI uri = TellAddress.resolve(this.base.get(), "/chat/completions");
        if (uri == null) {
            throw TellFailure.noAddress();
        }
        if (model == null || model.isBlank()) {
            throw TellFailure.noModel();
        }
        return this.post(this.transport, uri, key, model, TellRequest.json(TellRequest.chatBody(model.strip(), userMessage)), null);
    }

    @Override
    public ModelReply call(@Nullable String key, String model, ModelCall call) throws TellFailure, InterruptedException {
        URI uri = TellAddress.resolve(this.base.get(), "/chat/completions");
        if (uri == null) {
            throw TellFailure.noAddress();
        }
        if (model == null || model.isBlank()) {
            throw TellFailure.noModel();
        }
        Transport via = call.noting(this.transport, this.serviceName(), TellModels.displayName(this.provider, model.strip()));
        com.google.gson.JsonObject body = call.chatBody(model.strip());
        if (call.onText() == null) {
            return this.post(via, uri, key, model, TellRequest.json(body), null);
        }
        body.addProperty("stream", true);
        com.google.gson.JsonObject options = new com.google.gson.JsonObject();
        options.addProperty("include_usage", true);
        body.add("stream_options", options);
        return this.post(via, uri, key, model, TellRequest.json(body), new StreamedReply(false, call.onText()));
    }

    /** One POST with the retries in the class comment. */
    private ModelReply post(Transport via, URI uri, @Nullable String key, String model, String body,
                            @Nullable StreamedReply streamed) throws TellFailure, InterruptedException {
        boolean retried = false;
        while (true) {
            Transport.Response response = streamed == null
                    ? this.exchange(via, "POST", uri, headers(key), body, this.timeout)
                    : this.exchangeStreamed(via, uri, headers(key), body, streamed);
            int status = response.status();
            if (status == 200) {
                return streamed == null ? parse(response.body(), model.strip()) : streamed.reply(model.strip(), this.serviceName());
            }
            if (!retried) {
                if (status == 429) {
                    int wait = AnthropicModel.retryAfter(response);
                    if (wait >= 0 && wait <= AnthropicModel.MAX_RETRY_AFTER_S) {
                        this.sleeper.sleep(wait * 1000L);
                        retried = true;
                        continue;
                    }
                }
                if (status == 500 || status == 502 || status == 503 || status == 504) {
                    this.sleeper.sleep(AnthropicModel.BUSY_RETRY_MS);
                    retried = true;
                    continue;
                }
            }
            throw this.failure(response, model.strip(), key);
        }
    }

    /** {@code GET {base}/models}: free on every service that lists models. */
    @Override
    public boolean checkKey(@Nullable String key) throws TellFailure, InterruptedException {
        URI uri = TellAddress.resolve(this.base.get(), "/models");
        if (uri == null) {
            throw TellFailure.noAddress();
        }
        Transport.Response response = this.exchange(this.transport, "GET", uri, headers(key), null, this.timeout);
        return switch (response.status()) {
            case 200 -> true;
            case 401, 403 -> false;
            default -> throw this.failure(response, "", key);
        };
    }

    /** A streamed POST: at least two minutes for the answer to start, since a local model may be slow to load. */
    private Transport.Response exchangeStreamed(Transport via, URI uri, Map<String, String> headers, String body,
                                                StreamedReply streamed) throws TellFailure, InterruptedException {
        Duration timeout = this.timeout.compareTo(Duration.ofSeconds(120)) > 0 ? this.timeout : Duration.ofSeconds(120);
        try {
            return via.stream("POST", uri, headers, body, timeout, streamed::line);
        } catch (HttpTimeoutException e) {
            throw TellFailure.timeout(this.serviceName());
        } catch (IOException e) {
            throw this.offline.apply(this.serviceName());
        }
    }

    /** A GET with its own timeout (Ollama's model list). */
    Transport.Response exchangeWith(URI uri, Duration timeout, Map<String, String> headers)
            throws TellFailure, InterruptedException {
        return this.exchange(this.transport, "GET", uri, headers, null, timeout);
    }

    private Transport.Response exchange(Transport via, String method, URI uri, Map<String, String> headers,
                                        @Nullable String body, Duration timeout) throws TellFailure, InterruptedException {
        try {
            return via.send(method, uri, headers, body, timeout);
        } catch (HttpTimeoutException e) {
            throw TellFailure.timeout(this.serviceName());
        } catch (IOException e) {
            throw this.offline.apply(this.serviceName());
        }
    }

    static Map<String, String> headers(@Nullable String key) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("content-type", "application/json");
        if (key != null && !key.isEmpty()) {
            headers.put("authorization", "Bearer " + key);
        }
        return headers;
    }

    private TellFailure failure(Transport.Response response, String model, @Nullable String key) {
        String service = this.serviceName();
        return switch (response.status()) {
            case 401 -> TellFailure.badKey(service);
            case 402 -> TellFailure.billing(service);
            case 403 -> TellFailure.notAllowed(model);
            case 404 -> TellFailure.noSuchModel(service, model);
            case 429 -> TellFailure.rateLimit(AnthropicModel.retryAfter(response));
            case 500, 502, 503, 504, 529 -> TellFailure.busy(service);
            default -> TellFailure.badRequest(service, TellKey.redact(AnthropicModel.errorMessage(response.body()), key));
        };
    }

    /** The first choice's tool calls, text, finish reason and usage. */
    static ModelReply parse(String body, String asked) throws TellFailure {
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
        JsonElement choicesElement = root.get("choices");
        if (choicesElement == null || !choicesElement.isJsonArray() || choicesElement.getAsJsonArray().isEmpty()
                || !choicesElement.getAsJsonArray().get(0).isJsonObject()) {
            throw TellFailure.unreadable();
        }
        JsonObject choice = choicesElement.getAsJsonArray().get(0).getAsJsonObject();
        String finish = string(choice, "finish_reason");
        if ("length".equals(finish)) {
            throw TellFailure.cutOff();
        }
        if ("content_filter".equals(finish)) {
            throw TellFailure.refusal();
        }
        JsonElement messageElement = choice.get("message");
        if (messageElement == null || !messageElement.isJsonObject()) {
            throw TellFailure.unreadable();
        }
        JsonObject message = messageElement.getAsJsonObject();
        String refusal = string(message, "refusal");
        if (refusal != null && !refusal.isBlank()) {
            throw TellFailure.refusal();
        }
        List<ModelReply.ToolCall> calls = new ArrayList<>();
        JsonElement toolCalls = message.get("tool_calls");
        if (toolCalls != null && toolCalls.isJsonArray()) {
            for (JsonElement element : toolCalls.getAsJsonArray()) {
                if (!element.isJsonObject()) {
                    continue;
                }
                JsonObject call = element.getAsJsonObject();
                JsonElement functionElement = call.get("function");
                if (functionElement == null || !functionElement.isJsonObject()) {
                    throw TellFailure.unreadable();
                }
                JsonObject function = functionElement.getAsJsonObject();
                String name = string(function, "name");
                if (name == null) {
                    throw TellFailure.unreadable();
                }
                String id = string(call, "id");
                calls.add(new ModelReply.ToolCall(id == null ? "" : id, name, arguments(function.get("arguments"))));
            }
        }
        String text = string(message, "content");
        String served = string(root, "model");
        return new ModelReply(finish == null ? "" : finish, calls, text == null ? "" : text, usage(root.get("usage")),
                served == null ? asked : served);
    }

    /** Arguments come as a JSON string (OpenAI) or an object (some local servers); null when unreadable. */
    private static @Nullable JsonObject arguments(@Nullable JsonElement arguments) {
        if (arguments == null || arguments.isJsonNull()) {
            return new JsonObject();
        }
        if (arguments.isJsonObject()) {
            return arguments.getAsJsonObject();
        }
        if (arguments.isJsonPrimitive() && arguments.getAsJsonPrimitive().isString()) {
            String text = arguments.getAsString();
            if (text.isBlank()) {
                return new JsonObject();
            }
            try {
                JsonElement parsed = JsonParser.parseString(text);
                return parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
            } catch (JsonParseException e) {
                return null;
            }
        }
        return null;
    }

    private static ModelReply.Usage usage(@Nullable JsonElement element) {
        if (element == null || !element.isJsonObject()) {
            return ModelReply.Usage.NONE;
        }
        JsonObject usage = element.getAsJsonObject();
        long prompt = number(usage, "prompt_tokens");
        long output = number(usage, "completion_tokens");
        long cached = 0;
        JsonElement details = usage.get("prompt_tokens_details");
        if (details != null && details.isJsonObject()) {
            cached = Math.min(prompt, number(details.getAsJsonObject(), "cached_tokens"));
        }
        return new ModelReply.Usage(prompt - cached, output, cached, 0);
    }

    static List<String> stringsAt(JsonArray array, String field) {
        List<String> out = new ArrayList<>();
        for (JsonElement element : array) {
            if (element.isJsonObject()) {
                String value = string(element.getAsJsonObject(), field);
                if (value != null && !value.isBlank()) {
                    out.add(value);
                }
            }
        }
        return out;
    }

    static @Nullable String string(JsonObject object, String name) {
        JsonElement value = object.get(name);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() ? value.getAsString() : null;
    }

    private static long number(JsonObject object, String name) {
        JsonElement value = object.get(name);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber() ? value.getAsLong() : 0;
    }
}
