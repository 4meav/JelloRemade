package com.mentalfrostbyte.jello.module.impl.world.construct;

import net.minecraft.util.Mth;

/**
 * One of the eight horizontal build directions, in yaw order (yaw 0 = south, 90 = west, 180 = north, 270 = east).
 * HighwayBuilder and Tunneler lock one at enable from the player's yaw.
 */
public enum BuildDirection {
	SOUTH(0, 1, "South"),
	SOUTH_WEST(-1, 1, "South-west"),
	WEST(-1, 0, "West"),
	NORTH_WEST(-1, -1, "North-west"),
	NORTH(0, -1, "North"),
	NORTH_EAST(1, -1, "North-east"),
	EAST(1, 0, "East"),
	SOUTH_EAST(1, 1, "South-east");

	private static final BuildDirection[] VALUES = values();

	public final int dx;
	public final int dz;
	public final String label;

	BuildDirection(int dx, int dz, String label) {
		this.dx = dx;
		this.dz = dz;
		this.label = label;
	}

	/** The nearest of the eight directions to {@code yaw} (degrees, any range). */
	public static BuildDirection fromYaw(float yaw) {
		return VALUES[Math.floorMod(Math.round(Mth.wrapDegrees(yaw) / 45.0F), 8)];
	}

	/** The nearest of the four cardinal directions to {@code yaw}. */
	public static BuildDirection cardinalFromYaw(float yaw) {
		return VALUES[Math.floorMod(Math.round(Mth.wrapDegrees(yaw) / 90.0F), 4) * 2];
	}

	public boolean isDiagonal() {
		return this.dx != 0 && this.dz != 0;
	}

	/** The yaw that faces this direction. */
	public float yaw() {
		return this.ordinal() * 45.0F;
	}

	/** Length of one step ({@code (dx, dz)}) in blocks: 1 or sqrt(2). */
	public double stepLength() {
		return this.isDiagonal() ? Math.sqrt(2.0) : 1.0;
	}
}
