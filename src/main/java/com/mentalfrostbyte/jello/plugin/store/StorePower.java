package com.mentalfrostbyte.jello.plugin.store;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.plugin.LoadedPlugin;
import org.jspecify.annotations.Nullable;

/**
 * The switch of a plugin the game has loaded.
 *
 * @param state   how it is doing
 * @param on      what the switch says; the opposite is what {@link PluginStore#turn} should be asked for
 * @param canTurn it can be switched here
 * @param why     why it isn't running, in one plain line, or ""
 */
public record StorePower(State state, boolean on, boolean canTurn, String why) {
    public enum State {
        ON,
        OFF,
        /** An error turned it off. */
        FAILED,
        /** Turned on or off; it takes effect at the next start. */
        RESTART
    }

    /** From what the plugin loader says. */
    static StorePower of(LoadedPlugin.State state, boolean legitSafe, boolean wanted, boolean allowedInLegit, boolean legit,
                         @Nullable String incompatibility) {
        boolean on = legit ? wanted && allowedInLegit : wanted;
        return switch (state) {
            case RUNNING -> new StorePower(State.ON, true, true, "");
            case INCOMPATIBLE -> new StorePower(State.OFF, false, false, incompatibility == null ? "" : incompatibility);
            case FAILED -> new StorePower(State.FAILED, false, false,
                    JelloText.t("store.power.failed", "An error turned it off. Jello Settings has the details, under Plugins."));
            case SAFE_MODE -> new StorePower(State.OFF, on, false, JelloText.t("store.power.safeMode", "Safe mode: plugins were not started."));
            case RESTART_PENDING -> new StorePower(State.RESTART, on, !legit || legitSafe, on
                    ? JelloText.t("store.power.restartOn", "It turns on after a restart.") : JelloText.t("store.power.restartOff", "It turns off after a restart."));
            case OFF, NOT_IN_MODE -> legit && !legitSafe
                    ? new StorePower(State.OFF, false, false, JelloText.t("store.incompatible.legit", "Not for Jello Legit."))
                    : new StorePower(State.OFF, on, true, "");
        };
    }
}
