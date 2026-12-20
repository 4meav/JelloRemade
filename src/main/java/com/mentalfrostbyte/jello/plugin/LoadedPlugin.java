package com.mentalfrostbyte.jello.plugin;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.plugin.api.JelloPlugin;
import com.mentalfrostbyte.jello.plugin.api.PluginInfo;
import com.mentalfrostbyte.jello.plugin.api.PluginModule;
import com.mentalfrostbyte.jello.plugin.api.PluginScreen;
import net.fabricmc.loader.api.entrypoint.EntrypointContainer;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * One discovered plugin and everything Jello knows about it: metadata, what it registered, whether it runs, and its
 * error if it failed. Read by the Plugins page; changed only by {@link PluginManager}.
 */
public final class LoadedPlugin {
    /** What the Plugins page shows for a plugin. */
    public enum State {
        /** Started and running. */
        RUNNING,
        /** Turned off by the user. */
        OFF,
        /** Threw while starting or running; Jello turned it off for this session. */
        FAILED,
        /** Built for a plugin API or Jello version this Jello does not run. */
        INCOMPATIBLE,
        /** Not started: safe mode. */
        SAFE_MODE,
        /** On, but the current client mode does not run it (Jello Legit without Legit-safe and the user's allow, No Addons). */
        NOT_IN_MODE,
        /** Turned on or off, takes effect after a restart. */
        RESTART_PENDING
    }

    final PluginInfo info;
    final EntrypointContainer<JelloPlugin> entrypoint;
    /** Folders or jars the plugin's classes are loaded from (to pin an event error on it). */
    final List<Path> origins;
    /** Why it cannot run (API or Jello version), or null. */
    final String incompatibility;

    JelloPlugin instance;
    PluginContextImpl context;
    boolean loaded;
    volatile boolean running;
    /** The on/off choice this session started with, for plugins that need a restart. */
    Boolean startedWanted;
    long startMillis = -1;

    volatile Throwable error;
    String errorPhase;

    final List<Supplier<? extends PluginModule>> moduleFactories = new ArrayList<>();
    final List<SigmaHudElement> hudElements = new ArrayList<>();
    final List<Command> commands = new ArrayList<>();
    final List<String> spotlightActions = new ArrayList<>();
    final List<NamedScreen> screens = new ArrayList<>();
    final List<Setting<?>> settings = new ArrayList<>();
    final List<Object> listeners = new ArrayList<>();
    /** Names of the modules it added the last time the module list was built. */
    final List<String> moduleNames = new ArrayList<>();

    /** A screen the plugin registered; {@code name} is what the Keybind Manager lists and saves. */
    record NamedScreen(String key, String title, String name, Supplier<? extends PluginScreen> factory) {
    }

    LoadedPlugin(PluginInfo info, EntrypointContainer<JelloPlugin> entrypoint, List<Path> origins, String incompatibility) {
        this.info = info;
        this.entrypoint = entrypoint;
        this.origins = List.copyOf(origins);
        this.incompatibility = incompatibility;
    }

    public PluginInfo info() {
        return this.info;
    }

    public State state() {
        return PluginManager.stateOf(this);
    }

    public boolean isRunning() {
        return this.running;
    }

    /** The user's on/off choice (saved in the Jello config). */
    public boolean isWanted() {
        return PluginManager.wanted(this);
    }

    /** The user allowed this Legit-safe plugin in Jello Legit. */
    public boolean isAllowedInLegit() {
        return PluginManager.allowedInLegit(this);
    }

    /** Why it cannot run, or null. */
    public String incompatibility() {
        return this.incompatibility;
    }

    /** The error that turned it off, or null. */
    public Throwable error() {
        return this.error;
    }

    /** What it was doing when it failed ("starting", "event EventUpdate in StepCounter", ...), or null. */
    public String errorPhase() {
        return this.errorPhase;
    }

    /** Milliseconds {@code onLoad} and {@code onEnable} took the first time, or -1. */
    public long startMillis() {
        return this.startMillis;
    }

    public List<Setting<?>> settings() {
        return List.copyOf(this.settings);
    }

    public int moduleCount() {
        return this.moduleFactories.size();
    }

    public int hudElementCount() {
        return this.hudElements.size();
    }

    public int commandCount() {
        return this.commands.size();
    }

    public int spotlightCount() {
        return this.spotlightActions.size();
    }

    public int screenCount() {
        return this.screens.size();
    }

    /** Titles of its screens. */
    public List<String> screenTitles() {
        return this.screens.stream().map(NamedScreen::title).toList();
    }

    /** Titles of its Spotlight actions. */
    public List<String> spotlightTitles() {
        return List.copyOf(this.spotlightActions);
    }

    /** Its HUD elements' names, as the HUD editor shows them. */
    public List<String> hudNames() {
        List<String> names = new ArrayList<>();
        for (SigmaHudElement element : this.hudElements) {
            names.add(element.displayName());
        }
        return names;
    }

    /** Its commands' names, without the dot. */
    public List<String> commandNames() {
        List<String> names = new ArrayList<>();
        for (Command command : this.commands) {
            names.add(command.getName());
        }
        return names;
    }

    /** The jar (or, in a dev run, the folder) its classes come from, or null when Fabric does not say. */
    public Path file() {
        return this.origins.isEmpty() ? null : this.origins.getFirst();
    }

    /** Names of its modules as last built (empty until it has run). */
    public List<String> moduleNames() {
        return List.copyOf(this.moduleNames);
    }

    /** "2 modules · 1 HUD element · 1 Spotlight entry", or "" when it adds nothing (yet). */
    public String addsSummary() {
        List<String> parts = new ArrayList<>();
        int modules = this.moduleCount();
        count(parts, modules, JelloText.t("plugin.adds.module.one", "1 module"), JelloText.t("plugin.adds.module.many", "{0} modules", modules));
        int huds = this.hudElementCount();
        count(parts, huds, JelloText.t("plugin.adds.hud.one", "1 HUD element"), JelloText.t("plugin.adds.hud.many", "{0} HUD elements", huds));
        int screens = this.screenCount();
        count(parts, screens, JelloText.t("plugin.adds.screen.one", "1 screen"), JelloText.t("plugin.adds.screen.many", "{0} screens", screens));
        int commands = this.commandCount();
        count(parts, commands, JelloText.t("plugin.adds.command.one", "1 command"), JelloText.t("plugin.adds.command.many", "{0} commands", commands));
        int spotlight = this.spotlightCount();
        count(parts, spotlight, JelloText.t("plugin.adds.spotlight.one", "1 Spotlight entry"),
                JelloText.t("plugin.adds.spotlight.many", "{0} Spotlight entries", spotlight));
        return String.join(" · ", parts);
    }

    private static void count(List<String> parts, int n, String one, String many) {
        if (n > 0) {
            parts.add(n == 1 ? one : many);
        }
    }

    @Override
    public String toString() {
        return this.info.id() + " " + this.info.version();
    }
}
