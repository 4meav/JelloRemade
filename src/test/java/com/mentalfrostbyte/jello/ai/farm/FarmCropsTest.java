package com.mentalfrostbyte.jello.ai.farm;

import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The farm job's crop rules over real block states: only grown crops, the right replant, never a base or a stem. */
class FarmCropsTest {
    private static final Set<JobSpec.Crop> ALL = Set.of();
    private static final BlockPos AT = new BlockPos(0, 64, 0);

    @BeforeAll
    static void boot() {
        MinecraftBootstrap.init();
    }

    /** A tiny world: what's set, else air. */
    private static final class World {
        final Map<BlockPos, BlockState> blocks = new HashMap<>();

        World set(BlockPos pos, BlockState state) {
            this.blocks.put(pos, state);
            return this;
        }

        BlockState at(BlockPos pos) {
            return this.blocks.getOrDefault(pos, Blocks.AIR.defaultBlockState());
        }

        FarmCrops.Harvest harvest(BlockPos pos, Set<JobSpec.Crop> wanted) {
            return FarmCrops.harvest(this::at, pos, wanted);
        }
    }

    private static BlockState age(CropBlock crop, int age) {
        return crop.getStateForAge(age);
    }

    @Test
    void grownFieldCropsBreakAndReplantOnTheFarmland() {
        CropBlock[] crops = {(CropBlock) Blocks.WHEAT, (CropBlock) Blocks.CARROTS, (CropBlock) Blocks.POTATOES,
                (CropBlock) Blocks.BEETROOTS};
        JobSpec.Crop[] kinds = {JobSpec.Crop.WHEAT, JobSpec.Crop.CARROTS, JobSpec.Crop.POTATOES, JobSpec.Crop.BEETROOT};
        for (int i = 0; i < crops.length; i++) {
            World w = new World().set(AT.below(), Blocks.FARMLAND.defaultBlockState())
                    .set(AT, age(crops[i], crops[i].getMaxAge()));
            FarmCrops.Harvest h = w.harvest(AT, ALL);
            assertNotNull(h, kinds[i].name());
            assertEquals(kinds[i], h.crop());
            assertEquals(FarmCrops.Act.BREAK, h.act());
            assertNotNull(h.replant());
            assertEquals(AT.below(), h.replant().click());
            assertEquals(Direction.UP, h.replant().face());
            assertEquals(FarmCrops.seed(kinds[i]), h.replant().item());
            // One age short: never broken.
            w.set(AT, age(crops[i], crops[i].getMaxAge() - 1));
            assertNull(w.harvest(AT, ALL), kinds[i] + " not grown");
        }
        assertEquals(Items.WHEAT_SEEDS, FarmCrops.seed(JobSpec.Crop.WHEAT));
        assertEquals(Items.CARROT, FarmCrops.seed(JobSpec.Crop.CARROTS));
    }

    @Test
    void onlyTheCropsAsked() {
        World w = new World().set(AT.below(), Blocks.FARMLAND.defaultBlockState())
                .set(AT, age((CropBlock) Blocks.WHEAT, 7));
        assertNull(w.harvest(AT, Set.of(JobSpec.Crop.CARROTS)));
        assertNotNull(w.harvest(AT, Set.of(JobSpec.Crop.WHEAT, JobSpec.Crop.CARROTS)));
    }

    @Test
    void netherWartAtAgeThreeOnSoulSand() {
        World w = new World().set(AT.below(), Blocks.SOUL_SAND.defaultBlockState())
                .set(AT, Blocks.NETHER_WART.defaultBlockState().setValue(NetherWartBlock.AGE, 3));
        FarmCrops.Harvest h = w.harvest(AT, ALL);
        assertNotNull(h);
        assertEquals(Items.NETHER_WART, h.replant().item());
        w.set(AT, Blocks.NETHER_WART.defaultBlockState().setValue(NetherWartBlock.AGE, 2));
        assertNull(w.harvest(AT, ALL));
    }

    @Test
    void cocoaIsReplantedOnTheSameSideOfTheSameLog() {
        // The pod hangs on the south side of a log to its north: FACING points at the log.
        World w = new World().set(AT.north(), Blocks.JUNGLE_LOG.defaultBlockState())
                .set(AT, Blocks.COCOA.defaultBlockState().setValue(CocoaBlock.FACING, Direction.NORTH).setValue(CocoaBlock.AGE, 2));
        FarmCrops.Harvest h = w.harvest(AT, ALL);
        assertNotNull(h);
        assertEquals(AT.north(), h.replant().click());
        assertEquals(Direction.SOUTH, h.replant().face());
        assertEquals(Items.COCOA_BEANS, h.replant().item());
        w.set(AT, Blocks.COCOA.defaultBlockState().setValue(CocoaBlock.FACING, Direction.NORTH).setValue(CocoaBlock.AGE, 1));
        assertNull(w.harvest(AT, ALL));
    }

    @Test
    void sweetBerriesArePickedWhenFullNotBroken() {
        World w = new World().set(AT, Blocks.SWEET_BERRY_BUSH.defaultBlockState().setValue(SweetBerryBushBlock.AGE, 3));
        FarmCrops.Harvest h = w.harvest(AT, ALL);
        assertNotNull(h);
        assertEquals(FarmCrops.Act.USE, h.act());
        assertNull(h.replant());
        w.set(AT, Blocks.SWEET_BERRY_BUSH.defaultBlockState().setValue(SweetBerryBushBlock.AGE, 2));
        assertNull(w.harvest(AT, ALL));
    }

    @Test
    void sugarCaneThreeTallBreaksOneAboveItsBase() {
        BlockState cane = Blocks.SUGAR_CANE.defaultBlockState();
        World w = new World().set(AT.below(), Blocks.SAND.defaultBlockState()).set(AT, cane).set(AT.above(), cane)
                .set(AT.above(2), cane);
        assertNull(w.harvest(AT, ALL), "the base stays");
        FarmCrops.Harvest h = w.harvest(AT.above(), ALL);
        assertNotNull(h);
        assertNull(h.replant());
        assertNull(w.harvest(AT.above(2), ALL), "only the block above the base");
        // Two tall isn't grown yet.
        w.set(AT.above(2), Blocks.AIR.defaultBlockState());
        assertNull(w.harvest(AT.above(), ALL));
    }

    @Test
    void aMelonIsHarvestedOnlyWhenAStemFacesIt() {
        World w = new World().set(AT, Blocks.MELON.defaultBlockState());
        assertNull(w.harvest(AT, ALL), "a melon no stem faces is someone's block");
        // A stem to the west, facing east at the melon.
        w.set(AT.west(), Blocks.ATTACHED_MELON_STEM.defaultBlockState().setValue(AttachedStemBlock.FACING, Direction.EAST));
        FarmCrops.Harvest h = w.harvest(AT, ALL);
        assertNotNull(h);
        assertEquals(JobSpec.Crop.MELON, h.crop());
        assertNull(w.harvest(AT.west(), ALL), "the stem stays");
        // Facing away: not this melon's stem.
        w.set(AT.west(), Blocks.ATTACHED_MELON_STEM.defaultBlockState().setValue(AttachedStemBlock.FACING, Direction.NORTH));
        assertNull(w.harvest(AT, ALL));
        // A pumpkin stem doesn't make a melon a crop.
        w.set(AT.west(), Blocks.ATTACHED_PUMPKIN_STEM.defaultBlockState().setValue(AttachedStemBlock.FACING, Direction.EAST));
        assertNull(w.harvest(AT, ALL));
    }

    @Test
    void boneMealGoesOnlyOnWhatIsStillGrowing() {
        assertTrue(FarmCrops.growing(age((CropBlock) Blocks.WHEAT, 3), ALL));
        assertFalse(FarmCrops.growing(age((CropBlock) Blocks.WHEAT, 7), ALL));
        assertFalse(FarmCrops.growing(age((CropBlock) Blocks.WHEAT, 3), Set.of(JobSpec.Crop.CARROTS)));
        assertTrue(FarmCrops.growing(Blocks.MELON_STEM.defaultBlockState().setValue(StemBlock.AGE, 2), ALL));
        assertFalse(FarmCrops.growing(Blocks.NETHER_WART.defaultBlockState(), ALL), "wart takes no bone meal");
        assertFalse(FarmCrops.growing(Blocks.SUGAR_CANE.defaultBlockState(), ALL));
    }

    @Test
    void farmlandIsSoft() {
        assertTrue(FarmCrops.soft(Blocks.FARMLAND.defaultBlockState()));
        assertFalse(FarmCrops.soft(Blocks.DIRT.defaultBlockState()));
    }

    @Test
    void ticksToGrownFromStagesAndFarmland() {
        BlockState wet = Blocks.FARMLAND.defaultBlockState().setValue(net.minecraft.world.level.block.FarmlandBlock.MOISTURE, 7);
        World w = new World();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                w.set(AT.below().offset(dx, 0, dz), wet);
            }
        }
        w.set(AT, age((CropBlock) Blocks.WHEAT, 0));
        // Speed 1 + 3 + 8 x 3/4 = 10: one in 25 / 10 + 1 = 3 random ticks, 7 stages.
        assertEquals(FarmCrops.RANDOM_TICK_EVERY * 7 * 3, FarmCrops.ticksToGrown(w::at, AT), 1e-6);
        // The same crop on both axes halves the speed: one in 25 / 5 + 1 = 6.
        w.set(AT.east(), age((CropBlock) Blocks.WHEAT, 0)).set(AT.north(), age((CropBlock) Blocks.WHEAT, 0));
        assertEquals(FarmCrops.RANDOM_TICK_EVERY * 7 * 6, FarmCrops.ticksToGrown(w::at, AT), 1e-6);
        w.set(AT, age((CropBlock) Blocks.WHEAT, 7));
        assertEquals(0, FarmCrops.ticksToGrown(w::at, AT));

        World wart = new World().set(AT, Blocks.NETHER_WART.defaultBlockState().setValue(NetherWartBlock.AGE, 1));
        assertEquals(FarmCrops.RANDOM_TICK_EVERY * 2 * 10, FarmCrops.ticksToGrown(wart::at, AT), 1e-6);

        World cane = new World().set(AT, Blocks.SUGAR_CANE.defaultBlockState()).set(AT.above(), Blocks.SUGAR_CANE.defaultBlockState());
        assertEquals(-1, FarmCrops.ticksToGrown(cane::at, AT), "not the top of the stack");
        assertEquals(FarmCrops.RANDOM_TICK_EVERY * 16, FarmCrops.ticksToGrown(cane::at, AT.above()), 1e-6);

        assertEquals(-1, FarmCrops.ticksToGrown(new World().set(AT, Blocks.STONE.defaultBlockState())::at, AT));
        assertEquals(JobSpec.Crop.MELON, FarmCrops.plantOf(Blocks.MELON_STEM.defaultBlockState()));
    }
}
