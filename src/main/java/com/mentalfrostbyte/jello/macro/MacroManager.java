package com.mentalfrostbyte.jello.macro;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.config.ConfigIO;
import com.mojang.logging.LogUtils;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Macros (new in the port): a key and a list of lines (chat, {@code .} Sigma commands, {@code /} server commands,
 * {@code wait <ms>}) run in order. Saved in {@code sigma5/macros.json}:
 * {@code {"macros": [{"name": "home", "key": "key.keyboard.h", "lines": ["/home", "wait 500", ".t fly"]}]}}.
 * <p>Keys are dispatched by {@code KeyManager.press}, which calls {@link #onKeyPress} (so macros fire under the same
 * rules as module binds: no screen open, first press only, not in "No addons" mode). Runs advance on the client tick.
 * A macro that is already running is not started again, so a macro that runs itself stops there.
 */
public final class MacroManager {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_-]{1,32}");
    private static @Nullable MacroManager instance;

    private final Path file;
    private final MacroExecutor executor;
    /** By lower-case name, in creation order. */
    private final Map<String, Macro> macros = new LinkedHashMap<>();
    private final List<MacroRunner> running = new ArrayList<>();

    public MacroManager(Path file, MacroExecutor executor) {
        this.file = file;
        this.executor = executor;
    }

    /** The game's manager, loaded from {@code sigma5/macros.json} on first use; its runs advance every client tick. */
    public static synchronized MacroManager get() {
        if (instance == null) {
            MacroManager manager = new MacroManager(FabricLoader.getInstance().getGameDir().resolve("sigma5").resolve("macros.json"),
                    new GameMacroExecutor());
            manager.load();
            ClientTickEvents.END_CLIENT_TICK.register(client -> manager.tick(System.currentTimeMillis()));
            instance = manager;
        }
        return instance;
    }

    /** {@code KeyManager.press} hook: runs the macros bound to {@code keyName}. */
    public static void onKeyPress(String keyName) {
        get().press(keyName);
    }

    public static boolean isValidName(String name) {
        return name != null && NAME.matcher(name).matches();
    }

    public List<Macro> macros() {
        return List.copyOf(this.macros.values());
    }

    /** The macro named {@code name}, ignoring case, or null. */
    public @Nullable Macro find(String name) {
        return name == null ? null : this.macros.get(name.toLowerCase(Locale.ROOT));
    }

    /**
     * Creates the macro {@code name} bound to {@code key} (null: unbound), or rebinds it if it exists (its lines are
     * kept). Returns true when it was created.
     *
     * @throws IllegalArgumentException for an invalid name
     */
    public boolean put(String name, @Nullable String key) {
        if (!isValidName(name)) {
            throw new IllegalArgumentException(JelloText.t("macro.invalidName", "Invalid macro name \"{0}\" (letters, digits, _ and -, up to 32)", name));
        }
        Macro existing = this.find(name);
        if (existing != null) {
            existing.setKey(key);
            this.save();
            return false;
        }
        this.macros.put(name.toLowerCase(Locale.ROOT), new Macro(name, key));
        this.save();
        return true;
    }

    /**
     * Appends a line to a macro.
     *
     * @throws IllegalArgumentException when there is no such macro or the line is invalid (the message says why)
     */
    public MacroStep addLine(String name, String line) {
        Macro macro = this.require(name);
        MacroStep step = MacroStep.parse(line);
        macro.add(step);
        this.save();
        return step;
    }

    /**
     * Removes line {@code number} (1-based) of a macro and returns it.
     *
     * @throws IllegalArgumentException when there is no such macro or line
     */
    public MacroStep removeLine(String name, int number) {
        Macro macro = this.require(name);
        if (number < 1 || number > macro.steps().size()) {
            throw new IllegalArgumentException(macro.steps().isEmpty()
                    ? JelloText.t("macro.noSuchLineEmpty", "{0} has no line {1} (it has no lines)", macro.name(), number)
                    : JelloText.t("macro.noSuchLine", "{0} has no line {1} (lines 1-{2})", macro.name(), number, macro.steps().size()));
        }
        MacroStep removed = macro.removeAt(number - 1);
        this.save();
        return removed;
    }

    /** Deletes a macro (stopping it if it runs). Returns false if there was none. */
    public boolean remove(String name) {
        Macro macro = this.find(name);
        if (macro == null) {
            return false;
        }
        this.stop(macro.name());
        this.macros.remove(macro.name().toLowerCase(Locale.ROOT));
        this.save();
        return true;
    }

    /**
     * Starts a macro; its first lines run on the next {@link #tick}. Returns false if it is already running.
     *
     * @throws IllegalArgumentException when there is no such macro or it has no lines
     */
    public boolean run(String name) {
        Macro macro = this.require(name);
        if (macro.steps().isEmpty()) {
            throw new IllegalArgumentException(JelloText.t("macro.noLines", "{0} has no lines; add some with .macro line {0} <text>", macro.name()));
        }
        if (this.isRunning(macro.name())) {
            return false;
        }
        this.running.add(new MacroRunner(macro.name(), macro.steps()));
        return true;
    }

    public boolean isRunning(String name) {
        return this.running.stream().anyMatch(runner -> runner.name().equalsIgnoreCase(name));
    }

    /** Stops the run of {@code name}, or every run when {@code name} is null. Returns how many runs were stopped. */
    public int stop(@Nullable String name) {
        int before = this.running.size();
        this.running.removeIf(runner -> name == null || runner.name().equalsIgnoreCase(name));
        return before - this.running.size();
    }

    /** Starts every macro bound to {@code keyName} that has lines and is not running. */
    public void press(String keyName) {
        for (Macro macro : this.macros.values()) {
            if (keyName.equals(macro.key()) && !macro.steps().isEmpty() && !this.isRunning(macro.name())) {
                this.running.add(new MacroRunner(macro.name(), macro.steps()));
            }
        }
    }

    /** Advances every run to {@code now} (milliseconds); a failing step ends its run with a reported reason. */
    public void tick(long now) {
        if (this.running.isEmpty()) {
            return;
        }
        // A step may start or stop runs (".macro run x"), so tick a snapshot.
        for (MacroRunner runner : List.copyOf(this.running)) {
            if (!this.running.contains(runner)) {
                continue;
            }
            boolean finished;
            try {
                finished = runner.tick(now, this.executor);
            } catch (MacroException exception) {
                this.executor.report(JelloText.t("macro.stopped", "Macro {0} stopped: {1}", runner.name(), exception.getMessage()));
                finished = true;
            } catch (RuntimeException exception) {
                LOGGER.error("Macro {} failed", runner.name(), exception);
                this.executor.report(JelloText.t("macro.stopped", "Macro {0} stopped: {1}", runner.name(), exception));
                finished = true;
            }
            if (finished) {
                this.running.remove(runner);
            }
        }
    }

    private Macro require(String name) {
        Macro macro = this.find(name);
        if (macro == null) {
            throw new IllegalArgumentException(JelloText.t("macro.noneNamed", "No macro named \"{0}\"", name));
        }
        return macro;
    }

    // -------------------------------------------------------------------------------------------------------------
    // Persistence

    /** Replaces the macros with the file's; a missing file means none. Invalid entries and lines are skipped. */
    public void load() {
        this.macros.clear();
        JsonObject json;
        try {
            json = ConfigIO.read(this.file);
        } catch (IOException exception) {
            LOGGER.error("Could not read {}", this.file, exception);
            return;
        }
        JsonElement list = json == null ? null : json.get("macros");
        if (list == null || !list.isJsonArray()) {
            return;
        }
        for (JsonElement element : list.getAsJsonArray()) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject entry = element.getAsJsonObject();
            String name = string(entry, "name");
            if (!isValidName(name) || this.find(name) != null) {
                LOGGER.warn("Skipping macro with invalid or duplicate name {}", name);
                continue;
            }
            String key = string(entry, "key");
            Macro macro = new Macro(name, key == null || key.isEmpty() ? null : key);
            JsonElement lines = entry.get("lines");
            if (lines != null && lines.isJsonArray()) {
                for (JsonElement line : lines.getAsJsonArray()) {
                    try {
                        macro.add(MacroStep.parse(line.getAsString()));
                    } catch (RuntimeException exception) {
                        LOGGER.warn("Skipping invalid line {} of macro {}: {}", line, name, exception.getMessage());
                    }
                }
            }
            this.macros.put(name.toLowerCase(Locale.ROOT), macro);
        }
    }

    public JsonObject toJson() {
        JsonArray list = new JsonArray();
        for (Macro macro : this.macros.values()) {
            JsonObject entry = new JsonObject();
            entry.addProperty("name", macro.name());
            if (macro.key() != null) {
                entry.addProperty("key", macro.key());
            }
            JsonArray lines = new JsonArray();
            macro.steps().forEach(step -> lines.add(step.text()));
            entry.add("lines", lines);
            list.add(entry);
        }
        JsonObject json = new JsonObject();
        json.add("macros", list);
        return json;
    }

    private void save() {
        try {
            ConfigIO.write(this.file, this.toJson());
        } catch (IOException exception) {
            LOGGER.error("Could not save {}", this.file, exception);
            this.executor.report(JelloText.t("macro.saveFailed", "Could not save macros: {0}", exception.getMessage()));
        }
    }

    private static @Nullable String string(JsonObject json, String key) {
        JsonElement element = json.get(key);
        return element != null && element.isJsonPrimitive() ? element.getAsString() : null;
    }

    /** For tests: the names of the running macros, in start order. */
    List<String> runningNames() {
        return this.running.stream().map(MacroRunner::name).toList();
    }
}
