package com.mentalfrostbyte.jello.optivisuals;

import me.pepperbell.continuity.client.config.ContinuityConfig;

/**
 * Continuity's own options (its {@code config/continuity.json}), for the Visuals page. Loaded only when Continuity is;
 * {@link VisualsMods} catches a {@link LinkageError} from a version whose config differs. Continuity reads these while
 * meshing, so a change rebuilds the loaded chunks, as its own settings screen does.
 */
final class ContinuityBridge {
    private ContinuityBridge() {
    }

    static boolean connected() {
        return ContinuityConfig.INSTANCE.connectedTextures.get();
    }

    static void setConnected(boolean on) {
        ContinuityConfig.INSTANCE.connectedTextures.set(on);
        saved();
    }

    static boolean emissive() {
        return ContinuityConfig.INSTANCE.emissiveTextures.get();
    }

    static void setEmissive(boolean on) {
        ContinuityConfig.INSTANCE.emissiveTextures.set(on);
        saved();
    }

    /** Both off: the first start with the bundled copy, as vanilla looks. */
    static void off() {
        ContinuityConfig.INSTANCE.connectedTextures.set(false);
        ContinuityConfig.INSTANCE.emissiveTextures.set(false);
        saved();
    }

    private static void saved() {
        ContinuityConfig.INSTANCE.save();
        VisualsPrefs.rebuildChunks();
    }
}
