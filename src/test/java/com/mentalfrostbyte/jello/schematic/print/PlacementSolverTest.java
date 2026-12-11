package com.mentalfrostbyte.jello.schematic.print;

import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The parts of the printer's solver that need no world: accepting results, rotations, interactive blocks. */
class PlacementSolverTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void doubleSlabAcceptsEitherHalfFirstThenDouble() {
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockState slab = Blocks.STONE_SLAB.defaultBlockState();
        BlockState top = slab.setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP);
        BlockState full = slab.setValue(BlockStateProperties.SLAB_TYPE, SlabType.DOUBLE);
        assertTrue(PlacementSolver.advances(air, slab, full));
        assertTrue(PlacementSolver.advances(air, top, full));
        assertTrue(PlacementSolver.advances(slab, full, full));
        assertFalse(PlacementSolver.advances(air, slab, top), "a top slab must not be placed as bottom");
    }

    @Test
    void countsStepUpWithoutOvershooting() {
        BlockState one = Blocks.CANDLE.defaultBlockState();
        BlockState two = one.setValue(BlockStateProperties.CANDLES, 2);
        BlockState three = one.setValue(BlockStateProperties.CANDLES, 3);
        assertTrue(PlacementSolver.advances(Blocks.AIR.defaultBlockState(), one, three));
        assertTrue(PlacementSolver.advances(one, two, three));
        assertFalse(PlacementSolver.advances(two, three, two));
    }

    @Test
    void orientationMustMatch() {
        BlockState north = Blocks.FURNACE.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
        BlockState east = north.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
        assertFalse(PlacementSolver.advances(Blocks.AIR.defaultBlockState(), north, east));
        assertTrue(PlacementSolver.advances(Blocks.AIR.defaultBlockState(), east, east));
        assertFalse(PlacementSolver.advances(Blocks.AIR.defaultBlockState(), Blocks.BLAST_FURNACE.defaultBlockState(), east));
    }

    @Test
    void searchTriesSignRotationsAndEveryCardinalLook() {
        BlockState sign = Blocks.OAK_SIGN.defaultBlockState().setValue(BlockStateProperties.ROTATION_16, 4);
        List<float[]> rotations = PlacementSolver.searchRotations(new float[]{12.0F, 3.0F}, sign);
        assertEquals(12.0F, rotations.getFirst()[0]);
        assertEquals(-90.0F, rotations.get(1)[0]);
        assertEquals(90.0F, rotations.get(2)[0]);
        assertEquals(1 + 2 + 12, rotations.size());
    }

    @Test
    void interactiveBlocksAreNotClickTargets() {
        assertTrue(PlacementSolver.isInteractive(Blocks.CHEST));
        assertTrue(PlacementSolver.isInteractive(Blocks.FURNACE));
        assertTrue(PlacementSolver.isInteractive(Blocks.OAK_DOOR));
        assertTrue(PlacementSolver.isInteractive(Blocks.LEVER));
        assertFalse(PlacementSolver.isInteractive(Blocks.STONE));
        assertFalse(PlacementSolver.isInteractive(Blocks.OAK_PLANKS));
        assertFalse(PlacementSolver.isInteractive(Blocks.OAK_LOG));
        assertFalse(PlacementSolver.isInteractive(Blocks.GLASS));
    }
}
