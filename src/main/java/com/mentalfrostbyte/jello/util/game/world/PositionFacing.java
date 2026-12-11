package com.mentalfrostbyte.jello.util.game.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

public record PositionFacing(BlockPos blockPos, Direction direction) {
}
