package com.mentalfrostbyte.jello.ai.tell;

import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A model for the capture harness: canned answers, no network and no key. What it answers depends on the words:
 * "follow" gives board t03's three jobs, "chat" a job it can't do, a few words give a failure ("bad key", "offline",
 * "busy", "billing"), "spend" costs $1.002, anything else board t02's two jobs. Never used by the game itself.
 */
public final class TellDevModel implements TellModel {
    /** How Build a module's next scripts go wrong (board mb02, frames 4 and 5). */
    public enum Fault {
        NONE, SLOW, CHECK, TESTS
    }

    private static volatile Fault fault = Fault.NONE;
    /** "Call it Auto Golden Apple Eater." */
    private static final Pattern NAME = Pattern.compile("(?:Call it|Nenn es) ([A-Za-z0-9 ]{1,40})\\.");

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

    /** The capture harness: makes the scripts after this stop half way, fail the check or fail a test. */
    public static void fault(Fault next) {
        fault = next;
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
     * "face" plans a module with a part Jello has no hook for (board mb02, frame 1), and its "Build the rest" the part
     * that is left; "say gg" writes one a server's rules can ban (frame 2); {@link #fault} makes a script stop half way,
     * fail its check or fail a test. Asked to answer in German, Auto Apple's plan comes back in German, its words from the
     * German request ("Wenn meine Gesundheit unter 6 fällt, iss einen goldenen Apfel. Nicht, wenn ein Menü offen ist.").
     * A request with "Call it …." ("Nenn es …." in German) gets that name.
     */
    @Override
    public ModelReply call(@Nullable String key, String model, ModelCall call) throws TellFailure {
        if (call.onSent() != null) {
            call.onSent().sent(this.serviceName(), TellModels.displayName(this.provider, model));
        }
        String asked = call.turns().get(call.turns().size() - 1).text().toLowerCase(Locale.ROOT);
        String first = call.turns().get(0).text().toLowerCase(Locale.ROOT);
        ModelReply.Usage usage = new ModelReply.Usage(1200, 260, 2400, 0);
        if (call.tools().stream().anyMatch(t -> t.name().equals(com.mentalfrostbyte.jello.ai.tell.build.ModulePrompt.PLAN_TOOL))) {
            String plan;
            if (asked.contains("face")) {
                plan = "{\"name\":\"Face Nearby Players\",\"category\":\"Combat\",\"words\":[\"player near\",\"turn\",\"face them\"],"
                        + "\"hooks\":[\"Player comes near\"],\"when\":[\"A player comes near\"],\"if\":[],\"do\":[],"
                        + "\"missing\":{\"part\":\"Turn to face them\",\"kind\":\"do\",\"reason\":\"Jello can't aim yet\","
                        + "\"gap\":\"nothing turns your view\",\"rest\":\"Tell me when a player comes near.\","
                        + "\"answer\":\"Jello can't aim yet, so I can't make it turn you. I can build the part that tells you when"
                        + " a player comes near.\"},\"tests\":[]}";
            } else if (asked.contains("player comes near")) {
                plan = "{\"name\":\"Player Alert\",\"category\":\"Misc\",\"words\":[\"tell me\",\"player near\"],"
                        + "\"hooks\":[\"Player comes near\",\"Show a notification\"],\"when\":[\"A player comes near\"],\"if\":[],"
                        + "\"do\":[\"Tell you\"],\"tests\":[]}";
            } else if (asked.contains("say gg")) {
                plan = "{\"name\":\"Say GG\",\"category\":\"Misc\",\"words\":[\"win\",\"say gg\",\"chat\"],"
                        + "\"hooks\":[\"Chat message arrives\",\"Send chat\"],\"when\":[\"A chat message arrives\"],"
                        + "\"if\":[\"Message contains \\\"you won\\\"\"],\"do\":[\"Send \\\"gg\\\" in chat\"],\"tests\":[]}";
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
                        + "\"if\":[\"Health below 6\",\"No menu open\"],\"do\":[\"Eat a golden apple\"],\"tests\":["
                        + (fault != Fault.TESTS ? "" : "{\"given\":\"Health 12, no menu open\",\"expect\":\"Eats\","
                        + "\"event\":\"health.changed\",\"values\":{\"player.health\":12,\"screen.open\":false},\"acts\":true}") + "]}";
            }
            plan = named(plan, call);
            return new ModelReply("tool_use", List.of(call(com.mentalfrostbyte.jello.ai.tell.build.ModulePrompt.PLAN_TOOL, plan)), "",
                    usage, model);
        }
        String script = first.contains("double jump fly") || first.contains("\"fly\"") || first.contains(" fly")
                ? "module \"Double Jump Fly\" in Movement\n\non jump.double {\n  player.fly()\n}"
                : first.contains("say gg") ? "module \"Say GG\" in Misc\n\non chat.received {\n"
                + "  if not contains(event.message, \"you won\"): stop\n  chat.send(\"gg\")\n}"
                : first.contains("player comes near") ? "module \"Player Alert\" in Misc\n\non player.near(16) {\n"
                + "  toast(\"A player is near\")\n}"
                : "module \"Auto Apple\" in Player\n\nsetting below = slider(6, 1, 19)\n\non health.changed {\n"
                + "  if player.health >= below: stop\n  if screen.open: stop\n  inventory.eat(\"golden_apple\")\n}";
        script = named(script, call);
        if (fault == Fault.CHECK) {
            // Two problems, then one that stays: the item without its quotes.
            script = script.replace("\"golden_apple\"", "golden_apple");
            if (call.turns().size() == 1) {
                script = script.replace("screen.open", "screen.opens");
            }
        }
        String text = "```jello\n" + script + "\n```";
        int end = fault == Fault.SLOW ? text.length() * 2 / 3 : text.length();
        if (call.onText() != null) {
            for (int at = 12; at < end; at += 12) {
                call.onText().accept(text.substring(0, at));
            }
            if (fault != Fault.SLOW) {
                call.onText().accept(text);
            }
        }
        if (fault == Fault.SLOW) {
            throw TellFailure.timeout(this.serviceName());
        }
        return new ModelReply("end_turn", List.of(), text, usage, model);
    }

    /** {@code answer} with the name the request asks for, so a capture can have a long one. */
    private static String named(String answer, ModelCall call) {
        Matcher asked = NAME.matcher(call.turns().get(0).text());
        return asked.find() ? answer.replace("\"Auto Apple\"", "\"" + asked.group(1) + "\"") : answer;
    }
}
