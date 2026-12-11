package com.mentalfrostbyte.jello.module.impl.world.construct;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * Build coordinates locked at enable: {@code a} runs along the direction, {@code b} across it (toward the
 * right-hand perpendicular {@code (-dz, dx)}), {@code y} is relative to the start block (0 = feet level,
 * -1 = floor).
 * <p>For a cardinal direction one {@code a} is one block. For a diagonal, {@code a = x*dx + z*dz} and
 * {@code b = z*dx - x*dz} step by two per diagonal block, and a column exists only where {@code a} and {@code b}
 * have the same parity; consecutive {@code a} then alternate between the two halves of the staircase, which keeps
 * every column face-connected to the previous one.
 */
public record BuildFrame(BlockPos origin, BuildDirection direction) {

	public boolean diagonal() {
		return this.direction.isDiagonal();
	}

	/** {@code a} units per step (one block, or one diagonal block). */
	public int aPerStep() {
		return this.diagonal() ? 2 : 1;
	}

	/** Whether the column {@code (a, b)} exists. */
	public boolean valid(int a, int b) {
		return !this.diagonal() || ((a - b) & 1) == 0;
	}

	/** The block at {@code (a, b, y)}; the column must be {@link #valid}. */
	public BlockPos pos(int a, int b, int y) {
		int dx = this.direction.dx;
		int dz = this.direction.dz;
		int x;
		int z;
		if (this.diagonal()) {
			x = (a * dx - b * dz) / 2;
			z = (a * dz + b * dx) / 2;
		} else {
			x = a * dx - b * dz;
			z = a * dz + b * dx;
		}
		return this.origin.offset(x, y, z);
	}

	/** Continuous {@code a} of a world point (block centres sit on whole numbers). */
	public double along(Vec3 point) {
		double rx = point.x - (this.origin.getX() + 0.5);
		double rz = point.z - (this.origin.getZ() + 0.5);
		return rx * this.direction.dx + rz * this.direction.dz;
	}

	/** Continuous {@code b} of a world point. */
	public double lateral(Vec3 point) {
		double rx = point.x - (this.origin.getX() + 0.5);
		double rz = point.z - (this.origin.getZ() + 0.5);
		return rz * this.direction.dx - rx * this.direction.dz;
	}

	public int along(BlockPos pos) {
		return (pos.getX() - this.origin.getX()) * this.direction.dx + (pos.getZ() - this.origin.getZ()) * this.direction.dz;
	}

	public int lateral(BlockPos pos) {
		return (pos.getZ() - this.origin.getZ()) * this.direction.dx - (pos.getX() - this.origin.getX()) * this.direction.dz;
	}

	/** {@code a}/{@code b} units per block of real distance along or across the build: 1 or sqrt(2). */
	public double unitsPerBlock() {
		return this.diagonal() ? Math.sqrt(2.0) : 1.0;
	}

	/** Real distance in blocks from the start, along the direction, of a world point. */
	public double distance(Vec3 point) {
		return this.along(point) / this.unitsPerBlock();
	}
}
