package com.mentalfrostbyte.jello.ai.tell;

import org.jspecify.annotations.Nullable;

/**
 * One provider: {@link AnthropicModel}, {@link OpenAiModel} or {@link OllamaModel}. All three get the same system
 * prompt and tools, and their answers go through the same parser and checker. Called on Tell Jello's own thread,
 * never the client thread.
 */
public interface TellModel {

    TellProvider provider();

    /** How errors name the service ("Anthropic", "openrouter.ai", "Ollama"). */
    String serviceName();

    /**
     * Sends one request and returns the model's tool calls.
     *
     * @param key   the saved key, or null when the provider takes none
     * @param model the model id ("claude-haiku-5-5", "gpt-…", "llama3.1:8b")
     */
    ModelReply ask(@Nullable String key, String model, String userMessage) throws TellFailure, InterruptedException;

    /**
     * Sends {@code call} with its own instructions, tools and turns (Build a module). Same retries and failures as
     * {@link #ask}. Providers without it turn the request down.
     */
    default ModelReply call(@Nullable String key, String model, ModelCall call) throws TellFailure, InterruptedException {
        throw TellFailure.badRequest(this.serviceName(), "");
    }

    /** True when the service accepts {@code key}; costs nothing. */
    boolean checkKey(@Nullable String key) throws TellFailure, InterruptedException;
}
