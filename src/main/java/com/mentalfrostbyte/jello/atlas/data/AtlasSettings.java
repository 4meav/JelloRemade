package com.mentalfrostbyte.jello.atlas.data;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mentalfrostbyte.Client;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** What the player chose in the Atlas, kept in {@code jello/atlas/settings.json}. */
public final class AtlasSettings {
    public enum Style {
        CLASSIC, PAPER, BLUEPRINT, NIGHT
    }

    public enum Area {
        EXPLORED, SCREEN, HOME
    }

    /** Which caves (underground slices) the Atlas keeps as it maps. */
    public enum Caves {
        EVERYWHERE, NEAR, OFF
    }

    // layers
    public boolean waypoints = true;
    public boolean deaths = true;
    public boolean portals = true;
    public boolean logouts = false;
    public boolean players = true;
    public boolean routes = true;
    public boolean biomes = false;
    public boolean grid = false;
    public boolean light = false;
    // relief
    public float exaggeration = 1.3F;
    /** The hour the relief is lit from, 0..1 = sunrise..sunset. */
    public float sun = 0.82F;
    public boolean shadows = true;
    public boolean water = true;
    public boolean contours = false;
    public boolean reliefLabels = true;
    // poster
    public Style style = Style.CLASSIC;
    public Area area = Area.EXPLORED;
    public boolean print = true;
    public boolean posterGrid = true;
    public boolean posterLabels = true;
    public boolean posterPins = true;
    public boolean posterTitle = true;
    // storage
    public Caves caves = Caves.EVERYWHERE;
    /** "Tell me when maps pass 1 GB": a notice only; nothing is removed by itself. */
    public boolean sizeNotice = true;
    /** The notice was shown and the maps are still over 1 GB (so it isn't shown again). */
    public boolean sizeNoticeShown;
    /** Land predicted from the world seed, by world. The seeds themselves are in {@code jello/seeds.json}. */
    private Map<String, Predicted> predicted = new HashMap<>();

    /** What the player chose about predicted land in one world. */
    public static final class Predicted {
        /** Off until the player sets a seed or switches it on, so it never shows more of a world than they asked for. */
        public boolean land = false;
        public boolean structures = true;
        /** The picked row of "World made in" ({@code SeedVersion}'s name), or null for the one Jello suggests. */
        public @Nullable String version;
    }

    /** The choices for a world; {@link Predicted} as it starts when there are none yet. */
    public Predicted predicted(String world) {
        return this.predicted.computeIfAbsent(world, k -> new Predicted());
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    public int layersOn() {
        int n = 0;
        for (boolean on : new boolean[] {this.waypoints, this.deaths, this.portals, this.logouts, this.players,
                this.routes, this.biomes, this.grid, this.light}) {
            n += on ? 1 : 0;
        }
        return n;
    }

    public static AtlasSettings load(Path file) {
        if (Files.exists(file)) {
            try {
                AtlasSettings settings = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), AtlasSettings.class);
                if (settings != null) {
                    if (settings.style == null) {
                        settings.style = Style.CLASSIC;
                    }
                    if (settings.area == null) {
                        settings.area = Area.EXPLORED;
                    }
                    if (settings.caves == null) {
                        settings.caves = Caves.EVERYWHERE;
                    }
                    if (settings.predicted == null) {
                        settings.predicted = new HashMap<>();
                    }
                    settings.predicted.values().removeIf(Objects::isNull);
                    return settings;
                }
            } catch (IOException | RuntimeException e) {
                Client.logger.warn("Atlas: could not read the settings", e);
            }
        }
        return new AtlasSettings();
    }

    public void save(Path file) {
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(this), StandardCharsets.UTF_8);
        } catch (IOException e) {
            Client.logger.warn("Atlas: could not save the settings", e);
        }
    }
}
