package com.mentalfrostbyte.jello.ai.tell;

import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A model for the capture harness: canned answers, no network and no key. What it answers depends on the words:
 * "follow" gives board t03's three jobs, "chat" a job it can't do, a few words give a failure ("bad key", "offline",
 * "busy", "billing"), anything else board t02's two jobs. Never used by the game itself.
 */
public final class TellDevModel implements TellModel {
    @Override
    public TellProvider provider() {
        return TellProvider.ANTHROPIC;
    }

    @Override
    public String serviceName() {
        return AnthropicModel.SERVICE;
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

        return new ModelReply("tool_use", calls, "", new ModelReply.Usage(212, 212, 2219, 0), model);
    }

    @Override
    public boolean checkKey(@Nullable String key) {
        return true;
    }

    private static ModelReply.ToolCall call(String name, String input) {
        return new ModelReply.ToolCall("dev_" + name, name, JsonParser.parseString(input).getAsJsonObject());
    }
}
