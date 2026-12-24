package com.mentalfrostbyte.jello.schematic;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mentalfrostbyte.jello.config.ConfigIO;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Every placement the user made, per world, plus the active one per world and the ghost-preview switch, in
 * {@code <gameDir>/jello/schematics/placements.json}:
 * <pre>{"version": 1, "preview": true, "ghosts": true, "active": {"&lt;world&gt;": "&lt;id&gt;"}, "placements": [{id, file, world, origin, rotation, mirror, layerMin, layerMax?, swaps?, repeat?}]}</pre>
 * Client thread only.
 */
public final class PlacementStore {
    private static final Logger LOGGER = LoggerFactory.getLogger("Sigma/Schematics");

    private final Path file;
    private final List<Placement> placements = new ArrayList<>();
    private final Map<String, UUID> active = new HashMap<>();
    private boolean preview = true;
    private boolean ghosts = true;

    public PlacementStore(Path file) {
        this.file = file;
    }

    public Path file() {
        return this.file;
    }

    public void load() {
        this.placements.clear();
        this.active.clear();
        JsonObject json;
        try {
            json = ConfigIO.read(this.file);
        } catch (IOException e) {
            LOGGER.warn("Could not read {}", this.file, e);
            return;
        }
        if (json == null) {
            return;
        }
        if (json.has("preview")) {
            this.preview = json.get("preview").getAsBoolean();
        }
        if (json.has("ghosts")) {
            this.ghosts = json.get("ghosts").getAsBoolean();
        }
        if (json.get("placements") instanceof JsonArray array) {
            for (JsonElement element : array) {
                try {
                    this.placements.add(Placement.fromJson(element.getAsJsonObject()));
                } catch (RuntimeException e) {
                    LOGGER.warn("Skipping a bad placement in {}: {}", this.file, element, e);
                }
            }
        }
        if (json.get("active") instanceof JsonObject map) {
            for (String world : map.keySet()) {
                try {
                    this.active.put(world, UUID.fromString(map.get(world).getAsString()));
                } catch (RuntimeException e) {
                    LOGGER.warn("Skipping a bad active entry for {}", world);
                }
            }
        }
    }

    public void save() {
        JsonObject json = new JsonObject();
        json.addProperty("version", 1);
        json.addProperty("preview", this.preview);
        json.addProperty("ghosts", this.ghosts);
        JsonObject map = new JsonObject();
        this.active.forEach((world, id) -> map.addProperty(world, id.toString()));
        json.add("active", map);
        JsonArray array = new JsonArray();
        for (Placement placement : this.placements) {
            array.add(placement.toJson());
        }
        json.add("placements", array);
        try {
            ConfigIO.write(this.file, json);
        } catch (IOException e) {
            LOGGER.warn("Could not save {}", this.file, e);
        }
    }

    public List<Placement> all() {
        return List.copyOf(this.placements);
    }

    /** The placement of {@code file} in {@code world}, or null. */
    public @Nullable Placement find(String file, String world) {
        for (Placement placement : this.placements) {
            if (placement.file().equals(file) && placement.world().equals(world)) {
                return placement;
            }
        }
        return null;
    }

    public @Nullable Placement byId(UUID id) {
        for (Placement placement : this.placements) {
            if (placement.id().equals(id)) {
                return placement;
            }
        }
        return null;
    }

    public void add(Placement placement) {
        this.placements.removeIf(p -> p.id().equals(placement.id()));
        this.placements.add(placement);
    }

    public void remove(Placement placement) {
        this.placements.removeIf(p -> p.id().equals(placement.id()));
        this.active.values().removeIf(id -> id.equals(placement.id()));
    }

    public @Nullable Placement active(String world) {
        UUID id = this.active.get(world);
        return id == null ? null : this.byId(id);
    }

    public void setActive(String world, @Nullable Placement placement) {
        if (placement == null) {
            this.active.remove(world);
        } else {
            this.active.put(world, placement.id());
        }
    }

    public boolean preview() {
        return this.preview;
    }

    public void setPreview(boolean preview) {
        this.preview = preview;
    }

    public boolean ghosts() {
        return this.ghosts;
    }

    public void setGhosts(boolean ghosts) {
        this.ghosts = ghosts;
    }
}
