package com.mentalfrostbyte.jello.ai.design;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.level.block.state.properties.WallSide;

import java.util.HashMap;
import java.util.Map;

/**
 * Joins neighbours the way the game does once they stand next to each other: corner stairs, fences, panes, bars and walls.
 * The game sets these itself when the blocks are placed; here it makes the file right from the start.
 */
final class DesignJoins {
    private static final Map<Direction, BooleanProperty> SIDES = Map.of(Direction.NORTH, BlockStateProperties.NORTH, Direction.SOUTH,
            BlockStateProperties.SOUTH, Direction.EAST, BlockStateProperties.EAST, Direction.WEST, BlockStateProperties.WEST);

    private DesignJoins() {
    }

    static void join(Map<BlockPos, BlockState> cells) {
        Map<BlockPos, BlockState> joined = new HashMap<>();
        cells.forEach((pos, state) -> {
            BlockState next = joined(cells, pos, state);
            if (next != state) {
                joined.put(pos, next);
            }
        });
        cells.putAll(joined);
    }

    private static BlockState at(Map<BlockPos, BlockState> cells, BlockPos pos) {
        return cells.getOrDefault(pos, Blocks.AIR.defaultBlockState());
    }

    private static BlockState joined(Map<BlockPos, BlockState> cells, BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof StairBlock) {
            return state.setValue(StairBlock.SHAPE, shape(cells, pos, state));
        }
        boolean wall = state.getBlock() instanceof WallBlock;
        if (!wall && !(state.getBlock() instanceof FenceBlock) && !(state.getBlock() instanceof IronBarsBlock)) {
            return state;
        }
        BlockState out = state;
        int links = 0;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockState beside = at(cells, pos.relative(side));
            boolean solid = beside.isFaceSturdy(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, side.getOpposite());
            if (state.getBlock() instanceof FenceBlock fence) {
                out = out.setValue(SIDES.get(side), fence.connectsTo(beside, solid, side.getOpposite()));
            } else if (state.getBlock() instanceof IronBarsBlock pane) {
                out = out.setValue(SIDES.get(side), pane.attachsTo(beside, solid));
            } else {
                boolean link = beside.getBlock() instanceof WallBlock || beside.getBlock() instanceof IronBarsBlock
                        || beside.getBlock() instanceof FenceGateBlock && FenceGateBlock.connectsToDirection(beside, side) || solid;
                boolean tall = at(cells, pos.above()).isFaceSturdy(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, Direction.DOWN);
                out = out.setValue(WallBlock.PROPERTY_BY_DIRECTION.get(side), !link ? WallSide.NONE : tall ? WallSide.TALL : WallSide.LOW);
                links |= link ? 1 << side.get2DDataValue() : 0;
            }
        }
        // A wall has a post unless it runs straight on: south and north are 0 and 2, west and east 1 and 3.
        return wall ? out.setValue(WallBlock.UP, links != 0b0101 && links != 0b1010) : out;
    }

    /** A corner forms when the stairs behind or in front are turned a quarter, and no neighbour carries the row on. */
    private static StairsShape shape(Map<BlockPos, BlockState> cells, BlockPos pos, BlockState state) {
        Direction facing = state.getValue(StairBlock.FACING);
        BlockState behind = at(cells, pos.relative(facing));
        if (turned(state, behind) && !carriesOn(cells, pos, state, behind.getValue(StairBlock.FACING).getOpposite())) {
            return behind.getValue(StairBlock.FACING) == facing.getCounterClockWise() ? StairsShape.OUTER_LEFT : StairsShape.OUTER_RIGHT;
        }
        BlockState front = at(cells, pos.relative(facing.getOpposite()));
        if (turned(state, front) && !carriesOn(cells, pos, state, front.getValue(StairBlock.FACING))) {
            return front.getValue(StairBlock.FACING) == facing.getCounterClockWise() ? StairsShape.INNER_LEFT : StairsShape.INNER_RIGHT;
        }
        return StairsShape.STRAIGHT;
    }

    private static boolean turned(BlockState state, BlockState other) {
        return other.getBlock() instanceof StairBlock && other.getValue(StairBlock.HALF) == state.getValue(StairBlock.HALF)
                && other.getValue(StairBlock.FACING).getAxis() != state.getValue(StairBlock.FACING).getAxis();
    }

    private static boolean carriesOn(Map<BlockPos, BlockState> cells, BlockPos pos, BlockState state, Direction side) {
        BlockState beside = at(cells, pos.relative(side));
        return beside.getBlock() instanceof StairBlock && beside.getValue(StairBlock.HALF) == state.getValue(StairBlock.HALF)
                && beside.getValue(StairBlock.FACING) == state.getValue(StairBlock.FACING);
    }
}
