package com.mentalfrostbyte.jello.ai.tell.build;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.ai.tell.ModelCall;
import com.mentalfrostbyte.jello.ai.tell.TellText;
import com.mentalfrostbyte.jello.i18n.JelloLanguage;
import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * What Build a module sends: one system prompt built from the engine's catalogue, a {@code plan_module} call to
 * understand the request, then plain-text turns that write and fix the script. Nothing from the world is sent: only
 * what the player typed and the script so far.
 */
public final class ModulePrompt {
    public static final String PLAN_TOOL = "plan_module";
    /** What the player typed is cut to this many characters. */
    public static final int MAX_REQUEST = 400;
    static final int PLAN_TOKENS = 1024;
    static final int WRITE_TOKENS = 4096;
    /** Scripts longer than this many lines are cut. */
    static final int MAX_LINES = 200;

    /** {@code module "Auto Apple" in Player}, up to its category. */
    private static final Pattern HEADER = Pattern.compile("(?m)^(\\s*module\\s+\"[^\"\\n]*\"\\s+in\\s+)\\w+");

    private ModulePrompt() {
    }

    /** The instructions, with the engine's catalogue at the end so the provider can cache it whole. */
    public static String system(String catalogue) {
        return """
                You write modules for Jello, a Minecraft client, in Jello script. A module only uses Jello's hooks: it \
                can't touch files, the network or other programs.

                You work in steps, and each message says which one.
                - Plan: call plan_module once. Pick only hooks, conditions and actions from the catalogue. If a part of \
                the request needs something the catalogue doesn't have, put only that part in "missing" and leave it out \
                of the hooks and blocks; the rest of the plan is what Jello can do.
                - Write: answer with the whole script in one ```jello block and nothing else. Use only what the \
                catalogue lists. Numbers the player may want to change become settings.
                - Fix: you get the check's problems or failed tests by line. Fix them and send the whole script again \
                in one ```jello block.

                Names are short and in Title Case, like the modules in Jello's Click GUI ("Auto Apple").

                <catalogue>
                """ + catalogue.strip() + "\n</catalogue>";
    }

    /** The plan_module tool. */
    public static ModelCall.Tool planTool() {
        JsonObject props = new JsonObject();
        props.add("name", str("The module's name, Title Case, at most 3 words."));
        JsonObject category = str("Its Click GUI category.");
        JsonArray categories = new JsonArray();
        ModulePlan.CATEGORIES.forEach(categories::add);
        category.add("enum", categories);
        props.add("category", category);
        props.add("words", list("Up to 5 key words or phrases, each copied exactly as it appears in the request."));
        props.add("hooks", list("The catalogue hooks it uses, as short labels (\"Health changes\", \"Screen open\", \"Eat item\")."));
        props.add("when", list("WHEN blocks: what starts it (\"Health changes\")."));
        props.add("if", list("IF blocks: each condition (\"Health below 6\", \"No menu open\")."));
        props.add("do", list("DO blocks: what it does (\"Eat a golden apple\")."));
        JsonObject missing = new JsonObject();
        missing.addProperty("type", "object");
        missing.addProperty("description", "Only when a part needs something the catalogue doesn't have.");
        JsonObject missingProps = new JsonObject();
        missingProps.add("part", str("That part, as a block label (\"Turn to face them\")."));
        JsonObject kind = str("The kind of block it would be.");
        kind.add("enum", strings("when", "if", "do"));
        missingProps.add("kind", kind);
        missingProps.add("reason", str("Why, starting \"Jello can't\" (\"Jello can't aim yet\")."));
        missingProps.add("gap", str("What no hook does, starting \"nothing\" (\"nothing turns your view\")."));
        missingProps.add("rest", str("The request without that part, as the player would type it and useful on its own "
                + "(\"Tell me when a player comes near\"); empty when nothing useful is left."));
        missingProps.add("answer", str("One or two short sentences to the player: what you can't do, and what you can build "
                + "(\"Jello can't aim yet, so I can't make it turn you. I can build the part that tells you when a player "
                + "comes near.\")."));
        missing.add("properties", missingProps);
        missing.add("required", strings("part", "kind", "reason", "gap", "rest", "answer"));
        props.add("missing", missing);
        JsonObject test = new JsonObject();
        test.addProperty("type", "object");
        JsonObject testProps = new JsonObject();
        testProps.add("given", str("What happens (\"Health drops to 5, inventory open\")."));
        testProps.add("expect", str("What the module should do (\"Waits\")."));
        testProps.add("event", str("The catalogue event it starts from, as the script will use it (\"health.changed\")."));
        JsonObject values = new JsonObject();
        values.addProperty("type", "object");
        values.addProperty("description", "The catalogue reads' values in it, by name: {\"player.health\": 5, \"screen.open\": true}.");
        testProps.add("values", values);
        JsonObject acts = new JsonObject();
        acts.addProperty("type", "boolean");
        acts.addProperty("description", "True when the module should act, false when it should do nothing.");
        testProps.add("acts", acts);
        test.add("properties", testProps);
        test.add("required", strings("given", "expect"));
        JsonObject tests = new JsonObject();
        tests.addProperty("type", "array");
        tests.addProperty("description", "Up to 3 extra tests worth running.");
        tests.add("items", test);
        props.add("tests", tests);

        JsonObject schema = new JsonObject();
        schema.addProperty("type", "object");
        schema.add("properties", props);
        schema.add("required", strings("name", "category", "words", "hooks", "when", "if", "do"));
        return new ModelCall.Tool(PLAN_TOOL, "Plans the module: name, category, key words and its blocks.", schema);
    }

    /** The player's request as one line of at most {@link #MAX_REQUEST} characters. */
    public static String clean(String typed) {
        return TellText.cut(typed, MAX_REQUEST);
    }

    /**
     * Plan: the request, and for a change, the script it changes; in Jello's language. {@code category} is where the
     * player wants it ("Player"), or null when the model picks.
     */
    public static ModelCall plan(String system, String request, @Nullable String current, @Nullable String category) {
        return plan(system, request, current, category, JelloText.language());
    }

    /**
     * Plan in {@code language}: the labels, tests and reason the player reads come back in it. The name stays English,
     * like every Jello module's, and the key words stay as typed. One short line, and none in English: it costs on every
     * build.
     */
    public static ModelCall plan(String system, String request, @Nullable String current, @Nullable String category,
                                 JelloLanguage language) {
        String text = current == null
                ? "Plan this module.\n<request>" + clean(request) + "</request>"
                : "Plan this change to the module.\n<script>\n" + current.strip() + "\n</script>\n<change>"
                + clean(request) + "</change>";
        if (category != null) {
            text += "\nIts category is " + category + ".";
        }
        if (language != JelloLanguage.ENGLISH) {
            text += "\nAnswer in " + language.englishName() + ", except the name (English) and words (as typed).";
        }
        return new ModelCall(system, List.of(planTool()), List.of(ModelCall.Turn.user(text)), PLAN_TOKENS, null);
    }

    /** Write: the request and the plan; for a change, the script to change. */
    public static String writeTurn(String request, ModulePlan plan, @Nullable String current) {
        StringBuilder out = new StringBuilder("Write the script.\n<request>").append(clean(request)).append("</request>\n<plan>\n")
                .append(plan.forScript()).append("\n</plan>");
        if (current != null) {
            out.append("\nChange this script:\n<script>\n").append(current.strip()).append("\n</script>");
        }
        return out.toString();
    }

    /** Fix: the problems the check found, or the tests that failed, after the script they were found in. */
    public static String fixTurn(List<ModuleEngine.Problem> problems, List<ModuleEngine.Outcome> failed) {
        StringBuilder out = new StringBuilder();
        if (!problems.isEmpty()) {
            out.append("The check found these problems:\n");
            for (ModuleEngine.Problem p : problems) {
                out.append(p.line() > 0 ? "Line " + p.line() + ": " : "").append(TellText.oneLine(p.message(), 200)).append('\n');
            }
        }
        if (!failed.isEmpty()) {
            out.append("These tests failed:\n");
            for (ModuleEngine.Outcome o : failed) {
                out.append("- ").append(o.scenario().given()).append(": expected ").append(o.scenario().expect())
                        .append(", got ").append(TellText.oneLine(o.result(), 120)).append('\n');
            }
        }
        return out.append("Fix them and send the whole script again.").toString();
    }

    /** The write call: the turns so far, ending with the player's side; {@code onText} gets the text as it comes. */
    public static ModelCall write(String system, List<ModelCall.Turn> turns, @Nullable Consumer<String> onText) {
        return new ModelCall(system, List.of(), turns, WRITE_TOKENS, onText);
    }

    /**
     * The script in an answer: the first fenced block (one still open counts while it streams), else the whole text.
     * Line ends become \n; at most {@link #MAX_LINES} lines.
     */
    public static String script(String answer) {
        String text = answer.replace("\r\n", "\n").replace('\r', '\n');
        int fence = text.indexOf("```");
        if (fence >= 0) {
            int start = text.indexOf('\n', fence);
            if (start < 0) {
                return "";
            }
            int end = text.indexOf("```", start + 1);
            text = end < 0 ? text.substring(start + 1) : text.substring(start + 1, end);
        }
        List<String> lines = new ArrayList<>(List.of(text.split("\n", -1)));
        while (!lines.isEmpty() && lines.get(lines.size() - 1).isBlank()) {
            lines.remove(lines.size() - 1);
        }
        while (!lines.isEmpty() && lines.get(0).isBlank()) {
            lines.remove(0);
        }
        if (lines.size() > MAX_LINES) {
            lines = lines.subList(0, MAX_LINES);
        }
        return String.join("\n", lines);
    }

    /** {@code script} with its first line putting the module in {@code category}; as it is while that line isn't there. */
    static String inCategory(String script, String category) {
        return HEADER.matcher(script).replaceFirst("$1" + category);
    }

    private static JsonObject str(String description) {
        JsonObject o = new JsonObject();
        o.addProperty("type", "string");
        o.addProperty("description", description);
        return o;
    }

    private static JsonObject list(String description) {
        JsonObject o = new JsonObject();
        o.addProperty("type", "array");
        o.addProperty("description", description);
        JsonObject items = new JsonObject();
        items.addProperty("type", "string");
        o.add("items", items);
        return o;
    }

    private static JsonArray strings(String... values) {
        JsonArray a = new JsonArray();
        for (String v : values) {
            a.add(v);
        }
        return a;
    }
}
