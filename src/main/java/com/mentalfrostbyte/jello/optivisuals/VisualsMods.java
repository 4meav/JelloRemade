package com.mentalfrostbyte.jello.optivisuals;

import com.mojang.logging.LogUtils;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.client.Minecraft;
import org.slf4j.Logger;

/**
 * The Visuals page's rows that a mod does (lane M3). Continuity, Entity Texture Features and Nuit (with Nuit Interop)
 * ship inside Jello; CIT Resewn and Polytone do not, and work when the player installs them. Each row reads and writes
 * the mod's own config, so the mod's own screens (Sodium's video settings show Continuity's) stay in step.
 * <p>On the first start with a bundled copy, its features are turned off once, as vanilla looks; a copy the player
 * installed keeps its config. A mod whose config does not look as expected (another version) shows as "Using ..."
 * without a switch.
 */
public final class VisualsMods {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final String CONTINUITY = "continuity";
    public static final String ETF = "entity_texture_features";
    public static final String NUIT = "nuit";
    public static final String CIT = "citresewn";
    public static final String POLYTONE = "polytone";
    private static final String CIT_CONFIG = "shcm.shsupercm.fabric.citresewn.config.CITResewnConfig";

    public enum Feature { CONNECTED, ITEMS, RANDOM, EMISSIVE, SKY, COLOURS }

    private static final Set<String> broken = new HashSet<>();
    private static boolean defaultsChecked;

    private VisualsMods() {
    }

    private static boolean loaded(String modId) {
        return FabricLoader.getInstance().isModLoaded(modId);
    }

    /** Loaded, and its config is the one this client knows. */
    private static boolean usable(String modId) {
        return loaded(modId) && !broken.contains(modId);
    }

    /** True when the row can switch the feature. */
    public static boolean switchable(Feature feature) {
        return switch (feature) {
            case CONNECTED -> usable(CONTINUITY);
            case ITEMS -> usable(CIT);
            case RANDOM -> usable(ETF);
            case EMISSIVE -> usable(CONTINUITY) || usable(ETF);
            case SKY -> usable(NUIT);
            case COLOURS -> false;
        };
    }

    /** True when a mod for the feature is loaded, switchable or not. */
    public static boolean installed(Feature feature) {
        return switch (feature) {
            case CONNECTED -> loaded(CONTINUITY);
            case ITEMS -> loaded(CIT);
            case RANDOM -> loaded(ETF);
            case EMISSIVE -> loaded(CONTINUITY) || loaded(ETF);
            case SKY -> loaded(NUIT);
            case COLOURS -> loaded(POLYTONE);
        };
    }

    public static boolean get(Feature feature) {
        return switch (feature) {
            case CONNECTED -> call(CONTINUITY, ContinuityBridge::connected);
            case ITEMS -> call(CIT, VisualsMods::citEnabled);
            case RANDOM -> call(ETF, EtfBridge::random);
            case EMISSIVE -> call(CONTINUITY, ContinuityBridge::emissive) || call(ETF, EtfBridge::emissive);
            case SKY -> call(NUIT, NuitBridge::enabled);
            case COLOURS -> false;
        };
    }

    public static void set(Feature feature, boolean on) {
        switch (feature) {
            case CONNECTED -> run(CONTINUITY, () -> ContinuityBridge.setConnected(on));
            case ITEMS -> run(CIT, () -> setCit(on));
            case RANDOM -> run(ETF, () -> EtfBridge.setRandom(on));
            case EMISSIVE -> {
                run(CONTINUITY, () -> ContinuityBridge.setEmissive(on));
                run(ETF, () -> EtfBridge.setEmissive(on));
            }
            case SKY -> run(NUIT, () -> NuitBridge.setEnabled(on));
            case COLOURS -> {
            }
        }
    }

    /** From the client tick: once Jello's config is read, the first start with a bundled copy turns its features off. */
    static void tick() {
        if (defaultsChecked || !VisualsPrefs.loaded()) {
            return;
        }
        defaultsChecked = true;
        firstStart(CONTINUITY, ContinuityBridge::off);
        firstStart(ETF, EtfBridge::off);
        firstStart(NUIT, () -> NuitBridge.setEnabled(false));
    }

    private static void firstStart(String modId, Runnable off) {
        if (!usable(modId) || !bundled(modId) || VisualsPrefs.modDefaultsDone(modId)) {
            return;
        }
        run(modId, off);
        VisualsPrefs.markModDefaultsDone(modId);
        LOGGER.info("[Visuals] {}: first start with the bundled copy, its features start off", modId);
    }

    /** Nested in Jello's jar (or a dev run, where the bundled mods are on the classpath instead). */
    private static boolean bundled(String modId) {
        FabricLoader loader = FabricLoader.getInstance();
        if (loader.isDevelopmentEnvironment()) {
            return true;
        }
        return loader.getModContainer(modId).flatMap(ModContainer::getContainingMod)
                .map(container -> container.getMetadata().getId()).filter("sigma"::equals).isPresent();
    }

    // CIT Resewn (not bundled): its public config object, by name.

    private static boolean citEnabled() {
        try {
            Object config = Class.forName(CIT_CONFIG).getField("INSTANCE").get(null);
            return config.getClass().getField("enabled").getBoolean(config);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void setCit(boolean on) {
        try {
            Object config = Class.forName(CIT_CONFIG).getField("INSTANCE").get(null);
            config.getClass().getField("enabled").setBoolean(config, on);
            config.getClass().getMethod("write").invoke(config);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        // CIT Resewn reads the switch while loading resources, as its own screen does after a change.
        Minecraft.getInstance().reloadResourcePacks();
    }

    private interface BoolCall {
        boolean get();
    }

    private static boolean call(String modId, BoolCall call) {
        if (!usable(modId)) {
            return false;
        }
        try {
            return call.get();
        } catch (LinkageError | RuntimeException e) {
            broke(modId, e);
            return false;
        }
    }

    private static void run(String modId, Runnable action) {
        if (!usable(modId)) {
            return;
        }
        try {
            action.run();
        } catch (LinkageError | RuntimeException e) {
            broke(modId, e);
        }
    }

    private static void broke(String modId, Throwable e) {
        if (broken.add(modId)) {
            LOGGER.warn("[Visuals] {} is installed but its options are not the ones Jello knows; the page leaves it alone", modId, e);
        }
    }
}
