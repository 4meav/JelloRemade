package com.mentalfrostbyte.jello.waypoint;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.Objects;
import java.util.UUID;

/**
 * A waypoint (C6). Immutable: change one with {@link WaypointStore#update(Waypoint)} and a copy.
 *
 * @param id      stable identity; {@link WaypointStore} keys on it
 * @param name    display name
 * @param pos     position; when {@code yKnown} is false only X and Z are meaningful (old Sigma waypoints had no Y)
 * @param yKnown  false for imported old waypoints and other XZ-only targets
 * @param dim     dimension the position belongs to
 * @param color   ARGB colour
 * @param icon    icon id, {@link #DEFAULT_ICON} if none
 * @param type    what created it
 * @param visible drawn in the world and on the minimap
 */
public record Waypoint(UUID id, String name, BlockPos pos, boolean yKnown, ResourceKey<Level> dim, int color, String icon, Type type, boolean visible) {
	public static final String DEFAULT_ICON = "default";

	public enum Type {
		MANUAL,
		DEATH,
		LOGOUT,
		PORTAL,
		STASH
	}

	public Waypoint {
		Objects.requireNonNull(id, "id");
		Objects.requireNonNull(name, "name");
		Objects.requireNonNull(pos, "pos");
		Objects.requireNonNull(dim, "dim");
		Objects.requireNonNull(type, "type");
		icon = icon == null ? DEFAULT_ICON : icon;
	}

	/** A new visible waypoint with a random id, a known Y and the default icon. */
	public static Waypoint create(String name, BlockPos pos, ResourceKey<Level> dim, int color, Type type) {
		return new Waypoint(UUID.randomUUID(), name, pos.immutable(), true, dim, color, DEFAULT_ICON, type, true);
	}
}
