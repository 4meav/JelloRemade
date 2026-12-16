package com.mentalfrostbyte.jello.plugin.api;

/**
 * The entry point of a Jello plugin. Declare the implementing class under the {@code "jello"} entrypoint in the
 * plugin's {@code fabric.mod.json}; it needs a public no-argument constructor.
 * <p>
 * Lifecycle, all on the client thread:
 * <ol>
 *     <li>{@link #onLoad(PluginContext)} once, the first time Jello starts the plugin (when a client mode is set up
 *     and the plugin is on). Register modules, HUD elements, commands, Spotlight entries and plugin settings here.</li>
 *     <li>{@link #onEnable()} each time the plugin starts running: right after {@code onLoad}, and again when the
 *     user turns it back on.</li>
 *     <li>{@link #onDisable()} each time it stops: the user turns it off, the client switches to a mode the plugin does
 *     not run in, or the plugin fails.</li>
 * </ol>
 * An exception thrown from any of these, from a module, an event listener, a HUD element, a command or a Spotlight
 * action turns the plugin off and is reported to the user; the game keeps running.
 */
public interface JelloPlugin {
    /** Registers what the plugin adds. Called once. */
    void onLoad(PluginContext context);

    /**
     * The plugin starts running. Its HUD elements, commands, Spotlight entries and subscribed listeners are live; its
     * modules are created from their factories right after, as the module list is built.
     */
    default void onEnable() {
    }

    /** The plugin stops running. Its modules are gone and its listeners are off the event bus. */
    default void onDisable() {
    }
}
