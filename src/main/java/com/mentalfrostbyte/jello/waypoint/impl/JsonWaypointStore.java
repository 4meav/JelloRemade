package com.mentalfrostbyte.jello.waypoint.impl;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.Client;
import com.mentalfrostbyte.jello.util.system.FileUtil;
import com.mentalfrostbyte.jello.waypoint.Waypoint;
import com.mentalfrostbyte.jello.waypoint.WaypointStore;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * W1's persistent {@link WaypointStore}: one file per server or world, {@code sigma5/waypoints/<key>.json}.
 * <p>On first load for a world it imports the old Sigma file {@code jello/maps/<key>/waypoints.json} once (Overworld,
 * Y unknown), skipping waypoints already present at the same X/Z with the same name. Beyond the C6 record each entry
 * keeps {@code createdAt} and {@code linkedId} (the other side of a portal pair). Saves atomically on every change.
 * Client thread only; the list is copy-on-write so render code may read it.
 */
public final class JsonWaypointStore implements WaypointStore {
    static final int FORMAT = 2;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private final Path file;
    private final String worldKey;
    private final List<Waypoint> waypoints = new CopyOnWriteArrayList<>();
    private final Map<UUID, Long> createdAt = new HashMap<>();
    private final Map<UUID, UUID> links = new HashMap<>();
    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();
    private boolean legacyImported;

    JsonWaypointStore(Path file, String worldKey) {
        this.file = file;
        this.worldKey = worldKey;
    }

    /**
     * Loads (or creates) the store for {@code worldKey} ({@code WaypointsManager.getWorldKey()}), importing the old
     * file under {@code legacyRoot} ({@code <game dir>/jello/maps}) the first time.
     */
    public static JsonWaypointStore open(Path storeDir, Path legacyRoot, String worldKey) {
        JsonWaypointStore store = new JsonWaypointStore(storeDir.resolve(WorldKeys.fileName(worldKey) + ".json"), worldKey);
        store.load();
        if (!store.legacyImported) {
            store.importLegacyOnce(legacyRoot);
        }
        return store;
    }

    // ---- WaypointStore ----

    @Override
    public List<Waypoint> all() {
        return Collections.unmodifiableList(new ArrayList<>(this.waypoints));
    }

    @Override
    public void add(Waypoint waypoint) {
        if (!this.replace(waypoint)) {
            this.waypoints.add(waypoint);
            this.createdAt.putIfAbsent(waypoint.id(), System.currentTimeMillis());
        }
        this.changed();
    }

    @Override
    public void update(Waypoint waypoint) {
        if (this.replace(waypoint)) {
            this.changed();
        }
    }

    @Override
    public void remove(UUID id) {
        if (this.waypoints.removeIf(waypoint -> waypoint.id().equals(id))) {
            this.createdAt.remove(id);
            UUID other = this.links.remove(id);
            if (other != null) {
                this.links.remove(other);
            }
            this.changed();
        }
    }

    @Override
    public void reorder(List<UUID> order) {
        List<Waypoint> sorted = new ArrayList<>();
        for (UUID id : order) {
            this.byId(id).filter(waypoint -> !sorted.contains(waypoint)).ifPresent(sorted::add);
        }
        for (Waypoint waypoint : this.waypoints) {
            if (!sorted.contains(waypoint)) {
                sorted.add(waypoint);
            }
        }
        this.waypoints.clear();
        this.waypoints.addAll(sorted);
        this.changed();
    }

    @Override
    public String contextName() {
        return WorldKeys.contextName(this.worldKey);
    }

    @Override
    public ResourceKey<Level> currentDimension() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level != null ? mc.level.dimension() : Level.OVERWORLD;
    }

    @Override
    public void addListener(Runnable onChange) {
        this.listeners.add(onChange);
    }

    @Override
    public void removeListener(Runnable onChange) {
        this.listeners.remove(onChange);
    }

    // ---- W1 extras ----

    public String worldKey() {
        return this.worldKey;
    }

    /** The other side of a portal pair, if both are known. */
    public Optional<Waypoint> linkedPortal(UUID id) {
        UUID other = this.links.get(id);
        return other == null ? Optional.empty() : this.byId(other);
    }

    /** Links two waypoints as the two sides of one portal (both directions). */
    public void link(UUID a, UUID b) {
        this.unlink(a);
        this.unlink(b);
        this.links.put(a, b);
        this.links.put(b, a);
        this.changed();
    }

    private void unlink(UUID id) {
        UUID other = this.links.remove(id);
        if (other != null) {
            this.links.remove(other);
        }
    }

    /** When the waypoint was added (ms since epoch); 0 when unknown. */
    public long createdAt(UUID id) {
        return this.createdAt.getOrDefault(id, 0L);
    }

    // ---- persistence ----

    private void load() {
        if (!Files.isRegularFile(this.file)) {
            return;
        }
        try {
            JsonObject root = JsonParser.parseString(Files.readString(this.file, StandardCharsets.UTF_8)).getAsJsonObject();
            this.legacyImported = root.has("legacyImported") && root.get("legacyImported").getAsBoolean();
            JsonArray array = root.has("waypoints") && root.get("waypoints").isJsonArray() ? root.getAsJsonArray("waypoints") : new JsonArray();
            Map<UUID, UUID> pendingLinks = new HashMap<>();
            for (JsonElement element : array) {
                if (!element.isJsonObject()) {
                    continue;
                }
                JsonObject json = element.getAsJsonObject();
                try {
                    Waypoint waypoint = read(json);
                    this.waypoints.add(waypoint);
                    this.createdAt.put(waypoint.id(), json.has("createdAt") ? json.get("createdAt").getAsLong() : 0L);
                    if (json.has("linkedId")) {
                        pendingLinks.put(waypoint.id(), UUID.fromString(json.get("linkedId").getAsString()));
                    }
                } catch (RuntimeException e) {
                    Client.logger.warn("Skipping a bad waypoint in {}: {}", this.file, json, e);
                }
            }
            pendingLinks.forEach((id, other) -> {
                if (this.byId(other).isPresent()) {
                    this.links.put(id, other);
                }
            });
        } catch (IOException | RuntimeException e) {
            Client.logger.error("Could not read {}; starting with no waypoints for this world", this.file, e);
            this.backupBroken();
        }
    }

    /** A file we could not parse is kept as {@code .broken} instead of being overwritten by the next save. */
    private void backupBroken() {
        try {
            Files.copy(this.file, this.file.resolveSibling(this.file.getFileName() + ".broken"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            Client.logger.warn("Could not back up {}", this.file, e);
        }
    }

    private void importLegacyOnce(Path legacyRoot) {
        int added = 0;
        for (String variant : WorldKeys.legacyDirectories(this.worldKey)) {
            Path legacy;
            try {
                legacy = legacyRoot.resolve(variant).resolve("waypoints.json");
            } catch (InvalidPathException e) {
                continue; // "server/host:port" is not a valid Windows path; the sanitized variant follows
            }
            if (!Files.isRegularFile(legacy)) {
                continue;
            }
            try {
                for (Waypoint waypoint : WaypointStore.importLegacy(legacy, Level.OVERWORLD)) {
                    if (!this.hasLegacyTwin(waypoint)) {
                        this.waypoints.add(waypoint);
                        this.createdAt.put(waypoint.id(), 0L);
                        added++;
                    }
                }
            } catch (IOException | RuntimeException e) {
                Client.logger.warn("Could not import old waypoints from {}", legacy, e);
            }
        }
        this.legacyImported = true;
        if (added > 0) {
            Client.logger.info("Imported {} old Sigma waypoints for {}", added, this.worldKey);
        }
        this.save();
    }

    private boolean hasLegacyTwin(Waypoint imported) {
        for (Waypoint existing : this.waypoints) {
            if (existing.name().equals(imported.name()) && existing.dim().equals(imported.dim())
                    && existing.pos().getX() == imported.pos().getX() && existing.pos().getZ() == imported.pos().getZ()) {
                return true;
            }
        }
        return false;
    }

    public void save() {
        JsonObject root = new JsonObject();
        root.addProperty("format", FORMAT);
        root.addProperty("legacyImported", this.legacyImported);
        JsonArray array = new JsonArray();
        for (Waypoint waypoint : this.waypoints) {
            JsonObject json = write(waypoint);
            json.addProperty("createdAt", this.createdAt.getOrDefault(waypoint.id(), 0L));
            UUID linked = this.links.get(waypoint.id());
            if (linked != null) {
                json.addProperty("linkedId", linked.toString());
            }
            array.add(json);
        }
        root.add("waypoints", array);
        try {
            Files.createDirectories(this.file.getParent());
            FileUtil.writeAtomically(this.file, GSON.toJson(root));
        } catch (IOException e) {
            Client.logger.error("Could not save waypoints to {}", this.file, e);
        }
    }

    static Waypoint read(JsonObject json) {
        UUID id = json.has("id") ? UUID.fromString(json.get("id").getAsString()) : UUID.randomUUID();
        String name = json.has("name") ? json.get("name").getAsString() : "Waypoint";
        BlockPos pos = new BlockPos(json.get("x").getAsInt(), json.has("y") ? json.get("y").getAsInt() : LEGACY_Y, json.get("z").getAsInt());
        boolean yKnown = !json.has("yKnown") || json.get("yKnown").getAsBoolean();
        ResourceKey<Level> dim = json.has("dim")
                ? ResourceKey.create(Registries.DIMENSION, Identifier.parse(json.get("dim").getAsString())) : Level.OVERWORLD;
        int color = json.has("color") ? json.get("color").getAsInt() : 0xFFFFFFFF;
        @Nullable String icon = json.has("icon") ? json.get("icon").getAsString() : null;
        Waypoint.Type type = json.has("type") ? Waypoint.Type.valueOf(json.get("type").getAsString()) : Waypoint.Type.MANUAL;
        boolean visible = !json.has("visible") || json.get("visible").getAsBoolean();
        return new Waypoint(id, name, pos, yKnown, dim, color, icon, type, visible);
    }

    static JsonObject write(Waypoint waypoint) {
        JsonObject json = new JsonObject();
        json.addProperty("id", waypoint.id().toString());
        json.addProperty("name", waypoint.name());
        json.addProperty("x", waypoint.pos().getX());
        json.addProperty("y", waypoint.pos().getY());
        json.addProperty("z", waypoint.pos().getZ());
        json.addProperty("yKnown", waypoint.yKnown());
        json.addProperty("dim", waypoint.dim().identifier().toString());
        json.addProperty("color", waypoint.color());
        json.addProperty("icon", waypoint.icon());
        json.addProperty("type", waypoint.type().name());
        json.addProperty("visible", waypoint.visible());
        return json;
    }

    private boolean replace(Waypoint waypoint) {
        for (int i = 0; i < this.waypoints.size(); i++) {
            if (this.waypoints.get(i).id().equals(waypoint.id())) {
                this.waypoints.set(i, waypoint);
                return true;
            }
        }
        return false;
    }

    private void changed() {
        this.save();
        for (Runnable listener : this.listeners) {
            try {
                listener.run();
            } catch (RuntimeException e) {
                Client.logger.error("Waypoint listener failed", e);
            }
        }
    }
}
