package com.mentalfrostbyte.jello.util.game.world;

import net.minecraft.world.phys.AABB;

/**
 * An axis-aligned box in world coordinates, as taken by {@code RenderUtil.renderWireframeBox}/{@code render3DColoredBox}.
 * Was built from 1.16's {@code AxisAlignedBB}; now from {@link AABB}.
 */
public class BoundingBox {
	public final double minX;
	public final double minY;
	public final double minZ;
	public final double maxX;
	public final double maxY;
	public final double maxZ;

	public BoundingBox(double x1, double y1, double z1, double x2, double y2, double z2) {
		this.minX = x1;
		this.minY = y1;
		this.minZ = z1;
		this.maxX = x2;
		this.maxY = y2;
		this.maxZ = z2;
	}

	public BoundingBox(AABB box) {
		this(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
	}

	/**
	 * Grows the box by {@code amount} on every side.
	 * <p>Upstream added {@code amount * 2} to the max corner (only {@code amount} to the min), so boxes grew lopsided
	 * toward +X/+Y/+Z (nothing called it); fixed here.
	 */
	public BoundingBox expand(double amount) {
		return new BoundingBox(
				this.minX - amount,
				this.minY - amount,
				this.minZ - amount,
				this.maxX + amount,
				this.maxY + amount,
				this.maxZ + amount
		);
	}
}
