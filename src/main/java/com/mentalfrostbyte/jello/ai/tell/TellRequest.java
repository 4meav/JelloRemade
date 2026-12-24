package com.mentalfrostbyte.jello.ai.tell;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/**
 * Request bodies: Anthropic's Messages API (PLAN.md section 2) and Chat Completions (section 15.1). The key is never in
 * here: it goes in a header.
 */
public final class TellRequest {
    /** What the player typed is cut to this many characters. */
    public static final int MAX_TEXT = 200;
    public static final int MAX_TOKENS = 2048;
    public static final String EFFORT = "low";

    /** Escapes {@code <} and {@code >} in names, so nothing in the game block can close it. */
    private static final Gson GSON = new Gson();

    private TellRequest() {
    }

    /** What the player typed, as one line of at most {@link #MAX_TEXT} characters. */
    public static String cleanText(String typed) {
        return TellText.cut(typed, MAX_TEXT);
    }

    /** The one user message: the game block as JSON, then the request. */
    public static String userMessage(String typed, GameFacts facts) {
        JsonObject game = new JsonObject();
        game.addProperty("dimension", facts.dimension());
        JsonArray places = new JsonArray();
        facts.places().forEach(places::add);
        game.add("places", places);
        JsonArray recent = new JsonArray();
        facts.recent().forEach(recent::add);
        game.add("recent", recent);
        if (facts.inventory() != null) {
            game.addProperty("inventory", facts.inventory());
        }
        if (facts.design() != null) {
            game.addProperty("design", TellText.cut(facts.design(), 40));
        }
        return "<game>\n" + GSON.toJson(game) + "\n</game>\n<request>" + cleanText(typed) + "</request>";
    }

    /**
     * The request body.
     *
     * @param fallback ask for the server-side refusal fallback (only models that offer it; PLAN.md question 3)
     */
    public static JsonObject body(TellModels.Model model, String userMessage, boolean fallback) {
        JsonObject body = new JsonObject();
        body.addProperty("model", model.id());
        body.addProperty("max_tokens", MAX_TOKENS);

        JsonObject output = new JsonObject();
        output.addProperty("effort", EFFORT);
        body.add("output_config", output);

        JsonObject system = new JsonObject();
        system.addProperty("type", "text");
        system.addProperty("text", TellPrompt.SYSTEM);
        JsonObject cache = new JsonObject();
        cache.addProperty("type", "ephemeral");
        system.add("cache_control", cache);
        JsonArray systemBlocks = new JsonArray();
        systemBlocks.add(system);
        body.add("system", systemBlocks);

        body.add("tools", TellPrompt.tools());
        JsonObject choice = new JsonObject();
        choice.addProperty("type", "auto");
        body.add("tool_choice", choice);

        JsonObject message = new JsonObject();
        message.addProperty("role", "user");
        message.addProperty("content", userMessage);
        JsonArray messages = new JsonArray();
        messages.add(message);
        body.add("messages", messages);

        if (fallback && model.refusalFallback()) {
            body.addProperty("fallbacks", "default");
        }
        return body;
    }

    /** The Chat Completions body for OpenAI-compatible services and Ollama: same prompt, same tools, not streamed. */
    public static JsonObject chatBody(String model, String userMessage) {
        JsonObject body = new JsonObject();
        body.addProperty("model", model);
        JsonArray messages = new JsonArray();
        JsonObject system = new JsonObject();
        system.addProperty("role", "system");
        system.addProperty("content", TellPrompt.SYSTEM);
        messages.add(system);
        JsonObject user = new JsonObject();
        user.addProperty("role", "user");
        user.addProperty("content", userMessage);
        messages.add(user);
        body.add("messages", messages);
        body.add("tools", TellPrompt.functionTools());
        body.addProperty("tool_choice", "auto");
        body.addProperty("stream", false);
        return body;
    }

    public static String json(JsonObject body) {
        return GSON.toJson(body);
    }
}
