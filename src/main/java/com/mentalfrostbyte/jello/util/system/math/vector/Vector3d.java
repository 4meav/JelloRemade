package com.mentalfrostbyte.jello.util.system.math.vector;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;

/**
 * Sigma's mutable double vector (used by the TP pathfinder). Not Mojang's {@code Vec3}.
 * <p>Renamed generated methods (see docs/renames/F3.md): {@code method29879}→{@link #add(double, double, double)},
 * {@code method29880}→{@link #floor()}, {@code method29881}→{@link #distanceSq(Vector3d)},
 * {@code method29882}→{@link #add(Vector3d)}, {@code method29883}→{@link #toVec3i()},
 * {@code method29884}→{@link #subtract(Vector3d)}, {@code method29885}→{@link #cross(Vector3d)}.
 */
public class Vector3d {
	public double x;
	public double y;
	public double z;

	public Vector3d(double x, double y, double z) {
		this.x = x;
		this.y = y;
		this.z = z;
	}

	public Vector3d(BlockPos pos) {
		this.x = pos.getX();
		this.y = pos.getY();
		this.z = pos.getZ();
	}

	public double getX() {
		return this.x;
	}

	public double getY() {
		return this.y;
	}

	public double getZ() {
		return this.z;
	}

	public Vector3d add(double dx, double dy, double dz) {
		return new Vector3d(this.x + dx, this.y + dy, this.z + dz);
	}

	public Vector3d floor() {
		return new Vector3d(Math.floor(this.x), Math.floor(this.y), Math.floor(this.z));
	}

	public double distanceSq(Vector3d other) {
		return Math.pow(other.x - this.x, 2.0) + Math.pow(other.y - this.y, 2.0) + Math.pow(other.z - this.z, 2.0);
	}

	public Vector3d add(Vector3d other) {
		return this.add(other.getX(), other.getY(), other.getZ());
	}

	/** Truncates toward zero, as the 1.16 {@code Vector3i(double, double, double)} constructor did. */
	public Vec3i toVec3i() {
		return new Vec3i((int) this.x, (int) this.y, (int) this.z);
	}

	@Override
	public String toString() {
		return "[" + this.x + ";" + this.y + ";" + this.z + "]";
	}

	public Vector3d subtract(Vector3d other) {
		return this.add(-other.getX(), -other.getY(), -other.getZ());
	}

	public Vector3d cross(Vector3d other) {
		return new Vector3d(
				this.y * other.z - this.z * other.y,
				this.z * other.x - this.x * other.z,
				this.x * other.y - this.y * other.x
		);
	}

	public Vector3d normalize() {
		double length = Math.sqrt(this.x * this.x + this.y * this.y + this.z * this.z);
		return !(length < 1.0E-4) ? new Vector3d(this.x / length, this.y / length, this.z / length) : new Vector3d(0.0, 0.0, 0.0);
	}
}
