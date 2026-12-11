package com.mentalfrostbyte.jello.waypoint;

import com.mentalfrostbyte.jello.util.game.MinecraftUtil;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * A {@link WaypointStore} that saves nothing: the default {@link WaypointStore#current()} until lane W1 installs its
 * persistent store. Copy-on-write, so render code can iterate while the game thread edits.
 */
public class InMemoryWaypointStore implements WaypointStore {
	static final InMemoryWaypointStore DEFAULT = new InMemoryWaypointStore();
	static volatile WaypointStore installed;

	private final List<Waypoint> waypoints = new CopyOnWriteArrayList<>();
	private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

	@Override
	public List<Waypoint> all() {
		return Collections.unmodifiableList(new ArrayList<>(this.waypoints));
	}

	@Override
	public void add(Waypoint waypoint) {
		if (!this.replace(waypoint)) {
			this.waypoints.add(waypoint);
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
			this.changed();
		}
	}

	@Override
	public void reorder(List<UUID> order) {
		List<Waypoint> sorted = new ArrayList<>();
		for (UUID id : order) {
			this.byId(id).ifPresent(sorted::add);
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
		return "unsaved";
	}

	@Override
	public ResourceKey<Level> currentDimension() {
		return MinecraftUtil.mc.level != null ? MinecraftUtil.mc.level.dimension() : Level.OVERWORLD;
	}

	@Override
	public void addListener(Runnable onChange) {
		this.listeners.add(onChange);
	}

	@Override
	public void removeListener(Runnable onChange) {
		this.listeners.remove(onChange);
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
		for (Runnable listener : this.listeners) {
			listener.run();
		}
	}
}
