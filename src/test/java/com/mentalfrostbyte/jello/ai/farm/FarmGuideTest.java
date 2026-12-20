package com.mentalfrostbyte.jello.ai.farm;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** What is marked on a farm the player works by hand (board f07). */
class FarmGuideTest {
    @BeforeAll
    static void boot() {
        MinecraftBootstrap.init();
    }

    private static final BlockPos START = new BlockPos(-2, 1, 0);

    private final Map<BlockPos, BlockState> world = new HashMap<>();
    private final FarmGuide guide = new FarmGuide(new JobSpec.Farm(new BlockPos(0, 0, 0), new BlockPos(8, 3, 4), List.of(), true,
            null, false, false, "farm"));
    private boolean loaded = true;

    private BlockState at(BlockPos pos) {
        return this.loaded ? this.world.getOrDefault(pos, Blocks.AIR.defaultBlockState()) : Blocks.AIR.defaultBlockState();
    }

    private static BlockState wheat(int age) {
        return ((CropBlock) Blocks.WHEAT).getStateForAge(age);
    }

    /** Wheat in rows along x, {@code rows} of them, 9 long. */
    private void field(int rows, int age) {
        for (int z = 0; z < rows; z++) {
            for (int x = 0; x < 9; x++) {
                this.world.put(new BlockPos(x, 0, z), Blocks.FARMLAND.defaultBlockState());
                this.world.put(new BlockPos(x, 1, z), wheat(age));
            }
        }
    }

    private void look() {
        this.guide.tick(this::at, p -> this.loaded, null);
        this.guide.tick(this::at, p -> this.loaded, null);
    }

    @Test
    void marksTheNearestRowFromItsNearEnd() {
        this.field(3, 7);
        this.look();
        List<BlockPos> marks = this.guide.ripe(START, 32);
        assertEquals(27, marks.size());
        for (int x = 0; x < 9; x++) {
            assertEquals(new BlockPos(x, 1, 0), marks.get(x));
        }
        assertEquals(JobSpec.Crop.WHEAT, this.guide.cropAt(marks.getFirst()));
        assertEquals(5, this.guide.ripe(START, 5).size());
    }

    @Test
    void staysOnTheRowWhileThePlayerWorksAlongIt() {
        this.field(5, 7);
        this.look();
        this.guide.row(START);
        for (int x = 0; x < 7; x++) {
            this.world.put(new BlockPos(x, 1, 0), Blocks.AIR.defaultBlockState());
            this.look();
            // the rows beside it are longer by now, and as near
            assertEquals(new BlockPos(x + 1, 1, 0), this.guide.row(new BlockPos(x, 1, 1)).getFirst());
            assertEquals(8 - x, this.guide.row(new BlockPos(x, 1, 1)).size());
        }
        this.world.put(new BlockPos(7, 1, 0), Blocks.AIR.defaultBlockState());
        this.world.put(new BlockPos(8, 1, 0), Blocks.AIR.defaultBlockState());
        this.look();
        List<BlockPos> next = this.guide.row(new BlockPos(8, 1, 0));
        assertEquals(new BlockPos(8, 1, 1), next.getFirst(), "the next row, from the end the player is at");
        assertEquals(9, next.size());
    }

    @Test
    void countsWhatThePlayerCutsAndPlants() {
        this.field(1, 7);
        this.look();
        assertFalse(this.guide.settled());
        this.world.put(new BlockPos(0, 1, 0), Blocks.AIR.defaultBlockState());
        this.world.put(new BlockPos(1, 1, 0), Blocks.AIR.defaultBlockState());
        this.look();
        assertEquals(2, this.guide.harvested());
        assertEquals(2, this.guide.bare().size());
        assertEquals(new BlockPos(0, 1, 0), this.guide.bare().getFirst().pos());
        assertEquals(7, this.guide.ripe(START, 32).size());

        this.world.put(new BlockPos(0, 1, 0), wheat(0));
        this.world.put(new BlockPos(1, 0, 0), Blocks.DIRT.defaultBlockState());
        this.look();
        assertEquals(1, this.guide.replanted(), "one planted back");
        assertTrue(this.guide.bare().isEmpty(), "the soil of the other is gone: nothing to plant there");
        assertEquals(Map.of(JobSpec.Crop.WHEAT, 2), this.guide.byCrop());
        assertEquals(9, this.guide.found());
    }

    @Test
    void settlesWhenNothingIsLeftAndStartsANewRoundWhenItGrowsBack() {
        this.field(1, 7);
        this.look();
        this.field(1, 0);
        this.look();
        this.look();
        assertTrue(this.guide.settled());
        assertEquals(9, this.guide.harvested());
        assertEquals(9, this.guide.replanted());
        assertEquals(JobSpec.Crop.WHEAT, this.guide.waitCrop());
        assertTrue(this.guide.waitTicks() > 0);
        assertEquals(1, this.guide.round());

        this.world.put(new BlockPos(4, 1, 0), wheat(7));
        this.look();
        assertFalse(this.guide.settled());
        assertEquals(2, this.guide.round());
        assertEquals(1, this.guide.found());
    }

    @Test
    void aFarmOutOfSightIsNotHarvested() {
        this.field(2, 7);
        this.look();
        this.loaded = false;
        this.look();
        assertEquals(0, this.guide.harvested(), "its chunks went, the crops didn't");
        this.look();
        assertFalse(this.guide.settled());
        this.loaded = true;
        this.look();
        assertEquals(18, this.guide.ripe(START, 32).size());
    }

    @Test
    void aTrampledCropIsNotHarvested() {
        this.field(1, 7);
        this.look();
        this.world.put(new BlockPos(3, 0, 0), Blocks.DIRT.defaultBlockState());
        this.world.put(new BlockPos(3, 1, 0), Blocks.AIR.defaultBlockState());
        this.look();
        assertEquals(0, this.guide.harvested());
        assertTrue(this.guide.bare().isEmpty());
        assertEquals(8, this.guide.found());
    }

    @Test
    void legitMarksOnlyWhatWasSeen() {
        this.field(2, 7);
        this.guide.tick(this::at, p -> true, (x, y, z) -> z == 1);
        assertEquals(9, this.guide.ripe(START, 32).size());
        assertEquals(1, this.guide.ripe(START, 32).getFirst().getZ());
    }

    @Test
    void legitWaitsForThePlayerToLookTheFarmOver() {
        this.field(1, 7);
        for (int i = 0; i < FarmGuide.HIDDEN_WAIT - 1; i++) {
            this.guide.tick(this::at, p -> true, (x, y, z) -> false);
            assertFalse(this.guide.settled());
        }
        this.guide.tick(this::at, p -> true, (x, y, z) -> false);
        assertTrue(this.guide.settled(), "nobody came to look: nothing to mark");
        assertFalse(this.guide.anyRipe());
    }
}
