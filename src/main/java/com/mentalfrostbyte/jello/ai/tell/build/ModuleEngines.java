package com.mentalfrostbyte.jello.ai.tell.build;

import org.jspecify.annotations.Nullable;

/**
 * The engine Build a module writes for: the script engine ({@link ScriptModuleEngine#forGame()}), made when first
 * asked for; the capture harness puts {@link StubModuleEngine} in its place.
 */
public final class ModuleEngines {
    private static volatile @Nullable ModuleEngine engine;

    private ModuleEngines() {
    }

    public static ModuleEngine get() {
        ModuleEngine e = engine;
        if (e == null) {
            synchronized (ModuleEngines.class) {
                e = engine;
                if (e == null) {
                    e = ScriptModuleEngine.forGame();
                    engine = e;
                }
            }
        }
        return e;
    }

    /** Another engine (the harness's stand-in); null for the game's again. */
    public static void set(@Nullable ModuleEngine next) {
        engine = next;
    }
}
