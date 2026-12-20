package com.mentalfrostbyte.jello.ai.jobs;

import com.mentalfrostbyte.jello.ai.api.AiChoice;
import com.mentalfrostbyte.jello.ai.api.JobSpec;
import com.mentalfrostbyte.jello.ai.plan.Pos;
import com.mentalfrostbyte.jello.testutil.MinecraftBootstrap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The farm's choices from the user's picks (CR-B5-AI-FARM): the round's store, seeds from anywhere, Skip them by itself. */
class FarmJobTest {
    private static final BlockPos CHEST = new BlockPos(6, 150, 9);

    @BeforeAll
    static void boot() {
        MinecraftBootstrap.init();
    }

    private static JobSpec.Farm farm(boolean keep, boolean store, BlockPos chest) {
        return new JobSpec.Farm(BlockPos.ZERO, new BlockPos(18, 4, 18), List.of(), store, chest, false, keep, "farm");
    }

    @Test
    void keepFarmingWithAChosenChestStoresOnceARound() {
        assertTrue(FarmJob.storesAtRoundEnd(farm(true, true, CHEST), false, true));
        assertFalse(FarmJob.storesAtRoundEnd(farm(true, true, CHEST), true, true), "once a round");
        assertFalse(FarmJob.storesAtRoundEnd(farm(true, true, CHEST), false, false), "nothing to put in");
        assertFalse(FarmJob.storesAtRoundEnd(farm(true, true, null), false, true), "no chosen chest: only a full bag stores");
        assertFalse(FarmJob.storesAtRoundEnd(farm(false, true, CHEST), false, true), "once round: no round's end store");
        assertFalse(FarmJob.storesAtRoundEnd(farm(true, false, CHEST), false, true), "nochest");
    }

    @Test
    void seedsComeFromTheHotbarFirstThenTheMainInventory() {
        Item[] bag = new Item[36];
        Arrays.fill(bag, Items.AIR);
        for (int i = 0; i < 9; i++) {
            bag[i] = Items.DIRT;
        }
        bag[20] = Items.WHEAT_SEEDS;
        assertEquals(20, FarmJob.seedSlot(i -> bag[i], Items.WHEAT_SEEDS), "Jello Legit swaps these in now");
        bag[4] = Items.WHEAT_SEEDS;
        assertEquals(4, FarmJob.seedSlot(i -> bag[i], Items.WHEAT_SEEDS));
        assertEquals(-1, FarmJob.seedSlot(i -> bag[i], Items.CARROT));
    }

    @Test
    void jelloLegitSwapsOnlyStandingStill() {
        assertTrue(FarmJob.standingStill(Vec3.ZERO, true));
        assertTrue(FarmJob.standingStill(new Vec3(0.004, -0.08, 0.004), true), "gravity on the ground, a drift");
        assertFalse(FarmJob.standingStill(new Vec3(0.1, 0, 0), true), "still walking");
        assertFalse(FarmJob.standingStill(Vec3.ZERO, false), "in the air");
    }

    @Test
    void keepFarmingSkipsByItselfAfterThirtySeconds() {
        assertEquals(AiChoice.SKIP_THEM, FarmJob.autoAnswer(farm(true, true, null)));
        assertNull(FarmJob.autoAnswer(farm(false, true, null)), "once round: it waits for the player");
        assertFalse(JelloAiEngine.autoAnswerDue(1000, 1000 + 30 * 20 - 1));
        assertTrue(JelloAiEngine.autoAnswerDue(1000, 1000 + 30 * 20));
    }

    @Test
    void keepsOnlySeedsThatHaveAUse() {
        List<JobSpec.Crop> toCut = List.of(JobSpec.Crop.CARROTS, JobSpec.Crop.MELON, JobSpec.Crop.SWEET_BERRIES);
        assertEquals(Set.of(Items.WHEAT_SEEDS, Items.CARROT), FarmJob.seeds(List.of(Items.WHEAT_SEEDS), toCut),
                "a bare spot's and a crop's still to cut; melons and berries aren't planted back");
        assertEquals(Set.of(Items.WHEAT_SEEDS), FarmJob.seeds(List.of(Items.WHEAT_SEEDS), List.of()), "a full bag: only the bare spot's");
        assertEquals(Set.of(), FarmJob.seeds(List.of(), List.of()), "all planted back: every seed may go into the chest");
    }

    @Test
    void plantsCocoaFromInFrontOfItsLog() {
        BlockPos log = new BlockPos(32, 89, 19);
        assertTrue(FarmJob.inFront(log, Direction.WEST, 30, 87, 19));
        assertTrue(FarmJob.inFront(log, Direction.WEST, 31, 87, 21), "at an angle");
        assertFalse(FarmJob.inFront(log, Direction.WEST, 32, 87, 17), "beside it the crosshair meets another side of the log");
        assertFalse(FarmJob.inFront(log, Direction.WEST, 34, 87, 19), "behind it");
        BlockPos farmland = new BlockPos(5, 149, 5);
        assertTrue(FarmJob.inFront(farmland, Direction.UP, 3, 150, 5));
        assertTrue(FarmJob.inFront(farmland, Direction.UP, 3, 149, 5), "from a channel at its level");
        assertFalse(FarmJob.inFront(farmland, Direction.UP, 3, 148, 5), "from below");
        assertTrue(FarmJob.inFront(log, null, 34, 87, 19), "a harvest: any side");
    }

    @Test
    void behindAWallItTriesAnotherSide() {
        BlockPos bush = new BlockPos(28, 150, 22); // a wall at x 27
        Map<Long, Boolean> wall = Map.of(Pos.pack(26, 150, 21), true);
        assertTrue(FarmJob.hiddenFrom(bush, wall, 26, 150, 21));
        assertTrue(FarmJob.hiddenFrom(bush, wall, 26, 150, 22), "the same wall");
        assertFalse(FarmJob.hiddenFrom(bush, wall, 28, 150, 19), "from the end of the row");
        assertFalse(FarmJob.hiddenFrom(bush, wall, 31, 150, 22), "from the open side");
        Map<Long, Boolean> plant = Map.of(Pos.pack(31, 150, 22), false);
        assertTrue(FarmJob.hiddenFrom(bush, plant, 31, 150, 22));
        assertFalse(FarmJob.hiddenFrom(bush, plant, 31, 150, 21), "a plant: the next spot may do, over its top");
        assertFalse(FarmJob.hiddenFrom(bush, Map.of(), 26, 150, 21));
    }

    @Test
    void theSummaryCountsSpotsLeftBare() {
        assertEquals("Harvested 164, replanted 140", FarmJob.summary(164, 140, 0, false));
        assertEquals("Harvested 164, replanted 139 · 1 spot left bare", FarmJob.summary(164, 139, 1, false));
        assertEquals("Harvested 164, replanted 130 · 4 spots left bare · No seeds left for some crops", FarmJob.summary(164, 130, 4, true));
    }

    @Test
    void knowsWhatACropDrops() {
        assertEquals(Set.of(Items.WHEAT, Items.WHEAT_SEEDS), FarmJob.drops(JobSpec.Crop.WHEAT));
        assertEquals(Set.of(Items.BEETROOT, Items.BEETROOT_SEEDS), FarmJob.drops(JobSpec.Crop.BEETROOT));
        assertEquals(Set.of(Items.CARROT), FarmJob.drops(JobSpec.Crop.CARROTS));
        assertEquals(Set.of(Items.MELON_SLICE), FarmJob.drops(JobSpec.Crop.MELON));
    }

    @Test
    void seesAChannelBetweenItAndACrop() {
        // A channel at x 5, at the field's level (149); feet and crops at 150.
        Predicate<BlockPos> channel = p -> p.getX() == 5 && p.getY() == 149 && p.getZ() <= 10;
        assertTrue(FarmJob.waterBetween(Pos.pack(2, 150, 3), new BlockPos(8, 150, 7), channel));
        assertTrue(FarmJob.waterBetween(Pos.pack(8, 150, 7), new BlockPos(2, 150, 3), channel));
        assertFalse(FarmJob.waterBetween(Pos.pack(2, 150, 3), new BlockPos(4, 150, 9), channel), "this side");
        assertFalse(FarmJob.waterBetween(Pos.pack(2, 150, 12), new BlockPos(8, 150, 12), channel), "past its end");
        assertFalse(FarmJob.waterBetween(Pos.pack(2, 150, 3), new BlockPos(2, 150, 3), channel));
    }
}
