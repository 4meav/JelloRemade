package com.mentalfrostbyte.jello.ai.tell;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

/**
 * Reads a streamed text answer, one server-sent-events line at a time: Anthropic's Messages events or Chat
 * Completions chunks. Each new piece of text goes to {@code onText} as the whole text so far; {@link #reply} gives the
 * finished answer with its stop reason and usage. Tool calls aren't streamed: a streamed call has no tools.
 */
final class StreamedReply {
    private final boolean anthropic;
    private final Consumer<String> onText;
    private final StringBuilder text = new StringBuilder();
    private @Nullable String stop;
    private @Nullable String model;
    private long input;
    private long output;
    private long cacheRead;
    private long cacheWrite;
    private @Nullable String error;

    StreamedReply(boolean anthropic, Consumer<String> onText) {
        this.anthropic = anthropic;
        this.onText = onText;
    }

    /** One line of the answer; anything but {@code data:} lines is skipped. */
    void line(String line) {
        if (!line.startsWith("data:")) {
            return;
        }
        String data = line.substring(5).strip();
        if (data.isEmpty() || data.equals("[DONE]")) {
            return;
        }
        JsonObject event;
        try {
            JsonElement parsed = JsonParser.parseString(data);
            if (!parsed.isJsonObject()) {
                return;
            }
            event = parsed.getAsJsonObject();
        } catch (JsonParseException e) {
            return;
        }
        if (this.anthropic) {
            this.anthropicEvent(event);
        } else {
            this.chatChunk(event);
        }
    }

    private void anthropicEvent(JsonObject event) {
        String type = string(event, "type");
        if ("message_start".equals(type) && event.get("message") instanceof JsonObject message) {
            this.model = string(message, "model");
            if (message.get("usage") instanceof JsonObject usage) {
                this.input = number(usage, "input_tokens");
                this.cacheRead = number(usage, "cache_read_input_tokens");
                this.cacheWrite = number(usage, "cache_creation_input_tokens");
                this.output = number(usage, "output_tokens");
            }
        } else if ("content_block_delta".equals(type) && event.get("delta") instanceof JsonObject delta
                && "text_delta".equals(string(delta, "type"))) {
            this.add(string(delta, "text"));
        } else if ("message_delta".equals(type)) {
            if (event.get("delta") instanceof JsonObject delta && string(delta, "stop_reason") != null) {
                this.stop = string(delta, "stop_reason");
            }
            if (event.get("usage") instanceof JsonObject usage) {
                this.output = Math.max(this.output, number(usage, "output_tokens"));
            }
        } else if ("error".equals(type)) {
            this.error = event.get("error") instanceof JsonObject e ? string(e, "type") : "error";
        }
    }

    private void chatChunk(JsonObject chunk) {
        if (string(chunk, "model") != null) {
            this.model = string(chunk, "model");
        }
        if (chunk.get("choices") instanceof com.google.gson.JsonArray choices && !choices.isEmpty()
                && choices.get(0) instanceof JsonObject choice) {
            if (choice.get("delta") instanceof JsonObject delta) {
                this.add(string(delta, "content"));
            }
            if (string(choice, "finish_reason") != null) {
                this.stop = string(choice, "finish_reason");
            }
        }
        if (chunk.get("usage") instanceof JsonObject usage) {
            long prompt = number(usage, "prompt_tokens");
            long cached = usage.get("prompt_tokens_details") instanceof JsonObject details
                    ? Math.min(prompt, number(details, "cached_tokens")) : 0;
            this.input = prompt - cached;
            this.cacheRead = cached;
            this.output = number(usage, "completion_tokens");
        }
        if (chunk.get("error") != null) {
            this.error = "error";
        }
    }

    private void add(@Nullable String piece) {
        if (piece != null && !piece.isEmpty()) {
            this.text.append(piece);
            this.onText.accept(this.text.toString());
        }
    }

    /** The finished answer; refusals, cut-offs and a stream that broke off fail as a whole answer would. */
    ModelReply reply(String asked, String service) throws TellFailure {
        if (this.error != null) {
            throw "overloaded_error".equals(this.error) || "api_error".equals(this.error)
                    ? TellFailure.busy(service) : TellFailure.unreadable();
        }
        if ("refusal".equals(this.stop) || "content_filter".equals(this.stop)) {
            throw TellFailure.refusal();
        }
        if ("max_tokens".equals(this.stop) || "length".equals(this.stop)) {
            throw TellFailure.cutOff();
        }
        if (this.stop == null) {
            throw TellFailure.unreadable();
        }
        return new ModelReply(this.stop, List.of(), this.text.toString(),
                new ModelReply.Usage(this.input, this.output, this.cacheRead, this.cacheWrite),
                this.model == null ? asked : this.model);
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
