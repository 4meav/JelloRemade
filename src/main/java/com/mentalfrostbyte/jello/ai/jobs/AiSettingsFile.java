package com.mentalfrostbyte.jello.ai.jobs;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.ai.api.AiSettings;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.api.MineRules;
import com.mentalfrostbyte.jello.util.system.FileUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** Jello AI's settings file, {@code jello/ai/settings.json}. Missing or bad values keep their defaults. */
public final class AiSettingsFile {
    private static final Logger LOGGER = LogManager.getLogger("Jello AI");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private AiSettingsFile() {
    }

    /** Reads {@code file} into new settings that save themselves to it on every change. */
    public static AiSettings load(Path file) {
        AiSettings settings = new AiSettings();
        if (Files.isRegularFile(file)) {
            try {
                read(settings, JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject());
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("Could not read {}, using defaults", file, e);
            }
        }
        settings.setOnChange(() -> save(settings, file));
        return settings;
    }

    public static void save(AiSettings settings, Path file) {
        try {
            Files.createDirectories(file.getParent());
            FileUtil.writeAtomically(file, GSON.toJson(write(settings)));
        } catch (IOException e) {
            LOGGER.warn("Could not write {}", file, e);
        }
    }

    static JsonObject write(AiSettings s) {
        JsonObject o = new JsonObject();
        o.addProperty("engine", s.engine().name());
        o.addProperty("preferBaritone", s.preferBaritone());
        o.addProperty("breakBlocks", s.breakBlocks());
        o.addProperty("placeBlocks", s.placeBlocks());
        o.addProperty("parkour", s.parkour());
        o.addProperty("maxDrop", s.maxDrop());
        o.addProperty("doors", s.doors());
        o.addProperty("swim", s.swim());
        o.addProperty("sprint", s.sprint());
        o.addProperty("turning", s.turning().name());
        o.addProperty("lowHealthHearts", s.lowHealthHearts());
        o.addProperty("eat", s.eat());
        o.addProperty("eatBelow", s.eatBelow());
        o.addProperty("lava", s.lava().name());
        o.addProperty("hostiles", s.hostiles().name());
        o.addProperty("hostileRange", s.hostileRange());
        o.addProperty("goAroundMobs", s.goAroundMobs());
        o.addProperty("useBoats", s.useBoats());
        o.addProperty("landWithBucket", s.landWithBucket());
        o.addProperty("fightMobs", s.fightMobs());
        o.addProperty("pauseOnInput", s.pauseOnInput());
        o.addProperty("pauseOnDamage", s.pauseOnDamage());
        o.addProperty("neverBreakTool", s.neverBreakTool());
        o.addProperty("toolFloor", s.toolFloor());
        o.addProperty("neverMineContainers", s.neverMineContainers());
        o.add("mineRules", rules(s.mineRules()));
        o.addProperty("showPath", s.showPath());
        o.addProperty("showBreakPlace", s.showBreakPlace());
        o.addProperty("showGoalBeam", s.showGoalBeam());
        o.addProperty("queueEnd", s.queueEnd().name());
        o.add("serverAnswers", map(s.serverAnswers()));
        o.add("rulesAcknowledged", map(s.rulesAcknowledged()));
        return o;
    }

    static void read(AiSettings s, JsonObject o) {
        enumOf(o, "engine", AiSettings.Engine::valueOf, s::setEngine);
        bool(o, "preferBaritone", s::setPreferBaritone);
        bool(o, "breakBlocks", s::setBreakBlocks);
        bool(o, "placeBlocks", s::setPlaceBlocks);
        bool(o, "parkour", s::setParkour);
        integer(o, "maxDrop", s::setMaxDrop);
        bool(o, "doors", s::setDoors);
        bool(o, "swim", s::setSwim);
        bool(o, "sprint", s::setSprint);
        enumOf(o, "turning", AiSettings.Turning::valueOf, s::setTurning);
        integer(o, "lowHealthHearts", s::setLowHealthHearts);
        bool(o, "eat", s::setEat);
        integer(o, "eatBelow", s::setEatBelow);
        enumOf(o, "lava", AiSettings.LavaAction::valueOf, s::setLava);
        if (o.has("goAroundMobs")) {
            // A file from before that setting holds the old default, Pause: the new default goes around mobs.
            enumOf(o, "hostiles", AiSettings.HostileAction::valueOf, s::setHostiles);
        }
        bool(o, "goAroundMobs", s::setGoAroundMobs);
        bool(o, "useBoats", s::setUseBoats);
        bool(o, "landWithBucket", s::setLandWithBucket);
        bool(o, "fightMobs", s::setFightMobs);
        integer(o, "hostileRange", s::setHostileRange);
        bool(o, "pauseOnInput", s::setPauseOnInput);
        bool(o, "pauseOnDamage", s::setPauseOnDamage);
        bool(o, "neverBreakTool", s::setNeverBreakTool);
        integer(o, "toolFloor", s::setToolFloor);
        bool(o, "neverMineContainers", s::setNeverMineContainers);
        if (o.get("mineRules") instanceof JsonObject rules) {
            MineRules read = rules(rules);
            if (read != null) {
                s.setMineRules(read);
            }
        }
        bool(o, "showPath", s::setShowPath);
        bool(o, "showBreakPlace", s::setShowBreakPlace);
        bool(o, "showGoalBeam", s::setShowGoalBeam);
        enumOf(o, "queueEnd", AiSettings.QueueEnd::valueOf, s::setQueueEnd);
        if (o.get("serverAnswers") instanceof JsonObject answers) {
            answers.entrySet().forEach(e -> s.setServerAnswer(e.getKey(), e.getValue().getAsBoolean()));
        }
        if (o.get("rulesAcknowledged") instanceof JsonObject acks) {
            acks.entrySet().forEach(e -> s.setRulesAcknowledged(e.getKey(), e.getValue().getAsBoolean()));
        }
    }

    private static JsonObject rules(MineRules r) {
        JsonObject o = new JsonObject();
        o.addProperty("whenFull", r.whenFull().name());
        o.addProperty("slotsLeft", r.slotsLeft());
        JobSpec.Place stash = r.stash();
        if (stash != null) {
            JsonObject p = new JsonObject();
            p.addProperty("name", stash.name());
            p.addProperty("x", stash.pos().getX());
            p.addProperty("y", stash.pos().getY());
            p.addProperty("z", stash.pos().getZ());
            p.addProperty("dimension", stash.dimension().identifier().toString());
            o.add("stash", p);
        }
        o.add("junk", strings(r.junk()));
        o.addProperty("fortune", r.fortune());
        o.add("silkTouch", strings(r.silkTouch()));
        o.addProperty("neverBreakTool", r.neverBreakTool());
        o.addProperty("toolFloor", r.toolFloor());
        o.addProperty("hotbarOnly", r.hotbarOnly());
        o.addProperty("torches", r.torches());
        o.addProperty("eat", r.eat());
        o.addProperty("eatBelow", r.eatBelow());
        o.addProperty("whenDone", r.whenDone().name());
        return o;
    }

    private static @Nullable MineRules rules(JsonObject o) {
        try {
            MineRules d = MineRules.DEFAULTS;
            JobSpec.Place stash = null;
            if (o.get("stash") instanceof JsonObject p) {
                Identifier dim = Identifier.tryParse(p.get("dimension").getAsString());
                if (dim != null) {
                    stash = new JobSpec.Place(p.get("name").getAsString(),
                            new BlockPos(p.get("x").getAsInt(), p.get("y").getAsInt(), p.get("z").getAsInt()),
                            ResourceKey.create(Registries.DIMENSION, dim));
                }
            }
            return new MineRules(
                    o.has("whenFull") ? MineRules.FullRule.valueOf(o.get("whenFull").getAsString()) : d.whenFull(),
                    o.has("slotsLeft") ? o.get("slotsLeft").getAsInt() : d.slotsLeft(),
                    stash,
                    o.has("junk") ? strings(o.get("junk")) : d.junk(),
                    o.has("fortune") ? o.get("fortune").getAsBoolean() : d.fortune(),
                    o.has("silkTouch") ? strings(o.get("silkTouch")) : d.silkTouch(),
                    o.has("neverBreakTool") ? o.get("neverBreakTool").getAsBoolean() : d.neverBreakTool(),
                    o.has("toolFloor") ? o.get("toolFloor").getAsInt() : d.toolFloor(),
                    o.has("hotbarOnly") ? o.get("hotbarOnly").getAsBoolean() : d.hotbarOnly(),
                    o.has("torches") ? o.get("torches").getAsBoolean() : d.torches(),
                    o.has("eat") ? o.get("eat").getAsBoolean() : d.eat(),
                    o.has("eatBelow") ? o.get("eatBelow").getAsInt() : d.eatBelow(),
                    o.has("whenDone") ? MineRules.WhenDone.valueOf(o.get("whenDone").getAsString()) : d.whenDone());
        } catch (RuntimeException e) {
            LOGGER.warn("Bad mining rules in the Jello AI settings, using defaults", e);
            return null;
        }
    }

    private static JsonArray strings(List<String> list) {
        JsonArray a = new JsonArray();
        list.forEach(a::add);
        return a;
    }

    private static List<String> strings(JsonElement e) {
        List<String> out = new ArrayList<>();
        e.getAsJsonArray().forEach(v -> out.add(v.getAsString()));
        return out;
    }

    private static JsonObject map(Map<String, Boolean> map) {
        JsonObject o = new JsonObject();
        map.forEach(o::addProperty);
        return o;
    }

    private static void bool(JsonObject o, String key, java.util.function.Consumer<Boolean> set) {
        try {
            if (o.has(key)) {
                set.accept(o.get(key).getAsBoolean());
            }
        } catch (RuntimeException e) {
            LOGGER.warn("Bad Jello AI setting {}", key);
        }
    }

    private static void integer(JsonObject o, String key, java.util.function.IntConsumer set) {
        try {
            if (o.has(key)) {
                set.accept(o.get(key).getAsInt());
            }
        } catch (RuntimeException e) {
            LOGGER.warn("Bad Jello AI setting {}", key);
        }
    }

    private static <E extends Enum<E>> void enumOf(JsonObject o, String key, Function<String, E> parse,
                                                   java.util.function.Consumer<E> set) {
        try {
            if (o.has(key)) {
                set.accept(parse.apply(o.get(key).getAsString()));
            }
        } catch (RuntimeException e) {
            LOGGER.warn("Bad Jello AI setting {}", key);
        }
    }
}
