package com.mentalfrostbyte.jello.util.game.world.pathing;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * Scaffold placement target: the neighbour block to click and the face to click on. Ported verbatim.
 */
public class BlockCache {
	public BlockPos position;
	public Direction direction;

	public BlockCache(BlockPos position, Direction direction) {
		this.position = position;
		this.direction = direction;
	}
}
