package com.mentalfrostbyte.jello.waypoint;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.Objects;
import java.util.UUID;

/**
 * A waypoint (C6), exactly the plan's record plus lane W2's {@code with*} helpers. Immutable: edit with a
 * {@code with*} copy and {@link WaypointStore#update(Waypoint)}.
 *
 * @param id      stable identity; {@link WaypointStore} keys on it
 * @param name    display name
 * @param pos     position; when {@code yKnown} is false only X and Z are meaningful (old Sigma waypoints had no Y)
 * @param yKnown  false for imported old waypoints and other XZ-only targets
 * @param dim     dimension the position belongs to
 * @param color   ARGB colour
 * @param icon    a {@link WaypointIcons} key; null becomes {@link WaypointIcons#PIN}
 * @param type    what created it
 * @param visible drawn in the world and on the minimap
 */
public record Waypoint(UUID id, String name, BlockPos pos, boolean yKnown, ResourceKey<Level> dim, int color, String icon, Type type, boolean visible) {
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
		icon = icon == null ? WaypointIcons.PIN : icon;
	}

	/** A new visible waypoint with a random id and a known Y. */
	public static Waypoint create(String name, BlockPos pos, ResourceKey<Level> dim, int color, String icon, Type type) {
		return new Waypoint(UUID.randomUUID(), name, pos.immutable(), true, dim, color, icon, type, true);
	}

	public Waypoint withName(String name) {
		return new Waypoint(this.id, name, this.pos, this.yKnown, this.dim, this.color, this.icon, this.type, this.visible);
	}

	public Waypoint withLook(int color, String icon) {
		return new Waypoint(this.id, this.name, this.pos, this.yKnown, this.dim, color, icon, this.type, this.visible);
	}

	public Waypoint withPos(BlockPos pos, boolean yKnown) {
		return new Waypoint(this.id, this.name, pos, yKnown, this.dim, this.color, this.icon, this.type, this.visible);
	}

	public Waypoint withVisible(boolean visible) {
		return new Waypoint(this.id, this.name, this.pos, this.yKnown, this.dim, this.color, this.icon, this.type, visible);
	}
}
