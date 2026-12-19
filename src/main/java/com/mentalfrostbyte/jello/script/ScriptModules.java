package com.mentalfrostbyte.jello.script;

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * Script modules ("Build a module"): small modules Jello AI writes while the game runs, in Jello script, a small
 * locked-down language that can only use Jello's own hooks ({@link #catalogue()}): no files, network, processes or Java.
 * An installed script is a real module: in Click GUI under its category, with settings from its {@code setting} lines, a
 * keybind and an on/off state saved with the config. Scripts live in Jello's config folder as {@code modules/<id>.jello}
 * and reload live when a file changes. They run in the Jello and Jello Legit modes, never in No Addons.
 *
 * <p>The engine is lane b5-script's; the writer and the screen (b5-tell-jello) use only this. Client thread only. A bad
 * script never throws: what is wrong comes back as {@link Problem}s.
 *
 * <pre>
 * module "Auto Apple" in Player
 *
 * setting below = slider(6, 1, 19)
 *
 * on health.changed {
 *   if player.health >= below: stop
 *   if screen.open: stop
 *   inventory.eat("golden_apple")
 * }
 * </pre>
 */
public interface ScriptModules {
    static ScriptModules get() {
        return ScriptEngine.instance();
    }

    /**
     * Parses and checks {@code source} without running it: its problems, name, category, the hooks and actions it uses,
     * its settings, the When/If/Do summary the card and the block view draw, and the safety checks.
     */
    Check check(String source);

    /**
     * Runs {@code source} in the sandbox, once per scenario: made-up player and world values, nothing in the game is
     * read or changed. Each result says in plain English what happened ("Ate a golden apple · health 5 → 9").
     */
    TestRun test(String source, List<Scenario> scenarios);

    /**
     * Scenarios at the edges of the script's conditions (health just under and over a setting, a menu open and closed),
     * each with what should happen. Empty when the script doesn't check.
     */
    List<Scenario> defaultScenarios(String source);

    /**
     * Saves the script as {@code modules/<id>.jello} and adds it as a module, off. A script with the same id replaces the
     * installed one in place (on/off, keybind and setting values kept where the setting is still there). Refused, with
     * the problems, when it doesn't check; one that fails a safety check installs but stays off where it fails.
     */
    Install install(String source);

    /** Removes the module and deletes its file. False when no script module has that id. */
    boolean remove(String id);

    /** The installed script modules, in Click GUI order. */
    List<Installed> installed();

    /**
     * Switches an installed script module on or off, as Click GUI does ("Switch on"). False when there is no such module,
     * or it can't come on here (No Addons, a server rule, Jello Legit), with the reason in {@link Installed#problem()}.
     */
    boolean setEnabled(String id, boolean on);

    /**
     * The language reference and every hook, as data and as one text ({@link Catalogue#text()}); the writer's prompt is
     * built from it, so it never drifts from what the engine accepts.
     */
    Catalogue catalogue();

    /** A problem in a script, at a 1-based line and column (0 when it is about the whole script). */
    record Problem(int line, int column, String message) {
    }

    /**
     * What {@link #check} found. {@code id} ("auto_apple"), {@code name} and {@code category} are null when the
     * {@code module} line is missing or broken. {@code hooks} are the events and reads used ("health.changed",
     * "player.health"), {@code actions} the actions ("inventory.eat"), each once, in source order. {@code blocked} says
     * why the module can't run on the server the player is on, or is null when it can (or they're on none).
     */
    record Check(List<Problem> problems, @Nullable String id, @Nullable String name, @Nullable String category,
                 List<String> hooks, List<String> actions, List<Setting> settings, List<Block> blocks,
                 List<Safety> safety, @Nullable Blocked blocked) {
        /** A check nothing blocks (a stand-in facade's, in tests). */
        public Check(List<Problem> problems, @Nullable String id, @Nullable String name, @Nullable String category,
                     List<String> hooks, List<String> actions, List<Setting> settings, List<Block> blocks,
                     List<Safety> safety) {
            this(problems, id, name, category, hooks, actions, settings, blocks, safety, null);
        }

        /** No problems: it can be tested and installed. */
        public boolean ok() {
            return this.problems.isEmpty();
        }
    }

    /**
     * This server's rules keep the module off here (board mb02, "Not allowed on MCC Island"). It can still be installed:
     * it stays off here and runs elsewhere.
     *
     * @param server    the server's name ("MCC Island"), for the title
     * @param ban       what its rules ban, in one line without a full stop ("MCC Island's rules ban automatic chat")
     * @param reason    the same with what it means here, for the card ("… Modules you build can't send chat for you here.")
     * @param elsewhere where it can run ("It can run where automatic chat is allowed.")
     * @param rows      the rows of {@link Check#blocks()} that do what the rules ban, by index, in order
     */
    record Blocked(String server, String ban, String reason, String elsewhere, List<Integer> rows) {
        public Blocked {
            rows = List.copyOf(rows);
        }
    }

    /** A {@code setting} line, as Click GUI will show it. {@code shown} is the default for the card ("6 · 3 hearts"). */
    record Setting(String id, String label, Kind kind, String defaultValue, double min, double max, double step,
                   List<String> choices, String shown, int line) {
        public enum Kind {
            SLIDER,
            TOGGLE,
            CHOICE
        }
    }

    /**
     * One row of the When/If/Do summary, in source order: {@code depth} 0 for a handler's own rows, deeper inside an
     * {@code if} block. {@code text} is plain English ("Your health changes", "Health is below 6 and no menu is open").
     * {@code values} are the values inside {@code text} that the card shows as chips, in order: numbers, items, keys,
     * module names, text a condition looks for, and settings' values. Messages a script shows or sends are not values.
     * {@code conditions}, for an IF row, is where each condition that must hold sits in {@code text}, in order: the row
     * joins them with "and" in the player's language. Split a row on these, never on its words. The first starts at 0
     * (with any "Otherwise, if" before it), the last ends at the end; one condition is one span. Empty for other rows.
     */
    record Block(Kind kind, String text, int line, int depth, List<Value> values, List<Span> conditions) {
        public Block {
            values = List.copyOf(values);
            conditions = List.copyOf(conditions);
        }

        /** A row with no conditions. */
        public Block(Kind kind, String text, int line, int depth, List<Value> values) {
            this(kind, text, line, depth, values, List.of());
        }

        /** A row with no values (a stand-in facade's rows, in tests). */
        public Block(Kind kind, String text, int line, int depth) {
            this(kind, text, line, depth, List.of(), List.of());
        }

        /** Where a condition sits in {@link Block#text()}: {@code text.substring(start, end)}, end exclusive. */
        public record Span(int start, int end) {
        }

        /**
         * A value in {@link Block#text()}: {@code text.substring(start, end)} is {@link #text()} (end exclusive, without
         * quotes: "6", "golden apple", "R"). {@code setting} is the setting's id when the value is a setting's
         * ("below"), so the card can move the chip with its slider; null for a value written in the script.
         */
        public record Value(String text, @Nullable String setting, int start, int end) {
        }

        public enum Kind {
            WHEN,
            IF,
            /** An {@code else}: "Otherwise". */
            ELSE,
            DO,
            SETTING
        }
    }

    /**
     * One safety check: {@code PASS}, {@code FLAG} (allowed, but the player should know: it sends chat to the server) or
     * {@code FAIL} (it stays off where this fails: this server's rules, Jello Legit). {@code reason} is one plain line.
     */
    record Safety(String id, String title, Status status, String reason) {
        public enum Status {
            PASS,
            FLAG,
            FAIL
        }
    }

    /**
     * A made-up situation for {@link #test}: the event that fires ({@code "health.changed"}, or {@code "every"} for an
     * {@code every N ticks} block), its values ({@code "event.amount"}) and the reads' values ({@code "player.health"} →
     * 5, {@code "screen.open"} → true, {@code "inventory.count(golden_apple)"} → 2). Values are Double, Boolean or
     * String; a read not given has a plain default (full health, no menu, 64 of every item). {@code expectAction}: true
     * when it should act, false when it should do nothing, null to just run it.
     */
    record Scenario(String text, String event, Map<String, Object> values, @Nullable Boolean expectAction) {
    }

    /** One scenario's run: what happened in plain English, the actions taken, and whether it met its expectation. */
    record Result(Scenario scenario, String outcome, List<String> actions, boolean passed, @Nullable String problem) {
    }

    /** {@link #test}'s runs; {@code problems} when the script doesn't check (then there are no results). */
    record TestRun(List<Result> results, List<Problem> problems) {
        public int passed() {
            return (int) this.results.stream().filter(Result::passed).count();
        }

        public int total() {
            return this.results.size();
        }
    }

    /** {@link #install}'s answer: the id when installed, else the problems or the refusal. */
    record Install(@Nullable String id, List<Problem> problems, @Nullable String refusal) {
        public boolean ok() {
            return this.id != null;
        }
    }

    /**
     * An installed script module. {@code problem} is why it is off or can't come on, or null: a live reload that no
     * longer checks (the last good version keeps running), a script that went over its budget, a server rule.
     */
    record Installed(String id, String name, String category, boolean enabled, String source, @Nullable String problem) {
    }

    /** The language and its hooks. {@link #text()} is the reference the writer's prompt is built from. */
    record Catalogue(String language, List<String> categories, List<Hook> hooks, String text) {
    }

    /**
     * A hook: an event ({@code on health.changed}), a read ({@code player.health}) or an action
     * ({@code inventory.eat("golden_apple")}). {@code flagged}: allowed, but the safety checks name it (chat.send).
     */
    record Hook(String name, Kind kind, String signature, String description, boolean flagged) {
        public enum Kind {
            EVENT,
            READ,
            ACTION
        }
    }
}
