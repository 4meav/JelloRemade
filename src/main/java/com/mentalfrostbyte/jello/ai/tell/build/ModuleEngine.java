package com.mentalfrostbyte.jello.ai.tell.build;

import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * What Build a module needs from the script engine ({@code com.mentalfrostbyte.jello.script.ScriptModules}, lane
 * b5-elytra): its catalogue for the prompt, the check, the sandbox test, and installing. Until that facade lands this
 * runs on {@link StubModuleEngine}; afterwards a thin adapter maps it. Every method may be called off the client
 * thread except {@link #install}, {@link #remove} and {@link #setOn}.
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

    /** Switches the installed module on or off. Client thread. */
    void setOn(String name, boolean on);

    /** One problem the check found, on a line counted from 1 (0: the whole script). */
    record Problem(int line, String message) {
    }

    /**
     * The check's answer.
     *
     * @param problems   empty when it passed
     * @param notAllowed why this server's rules block it ("This server’s rules turn off flying"), or null
     * @param blockedAt  the block the rules block, or -1
     * @param summary    the blocks and settings, or null when it doesn't parse
     */
    record Check(List<Problem> problems, @Nullable String notAllowed, int blockedAt, @Nullable Summary summary) {
        public Check {
            problems = List.copyOf(problems);
        }

        public boolean passed() {
            return this.problems.isEmpty() && this.notAllowed == null && this.summary != null;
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
     * @param values setting values shown as pills in {@code text} ("6"), in order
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
        SLIDER, TOGGLE, KEY
    }

    /** The engine's summary of a script: name, Click GUI category, blocks in order, settings. */
    record Summary(String name, String category, List<Block> blocks, List<Setting> settings, int lines) {
        public Summary {
            blocks = List.copyOf(blocks);
            settings = List.copyOf(settings);
        }
    }

    /** One sandbox test: what happens ("Health drops to 5, no menu open") and what should follow. */
    record Scenario(String name, String given, String expect) {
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
