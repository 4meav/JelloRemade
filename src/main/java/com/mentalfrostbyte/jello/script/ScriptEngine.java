package com.mentalfrostbyte.jello.script;

import java.util.List;

/**
 * The script engine behind {@link ScriptModules}. For now only {@link #catalogue()} is real; the rest answers "not
 * ready" so the Build a module screen can be built against the facade.
 */
final class ScriptEngine implements ScriptModules {
    private static final ScriptEngine INSTANCE = new ScriptEngine();
    private static final String NOT_READY = "The script engine isn't ready yet";

    private ScriptEngine() {
    }

    static ScriptEngine instance() {
        return INSTANCE;
    }

    @Override
    public Check check(String source) {
        return new Check(List.of(new Problem(0, 0, NOT_READY)), null, null, null, List.of(), List.of(), List.of(), List.of(), List.of());
    }

    @Override
    public TestRun test(String source, List<Scenario> scenarios) {
        return new TestRun(List.of(), List.of(new Problem(0, 0, NOT_READY)));
    }

    @Override
    public List<Scenario> defaultScenarios(String source) {
        return List.of();
    }

    @Override
    public Install install(String source) {
        return new Install(null, List.of(), NOT_READY);
    }

    @Override
    public boolean remove(String id) {
        return false;
    }

    @Override
    public List<Installed> installed() {
        return List.of();
    }

    @Override
    public boolean setEnabled(String id, boolean on) {
        return false;
    }

    @Override
    public Catalogue catalogue() {
        return ScriptCatalogue.catalogue();
    }
}
