package com.mentalfrostbyte.jello.ai.tell.build;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.ai.tell.TellText;
import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What the model understood from the request (its {@code plan_module} call): the module's name and category, the key
 * words, the hooks it picked, and the blocks before any script exists. {@link #missing} says which part Jello can't
 * do yet ("Jello can't aim yet").
 *
 * @param words key words, each a piece of the request as typed, for the bubble and the stage chips
 * @param hooks the hooks it picked, as short labels ("Health changes")
 * @param when  WHEN blocks ("Health changes")
 * @param rules IF blocks ("Health below 6")
 * @param does  DO blocks ("Eat a golden apple")
 * @param tests tests it suggests on top of the engine's own
 */
public record ModulePlan(String name, String category, List<String> words, List<String> hooks, List<String> when,
                         List<String> rules, List<String> does, @Nullable Missing missing,
                         List<ModuleEngine.Scenario> tests) {
    public static final List<String> CATEGORIES = List.of("Combat", "Player", "Movement", "Render", "World", "Item", "Misc");
    static final int MAX_NAME = 28;
    static final int MAX_ITEMS = 6;
    static final int MAX_LABEL = 48;
    static final int MAX_REST = 200;
    static final int MAX_ANSWER = 180;

    public ModulePlan {
        words = List.copyOf(words);
        hooks = List.copyOf(hooks);
        when = List.copyOf(when);
        rules = List.copyOf(rules);
        does = List.copyOf(does);
        tests = List.copyOf(tests);
    }

    /** {@code category} ("Player") as the player reads it, in Jello's language ("Spieler"). */
    public static String categoryName(String category) {
        return switch (category.toLowerCase(Locale.ROOT)) {
            case "combat" -> JelloText.t("ai.build.category.combat", "Combat");
            case "player" -> JelloText.t("ai.build.category.player", "Player");
            case "movement" -> JelloText.t("ai.build.category.movement", "Movement");
            case "render" -> JelloText.t("ai.build.category.render", "Render");
            case "world" -> JelloText.t("ai.build.category.world", "World");
            case "item" -> JelloText.t("ai.build.category.item", "Item");
            default -> JelloText.t("ai.build.category.misc", "Misc");
        };
    }

    /**
     * The part that can't be built. {@code gap}, {@code rest} and {@code answer} are "" when the model left them out.
     *
     * @param kind   the kind of block it would be
     * @param part   its label ("Turn to face them")
     * @param reason why ("Jello can't aim yet")
     * @param gap    the same in the step's few words ("nothing turns your view")
     * @param rest   the request without that part, as the player would type it ("Tell me when a player comes near")
     * @param answer what Jello AI tells the player: what it can't do, and what it can build
     */
    public record Missing(ModuleEngine.Kind kind, String part, String reason, String gap, String rest, String answer) {
        public Missing(String part, String reason) {
            this(ModuleEngine.Kind.DO, part, reason, "", "", "");
        }
    }

    /**
     * What "Build the rest" sends for {@code request}: the request without the missing part; null when nothing is
     * missing or nothing that does something would be left.
     */
    public @Nullable String rest(String request) {
        if (this.missing == null) {
            return null;
        }
        if (!this.missing.rest().isEmpty()) {
            return this.missing.rest();
        }
        return this.does.isEmpty() ? null
                : JelloText.t("ai.build.rest.without", "{0} Leave this part out: {1}.", request, this.missing.part());
    }

    /** Reads the tool call's arguments; null when the name or a block list is missing. */
    public static @Nullable ModulePlan read(@Nullable JsonObject input) {
        if (input == null) {
            return null;
        }
        String name = TellText.oneLine(string(input, "name"), MAX_NAME);
        if (name.isEmpty()) {
            return null;
        }
        String category = string(input, "category");
        String picked = "Misc";
        for (String known : CATEGORIES) {
            if (known.equalsIgnoreCase(category.strip())) {
                picked = known;
            }
        }
        Missing missing = null;
        JsonElement m = input.get("missing");
        if (m != null && m.isJsonObject()) {
            String part = TellText.oneLine(string(m.getAsJsonObject(), "part"), MAX_LABEL);
            String reason = TellText.oneLine(string(m.getAsJsonObject(), "reason"), 80);
            if (!part.isEmpty() && !reason.isEmpty()) {
                ModuleEngine.Kind kind = switch (string(m.getAsJsonObject(), "kind").toLowerCase(Locale.ROOT)) {
                    case "when" -> ModuleEngine.Kind.WHEN;
                    case "if" -> ModuleEngine.Kind.IF;
                    default -> ModuleEngine.Kind.DO;
                };
                missing = new Missing(kind, part, reason, TellText.oneLine(string(m.getAsJsonObject(), "gap"), 60),
                        TellText.cut(string(m.getAsJsonObject(), "rest"), MAX_REST),
                        TellText.oneLine(string(m.getAsJsonObject(), "answer"), MAX_ANSWER));
            }
        }
        List<ModuleEngine.Scenario> tests = new ArrayList<>();
        JsonElement t = input.get("tests");
        if (t != null && t.isJsonArray()) {
            for (JsonElement e : t.getAsJsonArray()) {
                if (e.isJsonObject() && tests.size() < 3) {
                    JsonObject test = e.getAsJsonObject();
                    String given = TellText.oneLine(string(test, "given"), 80);
                    String expect = TellText.oneLine(string(test, "expect"), 80);
                    String event = TellText.oneLine(string(test, "event"), 60);
                    JsonElement acts = test.get("acts");
                    Boolean act = acts != null && acts.isJsonPrimitive() && acts.getAsJsonPrimitive().isBoolean()
                            ? acts.getAsBoolean() : null;
                    if (!given.isEmpty() && !expect.isEmpty()) {
                        tests.add(new ModuleEngine.Scenario(given, given, expect, event.isEmpty() ? null : event,
                                values(test.get("values")), act));
                    }
                }
            }
        }
        return new ModulePlan(name, picked, labels(input, "words"), labels(input, "hooks"),
                without(labels(input, "when"), missing), without(labels(input, "if"), missing),
                without(labels(input, "do"), missing), missing, tests);
    }

    /** This plan for a module that goes in {@code category}. */
    ModulePlan in(String category) {
        return new ModulePlan(this.name, category, this.words, this.hooks, this.when, this.rules, this.does, this.missing, this.tests);
    }

    /** The plan as the writer's next turn sees it: the blocks in order, without the tests. */
    String forScript() {
        StringBuilder out = new StringBuilder();
        out.append("Name: ").append(this.name).append('\n');
        out.append("Category: ").append(this.category).append('\n');
        this.when.forEach(w -> out.append("WHEN ").append(w).append('\n'));
        this.rules.forEach(r -> out.append("IF ").append(r).append('\n'));
        this.does.forEach(d -> out.append("DO ").append(d).append('\n'));
        return out.toString().strip();
    }

    /** The blocks Jello can do: the missing part isn't one, even when the model lists it as one. */
    private static List<String> without(List<String> labels, @Nullable Missing missing) {
        return missing == null ? labels : labels.stream().filter(l -> !l.equalsIgnoreCase(missing.part())).toList();
    }

    private static List<String> labels(JsonObject input, String field) {
        List<String> out = new ArrayList<>();
        JsonElement element = input.get(field);
        if (element != null && element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();
            for (JsonElement e : array) {
                if (e.isJsonPrimitive() && out.size() < MAX_ITEMS) {
                    String label = TellText.oneLine(e.getAsString(), MAX_LABEL);
                    if (!label.isEmpty()) {
                        out.add(label);
                    }
                }
            }
        }
        return out;
    }

    private static String string(JsonObject object, String field) {
        JsonElement value = object.get(field);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
    }

    /** A test's values: names to numbers (as decimals), true/false or short text; at most 12, anything else left out. */
    static java.util.Map<String, Object> values(@Nullable JsonElement element) {
        java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();
        if (element == null || !element.isJsonObject()) {
            return out;
        }
        for (java.util.Map.Entry<String, JsonElement> e : element.getAsJsonObject().entrySet()) {
            if (out.size() == 12 || e.getKey().isBlank() || e.getKey().length() > 60 || !e.getValue().isJsonPrimitive()) {
                continue;
            }
            com.google.gson.JsonPrimitive p = e.getValue().getAsJsonPrimitive();
            if (p.isBoolean()) {
                out.put(e.getKey(), p.getAsBoolean());
            } else if (p.isNumber()) {
                out.put(e.getKey(), p.getAsDouble());
            } else if (p.getAsString().length() <= 60) {
                out.put(e.getKey(), p.getAsString());
            }
        }
        return out;
    }
}
