package com.mentalfrostbyte.jello.plugin.api;

import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.module.settings.Setting;
import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.function.Supplier;

/**
 * What Jello gives a plugin in {@link JelloPlugin#onLoad(PluginContext)}. Everything registered here belongs to the
 * plugin: it is live while the plugin runs and goes away when it stops, and errors in it are pinned on the plugin.
 */
public interface PluginContext {
    /** The plugin's metadata. */
    PluginInfo info();

    /** A logger named after the plugin. */
    Logger logger();

    /**
     * Adds a module. Jello calls {@code factory} for a fresh instance each time it builds the module list (on start and
     * when the client mode changes), so the factory must return a new module every time. The module shows in the Click
     * GUI under its category, is saved in profiles like Jello's own modules, and can be bound to a key.
     */
    void registerModule(Supplier<? extends PluginModule> factory);

    /**
     * Adds a movable HUD element (shown in the HUD editor). Its id should start with the plugin id and a dot
     * ({@code "myplugin.speed"}); Jello adds the prefix when it is missing.
     */
    void registerHudElement(SigmaHudElement element);

    /** Adds a {@code .command}. Its name must not clash with one of Jello's commands. */
    void registerCommand(Command command);

    /**
     * Adds an entry to the Spotlight's Actions. {@code key} is unique within the plugin and keeps pins and recents;
     * {@code subtitle} may be empty. Spotlight shows the plugin's name beside it, so the subtitle need not.
     */
    void registerSpotlightAction(String key, String title, String subtitle, Runnable action);

    /**
     * Adds a plugin-wide setting (any of Jello's {@link Setting} types), saved in the Jello config and shown on the
     * plugin's page in Jello Settings. Returns the setting.
     */
    <T extends Setting<?>> T registerSetting(T setting);

    /**
     * Puts {@code listener}'s {@code @EventTarget} methods on Jello's event bus while the plugin runs. Modules do not
     * need this: they are on the bus while they are on.
     */
    void subscribe(Object listener);

    /** Takes {@code listener} off the event bus. */
    void unsubscribe(Object listener);

    /** A folder for the plugin's own files ({@code <game dir>/jello/plugins/<id>/}), created on first call. */
    Path dataDir();
}
