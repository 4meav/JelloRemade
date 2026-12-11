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
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The waypoints of one server or world (C6), with change listeners. Lane W1 owns persistence and switching stores
 * on world join; until then {@link #current()} is an in-memory store.
 * <p>Thread safety: copy-on-write lists, so render code can iterate while the game thread edits.
 * <p>TODO(W1): per-server/world load and save (new format), {@link #setCurrent} on join, import on first join.
 */
public class WaypointStore {
	public enum Change {
		ADDED,
		REMOVED,
		UPDATED
	}

	@FunctionalInterface
	public interface Listener {
		void onWaypointChanged(Change change, Waypoint waypoint);
	}

	/** Y given to imported old waypoints, which stored only X and Z (upstream drew them at 64). */
	public static final int LEGACY_Y = 64;

	private static volatile WaypointStore current = new WaypointStore();

	private final List<Waypoint> waypoints = new CopyOnWriteArrayList<>();
	private final List<Listener> listeners = new CopyOnWriteArrayList<>();

	/** The store of the server or world being played (never null). */
	public static WaypointStore current() {
		return current;
	}

	/** Lane W1: switches stores on world join. Listeners are per store; re-register after a switch. */
	public static void setCurrent(WaypointStore store) {
		current = store;
	}

	/** All waypoints in insertion order (unmodifiable snapshot). */
	public List<Waypoint> all() {
		return Collections.unmodifiableList(new ArrayList<>(this.waypoints));
	}

	public List<Waypoint> inDimension(ResourceKey<Level> dim) {
		return this.waypoints.stream().filter(waypoint -> waypoint.dim().equals(dim)).toList();
	}

	public Optional<Waypoint> byId(UUID id) {
		return this.waypoints.stream().filter(waypoint -> waypoint.id().equals(id)).findFirst();
	}

	/** Adds {@code waypoint}, or replaces the one with the same id. */
	public void add(Waypoint waypoint) {
		if (this.replace(waypoint)) {
			this.fire(Change.UPDATED, waypoint);
		} else {
			this.waypoints.add(waypoint);
			this.fire(Change.ADDED, waypoint);
		}
	}

	/** Replaces the waypoint with {@code waypoint}'s id. Returns false if there is none. */
	public boolean update(Waypoint waypoint) {
		if (!this.replace(waypoint)) {
			return false;
		}
		this.fire(Change.UPDATED, waypoint);
		return true;
	}

	public boolean remove(UUID id) {
		Optional<Waypoint> existing = this.byId(id);
		if (existing.isEmpty() || !this.waypoints.remove(existing.get())) {
			return false;
		}
		this.fire(Change.REMOVED, existing.get());
		return true;
	}

	public void addListener(Listener listener) {
		this.listeners.add(listener);
	}

	public void removeListener(Listener listener) {
		this.listeners.remove(listener);
	}

	/**
	 * Reads an old Sigma {@code waypoints.json} ({@code {"waypoints": [{"name", "color", "x", "z"}]}}, written per
	 * world to {@code jello/maps/<local/<world> | server/<ip>>/waypoints.json}) into new MANUAL waypoints in
	 * {@code dim}, with {@code yKnown = false} and Y = {@link #LEGACY_Y}. Entries without a name get "Waypoint".
	 * Does not add them: the caller decides (and skips duplicates).
	 */
	public static List<Waypoint> importLegacy(Path file, ResourceKey<Level> dim) throws IOException {
		JsonElement root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8));
		List<Waypoint> imported = new ArrayList<>();
		if (!root.isJsonObject()) {
			return imported;
		}
		JsonArray array = GsonUtil.getJSONArrayOrNull(root.getAsJsonObject(), "waypoints");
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
			imported.add(new Waypoint(UUID.randomUUID(), name, pos, false, dim, color, Waypoint.DEFAULT_ICON, Waypoint.Type.MANUAL, true));
		}
		return imported;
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

	private void fire(Change change, Waypoint waypoint) {
		for (Listener listener : this.listeners) {
			listener.onWaypointChanged(change, waypoint);
		}
	}
}
