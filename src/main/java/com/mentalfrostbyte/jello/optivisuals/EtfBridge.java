package com.mentalfrostbyte.jello.optivisuals;

import traben.entity_texture_features.ETFApi;
import traben.entity_texture_features.config.ETFConfig;

/**
 * Entity Texture Features' own options (its config file), for the Visuals page, through its public {@link ETFApi}.
 * Loaded only when ETF is; {@link VisualsMods} catches a {@link LinkageError} from a version whose API differs. Saving
 * resets ETF's texture cache, so entities pick the change up at once.
 */
final class EtfBridge {
    private EtfBridge() {
    }

    /** Random (and custom) mob textures: ETF's "custom textures", for entities and block entities. */
    static boolean random() {
        return ETFApi.getETFConfigObject().enableCustomTextures;
    }

    static void setRandom(boolean on) {
        ETFConfig config = ETFApi.getETFConfigObject();
        config.enableCustomTextures = on;
        config.enableCustomBlockEntities = on;
        ETFApi.saveETFConfigChangesAndResetETF();
    }

    static boolean emissive() {
        return ETFApi.getETFConfigObject().enableEmissiveTextures;
    }

    static void setEmissive(boolean on) {
        ETFConfig config = ETFApi.getETFConfigObject();
        config.enableEmissiveTextures = on;
        config.enableEmissiveBlockEntities = on;
        ETFApi.saveETFConfigChangesAndResetETF();
    }

    /** All off: the first start with the bundled copy, as vanilla looks. */
    static void off() {
        ETFConfig config = ETFApi.getETFConfigObject();
        config.enableCustomTextures = false;
        config.enableCustomBlockEntities = false;
        config.enableEmissiveTextures = false;
        config.enableEmissiveBlockEntities = false;
        ETFApi.saveETFConfigChangesAndResetETF();
    }
}
