package com.mentalfrostbyte.jello.gui.impl.jello.settings;

import com.mentalfrostbyte.jello.i18n.JelloText;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.hooks.BundledMods;
import java.io.IOException;
import java.io.InputStream;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.Person;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The performance mods Jello ships (lane F2), for Jello Settings › Performance.
 * <p>
 * They are separate jars next to the Jello jar, unmodified ({@code libs/licenses/BUNDLED-MODS.md}); the launcher decides
 * which load, and a mod that is not loaded shows as "Not loaded". Fabric Loader cannot unload a mod from inside the
 * game, so "off" here is each mod's own config switches, written now for the next launch:
 * <ul>
 *   <li>Lithium: every top-level {@code mixin.*} option off in {@code config/lithium.properties}.</li>
 *   <li>FerriteCore: every option off in {@code config/ferritecore.mixin.properties}.</li>
 *   <li>ImmediatelyFast: every regular feature off in {@code config/immediatelyfast.json}.</li>
 *   <li>Sodium has no such switch, so it is always on.</li>
 * </ul>
 * Turning a mod back on puts back the values those keys had before ({@code sigma5/performance-mods.json} keeps them).
 * Also a client entrypoint: it notes which mods Jello had turned off at launch, and how long the launch took.
 */
public final class PerformanceMods implements ClientModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger("Sigma/PerformanceMods");
    /** Nulls are kept: in the state file a null means "the key was absent", which turning a mod back on restores. */
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().serializeNulls().create();
    private static final String STATE_FILE = "performance-mods.json";

    /** Lithium's top-level option groups in 0.26.6 and 0.27.1, used when Lithium's own list cannot be read. */
    private static final List<String> LITHIUM_GROUPS = List.of("mixin.ai", "mixin.alloc", "mixin.block", "mixin.block_pattern_matching",
            "mixin.cached_hashcode", "mixin.chunk", "mixin.client_tick", "mixin.collections", "mixin.debug", "mixin.entity",
            "mixin.experimental", "mixin.gen", "mixin.math", "mixin.minimal_nonvanilla", "mixin.profiler", "mixin.shapes", "mixin.util",
            "mixin.world");
    private static final List<String> FERRITECORE_OPTIONS = List.of("replaceNeighborLookup", "replacePropertyMap",
            "blockstateCacheDeduplication", "dataComponentPatch", "useSmallThreadingDetector", "compactFastMap");
    private static final List<String> IMMEDIATELYFAST_FEATURES = List.of("enhanced_batching", "font_atlas_resizing",
            "map_atlas_generation", "skip_text_translucency_sorting", "fast_text_lookup", "avoid_redundant_framebuffer_switching",
            "fix_slow_buffer_upload_on_apple_gpu", "batch_animated_item_updates");

    /** One bundled mod: its id, how the page names it, the version and authors bundled, and its off switch if any. */
    public enum Mod {
        SODIUM("sodium", "Sodium", "0.9.4+mc26.4", "JellySquid", null),
        LITHIUM("lithium", "Lithium", "0.27.1+mc26.4", "JellySquid, 2No2Name",
                new PropertiesSwitch("lithium.properties", PerformanceMods::lithiumGroups)),
        FERRITECORE("ferritecore", "FerriteCore", "9.0.0", "malte0811",
                new PropertiesSwitch("ferritecore.mixin.properties", () -> FERRITECORE_OPTIONS)),
        IMMEDIATELYFAST("immediatelyfast", "ImmediatelyFast", "1.18.0+26.4", "RK_01",
                new JsonSwitch("immediatelyfast.json", IMMEDIATELYFAST_FEATURES));

        public final String id;
        public final String title;
        final String bundledVersion;
        final String bundledAuthors;
        public String description() {
            return switch (this) {
                case SODIUM -> JelloText.t("settings.performance.mod.sodium", "Draws the world much faster");
                case LITHIUM -> JelloText.t("settings.performance.mod.lithium", "Faster game logic in singleplayer");
                case FERRITECORE -> JelloText.t("settings.performance.mod.ferritecore", "Uses less memory");
                case IMMEDIATELYFAST -> JelloText.t("settings.performance.mod.immediatelyfast", "Faster HUD, text and map drawing");
            };
        }

        final @Nullable Switch off;

        Mod(String id, String title, String bundledVersion, String bundledAuthors, @Nullable Switch off) {
            this.id = id;
            this.title = title;
            this.bundledVersion = bundledVersion;
            this.bundledAuthors = bundledAuthors;
            this.off = off;
        }
    }

    private static final Set<Mod> OFF_AT_LAUNCH = EnumSet.noneOf(Mod.class);
    private static @Nullable JsonObject state;
    private static long launchMillis = -1L;

    @Override
    public void onInitializeClient() {
        for (Mod mod : Mod.values()) {
            if (offs().has(mod.id)) {
                OFF_AT_LAUNCH.add(mod);
            }
        }
        long start = ManagementFactory.getRuntimeMXBean().getStartTime();
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            // Launched: the loading overlay is gone and the first screen (the title screen) is up.
            if (launchMillis < 0L && mc.gui.overlay() == null && mc.gui.screen() != null) {
                launchMillis = System.currentTimeMillis() - start;
                LOGGER.info("Launch took {} ms; bundled mods: {}", launchMillis, summary());
            }
        });
    }

    // =====================================================================================================
    // What the page shows
    // =====================================================================================================

    public static boolean loaded(Mod mod) {
        return FabricLoader.getInstance().isModLoaded(mod.id);
    }

    /** The loaded copy's version, or the bundled one when the mod is not loaded. */
    public static String version(Mod mod) {
        return container(mod).map(c -> c.getMetadata().getVersion().getFriendlyString()).orElse(mod.bundledVersion);
    }

    /** The loaded copy's authors, or the bundled one's. */
    public static String authors(Mod mod) {
        return container(mod).map(c -> c.getMetadata().getAuthors().stream().map(Person::getName).map(PerformanceMods::shortName)
                .collect(Collectors.joining(", "))).filter(s -> !s.isEmpty()).orElse(mod.bundledAuthors);
    }

    /** True when the loaded copy is the user's own (from the mods folder), not one of the jars Jello ships ({@link BundledMods}). Release builds only. */
    public static boolean userCopy(Mod mod) {
        if (FabricLoader.getInstance().isDevelopmentEnvironment()) {
            return false;
        }
        return container(mod).isPresent() && !BundledMods.provided(mod.id);
    }

    public static boolean switchable(Mod mod) {
        return mod.off != null;
    }

    /** Whether the mod is to run next launch: false once Jello has turned its own switches off. */
    public static boolean wanted(Mod mod) {
        return !offs().has(mod.id);
    }

    /** Whether the mod is doing its work now: loaded, and not turned off by Jello at launch. */
    public static boolean running(Mod mod) {
        return loaded(mod) && !OFF_AT_LAUNCH.contains(mod);
    }

    /** Loaded, and its switch differs from how it launched: the change applies after a restart. */
    public static boolean pending(Mod mod) {
        return loaded(mod) && mod.off != null && wanted(mod) != running(mod);
    }

    public static boolean anyPending() {
        for (Mod mod : Mod.values()) {
            if (pending(mod)) {
                return true;
            }
        }
        return false;
    }

    public static List<Mod> pending() {
        List<Mod> mods = new ArrayList<>();
        for (Mod mod : Mod.values()) {
            if (pending(mod)) {
                mods.add(mod);
            }
        }
        return mods;
    }

    /** How long this launch took to the first screen, in milliseconds; -1 until then. */
    public static long launchMillis() {
        return launchMillis;
    }

    // =====================================================================================================
    // The switch
    // =====================================================================================================

    /**
     * Turns {@code mod}'s own switches off or back on for the next launch. Returns false (and changes nothing) if the
     * mod has no switch or its config file cannot be written.
     */
    public static boolean set(Mod mod, boolean on) {
        Switch off = mod.off;
        if (off == null || on == wanted(mod)) {
            return off != null;
        }
        try {
            JsonObject offs = offs();
            if (on) {
                JsonElement previous = offs.get(mod.id);
                off.restore(previous != null && previous.isJsonObject() ? previous.getAsJsonObject() : new JsonObject());
                offs.remove(mod.id);
            } else {
                offs.add(mod.id, off.turnOff());
            }
            saveState();
            LOGGER.info("{} turned {} for the next launch", mod.title, on ? "on" : "off");
            return true;
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Could not turn {} {}", mod.title, on ? "on" : "off", e);
            return false;
        }
    }

    private interface Switch {
        /** Writes the mod's config so it does nothing next launch; returns what it replaced, per key (JSON null: absent). */
        JsonObject turnOff() throws IOException;

        /** Puts back the values {@link #turnOff} replaced. */
        void restore(JsonObject previous) throws IOException;
    }

    /** {@code key=false} lines in a Java properties file under {@code config/}; other lines are kept as they are. */
    private record PropertiesSwitch(String file, Supplier<List<String>> keys) implements Switch {
        @Override
        public JsonObject turnOff() throws IOException {
            Path path = configDir().resolve(this.file);
            List<String> lines = Files.exists(path) ? new ArrayList<>(Files.readAllLines(path, StandardCharsets.UTF_8)) : new ArrayList<>();
            JsonObject previous = new JsonObject();
            for (String key : this.keys.get()) {
                int at = find(lines, key);
                // The whole line is kept, so turning the mod back on puts it back exactly as the mod wrote it.
                previous.add(key, at < 0 ? JsonNull.INSTANCE : new JsonPrimitive(lines.get(at)));
                if (at < 0) {
                    lines.add(key + "=false");
                } else {
                    lines.set(at, keyPart(lines.get(at)) + "false");
                }
            }
            write(path, lines);
            return previous;
        }

        @Override
        public void restore(JsonObject previous) throws IOException {
            Path path = configDir().resolve(this.file);
            if (!Files.exists(path)) {
                return;
            }
            List<String> lines = new ArrayList<>(Files.readAllLines(path, StandardCharsets.UTF_8));
            for (Map.Entry<String, JsonElement> entry : previous.entrySet()) {
                int at = find(lines, entry.getKey());
                if (entry.getValue().isJsonNull()) {
                    if (at >= 0) {
                        lines.remove(at);
                    }
                } else if (at < 0) {
                    lines.add(entry.getValue().getAsString());
                } else {
                    lines.set(at, entry.getValue().getAsString());
                }
            }
            write(path, lines);
        }

        /** The line that sets {@code key} ({@code key=value} or {@code key = value}), or -1. */
        private static int find(List<String> lines, String key) {
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i).strip();
                if (line.startsWith(key)) {
                    String rest = line.substring(key.length()).stripLeading();
                    if (rest.startsWith("=") || rest.startsWith(":")) {
                        return i;
                    }
                }
            }
            return -1;
        }

        /** The line up to its value: {@code "key = "} of {@code "key = true"}, keeping the file's own spacing. */
        private static String keyPart(String line) {
            int at = line.indexOf('=') >= 0 ? line.indexOf('=') : line.indexOf(':');
            int value = at + 1;
            while (value < line.length() && Character.isWhitespace(line.charAt(value))) {
                value++;
            }
            return line.substring(0, value);
        }

        /** Writes {@code lines} with the file's own line ending (LF for a new file, as the mods write it). */
        private static void write(Path path, List<String> lines) throws IOException {
            Files.createDirectories(path.getParent());
            String newline = Files.exists(path) && Files.readString(path, StandardCharsets.UTF_8).contains("\r\n") ? "\r\n" : "\n";
            Files.writeString(path, lines.isEmpty() ? "" : String.join(newline, lines) + newline, StandardCharsets.UTF_8);
        }
    }

    /** {@code "feature": false} in a JSON config under {@code config/}; other keys are kept. */
    private record JsonSwitch(String file, List<String> keys) implements Switch {
        @Override
        public JsonObject turnOff() throws IOException {
            Path path = configDir().resolve(this.file);
            JsonObject config = read(path);
            JsonObject previous = new JsonObject();
            for (String key : this.keys) {
                JsonElement value = config.get(key);
                previous.add(key, value == null ? JsonNull.INSTANCE : value);
                config.addProperty(key, false);
            }
            write(path, config);
            return previous;
        }

        @Override
        public void restore(JsonObject previous) throws IOException {
            Path path = configDir().resolve(this.file);
            if (!Files.exists(path)) {
                return;
            }
            JsonObject config = read(path);
            for (Map.Entry<String, JsonElement> entry : previous.entrySet()) {
                if (entry.getValue().isJsonNull()) {
                    config.remove(entry.getKey());
                } else {
                    config.add(entry.getKey(), entry.getValue());
                }
            }
            write(path, config);
        }

        private static JsonObject read(Path path) throws IOException {
            if (!Files.exists(path)) {
                return new JsonObject();
            }
            JsonElement parsed = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8));
            return parsed.isJsonObject() ? parsed.getAsJsonObject() : new JsonObject();
        }

        private static void write(Path path, JsonObject config) throws IOException {
            Files.createDirectories(path.getParent());
            Files.writeString(path, GSON.toJson(config), StandardCharsets.UTF_8);
        }
    }

    // =====================================================================================================
    // Helpers
    // =====================================================================================================

    private static Optional<ModContainer> container(Mod mod) {
        return FabricLoader.getInstance().getModContainer(mod.id);
    }

    private static Path configDir() {
        return FabricLoader.getInstance().getConfigDir();
    }

    /** "JellySquid (jellysquid3)" becomes "JellySquid". */
    private static String shortName(String name) {
        int paren = name.indexOf(" (");
        return paren > 0 ? name.substring(0, paren) : name;
    }

    /** Lithium's top-level option groups, from the loaded Lithium's own defaults when it can be read. */
    private static List<String> lithiumGroups() {
        Optional<Path> defaults = FabricLoader.getInstance().getModContainer("lithium")
                .flatMap(c -> c.findPath("assets/lithium/lithium-mixin-config-default.properties"));
        if (defaults.isPresent()) {
            try (InputStream in = Files.newInputStream(defaults.get())) {
                Properties properties = new Properties();
                properties.load(in);
                List<String> groups = properties.stringPropertyNames().stream()
                        .filter(key -> key.startsWith("mixin.") && key.indexOf('.', "mixin.".length()) < 0).sorted().toList();
                if (!groups.isEmpty()) {
                    return groups;
                }
            } catch (IOException e) {
                LOGGER.warn("Could not read Lithium's option list", e);
            }
        }
        return LITHIUM_GROUPS;
    }

    private static String summary() {
        StringBuilder out = new StringBuilder();
        for (Mod mod : Mod.values()) {
            out.append(out.isEmpty() ? "" : ", ").append(mod.id).append(' ')
                    .append(!loaded(mod) ? "not loaded" : running(mod) ? version(mod) : version(mod) + " (off)");
        }
        return out.toString();
    }

    /** Jello's record of the mods it turned off and the values it replaced, keyed by mod id. */
    private static JsonObject offs() {
        JsonObject root = state();
        JsonElement offs = root.get("off");
        if (offs == null || !offs.isJsonObject()) {
            offs = new JsonObject();
            root.add("off", offs);
        }
        return offs.getAsJsonObject();
    }

    private static JsonObject state() {
        if (state == null) {
            state = new JsonObject();
            Path path = statePath();
            if (Files.exists(path)) {
                try {
                    JsonElement parsed = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8));
                    if (parsed.isJsonObject()) {
                        state = parsed.getAsJsonObject();
                    }
                } catch (IOException | RuntimeException e) {
                    LOGGER.warn("Could not read {}", path, e);
                }
            }
        }
        return state;
    }

    private static void saveState() throws IOException {
        Path path = statePath();
        Files.createDirectories(path.getParent());
        Files.writeString(path, GSON.toJson(state()), StandardCharsets.UTF_8);
    }

    private static Path statePath() {
        return Client.getInstance().file.toPath().resolve(STATE_FILE);
    }
}
