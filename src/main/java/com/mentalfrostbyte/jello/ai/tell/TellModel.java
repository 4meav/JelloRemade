package com.mentalfrostbyte.jello.ai.tell;

/**
 * An AI model provider. Beta 5 has {@link AnthropicModel} only (PLAN.md question 1); another provider is one more
 * class. Called on Tell Jello's own thread, never the client thread.
 */
public interface TellModel {

    /** The provider's name for Settings ("Anthropic"). */
    String provider();

    /** Sends one request and returns the model's tool calls. */
    ModelReply ask(String key, TellModels.Model model, String userMessage) throws TellFailure, InterruptedException;

    /** True when the provider accepts {@code key}; costs nothing. */
    boolean checkKey(String key) throws TellFailure, InterruptedException;
}
