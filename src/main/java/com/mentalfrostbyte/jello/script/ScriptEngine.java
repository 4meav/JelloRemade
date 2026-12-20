package com.mentalfrostbyte.jello.script;

import com.mentalfrostbyte.jello.i18n.JelloText;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** {@link ScriptModules}: the checker, the sandbox and, in the game, the installed modules ({@link Store}). */
final class ScriptEngine implements ScriptModules {
    /** The installed modules: files, live modules. Only in the game. */
    interface Store {
        Install install(ScriptChecker.Program program, String source);

        boolean remove(String id);

        List<Installed> installed();

        boolean setEnabled(String id, boolean on);
    }

    @Nullable
    private static ScriptEngine instance;

    private final Supplier<ScriptSafety.Context> context;
    @Nullable
    private final Store store;

    ScriptEngine(Supplier<ScriptSafety.Context> context, @Nullable Store store) {
        this.context = context;
        this.store = store;
    }

    static synchronized ScriptModules instance() {
        if (instance == null) {
            instance = new ScriptEngine(ScriptGame::safetyContext, ScriptLibrary.get());
        }
        return instance;
    }

    @Override
    public Check check(String source) {
        List<Problem> problems = new ArrayList<>();
        ScriptChecker.Partial p = ScriptChecker.partial(source, problems);
        List<Setting> settings = new ArrayList<>();
        p.settings().values().forEach(s -> settings.add(s.view()));
        ScriptWords.Rows rows = ScriptWords.rows(p.script(), p.settings());
        ScriptSafety.Context here = this.context.get();
        return new Check(List.copyOf(problems), p.id(), p.name(), p.category(), p.hooks(), p.actions(), List.copyOf(settings),
                rows.blocks(), ScriptSafety.check(p.actions(), here), ScriptSafety.blocked(rows.actions(), here));
    }

    @Override
    public TestRun test(String source, List<Scenario> scenarios) {
        List<Problem> problems = new ArrayList<>();
        ScriptChecker.Program program = ScriptChecker.check(source, problems);
        if (program == null) {
            return new TestRun(List.of(), List.copyOf(problems));
        }
        return ScriptSandbox.test(program, scenarios);
    }

    @Override
    public List<Scenario> defaultScenarios(String source) {
        ScriptChecker.Program program = ScriptChecker.check(source, new ArrayList<>());
        return program == null ? List.of() : ScriptScenarios.of(program);
    }

    @Override
    public Install install(String source) {
        List<Problem> problems = new ArrayList<>();
        ScriptChecker.Program program = ScriptChecker.check(source, problems);
        if (program == null) {
            return new Install(null, List.copyOf(problems), null);
        }
        if (this.store == null) {
            return new Install(null, List.of(), notInGame());
        }
        return this.store.install(program, source);
    }

    @Override
    public boolean remove(String id) {
        return this.store != null && this.store.remove(id);
    }

    @Override
    public List<Installed> installed() {
        return this.store == null ? List.of() : this.store.installed();
    }

    @Override
    public boolean setEnabled(String id, boolean on) {
        return this.store != null && this.store.setEnabled(id, on);
    }

    @Override
    public Catalogue catalogue() {
        return ScriptCatalogue.catalogue();
    }

    static String notInGame() {
        return JelloText.t("script.install.notInGame", "Script modules can only be installed while Jello is running");
    }
}
