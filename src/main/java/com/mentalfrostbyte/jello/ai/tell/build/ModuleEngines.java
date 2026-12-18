package com.mentalfrostbyte.jello.ai.tell.build;

/**
 * The engine Build a module writes for. Until the script engine's {@code ScriptModules} lands this is the stand-in
 * {@link StubModuleEngine}; its adapter replaces it with {@link #set}.
 */
public final class ModuleEngines {
    private static volatile ModuleEngine engine = new StubModuleEngine();

    private ModuleEngines() {
    }

    public static ModuleEngine get() {
        return engine;
    }

    public static void set(ModuleEngine next) {
        engine = next;
    }
}
