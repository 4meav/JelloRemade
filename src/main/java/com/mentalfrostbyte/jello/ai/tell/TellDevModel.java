package com.mentalfrostbyte.jello.ai.tell;

import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A model for the capture harness: canned answers, no network and no key. What it answers depends on the words:
 * "follow" gives board t03's three jobs, "chat" a job it can't do, a few words give a failure ("bad key", "offline",
 * "busy", "billing"), "spend" costs $1.002, anything else board t02's two jobs. Never used by the game itself.
 */
public final class TellDevModel implements TellModel {
    private final TellProvider provider;
    private final String service;

    /** Anthropic's canned answers. */
    public TellDevModel() {
        this(TellProvider.ANTHROPIC, AnthropicModel.SERVICE);
    }

    /** Canned answers as {@code provider}, named {@code service} in lines ("openrouter.ai"). */
    public TellDevModel(TellProvider provider, String service) {
        this.provider = provider;
        this.service = service;
    }

    @Override
    public TellProvider provider() {
        return this.provider;
    }

    @Override
    public String serviceName() {
        return this.service;
    }

    @Override
    public ModelReply ask(@Nullable String key, String model, String userMessage) throws TellFailure {
        String words = userMessage.toLowerCase(Locale.ROOT);
        String service = this.serviceName();
        if (words.contains("bad key")) {
            throw TellFailure.badKey(service);
        }
        if (words.contains("offline")) {
            throw TellFailure.offline(service);
        }
        if (words.contains("busy")) {
            throw TellFailure.rateLimit(20);
        }
        if (words.contains("billing")) {
            throw TellFailure.billing(service);
        }

        List<ModelReply.ToolCall> calls = new ArrayList<>();
        if (words.contains("follow")) {
            calls.add(call("follow", "{\"target\":\"Kaito\",\"kind\":\"player\"}"));
            calls.add(call("mine", "{\"blocks\":[\"diamond\"]}"));
            calls.add(call("go_to", "{\"place\":\"base\"}"));
        } else if (words.contains("chat")) {
            calls.add(call("cannot_do", "{\"reason\":\"not_a_job\",\"message\":\"Saying things in chat isn't a Jello AI job.\"}"));
        } else {
            calls.add(call("mine", "{\"blocks\":[\"iron\"],\"count\":20}"));
            calls.add(call("go_to", "{\"place\":\"Home\"}"));
        }

        // "spend": ten million tokens in on Haiku 5.5, $1.002, so the default $1.00 cap is reached (board t05e).
        ModelReply.Usage usage = words.contains("spend") ? new ModelReply.Usage(10_000_000, 4_000, 0, 0)
                : new ModelReply.Usage(212, 212, 2219, 0);
        return new ModelReply("tool_use", calls, "", usage, model);
    }

    @Override
    public boolean checkKey(@Nullable String key) {
        return true;
    }

    private static ModelReply.ToolCall call(String name, String input) {
        return new ModelReply.ToolCall("dev_" + name, name, JsonParser.parseString(input).getAsJsonObject());
    }
}
