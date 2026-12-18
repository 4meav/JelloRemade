package com.mentalfrostbyte.jello.ai.tell.build;

import com.mentalfrostbyte.jello.script.ScriptModules;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import java.util.regex.Pattern;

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
    private static final Pattern AND = Pattern.compile("\\s+and\\s+");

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
            problems.add(new Problem(p.line(), p.column() > 0 ? p.message() + " (column " + p.column() + ")" : p.message()));
        }
        String notAllowed = null;
        List<String> safety = new ArrayList<>();
        for (ScriptModules.Safety s : c.safety()) {
            if (s.status() == ScriptModules.Safety.Status.FAIL && notAllowed == null) {
                notAllowed = s.reason();
            }
            // The card says what the sandbox, the server and any flag found; Jello Legit's line only when it fails.
            if (s.status() == ScriptModules.Safety.Status.FLAG || !"legit".equals(s.id())) {
                safety.add(s.reason());
            }
        }
        Summary summary = null;
        if (c.name() != null && c.category() != null) {
            summary = new Summary(c.name(), c.category(), blocks(c), settings(c.settings()), lines(source), safety);
        }
        return new Check(problems, notAllowed, -1, summary);
    }

    /** The engine's rows as the stage's blocks: an IF of conditions joined with "and" becomes one block each. */
    static List<Block> blocks(ScriptModules.Check c) {
        List<String> defaults = new ArrayList<>();
        for (ScriptModules.Setting s : c.settings()) {
            defaults.add(s.defaultValue());
        }
        List<Block> out = new ArrayList<>();
        for (ScriptModules.Block b : c.blocks()) {
            switch (b.kind()) {
                case WHEN -> out.add(block(Kind.WHEN, b.text(), defaults));
                case DO -> out.add(block(Kind.DO, b.text(), defaults));
                case ELSE -> out.add(block(Kind.IF, b.text(), defaults));
                case SETTING -> out.add(new Block(Kind.SETTING, b.text(), b.text(), List.of()));
                case IF -> {
                    String[] parts = AND.split(b.text());
                    for (String part : parts) {
                        out.add(block(Kind.IF, capital(part.strip()), defaults));
                    }
                }
            }
        }
        return out;
    }

    /** A block whose setting values ("6") show as pills, in the order the text has them. */
    private static Block block(Kind kind, String text, List<String> defaults) {
        List<String> values = new ArrayList<>();
        int from = 0;
        while (true) {
            int best = -1;
            String hit = null;
            for (String d : defaults) {
                int at = wordAt(text, d, from);
                if (at >= 0 && (best < 0 || at < best)) {
                    best = at;
                    hit = d;
                }
            }
            if (hit == null) {
                break;
            }
            values.add(hit);
            from = best + hit.length();
        }
        return new Block(kind, text, text, values);
    }

    private static int wordAt(String text, String word, int from) {
        if (word.isEmpty()) {
            return -1;
        }
        for (int at = text.indexOf(word, from); at >= 0; at = text.indexOf(word, at + 1)) {
            int end = at + word.length();
            boolean before = at == 0 || !Character.isLetterOrDigit(text.charAt(at - 1)) && text.charAt(at - 1) != '.';
            boolean after = end >= text.length() || !Character.isLetterOrDigit(text.charAt(end))
                    && !(text.charAt(end) == '.' && end + 1 < text.length() && Character.isDigit(text.charAt(end + 1)));
            if (before && after) {
                return at;
            }
        }
        return -1;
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
