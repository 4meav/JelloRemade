package com.mentalfrostbyte.jello.script;

/** The game's script engine on no server and with nowhere to save, for other packages' tests. */
public final class OfflineScripts {
    private OfflineScripts() {
    }

    public static ScriptModules get() {
        return new ScriptEngine(() -> ScriptSafety.OFFLINE, null);
    }
}
