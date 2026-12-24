package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What goes where in a box to fill, wall in or swap blocks in. */
class FillPlanTest {
    private static final BlockPos A = new BlockPos(6, 73, 4);
    private static final BlockPos B = new BlockPos(0, 70, 0);
    private static BlockState PLANKS;
    private final Map<BlockPos, BlockState> world = new HashMap<>();

    @BeforeAll
    static void bootstrap() {
        MinecraftBootstrap.init();
        PLANKS = Blocks.OAK_PLANKS.defaultBlockState();
    }

    private FillPlan plan(JobSpec.Fill.Shape shape, String block, List<String> replace, boolean swap, boolean clear) {
        return new FillPlan(new JobSpec.Fill(A, B, shape, block, replace, swap, clear, true, ""), new FillPlan.Look() {
            @Override
            public BlockState state(BlockPos pos) {
                return FillPlanTest.this.world.getOrDefault(pos, Blocks.AIR.defaultBlockState());
            }

            @Override
            public boolean breakable(BlockPos pos) {
                return !this.state(pos).is(Blocks.CHEST);
            }
        });
    }

    private FillPlan plan(JobSpec.Fill.Shape shape, boolean swap, boolean clear) {
        return this.plan(shape, "minecraft:oak_planks", List.of(), swap, clear);
    }

    @Test
    void sizesOfAnEmptyBox() {
        assertEquals(140, this.plan(JobSpec.Fill.Shape.FILL, false, false).total());
        assertEquals(80, this.plan(JobSpec.Fill.Shape.WALLS, false, false).total());
        FillPlan shell = this.plan(JobSpec.Fill.Shape.SHELL, false, true);
        assertEquals(110, shell.total());
        assertEquals(PLANKS, shell.desiredAt(3, 70, 2));
        assertTrue(shell.desiredAt(3, 71, 2).isAir());
        assertNull(shell.desiredAt(7, 70, 0));
        assertNull(this.plan(JobSpec.Fill.Shape.SHELL, false, false).desiredAt(3, 71, 2));
    }

    @Test
    void whatIsThereStaysUnlessSwapped() {
        this.world.put(new BlockPos(1, 70, 1), Blocks.STONE.defaultBlockState());
        this.world.put(new BlockPos(2, 70, 1), Blocks.CHEST.defaultBlockState());
        this.world.put(new BlockPos(3, 70, 1), Blocks.WATER.defaultBlockState());
        this.world.put(new BlockPos(4, 70, 1), PLANKS);
        FillPlan keep = this.plan(JobSpec.Fill.Shape.FILL, false, false);
        assertNull(keep.desiredAt(1, 70, 1));
        assertNull(keep.desiredAt(2, 70, 1));
        assertEquals(PLANKS, keep.desiredAt(3, 70, 1));
        assertEquals(138, keep.total());
        FillPlan swap = this.plan(JobSpec.Fill.Shape.FILL, true, false);
        assertEquals(PLANKS, swap.desiredAt(1, 70, 1));
        assertNull(swap.desiredAt(2, 70, 1), "a chest always stays");
        assertFalse(swap.oneByOne());
    }

    @Test
    void replacedStairsKeepFacing() {
        BlockState old = Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST);
        this.world.put(new BlockPos(1, 71, 1), old);
        this.world.put(new BlockPos(2, 71, 1), Blocks.STONE.defaultBlockState());
        FillPlan plan = this.plan(JobSpec.Fill.Shape.REPLACE, "minecraft:birch_stairs", List.of("minecraft:oak_stairs"), false, false);
        assertEquals(1, plan.total());
        assertTrue(plan.oneByOne());
        assertEquals(Blocks.BIRCH_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST), plan.desiredAt(1, 71, 1));
        assertNull(plan.desiredAt(2, 71, 1));
    }

    @Test
    void wallsGoUpFromOutside() {
        FillPlan walls = this.plan(JobSpec.Fill.Shape.WALLS, false, false);
        assertTrue(walls.inside(3, 71, 2));
        assertFalse(walls.inside(0, 71, 2));
        assertFalse(walls.inside(3, 74, 2), "on top");
        assertTrue(walls.encloses(new BlockPos(0, 71, 2)));
        FillPlan shell = this.plan(JobSpec.Fill.Shape.SHELL, false, false);
        assertTrue(shell.encloses(new BlockPos(3, 73, 2)));
        assertFalse(shell.encloses(new BlockPos(3, 70, 2)), "the floor may go in from anywhere");
        assertFalse(this.plan(JobSpec.Fill.Shape.FILL, false, false).inside(3, 71, 2));
    }

    @Test
    void onlyBlocksAnItemPlaces() {
        assertTrue(FillPlan.placeable("minecraft:oak_planks"));
        assertFalse(FillPlan.placeable("minecraft:water"));
        assertFalse(FillPlan.placeable("minecraft:nether_portal"));
        assertFalse(FillPlan.placeable("minecraft:marble"));
    }
}
