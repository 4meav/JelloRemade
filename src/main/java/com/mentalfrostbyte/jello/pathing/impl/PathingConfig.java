package com.mentalfrostbyte.jello.pathing.impl;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.pathing.BuildEngine;
import com.mentalfrostbyte.jello.util.system.FileUtil;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * W1's own settings file, {@code jello/pathing.json}: first-run marker and goto behaviour toggles.
 * Unknown keys are kept on rewrite.
 */
public final class PathingConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final Path file;
    private JsonObject json = new JsonObject();

    public PathingConfig(Path file) {
        this.file = file;
    }

    public static PathingConfig load(Path file) {
        PathingConfig config = new PathingConfig(file);
        if (Files.isRegularFile(file)) {
            try {
                config.json = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            } catch (IOException | RuntimeException e) {
                Client.logger.warn("Could not read {}, using defaults", file, e);
            }
        }
        return config;
    }

    /** Baritone version Sigma's first-run defaults were applied for; null when never. */
    public @Nullable String baritoneDefaultsApplied() {
        return this.json.has("baritoneDefaultsApplied") ? this.json.get("baritoneDefaultsApplied").getAsString() : null;
    }

    public void setBaritoneDefaultsApplied(String version) {
        this.json.addProperty("baritoneDefaultsApplied", version);
        this.save();
    }

    /** Guide mode also holds forward and steers (straight-line auto-walk). Off by default (07 §D.2 (7)). */
    public boolean guideAutoWalk() {
        return this.bool("guideAutoWalk", false);
    }

    public void setGuideAutoWalk(boolean value) {
        this.json.addProperty("guideAutoWalk", value);
        this.save();
    }

    /** Manual movement or taking damage pauses a goto (§8 item 4). */
    public boolean pauseOnInput() {
        return this.bool("pauseOnInput", true);
    }

    /** Save a DEATH waypoint on death. */
    public boolean deathWaypoints() {
        return this.bool("deathWaypoints", true);
    }

    /** DEATH waypoints kept per world; older ones are removed. */
    public int maxDeathWaypoints() {
        return this.json.has("maxDeathWaypoints") ? Math.max(1, this.json.get("maxDeathWaypoints").getAsInt()) : 5;
    }

    /** Record both ends of every portal the player uses as linked PORTAL waypoints. */
    public boolean portalWaypoints() {
        return this.bool("portalWaypoints", true);
    }

    /** Play a sound on arrival. */
    public boolean arrivalSound() {
        return this.bool("arrivalSound", true);
    }

    /** The engine for schematics (the Schematics screen's "Build with"). */
    public BuildEngine buildEngine() {
        try {
            return this.json.has("buildEngine") ? BuildEngine.valueOf(this.json.get("buildEngine").getAsString()) : BuildEngine.AUTO;
        } catch (RuntimeException e) {
            return BuildEngine.AUTO;
        }
    }

    public void setBuildEngine(BuildEngine engine) {
        this.json.addProperty("buildEngine", engine.name());
        this.save();
    }

    private boolean bool(String key, boolean fallback) {
        return this.json.has(key) ? this.json.get(key).getAsBoolean() : fallback;
    }

    public void save() {
        try {
            Files.createDirectories(this.file.getParent());
            FileUtil.writeAtomically(this.file, GSON.toJson(this.json));
        } catch (IOException e) {
            Client.logger.warn("Could not write {}", this.file, e);
        }
    }
}
