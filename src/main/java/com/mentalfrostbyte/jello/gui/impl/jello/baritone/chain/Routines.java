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
 * Saved chains ("routines"), their triggers and whether each is armed, and whether the chain builder's coach marks
 * were seen, in {@code sigma5/routines.json}.
 * Lane W2's own file, so it never races the client's config writer. Under the W2 harness it is
 * {@code sigma5/w2dev-routines.json}, deleted when the harness quits.
 */
public final class Routines {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final List<Routine> ROUTINES = new ArrayList<>();
    private static boolean loaded;
    private static boolean coachSeen;
    private static boolean triggerCoachSeen;

    /**
     * A named chain.
     *
     * @param trigger what starts it on its own ({@link ChainTrigger#MANUAL} when nothing does)
     * @param armed   the user's switch: the trigger fires only while it is on (kept across restarts; {@link Triggers}
     *                still waits for a fresh change after joining a world)
     */
    public record Routine(String name, List<ChainStep> steps, ChainTrigger trigger, boolean armed) {
        /** The chain as one sentence: "When your inventory is full: go to Home, then deposit, then go back". */
        public String sentence() {
            String steps = Routines.sentence(this.steps);
            if (this.trigger.manual() || steps.isEmpty()) {
                return steps;
            }
            return this.trigger.phrase() + ": " + Character.toLowerCase(steps.charAt(0)) + steps.substring(1);
        }

        /** True when it has a trigger and its switch is on. */
        public boolean live() {
            return this.armed && !this.trigger.manual();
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
            triggerCoachSeen = json.has("triggerCoachSeen") && json.get("triggerCoachSeen").getAsBoolean();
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
                        ChainTrigger trigger = ChainTrigger.fromJson(routine.has("trigger") && routine.get("trigger").isJsonObject()
                                ? routine.getAsJsonObject("trigger") : null);
                        boolean armed = !trigger.manual() && routine.has("armed") && routine.get("armed").getAsBoolean();
                        ROUTINES.add(new Routine(routine.get("name").getAsString(), List.copyOf(steps), trigger, armed));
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
        json.addProperty("triggerCoachSeen", triggerCoachSeen);
        JsonArray routines = new JsonArray();
        for (Routine routine : ROUTINES) {
            JsonObject entry = new JsonObject();
            entry.addProperty("name", routine.name());
            JsonArray steps = new JsonArray();
            routine.steps().forEach(step -> steps.add(step.toJson()));
            entry.add("steps", steps);
            if (!routine.trigger().manual()) {
                entry.add("trigger", routine.trigger().toJson());
                entry.addProperty("armed", routine.armed());
            }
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

    /** Saves a manual routine (no trigger). */
    public static Routine put(String name, List<ChainStep> steps) {
        return put(name, steps, ChainTrigger.MANUAL);
    }

    /**
     * Saves {@code steps} under {@code name}, replacing a routine of that name (it keeps its place). A replaced routine
     * stays armed only when its trigger did not change; a new one starts disarmed.
     */
    public static Routine put(String name, List<ChainStep> steps, ChainTrigger trigger) {
        load();
        String trimmed = name.trim();
        for (int i = 0; i < ROUTINES.size(); i++) {
            Routine old = ROUTINES.get(i);
            if (old.name().equalsIgnoreCase(trimmed)) {
                Routine routine = new Routine(trimmed, List.copyOf(steps), trigger, old.armed() && old.trigger().equals(trigger) && !trigger.manual());
                ROUTINES.set(i, routine);
                save();
                return routine;
            }
        }
        Routine routine = new Routine(trimmed, List.copyOf(steps), trigger, false);
        ROUTINES.add(routine);
        save();
        return routine;
    }

    /** Turns a routine's trigger on or off; null when there is no such routine or it has no trigger. */
    public static @Nullable Routine setArmed(String name, boolean armed) {
        load();
        for (int i = 0; i < ROUTINES.size(); i++) {
            Routine old = ROUTINES.get(i);
            if (old.name().equalsIgnoreCase(name.trim())) {
                if (old.trigger().manual()) {
                    return null;
                }
                Routine routine = new Routine(old.name(), old.steps(), old.trigger(), armed);
                ROUTINES.set(i, routine);
                save();
                if (armed) {
                    Triggers.get().armed(routine);
                }
                return routine;
            }
        }
        return null;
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
        if (!coachSeen || !triggerCoachSeen) {
            // the first coach mark already shows the When chip's example, so the second one is not needed after it
            coachSeen = true;
            triggerCoachSeen = true;
            save();
        }
    }

    /** The When chip's coach mark, for people who saw the first one before triggers existed. */
    public static boolean triggerCoachSeen() {
        load();
        return triggerCoachSeen;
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
