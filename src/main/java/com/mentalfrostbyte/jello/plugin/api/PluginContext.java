package com.mentalfrostbyte.jello.plugin.api;

import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.ui6.widgets.Ui6Toast;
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

    /* Since API 2 */

    /**
     * Gives one of the plugin's screens a name the player can open it by: an entry in Spotlight, and a row in the Keybind
     * Manager, where a key can be bound to it. {@code key} is unique within the plugin; {@code title} is the screen's name
     * (English, like a module's name) and {@code subtitle} says what it is for and may be empty. Jello calls {@code factory}
     * each time the screen is opened.
     */
    void registerScreen(String key, String title, String subtitle, Supplier<? extends PluginScreen> factory);

    /** Opens the screen registered under {@code key}. Does nothing while the plugin is not running. */
    void openScreen(String key);

    /** Shows {@code screen} in place of the one that is open. Does nothing while the plugin is not running. */
    void openScreen(PluginScreen screen);

    /** Shows a notification card. Errors from its buttons and its art are pinned on the plugin. */
    void toast(Ui6Toast toast);

    /** Background threads and timers that stop with the plugin. */
    PluginTasks tasks();

    /** The system's password store, for sign-in tokens and keys. */
    PluginSecrets secrets();

    /**
     * The plugin's text for {@code key} in the player's language, from {@code assets/<plugin id>/i18n/<language>.json} in
     * its jar (flat keys to text; the languages are Jello's, such as {@code de} or {@code zh-Hans}), or {@code english} when it
     * has no translation. {@code {0}}, {@code {1}} in the text are replaced by {@code args}.
     */
    String text(String key, String english, Object... args);

    /**
     * Hands Jello the seed of the server being played. It is saved only when Jello has none for this server: a seed the
     * player set is never replaced, and Jello does not tell a plugin what it is. Client thread.
     */
    SeedOffer offerWorldSeed(long seed);
}
