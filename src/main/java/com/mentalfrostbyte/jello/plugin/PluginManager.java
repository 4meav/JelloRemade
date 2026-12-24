package com.mentalfrostbyte.jello.plugin;

import com.mentalfrostbyte.jello.util.JelloFolder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.command.Command;
import com.mentalfrostbyte.jello.features.BuiltInFeature;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.UxIcons;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteIndex;
import com.mentalfrostbyte.jello.gui.impl.jello.ux.spotlight.PaletteItem;
import com.mentalfrostbyte.jello.hud.HudRegistry;
import com.mentalfrostbyte.jello.hud.SigmaHudElement;
import com.mentalfrostbyte.jello.i18n.JelloText;
import com.mentalfrostbyte.jello.managers.CommandManager;
import com.mentalfrostbyte.jello.managers.GuiManager;
import com.mentalfrostbyte.jello.module.Module;
import com.mentalfrostbyte.jello.module.settings.Setting;
import com.mentalfrostbyte.jello.plugin.api.JelloPlugin;
import com.mentalfrostbyte.jello.plugin.api.JelloPluginApi;
import com.mentalfrostbyte.jello.plugin.api.PluginInfo;
import com.mentalfrostbyte.jello.plugin.api.PluginModule;
import com.mentalfrostbyte.jello.plugin.api.PluginScreen;
import com.mentalfrostbyte.jello.plugin.store.PluginStore;
import com.mentalfrostbyte.jello.util.client.ClientMode;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.SemanticVersion;
import net.fabricmc.loader.api.VersionParsingException;
import net.fabricmc.loader.api.entrypoint.EntrypointContainer;
import net.fabricmc.loader.api.metadata.CustomValue;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.fabricmc.loader.api.metadata.Person;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import team.sdhq.eventBus.EventBus;

import java.io.IOException;
import java.lang.reflect.Method;
import java.net.URL;
import java.nio.file.Path;
import java.security.CodeSource;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Finds plugins, starts and stops them with the client mode, keeps their on/off choice in the Jello config, and turns
 * off a plugin that throws instead of letting the error reach the client.
 * <p>
 * A plugin is a Fabric mod with a {@code "jello"} entrypoint implementing {@link JelloPlugin} and a
 * {@code "jello:plugin"} block in its {@code fabric.mod.json}; see {@code docs/jello6/PLUGINS.md}.
 * <p>
 * Order at launch: {@link #discover()} (after {@code Client.start()}, so the config is read) reads metadata and checks
 * versions but runs no plugin code. When a mode is picked, {@code ModuleRegistry.create} calls {@link #applyMode} (safe
 * mode is decided then, once), which starts the plugins that run in that mode, and then {@link #modulesFor} for their
 * modules.
 * <p>
 * Config: {@code config.json} → {@code "plugins"} → {@code "<id>"} → {@code {"enabled": true, "legit": false,
 * "settings": [{"name": ..., "value": ...}]}}. Module state and keybinds of plugin modules are saved with Jello's own
 * modules.
 * <p>
 * For the launcher: {@code jello/plugins-state.json} says how each plugin is doing ({@link PluginStateFile}), and
 * {@code -Djello.plugins.off} turns plugins off before a profile's first run ({@link #OFF_PROPERTY}).
 */
public final class PluginManager {
    public static final Logger LOGGER = LoggerFactory.getLogger("Jello/Plugins");
    /** {@code -Djello.safeMode=true}: start with every plugin off for this session. */
    public static final String SAFE_MODE_PROPERTY = "jello.safeMode";
    /**
     * {@code -Djello.plugins.off=<id>,<id>}: these plugins start off and are saved as off. The launcher passes it for
     * a profile's first run (no {@code config.json} yet), so a switch turned off there holds from the start.
     */
    public static final String OFF_PROPERTY = "jello.plugins.off";
    private static final String CONFIG_KEY = "plugins";

    private static final List<LoadedPlugin> PLUGINS = new CopyOnWriteArrayList<>();
    private static final Map<Command, LoadedPlugin> COMMAND_OWNERS = new IdentityHashMap<>();
    private static final ClassValue<Optional<LoadedPlugin>> CLASS_OWNERS = new ClassValue<>() {
        @Override
        protected Optional<LoadedPlugin> computeValue(Class<?> type) {
            return Optional.ofNullable(findOwner(type));
        }
    };

    /** Plugins seen for the first time this launch (no entry in the config yet): told about once, at the first mode. */
    private static final List<LoadedPlugin> NEW_PLUGINS = new ArrayList<>();

    private static boolean discovered;
    /** Null until the first mode is applied. */
    private static volatile Boolean safeMode;
    private static volatile boolean shiftSeen;
    private static ClientMode currentMode = ClientMode.INDETERMINATE;

    private PluginManager() {
    }

    /* Discovery */

    /** Reads every plugin's metadata and checks versions. Runs no plugin code. Called once at launch. */
    public static synchronized void discover() {
        if (discovered) {
            return;
        }
        discovered = true;

        Set<String> seen = new HashSet<>();
        List<EntrypointContainer<JelloPlugin>> containers;
        try {
            containers = FabricLoader.getInstance().getEntrypointContainers(JelloPluginApi.ENTRYPOINT, JelloPlugin.class);
        } catch (RuntimeException exception) {
            LOGGER.error("Could not list plugins", exception);
            containers = List.of();
        }

        Set<String> startOff = parseIds(System.getProperty(OFF_PROPERTY));
        Set<String> turnedOff = new HashSet<>();
        for (EntrypointContainer<JelloPlugin> container : containers) {
            ModMetadata meta = container.getProvider().getMetadata();
            if (!seen.add(meta.getId())) {
                LOGGER.warn("Plugin {} has more than one \"{}\" entrypoint; only the first is used", meta.getId(), JelloPluginApi.ENTRYPOINT);
                continue;
            }

            PluginInfo info = readInfo(meta);
            String incompatibility = checkCompatible(info);
            LoadedPlugin plugin = new LoadedPlugin(info, container, originsOf(container), incompatibility);
            if (applyStartOff(Client.getInstance().config, info.id(), startOff)) {
                turnedOff.add(info.id());
            }
            plugin.startedWanted = wanted(plugin);
            PLUGINS.add(plugin);
            if (incompatibility == null && config(plugin, false) == null) {
                NEW_PLUGINS.add(plugin);
            }
            if (incompatibility != null) {
                LOGGER.warn("Plugin {} {} will not run: {}", info.id(), info.version(), incompatibility);
            } else {
                LOGGER.info("Found plugin {} {} ({}, plugin API {})", info.id(), info.version(), info.name(), info.apiVersion());
            }
        }

        if (!startOff.isEmpty()) {
            LOGGER.info("Starting off ({}): {}", OFF_PROPERTY, turnedOff.isEmpty() ? "none found" : String.join(", ", turnedOff));
            for (String id : startOff) {
                if (!turnedOff.contains(id)) {
                    LOGGER.warn("{} names {}, which is not an installed plugin", OFF_PROPERTY, id);
                }
            }
            if (!turnedOff.isEmpty()) {
                Client.getInstance().saveClientData();
            }
        }
        writeState();

        if (!PLUGINS.isEmpty()) {
            // Safe mode is also chosen by holding Shift while the game loads; the window exists only from here on.
            ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
                if (safeMode == null && !shiftSeen && shiftDown()) {
                    shiftSeen = true;
                    LOGGER.info("Shift is held: plugins start in safe mode (off) this session");
                }
            });
        }
    }

    private static PluginInfo readInfo(ModMetadata meta) {
        int api = 0;
        boolean legitSafe = false;
        boolean needsRestart = false;
        String minJello = null;
        CustomValue block = meta.getCustomValue(JelloPluginApi.METADATA_KEY);
        if (block != null && block.getType() == CustomValue.CvType.OBJECT) {
            CustomValue.CvObject object = block.getAsObject();
            CustomValue value = object.get("api");
            if (value != null && value.getType() == CustomValue.CvType.NUMBER) {
                api = value.getAsNumber().intValue();
            }
            legitSafe = bool(object.get("legitSafe"));
            needsRestart = bool(object.get("needsRestart"));
            value = object.get("minJello");
            if (value != null && value.getType() == CustomValue.CvType.STRING) {
                minJello = value.getAsString();
            }
        }

        List<String> authors = new ArrayList<>();
        for (Person person : meta.getAuthors()) {
            authors.add(person.getName());
        }
        return new PluginInfo(meta.getId(), meta.getName(), meta.getVersion().getFriendlyString(), meta.getDescription(),
                authors, api, legitSafe, needsRestart, minJello,
                meta.getContact().get("homepage").orElse(null),
                meta.getContact().get("sources").orElse(null),
                meta.getContact().get("issues").orElse(null));
    }

    private static boolean bool(CustomValue value) {
        return value != null && value.getType() == CustomValue.CvType.BOOLEAN && value.getAsBoolean();
    }

    /** Why the plugin cannot run on this Jello, or null when it can. */
    public static String checkCompatible(PluginInfo info) {
        int api = info.apiVersion();
        if (api <= 0) {
            return JelloText.t("plugin.incompatible.noApi", "Its fabric.mod.json does not say which plugin API it was built for (\"{0}\": {\"api\": {1}}).",
                    JelloPluginApi.METADATA_KEY, JelloPluginApi.VERSION);
        }
        if (api > JelloPluginApi.VERSION) {
            return JelloText.t("plugin.incompatible.newer", "Needs a newer Jello: built for plugin API {0}, this Jello has API {1}.", api, JelloPluginApi.VERSION);
        }
        if (api < JelloPluginApi.MIN_SUPPORTED) {
            return JelloText.t("plugin.incompatible.older", "Built for plugin API {0}, which this Jello no longer runs. Ask its author for an update.", api);
        }
        if (info.minJello() != null) {
            try {
                if (SemanticVersion.parse(Client.RELEASE_TARGET).compareTo(SemanticVersion.parse(info.minJello())) < 0) {
                    return JelloText.t("plugin.incompatible.minJello", "Needs Jello {0} or newer; this is Jello {1}.", info.minJello(), Client.RELEASE_TARGET);
                }
            } catch (VersionParsingException exception) {
                return JelloText.t("plugin.incompatible.badMin", "Its minimum Jello version \"{0}\" is not a version number.", info.minJello());
            }
        }
        return null;
    }

    private static List<Path> originsOf(EntrypointContainer<JelloPlugin> container) {
        try {
            List<Path> paths = new ArrayList<>();
            for (Path path : container.getProvider().getOrigin().getPaths()) {
                paths.add(path.toAbsolutePath().normalize());
            }
            return paths;
        } catch (RuntimeException exception) {
            // Nested jars have no paths of their own; errors from them are still caught, only not pinned by class.
            return List.of();
        }
    }

    /* Modes and safe mode */

    /**
     * Starts the plugins that run in {@code mode} and stops the others. Called by {@code ModuleRegistry.create} before
     * the module list is built, so it runs on every mode change and module-list rebuild.
     */
    public static synchronized void applyMode(ClientMode mode) {
        if (!discovered) {
            return;
        }
        currentMode = mode;
        if (safeMode == null) {
            boolean on = Boolean.getBoolean(SAFE_MODE_PROPERTY) || shiftSeen || shiftDown();
            safeMode = on;
            if (on) {
                // Jello Studio, Jello Orbit and Spotify are off in safe mode too, so it is always worth saying.
                LOGGER.info("Safe mode: Studio, Orbit, Spotify and {} plugin(s) stay off this session", PLUGINS.size());
                notifyUser(JelloText.t("plugins.safeMode.toast.title", "Safe mode"),
                        JelloText.t("plugins.safeMode.toast.body", "Jello's parts and plugins are off for now."));
            } else {
                announceNew();
            }
            BuiltInFeature.refresh();
        }

        for (LoadedPlugin plugin : PLUGINS) {
            boolean run = shouldRun(plugin, mode);
            if (run && !plugin.running) {
                start(plugin);
            } else if (!run && plugin.running) {
                stop(plugin, effectiveWanted(plugin) ? "not run in " + mode : "turned off");
            }
        }
        writeState();
        // What the store offers depends on the mode (Jello Legit).
        PluginStore.get().reload();
    }

    /**
     * A plugin found for the first time starts on; this tells the player once, and writes its entry (with
     * {@code "enabled": true}) so the next start does not tell again. In safe mode it waits for a normal start.
     */
    private static void announceNew() {
        if (NEW_PLUGINS.isEmpty()) {
            return;
        }
        for (LoadedPlugin plugin : NEW_PLUGINS) {
            config(plugin, true).addProperty("enabled", true);
        }
        if (NEW_PLUGINS.size() == 1) {
            notifyUser(JelloText.t("plugin.new.one", "New plugin is on"), JelloText.t("plugin.new.oneDetail", "{0}. Turn it off in Settings.", NEW_PLUGINS.getFirst().info.name()));
        } else {
            notifyUser(JelloText.t("plugin.new.many", "{0} new plugins are on", NEW_PLUGINS.size()), JelloText.t("plugin.new.manyDetail", "Turn them off in Jello Settings."));
        }
        NEW_PLUGINS.clear();
        Client.getInstance().saveClientData();
    }

    /** The modules of the running plugins, leaving out any whose name a module in {@code builtIn} already has. */
    public static synchronized List<Module> modulesFor(ClientMode mode, Collection<Module> builtIn) {
        if (!discovered) {
            return List.of();
        }

        Set<String> taken = new HashSet<>();
        for (Module module : builtIn) {
            taken.add(module.getName().toLowerCase(Locale.ROOT));
        }

        List<Module> modules = new ArrayList<>();
        for (LoadedPlugin plugin : PLUGINS) {
            plugin.moduleNames.clear();
            if (!plugin.running) {
                continue;
            }

            List<Module> own = new ArrayList<>();
            try {
                for (var factory : plugin.moduleFactories) {
                    PluginModule module = factory.get();
                    if (module == null) {
                        continue;
                    }
                    module.attach(plugin.info);
                    if (!taken.add(module.getName().toLowerCase(Locale.ROOT))) {
                        LOGGER.warn("Plugin {}: left out module {}, a module with that name already exists", plugin.info.id(), module.getName());
                        continue;
                    }
                    own.add(module);
                }
            } catch (Throwable exception) {
                rethrowFatal(exception);
                fail(plugin, "creating its modules", exception);
                continue;
            }

            modules.addAll(own);
            for (Module module : own) {
                plugin.moduleNames.add(module.getName());
            }
            if (!own.isEmpty()) {
                LOGGER.info("Plugin {} adds module(s) {}", plugin.info.id(), String.join(", ", plugin.moduleNames));
            }
        }
        return modules;
    }

    /** Stops every running plugin ({@code onDisable}) as the game closes, before Jello saves its config. */
    public static synchronized void shutdown() {
        for (LoadedPlugin plugin : PLUGINS) {
            if (plugin.running) {
                stop(plugin, "game closing");
            }
        }
    }

    private static boolean shouldRun(LoadedPlugin plugin, ClientMode mode) {
        return plugin.incompatibility == null
                && plugin.error == null
                && !Boolean.TRUE.equals(safeMode)
                && effectiveWanted(plugin)
                && runsIn(plugin, mode);
    }

    private static boolean effectiveWanted(LoadedPlugin plugin) {
        return plugin.info.needsRestart() && plugin.startedWanted != null ? plugin.startedWanted : wanted(plugin);
    }

    /** Full Jello runs every plugin; Jello Legit only Legit-safe ones the user allowed; No Addons none. */
    private static boolean runsIn(LoadedPlugin plugin, ClientMode mode) {
        return switch (mode) {
            case JELLO -> true;
            case LEGIT -> plugin.info.legitSafe() && allowedInLegit(plugin);
            default -> false;
        };
    }

    private static boolean shiftDown() {
        try {
            return InputConstants.isKeyDown(InputConstants.KEY_LSHIFT) || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT);
        } catch (RuntimeException | LinkageError exception) {
            return false;
        }
    }

    /** True when plugins are off for this session (safe mode). False until the first mode is picked. */
    public static boolean isSafeMode() {
        return Boolean.TRUE.equals(safeMode);
    }

    /**
     * True when this session will be (or is) in safe mode: the flag is set or Shift was held. Live while the game loads,
     * before {@link #isSafeMode} is decided; the loading screen shows it.
     */
    public static boolean safeModeAsked() {
        return Boolean.getBoolean(SAFE_MODE_PROPERTY) || shiftSeen || Boolean.TRUE.equals(safeMode);
    }

    /** True when safe mode came from the {@code -Djello.safeMode=true} flag (the launcher), not from Shift. */
    public static boolean safeModeByFlag() {
        return Boolean.getBoolean(SAFE_MODE_PROPERTY);
    }

    /** True until the first mode is picked: holding Shift now still starts in safe mode. */
    public static boolean safeModeOpen() {
        return safeMode == null;
    }

    /* Start and stop */

    private static void start(LoadedPlugin plugin) {
        long started = System.nanoTime();
        String phase = plugin.loaded ? "starting" : "loading";
        try {
            if (!plugin.loaded) {
                plugin.instance = plugin.entrypoint.getEntrypoint();
                plugin.context = new PluginContextImpl(plugin);
                plugin.instance.onLoad(plugin.context);
                plugin.loaded = true;
                phase = "starting";
            }

            plugin.running = true;
            plugin.context.tasks.open();
            for (SigmaHudElement element : plugin.hudElements) {
                HudRegistry.register(element);
            }
            for (Object listener : plugin.listeners) {
                EventBus.register(listener);
            }
            plugin.instance.onEnable();
        } catch (Throwable exception) {
            rethrowFatal(exception);
            fail(plugin, phase, exception);
            return;
        }

        long millis = (System.nanoTime() - started) / 1_000_000L;
        if (plugin.startMillis < 0) {
            plugin.startMillis = millis;
        }
        String adds = plugin.addsSummary();
        LOGGER.info("Plugin {} {} started in {} ms{}", plugin.info.id(), plugin.info.version(), millis,
                adds.isEmpty() ? "" : " (" + adds + ")");
    }

    private static void stop(LoadedPlugin plugin, String reason) {
        plugin.running = false;
        if (plugin.context != null) {
            plugin.context.close();
        }
        for (Object listener : plugin.listeners) {
            EventBus.unregister(listener);
        }
        for (SigmaHudElement element : plugin.hudElements) {
            HudRegistry.unregister(element.id());
        }
        if (plugin.instance != null && plugin.loaded) {
            try {
                plugin.instance.onDisable();
            } catch (Throwable exception) {
                rethrowFatal(exception);
                LOGGER.warn("Plugin {} threw while stopping", plugin.info.id(), exception);
            }
        }
        LOGGER.info("Plugin {} stopped ({})", plugin.info.id(), reason);
    }

    /* Errors */

    /**
     * Turns {@code plugin} off for this session after it threw, logs the error and tells the user. Its modules are
     * turned off; the module list is rebuilt without them at the next mode change.
     */
    static void fail(LoadedPlugin plugin, String phase, Throwable exception) {
        rethrowFatal(exception);
        synchronized (plugin) {
            if (plugin.error != null) {
                LOGGER.warn("Plugin {} (already off) threw again while {}", plugin.info.id(), phase, exception);
                return;
            }
            plugin.error = exception;
            plugin.errorPhase = phase;
        }
        LOGGER.error("Plugin {} {} failed while {}. Jello turned it off for this session.", plugin.info.id(), plugin.info.version(), phase, exception);
        writeState();
        onClientThread(() -> {
            if (plugin.running) {
                stop(plugin, "failed");
            }
            Client client = Client.getInstance();
            if (client.moduleManager != null) {
                for (Module module : client.moduleManager.getModules()) {
                    if (module instanceof PluginModule own && own.plugin() == plugin.info && module.isEnabled()) {
                        own.setEnabledBasic(false);
                    }
                }
            }
            notifyUser(JelloText.t("plugin.error.title", "Plugin turned off"), JelloText.t("plugin.error.detail", "{0} had an error.", plugin.info.name()));
        });
    }

    /** From {@link PluginModule}: turning a plugin module on or off threw. */
    public static void reportModuleError(PluginModule module, String phase, Throwable exception) {
        LoadedPlugin plugin = byInfo(module.plugin());
        if (plugin == null) {
            plugin = ownerOf(module.getClass());
        }
        if (plugin != null) {
            fail(plugin, phase, exception);
        } else {
            LOGGER.error("Plugin module {} threw while {}", module.getName(), phase, exception);
        }
    }

    /**
     * From the event bus: a listener threw. Returns true when the listener belongs to a plugin, which is then turned
     * off; false leaves the error to the bus's own logging.
     */
    public static boolean reportListenerError(Object owner, Method method, Throwable exception) {
        LoadedPlugin plugin = null;
        for (LoadedPlugin candidate : PLUGINS) {
            if (candidate.listeners.contains(owner)) {
                plugin = candidate;
                break;
            }
        }
        if (plugin == null && owner instanceof PluginModule module) {
            plugin = byInfo(module.plugin());
        }
        if (plugin == null) {
            plugin = ownerOf(owner.getClass());
        }
        if (plugin == null) {
            return false;
        }

        EventBus.unregister(owner);
        String event = method.getParameterCount() == 1 ? method.getParameterTypes()[0].getSimpleName() : "an event";
        fail(plugin, "handling " + event + " in " + owner.getClass().getSimpleName() + "." + method.getName(), exception);
        return true;
    }

    /** From the command manager: a command threw. Returns true when it is a plugin's command (now turned off). */
    public static boolean reportCommandError(Command command, Throwable exception) {
        LoadedPlugin plugin = command != null ? COMMAND_OWNERS.get(command) : null;
        if (plugin == null) {
            return false;
        }
        fail(plugin, "running command ." + command.getName(), exception);
        return true;
    }

    /** From {@link PluginScreen}: drawing it or one of its hooks threw. */
    public static void reportScreenError(PluginScreen screen, String what, Throwable exception) {
        rethrowFatal(exception);
        String phase = "screen " + screen.getClass().getSimpleName() + " (" + what + ")";
        LoadedPlugin plugin = byInfo(screen.plugin());
        if (plugin != null) {
            fail(plugin, phase, exception);
        } else {
            LOGGER.error("A plugin's {} threw", phase, exception);
            Minecraft.getInstance().gui.setScreen(null);
        }
    }

    /** From {@link PluginScreen}: it went away, so the map pictures drawn on it can go. */
    public static void screenClosed(PluginInfo owner) {
        LoadedPlugin plugin = byInfo(owner);
        if (plugin != null && plugin.context != null) {
            plugin.context.map.close();
        }
    }

    /** {@code body} as something Jello may call at any time: skipped while the plugin is not running, and its errors turn it off. */
    static Runnable guarded(LoadedPlugin plugin, String phase, Runnable body) {
        return () -> {
            if (!plugin.running || plugin.error != null) {
                return;
            }
            try {
                body.run();
            } catch (Throwable exception) {
                rethrowFatal(exception);
                fail(plugin, phase, exception);
            }
        };
    }

    private static void rethrowFatal(Throwable exception) {
        if (exception instanceof VirtualMachineError error && !(exception instanceof StackOverflowError)) {
            throw error;
        }
    }

    /* Registrations from PluginContextImpl */

    static void liveHud(LoadedPlugin plugin, boolean on) {
        for (SigmaHudElement element : plugin.hudElements) {
            if (on) {
                HudRegistry.register(element);
            } else {
                HudRegistry.unregister(element.id());
            }
        }
    }

    static void addCommand(LoadedPlugin plugin, Command command) {
        CommandManager manager = Client.getInstance().commandManager;
        if (manager == null) {
            LOGGER.warn("Plugin {}: commands are not ready, left out .{}", plugin.info.id(), command.getName());
            return;
        }
        Set<String> names = new HashSet<>();
        names.add(command.getName());
        names.addAll(List.of(command.getAlias()));
        for (Command existing : manager.commands) {
            if (names.contains(existing.getName()) || List.of(existing.getAlias()).stream().anyMatch(names::contains)) {
                LOGGER.warn("Plugin {}: left out .{}, the name is taken by .{}", plugin.info.id(), command.getName(), existing.getName());
                return;
            }
        }
        plugin.commands.add(command);
        synchronized (COMMAND_OWNERS) {
            COMMAND_OWNERS.put(command, plugin);
        }
        manager.register(command);
    }

    /**
     * For {@link CommandManager#isAvailable}: null for Jello's own commands, else whether the plugin's command can run
     * now (its plugin is running).
     */
    public static Boolean commandAvailable(Command command) {
        LoadedPlugin plugin;
        synchronized (COMMAND_OWNERS) {
            plugin = COMMAND_OWNERS.get(command);
        }
        return plugin == null ? null : plugin.running;
    }

    static void addSpotlightAction(LoadedPlugin plugin, String key, String title, String subtitle, Runnable action) {
        plugin.spotlightActions.add(title);
        addSpotlightRow(plugin, key, title, subtitle, UxIcons.CHEVRON_RIGHT, action);
    }

    private static void addSpotlightRow(LoadedPlugin plugin, String key, String title, String subtitle, UxIcons icon, Runnable action) {
        PaletteIndex.registerAction(() -> {
            if (!plugin.running) {
                return null;
            }
            PaletteItem item = PaletteIndex.action("plugin." + plugin.info.id() + "." + key, title, subtitle, icon,
                    guarded(plugin, "running Spotlight action \"" + title + "\"", action));
            item.chip = plugin.info.name();
            return item;
        });
    }

    /* Screens */

    static void addScreen(LoadedPlugin plugin, String key, String title, String subtitle, Supplier<? extends PluginScreen> factory) {
        Set<String> taken = new HashSet<>(GuiManager.screenToScreenName.values());
        for (LoadedPlugin other : PLUGINS) {
            for (LoadedPlugin.NamedScreen screen : other.screens) {
                if (other == plugin && screen.key().equals(key)) {
                    throw new IllegalArgumentException("Screen key \"" + key + "\" is already registered");
                }
                taken.add(screen.name());
            }
        }
        plugin.screens.add(new LoadedPlugin.NamedScreen(key, title, screenName(title, plugin.info.name(), taken), factory));
        addSpotlightRow(plugin, "screen." + key, title, subtitle, UxIcons.PUZZLE, () -> openScreen(plugin, key));
    }

    /** The name a screen is bound by: its title, with the plugin's name after it when another screen has that title. */
    static String screenName(String title, String plugin, Set<String> taken) {
        String name = title;
        for (int n = 2; taken.contains(name); n++) {
            name = n == 2 ? title + " (" + plugin + ")" : title + " (" + plugin + " " + (n - 1) + ")";
        }
        return name;
    }

    /** The screens of the running plugins, by the name the Keybind Manager lists and saves them under. */
    public static List<String> screenNames() {
        List<String> names = new ArrayList<>();
        for (LoadedPlugin plugin : PLUGINS) {
            if (plugin.running) {
                plugin.screens.forEach(screen -> names.add(screen.name()));
            }
        }
        return names;
    }

    /** Opens a plugin's screen by that name (a key bound to it); false when no running plugin has it. */
    public static boolean openScreenByName(String name) {
        for (LoadedPlugin plugin : PLUGINS) {
            if (plugin.running) {
                for (LoadedPlugin.NamedScreen screen : plugin.screens) {
                    if (screen.name().equals(name)) {
                        openScreen(plugin, screen.key());
                        return true;
                    }
                }
            }
        }
        return false;
    }

    static void openScreen(LoadedPlugin plugin, String key) {
        for (LoadedPlugin.NamedScreen screen : plugin.screens) {
            if (screen.key().equals(key)) {
                onClientThread(guarded(plugin, "opening screen " + key, () -> show(plugin, screen.factory().get())));
                return;
            }
        }
        throw new IllegalArgumentException("No screen is registered under \"" + key + "\"");
    }

    static void openScreen(LoadedPlugin plugin, PluginScreen screen) {
        onClientThread(guarded(plugin, "opening " + screen.getClass().getSimpleName(), () -> show(plugin, screen)));
    }

    private static void show(LoadedPlugin plugin, PluginScreen screen) {
        screen.attach(plugin.info);
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.gui.screen() instanceof ChatScreen) {
            // A chat command opened it: the chat closes whatever is open once the command has run, so wait for that.
            CommandManager.runRunnable(guarded(plugin, "opening " + screen.getClass().getSimpleName(), () -> minecraft.gui.setScreen(screen)));
        } else {
            minecraft.gui.setScreen(screen);
        }
    }

    /* Config */

    private static JsonObject config(LoadedPlugin plugin, boolean create) {
        return entry(Client.getInstance().config, plugin.info.id(), create);
    }

    /** {@code root.plugins.<id>}, made when {@code create} is set, else null when missing. */
    static JsonObject entry(JsonObject root, String id, boolean create) {
        JsonObject plugins = root.has(CONFIG_KEY) && root.get(CONFIG_KEY).isJsonObject() ? root.getAsJsonObject(CONFIG_KEY) : null;
        if (plugins == null) {
            if (!create) {
                return null;
            }
            plugins = new JsonObject();
            root.add(CONFIG_KEY, plugins);
        }
        JsonElement own = plugins.get(id);
        if (own != null && own.isJsonObject()) {
            return own.getAsJsonObject();
        }
        if (!create) {
            return null;
        }
        JsonObject fresh = new JsonObject();
        plugins.add(id, fresh);
        return fresh;
    }

    private static boolean flag(JsonObject root, String id, String key, boolean fallback) {
        JsonObject own = entry(root, id, false);
        JsonElement value = own != null ? own.get(key) : null;
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean() ? value.getAsBoolean() : fallback;
    }

    /** The on/off choice saved in {@code root}; a new plugin is on. */
    static boolean enabledIn(JsonObject root, String id) {
        return flag(root, id, "enabled", true);
    }

    /** The user's on/off choice; a new plugin is on. */
    static boolean wanted(LoadedPlugin plugin) {
        return enabledIn(Client.getInstance().config, plugin.info.id());
    }

    /** The user allowed this plugin in Jello Legit; off until they do. */
    static boolean allowedInLegit(LoadedPlugin plugin) {
        return flag(Client.getInstance().config, plugin.info.id(), "legit", false);
    }

    /** The ids in {@code -Djello.plugins.off}: comma-separated, spaces and empty items ignored. */
    static Set<String> parseIds(String value) {
        Set<String> ids = new LinkedHashSet<>();
        if (value != null) {
            for (String part : value.split(",")) {
                if (!part.isBlank()) {
                    ids.add(part.strip());
                }
            }
        }
        return ids;
    }

    /** Saves {@code id} as off in {@code root} when {@code startOff} names it; true when it did. */
    static boolean applyStartOff(JsonObject root, String id, Set<String> startOff) {
        if (!startOff.contains(id)) {
            return false;
        }
        entry(root, id, true).addProperty("enabled", false);
        return true;
    }

    /** Writes {@code jello/plugins-state.json} for the launcher (see {@link PluginStateFile}). */
    private static void writeState() {
        List<PluginStateFile.Entry> entries = new ArrayList<>();
        List<String> summary = new ArrayList<>();
        for (LoadedPlugin plugin : PLUGINS) {
            LoadedPlugin.State state = stateOf(plugin);
            String error = switch (state) {
                case FAILED -> {
                    Throwable thrown = plugin.error;
                    yield thrown != null ? PluginStateFile.errorLine(thrown, plugin.errorPhase) : null;
                }
                case INCOMPATIBLE -> plugin.incompatibility;
                default -> null;
            };
            String name = PluginStateFile.stateName(state, plugin.running);
            entries.add(new PluginStateFile.Entry(plugin.info.id(), name, error));
            summary.add(plugin.info.id() + " " + name);
        }
        try {
            Path file = JelloFolder.dir().resolve(PluginStateFile.FILE_NAME);
            if (PluginStateFile.write(file, PluginStateFile.toJson(JelloPluginApi.VERSION, entries)) && !summary.isEmpty()) {
                LOGGER.info("Plugin states for the launcher: {}", String.join(", ", summary));
            }
        } catch (IOException | RuntimeException exception) {
            LOGGER.warn("Could not write {}", PluginStateFile.FILE_NAME, exception);
        }
    }

    /**
     * Turns a plugin on or off and saves the choice. Takes effect now (the module list is rebuilt), or after a restart
     * for a plugin that says it needs one.
     */
    public static void setWanted(LoadedPlugin plugin, boolean on) {
        config(plugin, true).addProperty("enabled", on);
        rebuild(plugin);
    }

    /** Allows or blocks a Legit-safe plugin in Jello Legit and saves the choice. */
    public static void setAllowedInLegit(LoadedPlugin plugin, boolean allowed) {
        config(plugin, true).addProperty("legit", allowed);
        if (currentMode == ClientMode.LEGIT) {
            rebuild(plugin);
        } else {
            Client.getInstance().saveClientData();
        }
    }

    /** A plugin's switch: turns it on or off, or in Jello Legit allows it there (and turns it on when it has to). */
    public static void turn(LoadedPlugin plugin, boolean on) {
        if (Client.getInstance().clientMode == ClientMode.LEGIT) {
            if (on && !wanted(plugin)) {
                setWanted(plugin, true);
            }
            setAllowedInLegit(plugin, on);
        } else {
            setWanted(plugin, on);
        }
    }

    private static void rebuild(LoadedPlugin plugin) {
        Client client = Client.getInstance();
        client.saveClientData();
        if (!plugin.info.needsRestart() && currentMode != ClientMode.INDETERMINATE) {
            onClientThread(() -> client.setupClient(currentMode));
        }
    }

    static void loadSetting(LoadedPlugin plugin, Setting<?> setting) {
        JsonObject own = config(plugin, false);
        if (own == null || !own.has("settings") || !own.get("settings").isJsonArray()) {
            return;
        }
        for (JsonElement element : own.getAsJsonArray("settings")) {
            if (element.isJsonObject() && element.getAsJsonObject().has("name")
                    && setting.getName().equals(element.getAsJsonObject().get("name").getAsString())) {
                try {
                    setting.loadCurrentValueFromJSONObject(element.getAsJsonObject());
                } catch (RuntimeException exception) {
                    LOGGER.warn("Plugin {}: could not load setting {}", plugin.info.id(), setting.getName(), exception);
                }
                return;
            }
        }
    }

    /** Writes the plugin's settings into the config object; it reaches disk with the next config save. */
    static void saveSettings(LoadedPlugin plugin) {
        JsonArray settings = new JsonArray();
        for (Setting<?> setting : plugin.settings) {
            settings.add(setting.buildUpSettingData(new JsonObject()));
        }
        config(plugin, true).add("settings", settings);
    }

    /**
     * "Try again" on the Plugins page: starts a plugin that failed while running again now. False when it failed while
     * loading, which only a restart can retry (its first {@code onLoad} may have left half its parts registered).
     */
    public static boolean retry(LoadedPlugin plugin) {
        synchronized (plugin) {
            if (plugin.error == null || !plugin.loaded) {
                return plugin.error == null;
            }
            plugin.error = null;
            plugin.errorPhase = null;
        }
        LOGGER.info("Plugin {}: trying again", plugin.info.id());
        writeState();
        Client client = Client.getInstance();
        if (currentMode != ClientMode.INDETERMINATE) {
            onClientThread(() -> client.setupClient(currentMode));
        }
        return true;
    }

    /**
     * Where plugins are installed: the folder Fabric loads mods from (plugins are Fabric mods). The launcher names it with
     * {@code -Dfabric.modsFolder}, since profiles can share one; else it is the game folder's {@code mods}.
     */
    public static Path pluginsFolder() {
        String named = System.getProperty("fabric.modsFolder");
        return named != null && !named.isBlank() ? Path.of(named) : FabricLoader.getInstance().getGameDir().resolve("mods");
    }

    /** The game's current log, where plugin errors are written in full. */
    public static Path logFile() {
        return FabricLoader.getInstance().getGameDir().resolve("logs").resolve("latest.log");
    }

    /* Lookups */

    /** The plugin with the mod id {@code id}, or null. */
    public static LoadedPlugin byId(String id) {
        for (LoadedPlugin plugin : PLUGINS) {
            if (plugin.info.id().equals(id)) {
                return plugin;
            }
        }
        return null;
    }

    /** The plugin's modules in the current module list. */
    public static List<Module> modulesOf(LoadedPlugin plugin) {
        List<Module> modules = new ArrayList<>();
        Client client = Client.getInstance();
        if (client.moduleManager != null) {
            for (Module module : client.moduleManager.getModules()) {
                if (module instanceof PluginModule own && own.plugin() == plugin.info) {
                    modules.add(module);
                }
            }
        }
        return modules;
    }

    /** Every plugin found at launch, in load order. */
    public static List<LoadedPlugin> plugins() {
        return List.copyOf(PLUGINS);
    }

    /** True when any plugin was found; the Plugins page shows only then. */
    public static boolean hasPlugins() {
        return !PLUGINS.isEmpty();
    }

    /** The plugin a module comes from, or null for Jello's own. */
    public static LoadedPlugin pluginOf(Module module) {
        return module instanceof PluginModule own ? byInfo(own.plugin()) : null;
    }

    /** Whether the plugin is running; true for a null (not yet attached) plugin. */
    public static boolean isRunning(PluginInfo info) {
        if (info == null) {
            return true;
        }
        LoadedPlugin plugin = byInfo(info);
        return plugin == null || plugin.running;
    }

    static LoadedPlugin.State stateOf(LoadedPlugin plugin) {
        if (plugin.incompatibility != null) {
            return LoadedPlugin.State.INCOMPATIBLE;
        }
        if (plugin.error != null) {
            return LoadedPlugin.State.FAILED;
        }
        if (Boolean.TRUE.equals(safeMode)) {
            return LoadedPlugin.State.SAFE_MODE;
        }
        if (plugin.info.needsRestart() && plugin.startedWanted != null && plugin.startedWanted != wanted(plugin)) {
            return LoadedPlugin.State.RESTART_PENDING;
        }
        if (plugin.running) {
            return LoadedPlugin.State.RUNNING;
        }
        return wanted(plugin) ? LoadedPlugin.State.NOT_IN_MODE : LoadedPlugin.State.OFF;
    }

    private static LoadedPlugin byInfo(PluginInfo info) {
        if (info == null) {
            return null;
        }
        for (LoadedPlugin plugin : PLUGINS) {
            if (plugin.info == info) {
                return plugin;
            }
        }
        return null;
    }

    /** The plugin whose jar or folder {@code type} was loaded from, or null. */
    static LoadedPlugin ownerOf(Class<?> type) {
        return PLUGINS.isEmpty() ? null : CLASS_OWNERS.get(type).orElse(null);
    }

    /** The plugin {@code type} was loaded from, or null. */
    public static PluginInfo ownerInfo(Class<?> type) {
        LoadedPlugin plugin = ownerOf(type);
        return plugin == null ? null : plugin.info;
    }

    private static LoadedPlugin findOwner(Class<?> type) {
        try {
            CodeSource source = type.getProtectionDomain().getCodeSource();
            URL location = source != null ? source.getLocation() : null;
            if (location == null) {
                return null;
            }
            Path path = Path.of(location.toURI()).toAbsolutePath().normalize();
            for (LoadedPlugin plugin : PLUGINS) {
                for (Path origin : plugin.origins) {
                    if (path.equals(origin) || path.startsWith(origin)) {
                        return plugin;
                    }
                }
            }
        } catch (Exception | LinkageError exception) {
            return null;
        }
        return null;
    }

    /* Utilities */

    static void onClientThread(Runnable task) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.isSameThread()) {
            task.run();
        } else {
            minecraft.execute(task);
        }
    }

    private static void notifyUser(String title, String message) {
        try {
            if (Client.getInstance().getNotificationManager() != null) {
                Client.getInstance().getNotificationManager().send(title, message);
            }
        } catch (RuntimeException exception) {
            LOGGER.debug("Could not show notification", exception);
        }
    }
}
