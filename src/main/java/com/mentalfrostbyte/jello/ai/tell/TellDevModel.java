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

    /**
     * Build a module's canned answers: a plan for Auto Apple (board mb01), then its script, typed out in small pieces.
     * "aim" plans a module with a part Jello has no hook for (board mb02, frame 1); "fly" writes one this server's
     * rules block (frame 2). Asked to answer in German, Auto Apple's plan comes back in German, its words from the
     * German request ("Wenn meine Gesundheit unter 6 fällt, iss einen goldenen Apfel. Nicht, wenn ein Menü offen ist.").
     */
    @Override
    public ModelReply call(@Nullable String key, String model, ModelCall call) {
        String asked = call.turns().get(call.turns().size() - 1).text().toLowerCase(Locale.ROOT);
        String first = call.turns().get(0).text().toLowerCase(Locale.ROOT);
        ModelReply.Usage usage = new ModelReply.Usage(1200, 260, 2400, 0);
        if (call.tools().stream().anyMatch(t -> t.name().equals(com.mentalfrostbyte.jello.ai.tell.build.ModulePrompt.PLAN_TOOL))) {
            String plan;
            if (asked.contains("aim") || asked.contains("face")) {
                plan = "{\"name\":\"Face Nearby Players\",\"category\":\"Combat\",\"words\":[\"player\",\"near\",\"face them\"],"
                        + "\"hooks\":[\"Player comes near\"],\"when\":[\"A player comes near\"],\"if\":[],\"do\":[\"Face them\"],"
                        + "\"missing\":{\"part\":\"Turning your view\",\"reason\":\"Jello can't aim yet\"},\"tests\":[]}";
            } else if (asked.contains("fly")) {
                plan = "{\"name\":\"Double Jump Fly\",\"category\":\"Movement\",\"words\":[\"double jump\",\"fly\"],"
                        + "\"hooks\":[\"Double-tap jump\",\"Start flying\"],\"when\":[\"You double-tap jump\"],\"if\":[],"
                        + "\"do\":[\"Start flying\"],\"tests\":[]}";
            } else if (asked.contains("answer in german")) {
                plan = "{\"name\":\"Auto Apple\",\"category\":\"Player\","
                        + "\"words\":[\"Gesundheit\",\"unter 6\",\"goldenen Apfel\",\"Nicht, wenn ein Menü offen ist\"],"
                        + "\"hooks\":[\"Gesundheit ändert sich\",\"Menü offen\",\"Item essen\"],\"when\":[\"Gesundheit ändert sich\"],"
                        + "\"if\":[\"Gesundheit unter 6\",\"Kein Menü offen\"],\"do\":[\"Goldenen Apfel essen\"],\"tests\":[]}";
            } else {
                plan = "{\"name\":\"Auto Apple\",\"category\":\"Player\","
                        + "\"words\":[\"health\",\"below 6\",\"golden apple\",\"Not while a menu is open\"],"
                        + "\"hooks\":[\"Health changes\",\"Screen open\",\"Eat item\"],\"when\":[\"Health changes\"],"
                        + "\"if\":[\"Health below 6\",\"No menu open\"],\"do\":[\"Eat a golden apple\"],\"tests\":[]}";
            }
            return new ModelReply("tool_use", List.of(call(com.mentalfrostbyte.jello.ai.tell.build.ModulePrompt.PLAN_TOOL, plan)), "",
                    usage, model);
        }
        String script = first.contains("double jump fly") || first.contains("\"fly\"") || first.contains(" fly")
                ? "module \"Double Jump Fly\" in Movement\n\non jump.double {\n  player.fly()\n}"
                : "module \"Auto Apple\" in Player\n\nsetting below = slider(6, 1, 19)\n\non health.changed {\n"
                + "  if player.health >= below: stop\n  if screen.open: stop\n  inventory.eat(\"golden_apple\")\n}";
        String text = "```jello\n" + script + "\n```";
        if (call.onText() != null) {
            for (int at = 12; at < text.length(); at += 12) {
                call.onText().accept(text.substring(0, at));
            }
            call.onText().accept(text);
        }
        return new ModelReply("end_turn", List.of(), text, usage, model);
    }
}
