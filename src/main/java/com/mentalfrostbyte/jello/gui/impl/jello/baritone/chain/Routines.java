package com.mentalfrostbyte.jello.gui.impl.jello.baritone.chain;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import net.fabricmc.loader.api.FabricLoader;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Saved chains ("routines") and whether the chain builder's coach mark was seen, in {@code sigma5/routines.json}.
 * Lane W2's own file, so it never races the client's config writer. Under the W2 harness it is
 * {@code sigma5/w2dev-routines.json}, deleted when the harness quits.
 */
public final class Routines {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final List<Routine> ROUTINES = new ArrayList<>();
    private static boolean loaded;
    private static boolean coachSeen;

    /** A named chain. */
    public record Routine(String name, List<ChainStep> steps) {
        /** The chain as one sentence: "Go to Home, then Mine 16 diamond ore, then Disconnect". */
        public String sentence() {
            return Routines.sentence(this.steps);
        }
    }

    private Routines() {
    }

    public static Path file() {
        // TODO(release-remove): the W2 harness keeps its routines apart and deletes them on quit.
        String name = System.getenv("SIGMA_W2_TEST") != null ? "w2dev-routines.json" : "routines.json";
        return FabricLoader.getInstance().getGameDir().resolve("sigma5").resolve(name);
    }

    /** Steps joined into a sentence with their connectors. */
    public static String sentence(List<ChainStep> steps) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < steps.size(); i++) {
            if (i > 0) {
                text.append(", ").append(steps.get(i).when().connector()).append(' ');
            }
            String phrase = steps.get(i).phrase();
            text.append(i == 0 ? phrase : Character.toLowerCase(phrase.charAt(0)) + phrase.substring(1));
        }
        return text.toString();
    }

    private static void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        Path file = file();
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            JsonElement root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
            if (!root.isJsonObject()) {
                return;
            }
            JsonObject json = root.getAsJsonObject();
            coachSeen = json.has("coachSeen") && json.get("coachSeen").getAsBoolean();
            if (json.has("routines") && json.get("routines").isJsonArray()) {
                for (JsonElement element : json.getAsJsonArray("routines")) {
                    JsonObject routine = element.getAsJsonObject();
                    List<ChainStep> steps = new ArrayList<>();
                    for (JsonElement step : routine.getAsJsonArray("steps")) {
                        ChainStep parsed = ChainStep.fromJson(step.getAsJsonObject());
                        if (parsed != null) {
                            steps.add(parsed);
                        }
                    }
                    if (!steps.isEmpty()) {
                        ROUTINES.add(new Routine(routine.get("name").getAsString(), List.copyOf(steps)));
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Chains: could not read {}", file, e);
        }
    }

    private static void save() {
        JsonObject json = new JsonObject();
        json.addProperty("coachSeen", coachSeen);
        JsonArray routines = new JsonArray();
        for (Routine routine : ROUTINES) {
            JsonObject entry = new JsonObject();
            entry.addProperty("name", routine.name());
            JsonArray steps = new JsonArray();
            routine.steps().forEach(step -> steps.add(step.toJson()));
            entry.add("steps", steps);
            routines.add(entry);
        }
        json.add("routines", routines);
        Path file = file();
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(json), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOGGER.warn("Chains: could not write {}", file, e);
        }
    }

    public static List<Routine> all() {
        load();
        return List.copyOf(ROUTINES);
    }

    /** By name, ignoring case. */
    public static @Nullable Routine find(String name) {
        load();
        for (Routine routine : ROUTINES) {
            if (routine.name().equalsIgnoreCase(name.trim())) {
                return routine;
            }
        }
        return null;
    }

    /** Saves {@code steps} under {@code name}, replacing a routine of that name (it keeps its place). */
    public static Routine put(String name, List<ChainStep> steps) {
        load();
        Routine routine = new Routine(name.trim(), List.copyOf(steps));
        for (int i = 0; i < ROUTINES.size(); i++) {
            if (ROUTINES.get(i).name().equalsIgnoreCase(routine.name())) {
                ROUTINES.set(i, routine);
                save();
                return routine;
            }
        }
        ROUTINES.add(routine);
        save();
        return routine;
    }

    public static boolean remove(String name) {
        load();
        boolean removed = ROUTINES.removeIf(routine -> routine.name().equalsIgnoreCase(name.trim()));
        if (removed) {
            save();
        }
        return removed;
    }

    /** A free name like "Routine 2" for a new routine. */
    public static String suggestName(List<ChainStep> steps) {
        load();
        String base = steps.isEmpty() ? "Routine" : steps.getFirst().phrase();
        if (base.length() > 22) {
            base = "Routine";
        }
        String name = base;
        for (int n = 2; find(name) != null; n++) {
            name = base + " " + n;
        }
        return name.substring(0, 1).toUpperCase(Locale.ROOT) + name.substring(1);
    }

    public static boolean coachSeen() {
        load();
        return coachSeen;
    }

    public static void setCoachSeen() {
        load();
        if (!coachSeen) {
            coachSeen = true;
            save();
        }
    }

    /** TODO(release-remove): the W2 harness's quit. */
    public static void deleteDevFile() {
        if (System.getenv("SIGMA_W2_TEST") != null) {
            try {
                Files.deleteIfExists(file());
            } catch (IOException e) {
                LOGGER.warn("Chains: could not delete {}", file(), e);
            }
        }
    }
}
