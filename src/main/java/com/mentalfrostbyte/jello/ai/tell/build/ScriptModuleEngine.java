package com.mentalfrostbyte.jello.ai.tell.build;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.script.ScriptModules;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Build a module's engine in the game: the script engine ({@link ScriptModules}) seen as a {@link ModuleEngine}. Every
 * call runs on the client thread, as the facade wants; the writer's worker waits for it. The engine's joined IF row
 * ("Health is below 6 and no menu is open") becomes one block a condition, as the stage stacks them; the card joins
 * them again.
 */
public final class ScriptModuleEngine implements ModuleEngine {
    /** The facade's own example: a working engine checks it clean; one that isn't there answers with a problem. */
    static final String PROBE = """
            module "Auto Apple" in Player

            setting below = slider(6, 1, 19)

            on health.changed {
              if player.health >= below: stop
              if screen.open: stop
              inventory.eat("golden_apple")
            }
            """;

    /** Runs a call where the facade may be used. */
    public interface OnClient {
        <T> T call(Supplier<T> call);
    }

    private final ScriptModules scripts;
    private final OnClient client;
    /** Names to ids, from installing. */
    private final Map<String, String> ids = new HashMap<>();
    private volatile boolean probed;
    private volatile @Nullable String notReady;

    public ScriptModuleEngine(ScriptModules scripts, OnClient client) {
        this.scripts = scripts;
        this.client = client;
    }

    /** The game's: {@link ScriptModules#get()}, called on the client thread. */
    public static ScriptModuleEngine forGame() {
        return new ScriptModuleEngine(ScriptModules.get(), new OnClient() {
            @Override
            public <T> T call(Supplier<T> call) {
                Minecraft mc = Minecraft.getInstance();
                return mc.isSameThread() ? call.get() : mc.submit(call::get).join();
            }
        });
    }

    /** Asked once: the engine in a build doesn't come or go while the game runs. */
    @Override
    public @Nullable String unavailable() {
        if (!this.probed) {
            ScriptModules.Check probe = this.client.call(() -> this.scripts.check(PROBE));
            this.notReady = probe.ok() ? null : probe.problems().get(0).message();
            this.probed = true;
        }
        return this.notReady;
    }

    @Override
    public String catalogue() {
        return this.client.call(() -> this.scripts.catalogue().text());
    }

    @Override
    public Check check(String source) {
        ScriptModules.Check c = this.client.call(() -> this.scripts.check(source));
        List<Problem> problems = new ArrayList<>();
        for (ScriptModules.Problem p : c.problems()) {
            problems.add(new Problem(p.line(), p.column() > 0
                    ? JelloText.t("ai.build.problem.column", "{0} (column {1})", p.message(), p.column()) : p.message()));
        }
        List<String> safety = new ArrayList<>();
        for (ScriptModules.Safety s : c.safety()) {
            // The card says what the sandbox, the server and any flag found; Jello Legit's line only when it fails.
            if (s.status() == ScriptModules.Safety.Status.FLAG || !"legit".equals(s.id())) {
                safety.add(s.reason());
            }
        }
        Summary summary = null;
        if (c.name() != null && c.category() != null) {
            summary = new Summary(c.name(), c.category(), blocks(c), settings(c.settings()), lines(source), safety);
        }
        ScriptModules.Blocked no = c.blocked();
        return new Check(problems, no == null ? null
                : new Blocked(no.server(), no.ban(), no.reason(), no.elsewhere(), blocksOf(c, no.rows())), summary);
    }

    /** Which of {@link #blocks}' blocks came from the engine's {@code rows}: an IF row may have become several. */
    static List<Integer> blocksOf(ScriptModules.Check c, List<Integer> rows) {
        List<Integer> out = new ArrayList<>();
        int at = 0;
        for (int row = 0; row < c.blocks().size(); row++) {
            ScriptModules.Block b = c.blocks().get(row);
            int made = b.kind() == ScriptModules.Block.Kind.IF ? Math.max(1, b.conditions().size()) : 1;
            for (int i = 0; i < made; i++, at++) {
                if (rows.contains(row)) {
                    out.add(at);
                }
            }
        }
        return out;
    }

    /**
     * The engine's rows as the stage's blocks: an IF row becomes one block per condition, where the engine says each one
     * is ({@code conditions}), so it splits the same way in every language. The chips are the engine's own values.
     */
    static List<Block> blocks(ScriptModules.Check c) {
        List<Block> out = new ArrayList<>();
        for (ScriptModules.Block b : c.blocks()) {
            int length = b.text().length();
            switch (b.kind()) {
                case WHEN -> out.add(part(Kind.WHEN, b, 0, length));
                case DO -> out.add(part(Kind.DO, b, 0, length));
                case ELSE -> out.add(part(Kind.IF, b, 0, length));
                case SETTING -> out.add(part(Kind.SETTING, b, 0, length));
                case IF -> {
                    if (b.conditions().isEmpty()) {
                        out.add(part(Kind.IF, b, 0, length));
                    }
                    for (ScriptModules.Block.Span span : b.conditions()) {
                        out.add(part(Kind.IF, b, span.start(), span.end()));
                    }
                }
            }
        }
        return out;
    }

    /** {@code b}'s text from {@code start} to {@code end} as a block, with the values that lie inside it as chips. */
    private static Block part(Kind kind, ScriptModules.Block b, int start, int end) {
        String text = b.text().substring(start, end).strip();
        if (start > 0) {
            text = capital(text);
        }
        List<String> values = new ArrayList<>();
        for (ScriptModules.Block.Value v : b.values()) {
            if (v.start() >= start && v.end() <= end) {
                values.add(v.text());
            }
        }
        return new Block(kind, text, text, values);
    }

    private static String capital(String text) {
        return text.isEmpty() ? text : text.substring(0, 1).toUpperCase(Locale.ROOT) + text.substring(1);
    }

    static List<Setting> settings(List<ScriptModules.Setting> settings) {
        List<Setting> out = new ArrayList<>();
        for (ScriptModules.Setting s : settings) {
            SettingType type = switch (s.kind()) {
                case SLIDER -> SettingType.SLIDER;
                case TOGGLE -> SettingType.TOGGLE;
                case CHOICE -> SettingType.CHOICE;
            };
            double value = switch (s.kind()) {
                case SLIDER -> number(s.defaultValue());
                case TOGGLE -> "true".equalsIgnoreCase(s.defaultValue()) ? 1.0 : 0.0;
                case CHOICE -> Math.max(0, s.choices().indexOf(s.defaultValue()));
            };
            out.add(new Setting(s.id(), s.label(), type, value, s.min(), s.max(), s.shown()));
        }
        return out;
    }

    private static double number(String text) {
        try {
            return Double.parseDouble(text);
        } catch (NumberFormatException e) {
            return 0.0;
        }
    }

    private static int lines(String source) {
        return source.strip().isEmpty() ? 0 : source.strip().split("\n", -1).length;
    }

    @Override
    public List<Scenario> defaultScenarios(String source) {
        List<ScriptModules.Scenario> made = this.client.call(() -> this.scripts.defaultScenarios(source));
        List<Scenario> out = new ArrayList<>();
        for (ScriptModules.Scenario s : made) {
            out.add(new Scenario(s.text(), s.text(), expect(s.expectAction()), s.event(), s.values(), s.expectAction()));
        }
        return out;
    }

    /** What a test expects, for the model's fix turn. */
    private static String expect(@Nullable Boolean acts) {
        return acts == null ? "runs without a problem" : acts ? "acts" : "does nothing";
    }

    @Override
    public TestRun test(String source, List<Scenario> scenarios) {
        // Only the tests the engine can run: an event the script handles. A model's test without one is left out.
        ScriptModules.Check c = this.client.call(() -> this.scripts.check(source));
        List<Scenario> runnable = new ArrayList<>();
        List<ScriptModules.Scenario> given = new ArrayList<>();
        for (Scenario s : scenarios) {
            if (s.event() == null || !"every".equals(s.event()) && !c.hooks().contains(s.event())) {
                continue;
            }
            runnable.add(s);
            given.add(new ScriptModules.Scenario(s.given(), s.event(), s.values(), s.acts()));
        }
        if (given.isEmpty()) {
            return new TestRun(List.of());
        }
        ScriptModules.TestRun run = this.client.call(() -> this.scripts.test(source, given));
        List<Outcome> out = new ArrayList<>();
        for (int i = 0; i < run.results().size() && i < runnable.size(); i++) {
            ScriptModules.Result r = run.results().get(i);
            String result = r.problem() != null ? r.outcome() + " · " + r.problem() : r.outcome();
            out.add(new Outcome(runnable.get(i), r.passed(), result));
        }
        return new TestRun(out);
    }

    @Override
    public Installed install(String source) throws EngineException {
        ScriptModules.Install done = this.client.call(() -> this.scripts.install(source));
        if (!done.ok()) {
            String why = done.refusal() != null ? done.refusal()
                    : done.problems().isEmpty() ? "The script engine didn't save it" : done.problems().get(0).message();
            throw new EngineException(why);
        }
        ScriptModules.Check c = this.client.call(() -> this.scripts.check(source));
        String name = c.name() != null ? c.name() : done.id();
        String category = c.category() != null ? c.category() : "Misc";
        synchronized (this.ids) {
            this.ids.put(name, done.id());
        }
        return new Installed(name, category);
    }

    @Override
    public void remove(String name) {
        String id = this.id(name);
        if (id != null) {
            this.client.call(() -> this.scripts.remove(id));
        }
    }

    @Override
    public @Nullable String setOn(String name, boolean on) {
        String id = this.id(name);
        if (id == null) {
            return "No module called " + name;
        }
        boolean done = this.client.call(() -> this.scripts.setEnabled(id, on));
        if (done) {
            return null;
        }
        for (ScriptModules.Installed m : this.client.call(this.scripts::installed)) {
            if (m.id().equals(id) && m.problem() != null) {
                return m.problem();
            }
        }
        return "It can't come on here";
    }

    /** The id of the script module called {@code name}: from installing, else from the installed list. */
    private @Nullable String id(String name) {
        synchronized (this.ids) {
            String id = this.ids.get(name);
            if (id != null) {
                return id;
            }
        }
        for (ScriptModules.Installed m : this.client.call(this.scripts::installed)) {
            if (m.name().equals(name)) {
                return m.id();
            }
        }
        return null;
    }
}
