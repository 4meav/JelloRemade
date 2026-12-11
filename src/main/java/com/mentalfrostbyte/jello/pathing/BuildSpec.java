package com.mentalfrostbyte.jello.pathing;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * A world-aligned box of wanted states, mirror and rotation already applied (lane SCHEM's placement). Read from
 * Baritone's pathing thread as well as the client thread, so it must be immutable. CR-SCHEM-1.
 */
public interface BuildSpec {
	/** The box's minimum world corner. */
	BlockPos min();

	/** The box's size on each axis. */
	Vec3i size();

	/** The wanted state at a world position, or null to leave that cell alone (outside the layers, structure void). */
	@Nullable BlockState desiredAt(int x, int y, int z);
}
