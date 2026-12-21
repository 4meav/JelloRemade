package com.mentalfrostbyte.jello.waypoint;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mentalfrostbyte.jello.util.system.other.GsonUtil;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The waypoints of the current server or world (C6). Shape from lane W2's proposal plus the plan's legacy import.
 * Lane W1 implements persistence and installs a store per server/world with {@link #setCurrent}; until then
 * {@link #current()} is an {@link InMemoryWaypointStore}. Client thread only; every mutation notifies listeners
 * (and, in W1's store, saves).
 */
public interface WaypointStore {
	/** Y given to imported old waypoints, which stored only X and Z (upstream drew them at 64). */
	int LEGACY_Y = 64;

	/** Never null. */
	static WaypointStore current() {
		WaypointStore store = InMemoryWaypointStore.installed;
		return store != null ? store : InMemoryWaypointStore.DEFAULT;
	}

	/** Lane W1, on world join. Listeners belong to a store: re-register after a switch. */
	static void setCurrent(WaypointStore store) {
		InMemoryWaypointStore.installed = store;
	}

	/** All waypoints in user order (the Maps list is drag-reorderable). Unmodifiable. */
	List<Waypoint> all();

	/** Adds {@code waypoint}, or replaces the one with its id. */
	void add(Waypoint waypoint);

	/** Replaces the waypoint with the same id; does nothing if there is none. */
	void update(Waypoint waypoint);

	void remove(UUID id);

	/** Persists a drag reorder. Ids not in {@code order} keep their relative order at the end. */
	void reorder(List<UUID> order);

	/** "server - play.example.net" / "local - My World": the Maps screen subtitle (old {@code method29998}). */
	String contextName();

	/** The dimension the store treats as current (the player's), for the default filter. */
	ResourceKey<Level> currentDimension();

	void addListener(Runnable onChange);

	void removeListener(Runnable onChange);

	default Optional<Waypoint> byId(UUID id) {
		return this.all().stream().filter(waypoint -> waypoint.id().equals(id)).findFirst();
	}

	default List<Waypoint> inDimension(ResourceKey<Level> dim) {
		// a loop, not a stream: the HUD asks every frame
		List<Waypoint> out = new java.util.ArrayList<>();
		for (Waypoint waypoint : this.all()) {
			if (waypoint.dim().equals(dim)) {
				out.add(waypoint);
			}
		}
		return java.util.Collections.unmodifiableList(out);
	}

	/**
	 * Reads an old Sigma {@code waypoints.json} ({@code {"waypoints": [{"name", "color", "x", "z"}]}}, written per world
	 * to {@code jello/maps/<local/<world> | server/<ip>>/waypoints.json})
	 * as new MANUAL waypoints in {@code dim}, {@code yKnown = false}, Y = {@link #LEGACY_Y}. Nameless entries become
	 * "Waypoint". Returns them without adding: the caller decides and skips duplicates.
	 */
	static List<Waypoint> importLegacy(Path file, ResourceKey<Level> dim) throws IOException {
		List<Waypoint> imported = new ArrayList<>();
		JsonElement root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
		JsonArray array = root.isJsonObject() ? GsonUtil.getJSONArrayOrNull(root.getAsJsonObject(), "waypoints") : null;
		if (array == null) {
			return imported;
		}
		for (JsonElement element : array) {
			if (!element.isJsonObject()) {
				continue;
			}
			JsonObject json = element.getAsJsonObject();
			String name = GsonUtil.getStringOrDefault(json, "name", "Waypoint");
			BlockPos pos = new BlockPos(GsonUtil.getIntOrDefault(json, "x", 0), LEGACY_Y, GsonUtil.getIntOrDefault(json, "z", 0));
			int color = GsonUtil.getIntOrDefault(json, "color", 0xFFFFFFFF);
			imported.add(new Waypoint(UUID.randomUUID(), name, pos, false, dim, color, WaypointIcons.PIN, Waypoint.Type.MANUAL, true));
		}
		return imported;
	}
}
