package com.mentalfrostbyte.jello.optivisuals;

import me.flashyreese.mods.nuit.NuitClient;

/**
 * Nuit's own switch (its config file), for the Visuals page's Custom sky. Nuit Interop turns OptiFine and MCPatcher sky
 * folders into Nuit skies; Nuit reads this switch every frame. Loaded only when Nuit is; {@link VisualsMods} catches a
 * {@link LinkageError} from a version whose config differs.
 */
final class NuitBridge {
    private NuitBridge() {
    }

    static boolean enabled() {
        return NuitClient.config().generalSettings.enable;
    }

    static void setEnabled(boolean on) {
        NuitClient.config().generalSettings.enable = on;
        NuitClient.config().save();
    }
}
