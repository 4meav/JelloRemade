package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the Area screen and the box in the world say a box to build in still needs. */
class FillLookTest {
    private static final BlockPos A = new BlockPos(6, 73, 4);
    private static final BlockPos B = new BlockPos(0, 70, 0);
    private final Map<BlockPos, BlockState> world = new HashMap<>();

    @BeforeAll
    static void bootstrap() {
        MinecraftBootstrap.init();
    }

    private BlockState at(BlockPos pos) {
        return this.world.getOrDefault(pos, Blocks.AIR.defaultBlockState());
    }

    private FillLook look(BlockPos a, JobSpec.Fill.Shape shape, List<String> replace, boolean swap, boolean inside, double dig) {
        FillPlan plan = new FillPlan(new JobSpec.Fill(a, B, shape, "minecraft:oak_planks", replace, swap, inside, true, ""), new FillPlan.Look() {
            @Override
            public BlockState state(BlockPos pos) {
                return FillLookTest.this.at(pos);
            }

            @Override
            public boolean breakable(BlockPos pos) {
                return !this.state(pos).is(Blocks.CHEST);
            }
        });
        return FillLook.of(plan, this::at, p -> dig);
    }

    @Test
    void everyBlockOfTheWallsIsDrawnOnce() {
        FillLook look = this.look(A, JobSpec.Fill.Shape.WALLS, List.of(), false, false, 0);
        assertEquals(80, look.toPlace());
        assertEquals(0, look.toBreak());
        assertNotNull(look.cells());
        assertEquals(80, List.of(look.cells()).stream().distinct().count());
        assertEquals(B, look.min());
        assertEquals(A, look.max());
    }

    @Test
    void whatIsUpAlreadyIsNotDrawn() {
        for (BlockPos p : BlockPos.betweenClosed(B, new BlockPos(6, 71, 4))) {
            this.world.put(p.immutable(), Blocks.OAK_PLANKS.defaultBlockState());
        }
        FillLook look = this.look(A, JobSpec.Fill.Shape.FILL, List.of(), false, false, 0);
        assertEquals(70, look.toPlace());
        assertEquals(new BlockPos(0, 72, 0), look.min());
    }

    @Test
    void aBigBoxIsAnOutline() {
        FillLook look = this.look(new BlockPos(20, 80, 20), JobSpec.Fill.Shape.FILL, List.of(), false, false, 0);
        assertEquals(21 * 11 * 21, look.toPlace());
        assertNull(look.cells());
        assertTrue(look.work());
    }

    @Test
    void swappingTakesAsLongAsTheDigging() {
        this.world.put(new BlockPos(1, 70, 1), Blocks.STONE.defaultBlockState());
        this.world.put(new BlockPos(2, 70, 1), Blocks.STONE.defaultBlockState());
        List<String> stone = List.of("minecraft:stone");
        FillLook quick = this.look(A, JobSpec.Fill.Shape.REPLACE, stone, false, false, 6);
        FillLook byHand = this.look(A, JobSpec.Fill.Shape.REPLACE, stone, false, false, 150);
        assertEquals(2, quick.toPlace());
        assertEquals(2, quick.toBreak());
        assertEquals(288, byHand.etaTicks() - quick.etaTicks(), 1.0E-6);
    }

    @Test
    void clearingTheInsideIsWorkOfItsOwn() {
        for (BlockPos p : BlockPos.betweenClosed(B, A)) {
            this.world.put(p.immutable(), Blocks.OAK_PLANKS.defaultBlockState());
        }
        assertFalse(this.look(A, JobSpec.Fill.Shape.WALLS, List.of(), false, false, 1).work());
        FillLook look = this.look(A, JobSpec.Fill.Shape.WALLS, List.of(), false, true, 1);
        assertEquals(0, look.toPlace());
        assertEquals(60, look.toBreak());
        assertTrue(look.work());
    }
}
