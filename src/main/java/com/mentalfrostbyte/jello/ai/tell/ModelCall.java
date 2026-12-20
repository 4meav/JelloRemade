package com.mentalfrostbyte.jello.ai.tell;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

/**
 * One request with its own instructions, tools and turns, for Tell Jello's other features (Build a module): the
 * same provider, key, cost and spending cap as Tell Jello's box, through {@link TellJello#call}. The key is never in
 * here.
 *
 * @param system    the instructions, cached where the provider caches
 * @param tools     tools the model may call (none: it answers in text)
 * @param turns     the conversation so far, starting and ending with the player's side
 * @param maxTokens the longest answer
 * @param onText    gets the answer's text so far while it streams (the code panel), or null; client code must hop
 *                  threads itself
 * @param onSent    told each time this really goes out ("What was sent"), or null
 */
public record ModelCall(String system, List<Tool> tools, List<Turn> turns, int maxTokens, @Nullable Consumer<String> onText,
                        @Nullable OnSent onSent) {
    public ModelCall {
        tools = List.copyOf(tools);
        turns = List.copyOf(turns);
        if (turns.isEmpty() || !turns.get(0).user() || !turns.get(turns.size() - 1).user()) {
            throw new IllegalArgumentException("A call starts and ends with the player's turn");
        }
    }

    public ModelCall(String system, List<Tool> tools, List<Turn> turns, int maxTokens, @Nullable Consumer<String> onText) {
        this(system, tools, turns, maxTokens, onText, null);
    }

    /**
     * Hears of a request once it has left: to whom ("Anthropic") and which model was asked ("Opus 5.5"). Once more when
     * a busy service gets the same request again; never for one that was refused before it went out or found no
     * connection.
     */
    @FunctionalInterface
    public interface OnSent {
        void sent(String service, String model);
    }

    /** The same call, telling {@code listener} each time it goes out. */
    public ModelCall onSent(OnSent listener) {
        return new ModelCall(this.system, this.tools, this.turns, this.maxTokens, this.onText, listener);
    }

    /** {@code transport} for this call: {@link #onSent} hears of every request that leaves through it. */
    Transport noting(Transport transport, String service, String model) {
        return this.onSent == null ? transport : Transport.noting(transport, () -> this.onSent.sent(service, model));
    }

    /** One tool: its name, what it is for, and its arguments as JSON Schema. */
    public record Tool(String name, String description, JsonObject schema) {
    }

    /** One turn: the player's side (Jello's message) or the model's earlier answer. */
    public record Turn(boolean user, String text) {
        public static Turn user(String text) {
            return new Turn(true, text);
        }

        public static Turn model(String text) {
            return new Turn(false, text);
        }
    }

    /** Anthropic's Messages API body; {@code fallback} asks for the server-side refusal fallback. */
    public JsonObject anthropicBody(TellModels.Model model, boolean fallback) {
        JsonObject body = new JsonObject();
        body.addProperty("model", model.id());
        body.addProperty("max_tokens", this.maxTokens);
        JsonObject output = new JsonObject();
        output.addProperty("effort", TellRequest.EFFORT);
        body.add("output_config", output);

        JsonObject system = new JsonObject();
        system.addProperty("type", "text");
        system.addProperty("text", this.system);
        JsonObject cache = new JsonObject();
        cache.addProperty("type", "ephemeral");
        system.add("cache_control", cache);
        JsonArray systemBlocks = new JsonArray();
        systemBlocks.add(system);
        body.add("system", systemBlocks);

        if (!this.tools.isEmpty()) {
            JsonArray tools = new JsonArray();
            for (Tool tool : this.tools) {
                JsonObject t = new JsonObject();
                t.addProperty("name", tool.name());
                t.addProperty("description", tool.description());
                t.add("input_schema", tool.schema().deepCopy());
                tools.add(t);
            }
            body.add("tools", tools);
            JsonObject choice = new JsonObject();
            choice.addProperty("type", "auto");
            body.add("tool_choice", choice);
        }

        JsonArray messages = new JsonArray();
        for (Turn turn : this.turns) {
            JsonObject message = new JsonObject();
            message.addProperty("role", turn.user() ? "user" : "assistant");
            message.addProperty("content", turn.text());
            messages.add(message);
        }
        body.add("messages", messages);
        if (fallback && model.refusalFallback()) {
            body.addProperty("fallbacks", "default");
        }
        return body;
    }

    /** The Chat Completions body for OpenAI-compatible services and Ollama; not streamed. */
    public JsonObject chatBody(String model) {
        JsonObject body = new JsonObject();
        body.addProperty("model", model);
        JsonArray messages = new JsonArray();
        JsonObject system = new JsonObject();
        system.addProperty("role", "system");
        system.addProperty("content", this.system);
        messages.add(system);
        for (Turn turn : this.turns) {
            JsonObject message = new JsonObject();
            message.addProperty("role", turn.user() ? "user" : "assistant");
            message.addProperty("content", turn.text());
            messages.add(message);
        }
        body.add("messages", messages);
        if (!this.tools.isEmpty()) {
            JsonArray tools = new JsonArray();
            for (Tool tool : this.tools) {
                JsonObject function = new JsonObject();
                function.addProperty("name", tool.name());
                function.addProperty("description", tool.description());
                function.add("parameters", tool.schema().deepCopy());
                JsonObject wrapped = new JsonObject();
                wrapped.addProperty("type", "function");
                wrapped.add("function", function);
                tools.add(wrapped);
            }
            body.add("tools", tools);
            body.addProperty("tool_choice", "auto");
        }
        body.addProperty("max_tokens", this.maxTokens);
        body.addProperty("stream", false);
        return body;
    }
}
