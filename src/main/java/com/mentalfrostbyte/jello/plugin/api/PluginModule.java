package com.mentalfrostbyte.jello.plugin.api;

import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.data.ModuleCategory;
import com.mentalfrostbyte.jello.plugin.PluginManager;

/**
 * Base class of a plugin's modules. Use it exactly like Jello's {@link Module}: pick a {@link ModuleCategory}, register
 * settings in the constructor with {@code registerSetting}, override {@code onEnable}/{@code onDisable}, and put
 * {@code @EventTarget} methods on it (they are on the event bus while the module is on).
 * <p>
 * The difference: an exception from turning it on or off is caught here, and the plugin is turned off and reported
 * instead of the error reaching the screen that toggled it.
 */
public class PluginModule extends Module {
    private PluginInfo plugin;

    public PluginModule(ModuleCategory category, String name, String description) {
        super(category, name, description);
    }

    /** The plugin this module comes from; null until Jello has created it from the plugin's factory. */
    public PluginInfo plugin() {
        return this.plugin;
    }

    /** Set by Jello when it creates the module. */
    public final void attach(PluginInfo plugin) {
        if (this.plugin == null) {
            this.plugin = plugin;
        }
    }

    @Override
    public void setEnabledBasic(boolean enabled) {
        if (enabled && !PluginManager.isRunning(this.plugin)) {
            return;
        }
        super.setEnabledBasic(enabled);
    }

    @Override
    public void setEnabled(boolean enabled) {
        if (enabled && !PluginManager.isRunning(this.plugin)) {
            return;
        }
        try {
            super.setEnabled(enabled);
        } catch (RuntimeException | LinkageError exception) {
            this.fail(enabled, exception);
        }
    }

    @Override
    public void setState(boolean enabled) {
        if (enabled && !PluginManager.isRunning(this.plugin)) {
            return;
        }
        try {
            super.setState(enabled);
        } catch (RuntimeException | LinkageError exception) {
            this.fail(enabled, exception);
        }
    }

    private void fail(boolean enabling, Throwable exception) {
        this.setEnabledBasic(false);
        PluginManager.reportModuleError(this, (enabling ? "turning on " : "turning off ") + this.getName(), exception);
    }
}
