package com.mentalfrostbyte.jello.ai.tell.build;

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * What Build a module needs from the script engine: its catalogue for the prompt, the check, the sandbox test, and
 * installing. In the game this is {@link ScriptModuleEngine} over {@code ScriptModules}; tests use a stand-in.
 * Every method may be called off the client thread except {@link #install}, {@link #remove}
 * and {@link #setOn}.
 */
public interface ModuleEngine {

    /** The hooks, conditions, actions and settings a script may use, with the language's rules: the model's reference. */
    String catalogue();

    /** Checks {@code source}: problems by line, whether this server allows it, and its block summary when it parses. */
    Check check(String source);

    /** The tests every module of this shape gets (fire the hook with each condition true and false). */
    List<Scenario> defaultScenarios(String source);

    /** Runs {@code scenarios} in the sandbox: nothing in the world changes. */
    TestRun test(String source, List<Scenario> scenarios);

    /** Saves the module, off; replaces an earlier one of the same name. Client thread. */
    Installed install(String source) throws EngineException;

    /** Takes the module away. Client thread. */
    void remove(String name);

    /** Switches the installed module on or off. Client thread. Null when done, else why it can't ("…off in No Addons"). */
    @Nullable String setOn(String name, boolean on);

    /** Why nothing can be built right now (the script engine isn't there), or null. */
    default @Nullable String unavailable() {
        return null;
    }

    /** One problem the check found, on a line counted from 1 (0: the whole script). */
    record Problem(int line, String message) {
    }

    /**
     * The check's answer.
     *
     * @param problems empty when it passed
     * @param blocked  why this server's rules keep it off, or null
     * @param summary  the blocks and settings, or null when it doesn't parse
     */
    record Check(List<Problem> problems, @Nullable Blocked blocked, @Nullable Summary summary) {
        public Check {
            problems = List.copyOf(problems);
        }

        public boolean passed() {
            return this.problems.isEmpty() && this.blocked == null && this.summary != null;
        }
    }

    /**
     * This server's rules keep the module off here.
     *
     * @param server    the server's name ("MCC Island")
     * @param rule      the rule, without a full stop ("MCC Island's rules ban automatic chat")
     * @param reason    the rule and what it means here ("… Modules you build can't send chat for you here.")
     * @param elsewhere where it can run ("It can run where automatic chat is allowed.")
     * @param blocks    the summary's blocks the rule bans, by index
     */
    record Blocked(String server, String rule, String reason, String elsewhere, List<Integer> blocks) {
        public Blocked {
            blocks = List.copyOf(blocks);
        }
    }

    /** Which kind of block: WHEN is blue, IF amber, DO green, SETTING violet. */
    enum Kind {
        WHEN, IF, DO, SETTING
    }

    /**
     * One block of the summary.
     *
     * @param text   the full row for the card ("Health is below 6 and no menu is open")
     * @param label  the short label beside the block ("Health below 6"); the text when there is none
     * @param values the values in {@code text} shown as chips ("6", "golden apple"), in order: the engine's own
     */
    record Block(Kind kind, String text, String label, List<String> values) {
        public Block {
            values = List.copyOf(values);
        }
    }

    /**
     * One setting row: a slider ({@code min}..{@code max}), a toggle or a key.
     *
     * @param shown the value as the card shows it ("6 · 3 hearts", "None")
     */
    record Setting(String id, String label, SettingType type, double value, double min, double max, String shown) {
    }

    enum SettingType {
        SLIDER, TOGGLE, CHOICE, KEY
    }

    /**
     * The engine's summary of a script: name, Click GUI category, blocks in order, settings, and the safety checks'
     * reasons for the card ("It can't touch your files, the network or other programs.", "Allowed on {server}."; empty:
     * the card's own sentence).
     */
    record Summary(String name, String category, List<Block> blocks, List<Setting> settings, int lines, List<String> safety) {
        public Summary {
            blocks = List.copyOf(blocks);
            settings = List.copyOf(settings);
            safety = List.copyOf(safety);
        }

        public Summary(String name, String category, List<Block> blocks, List<Setting> settings, int lines) {
            this(name, category, blocks, settings, lines, List.of());
        }
    }

    /**
     * One sandbox test: what happens ("Health drops to 5, no menu open") and what should follow ("Waits"). To run in the
     * script engine it also needs the event that fires ("health.changed"), the reads' values ({@code player.health} →
     * 5.0, {@code screen.open} → true) and whether it should act (null: just run it).
     */
    record Scenario(String name, String given, String expect, @Nullable String event, Map<String, Object> values,
                    @Nullable Boolean acts) {
        public Scenario {
            values = Map.copyOf(values);
        }

        public Scenario(String name, String given, String expect) {
            this(name, given, expect, null, Map.of(), null);
        }
    }

    /** One test's result ("Ate a golden apple · health 5 → 9", "Waited", "Did nothing"). */
    record Outcome(Scenario scenario, boolean passed, String result) {
    }

    record TestRun(List<Outcome> outcomes) {
        public TestRun {
            outcomes = List.copyOf(outcomes);
        }

        public int passed() {
            return (int) this.outcomes.stream().filter(Outcome::passed).count();
        }

        public boolean allPassed() {
            return !this.outcomes.isEmpty() && this.passed() == this.outcomes.size();
        }
    }

    /** Where the module went: its name and Click GUI category. */
    record Installed(String name, String category) {
    }

    /** Installing failed (a module of that name that isn't Jello AI's, the folder). */
    final class EngineException extends Exception {
        public EngineException(String message) {
            super(message);
        }
    }
}
