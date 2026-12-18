package com.mentalfrostbyte.jello.pathing.impl;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.Client;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.SemanticVersion;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;
import org.jspecify.annotations.Nullable;

import java.util.Optional;

/**
 * Decides whether Baritone can be used, without touching any {@code baritone.*} class (plan D10, research 07 §C.2).
 * Only after {@link #check()} passes may {@code jello.pathing.baritone} be class-loaded.
 * <p>
 * The nested jar loads IF_POSSIBLE, so on a Minecraft version it doesn't support it is simply absent. A jar the
 * user dropped into mods/ wins over ours.
 */
public final class BaritoneProbe {
    /** API we compile against (libs/baritone-api-fabric-1.20.0.jar). */
    static final String MIN_VERSION = "1.20.0";
    static final String API_CLASS = "baritone.api.BaritoneAPI";
    /** An API added late (26.x elytra); absent on stripped or old jars. */
    static final String API_PROBE_CLASS = "baritone.api.process.IElytraProcess";

    public record Result(boolean usable, String version, @Nullable String reason) {
    }

    private BaritoneProbe() {
    }

    public static Result check() {
        FabricLoader loader = FabricLoader.getInstance();
        String mc = loader.getModContainer("minecraft").map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse("?");
        if (loader.isModLoaded("baritone-meteor")) {
            // Our nested `baritone` and Meteor's fork both load and duplicate baritone.* (07 §D.2 (1)).
            return new Result(false, "", JelloText.t("pathing.probe.twoCopies", "Two copies of Baritone are installed (Jello's and Meteor's). Remove baritone-meteor from mods to use pathing."));
        }
        Optional<ModContainer> container = loader.getModContainer("baritone");
        if (container.isEmpty()) {
            return new Result(false, "", JelloText.t("pathing.probe.notLoaded", "Baritone isn't loaded (switched off, or not available for Minecraft {0}). Goto uses guide mode.", mc));
        }
        Version version = container.get().getMetadata().getVersion();
        String versionText = version.getFriendlyString();
        if (!atLeast(version, MIN_VERSION)) {
            return new Result(false, versionText, JelloText.t("pathing.probe.tooOld", "Baritone {0} is too old (Jello needs {1}+). Goto uses guide mode.", versionText, MIN_VERSION));
        }
        try {
            ClassLoader classLoader = BaritoneProbe.class.getClassLoader();
            Class.forName(API_CLASS, false, classLoader);
            Class.forName(API_PROBE_CLASS, false, classLoader);
        } catch (ClassNotFoundException | LinkageError e) {
            Client.logger.warn("Baritone {} is loaded but its API is missing; is it the obfuscated standalone build?", versionText, e);
            return new Result(false, versionText, JelloText.t("pathing.probe.noApi", "The installed Baritone has no usable API (standalone build?). Install baritone-api-fabric."));
        }
        return new Result(true, versionText, null);
    }

    private static boolean atLeast(Version version, String minimum) {
        try {
            return version.compareTo(SemanticVersion.parse(minimum)) >= 0;
        } catch (VersionParsingException e) {
            return true;
        }
    }
}
