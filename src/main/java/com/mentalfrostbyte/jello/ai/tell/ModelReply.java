package com.mentalfrostbyte.jello.ai.tell;

import com.google.gson.JsonObject;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * One answer from the model, before Jello checks anything in it.
 *
 * @param stopReason the provider's stop reason ("tool_use", "end_turn")
 * @param calls      tool calls in the order the model made them
 * @param text       any plain text the model wrote (normally none)
 * @param usage      tokens billed
 * @param model      the model that answered (a refusal fallback may differ from the one asked)
 */
public record ModelReply(String stopReason, List<ToolCall> calls, String text, Usage usage, String model) {
    public ModelReply {
        calls = List.copyOf(calls);
    }

    /** One tool call: the tool's name and its arguments as the model sent them (null when they weren't JSON). */
    public record ToolCall(String id, String name, @Nullable JsonObject input) {
    }

    /** Tokens for one answer. */
    public record Usage(long inputTokens, long outputTokens, long cacheReadTokens, long cacheWriteTokens) {
        public static final Usage NONE = new Usage(0, 0, 0, 0);

        public long allInput() {
            return this.inputTokens + this.cacheReadTokens + this.cacheWriteTokens;
        }
    }
}
